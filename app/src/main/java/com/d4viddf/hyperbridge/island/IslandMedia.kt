package com.d4viddf.hyperbridge.island

import android.app.ActivityOptions
import android.content.ComponentName
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.util.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.palette.graphics.Palette
import com.d4viddf.hyperbridge.service.NotificationReaderService
import kotlin.math.max
import kotlin.math.roundToInt

/** Snapshot of the media session the island shows. */
data class IslandMediaInfo(
    val sessionKey: String,
    val packageName: String,
    val title: String,
    val artist: String,
    val art: ImageBitmap?,
    val appIcon: ImageBitmap?,
    /** The app's monochrome (themed) icon glyph, white on transparent; null when the app has none. */
    val appGlyph: ImageBitmap? = null,
    val accent: Color?,
    val playing: Boolean,
    val positionMs: Long,
    val positionUpdateRealtimeMs: Long,
    val speed: Float,
    val durationMs: Long,
    /** Next songs in the app's queue (after the playing item), max 4; empty = the app shares no queue. */
    val queue: List<IslandQueueItem> = emptyList(),
    /** The app supports seeking (drag on the progress bar). */
    val canSeek: Boolean = false,
    /** 2-3 vivid colours from the album art (ambient glow). */
    val palette: List<Color> = emptyList(),
    /** The app's own like / add-to-library custom action (null = button hidden). */
    val likeAction: String? = null,
    /** Is the playing song already in the library? true = show a check, false = "+", null = unknown ("+"). */
    val liked: Boolean? = null,
    /** Inspector: raw session facts. */
    val debug: String = ""
) {
    /** Current position, extrapolated from the last PlaybackState update. */
    fun currentPositionMs(nowRealtimeMs: Long = SystemClock.elapsedRealtime()): Long {
        var pos = positionMs
        if (playing && positionUpdateRealtimeMs > 0L) {
            pos += ((nowRealtimeMs - positionUpdateRealtimeMs) * speed).toLong()
        }
        if (durationMs > 0L) pos = pos.coerceAtMost(durationMs)
        return pos.coerceAtLeast(0L)
    }
}

/** One upcoming song in the queue. */
data class IslandQueueItem(
    val id: Long,
    val title: String,
    val art: ImageBitmap?,
    /** Stable per-song identity (mediaId, else art URI, else title + subtitle) + slot; used as the Compose key. */
    val key: String = id.toString()
)

/** Holds the controller of the session being shown, for the card's buttons. */
object IslandMedia {
    private const val TAG = "IslandMedia"

    @Volatile
    internal var controller: MediaController? = null

    @Volatile
    internal var appContext: Context? = null

    fun press(button: IslandButton) {
        val c = controller ?: return
        try {
            val t = c.transportControls
            when (button) {
                IslandButton.PREV -> t.skipToPrevious()
                IslandButton.NEXT -> t.skipToNext()
                IslandButton.PLAY_PAUSE -> {
                    if (isPlayingState(c.playbackState?.state)) t.pause() else t.play()
                }
                IslandButton.LIKE -> {
                    val a = likeActionOf(c.playbackState)
                    if (a != null) {
                        t.sendCustomAction(a, null)
                        IslandCallControl.status("LIKE: sent custom action \"${a.action}\" (${a.name})")
                    } else {
                        IslandCallControl.status("LIKE: the app offers no like / add action")
                    }
                }
                IslandButton.OUTPUT -> openOutput()
                else -> Unit
            }
        } catch (e: Exception) {
            Log.e(TAG, "Transport control failed", e)
        }
    }

    fun seekTo(ms: Long) {
        val c = controller ?: return
        try {
            c.transportControls.seekTo(ms.coerceAtLeast(0L))
        } catch (e: Exception) {
            Log.e(TAG, "seekTo failed", e)
        }
    }

    fun skipToQueueItem(id: Long) {
        val c = controller ?: return
        try {
            c.transportControls.skipToQueueItem(id)
            IslandCallControl.status("QUEUE: skipToQueueItem($id)")
        } catch (e: Exception) {
            Log.e(TAG, "skipToQueueItem failed", e)
            IslandCallControl.status("QUEUE: skipToQueueItem failed: ${e.message}")
        }
    }

    /**
     * Output device button: Android's own media output switcher (Android 14+), else the Settings media
     * output panel, else Bluetooth settings. Never opens the music app. The path taken goes to "Last button".
     */
    fun openOutput() {
        val ctx = appContext ?: return
        val pkg = controller?.packageName ?: ctx.packageName
        if (Build.VERSION.SDK_INT >= 34) {
            try {
                if (android.media.MediaRouter2.getInstance(ctx).showSystemOutputSwitcher()) {
                    IslandCallControl.status("OUTPUT: system output switcher (MediaRouter2) shown")
                    return
                }
            } catch (e: Exception) {
                Log.e(TAG, "showSystemOutputSwitcher failed", e)
            }
        }
        try {
            val panel = Intent("com.android.settings.panel.action.MEDIA_OUTPUT")
                .putExtra("com.android.settings.panel.extra.PACKAGE_NAME", pkg)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (panel.resolveActivity(ctx.packageManager) != null) {
                ctx.startActivity(panel)
                IslandCallControl.status("OUTPUT: Settings media output panel")
                return
            }
        } catch (e: Exception) {
            Log.e(TAG, "media output panel failed", e)
        }
        try {
            ctx.startActivity(Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            IslandCallControl.status("OUTPUT: fallback — Bluetooth settings (no output switcher found)")
        } catch (e: Exception) {
            IslandCallControl.status("OUTPUT: nothing could be opened (${e.message})")
        }
    }

    /** Opens the playing app (its session activity, or its launcher activity). */
    fun openApp(): Boolean {
        val c = controller ?: return false
        val pi = c.sessionActivity
        if (pi != null) {
            try {
                if (Build.VERSION.SDK_INT >= 34) {
                    val opts = ActivityOptions.makeBasic()
                        .setPendingIntentBackgroundActivityStartMode(
                            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                        )
                    pi.send(null, 0, null, null, null, null, opts.toBundle())
                } else {
                    pi.send()
                }
                return true
            } catch (e: Exception) {
                Log.e(TAG, "sessionActivity failed", e)
            }
        }
        val ctx = appContext ?: return false
        return try {
            val launch = ctx.packageManager.getLaunchIntentForPackage(c.packageName) ?: return false
            ctx.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (e: Exception) {
            Log.e(TAG, "Launch intent failed", e)
            false
        }
    }
}


/** Words of the like family (add AND remove forms); strong ones beat a generic "add". */
private val LIKE_FAMILY = Regex(
    "like|heart|thumb_?up|thumbs_?up|favou?rite|fav|save|saved|library|collection|add|remove|unlike|love|" +
        "\u0623\u0639\u062c\u0628|\u0625\u0639\u062c\u0627\u0628|\u0645\u0641\u0636\u0644|\u062d\u0641\u0638|" +
        "\u0625\u0636\u0627\u0641\u0629|\u0627\u0636\u0627\u0641\u0629|\u0645\u0643\u062a\u0628\u0629|" +
        "\u0625\u0632\u0627\u0644\u0629|\u0627\u0632\u0627\u0644\u0629|\u062d\u0630\u0641",
    RegexOption.IGNORE_CASE
)
private val LIKE_STRONG = Regex("like|heart|favou?rite|library|collection|saved|love|\u0645\u0643\u062a\u0628\u0629|\u0645\u0641\u0636\u0644|\u0625\u0639\u062c\u0627\u0628", RegexOption.IGNORE_CASE)
private val LIKE_EXCLUDE = Regex("dislike|thumb_?down|thumbs_?down|shuffle|repeat|speed|playlist|queue|radio|skip|seek|rewind|forward", RegexOption.IGNORE_CASE)
/** Wording of an action that UNDOES a like (so the song is liked now). */
private val LIKE_REMOVE = Regex(
    "remove|unlike|unsave|unheart|unfav|delete|" +
        "\u0625\u0632\u0627\u0644\u0629|\u0627\u0632\u0627\u0644\u0629|\u062d\u0630\u0641|\u0625\u0644\u063a\u0627\u0621|\u0627\u0644\u063a\u0627\u0621",
    RegexOption.IGNORE_CASE
)
/** Wording of an action that ADDS a like (so the song is not liked now). */
private val LIKE_ADD = Regex(
    "\\badd|save to|^save|_save|\\blike\\b|thumb_?up|" +
        "\u0625\u0636\u0627\u0641\u0629|\u0627\u0636\u0627\u0641\u0629|\u062d\u0641\u0638",
    RegexOption.IGNORE_CASE
)
/** Icon resource names that mean "already liked" / "not liked". */
private val ICON_ON = Regex("filled|fill\\b|_on\\b|_on_|selected|checked|check|active|added|liked|saved|solid|full|done", RegexOption.IGNORE_CASE)
private val ICON_OFF = Regex("outline|outlined|_off\\b|_off_|empty|border|plus|_add|add_|unliked|unselected", RegexOption.IGNORE_CASE)

/** Text the like classifier reads for one custom action (+ its icon resource name when known). */
private fun likeText(a: PlaybackState.CustomAction, iconName: String?): String =
    a.action + " " + a.name + " " + (iconName ?: "")

/** The like / heart / add-to-library custom action of a playback state, if any. */
internal fun likeActionOf(state: PlaybackState?, iconName: (PlaybackState.CustomAction) -> String? = { null }): PlaybackState.CustomAction? {
    val cands = state?.customActions?.filter {
        val t = it.action + " " + it.name
        LIKE_FAMILY.containsMatchIn(t) && !LIKE_EXCLUDE.containsMatchIn(t)
    }.orEmpty()
    return cands.firstOrNull { LIKE_STRONG.containsMatchIn(likeText(it, iconName(it))) } ?: cands.firstOrNull()
}

/** Like state from the chosen action: its wording first, then its icon name; null = can't tell. */
internal fun likedStateOf(a: PlaybackState.CustomAction?, iconName: String?): Boolean? {
    a ?: return null
    val words = a.action + " " + a.name
    if (LIKE_REMOVE.containsMatchIn(words)) return true
    val icon = iconName ?: ""
    if (icon.isNotEmpty()) {
        if (ICON_OFF.containsMatchIn(icon)) return false
        if (ICON_ON.containsMatchIn(icon)) return true
    }
    if (LIKE_ADD.containsMatchIn(words)) return false
    if (Regex("\\bliked\\b|\\bsaved\\b|\\badded\\b|in (your )?library", RegexOption.IGNORE_CASE).containsMatchIn(words)) return true
    return null
}

internal fun isPlayingState(state: Int?): Boolean = when (state) {
    PlaybackState.STATE_PLAYING,
    PlaybackState.STATE_BUFFERING,
    PlaybackState.STATE_CONNECTING,
    PlaybackState.STATE_FAST_FORWARDING,
    PlaybackState.STATE_REWINDING,
    PlaybackState.STATE_SKIPPING_TO_NEXT,
    PlaybackState.STATE_SKIPPING_TO_PREVIOUS,
    PlaybackState.STATE_SKIPPING_TO_QUEUE_ITEM -> true
    else -> false
}

/**
 * Watches the active media sessions of every app (needs HyperBridge's notification
 * listener to be enabled) and reports the one the island should show.
 * All callbacks run on the main thread.
 */
class IslandMediaWatcher(private val context: Context) {
    private val handler = Handler(Looper.getMainLooper())
    private val manager = context.getSystemService(MediaSessionManager::class.java)
    private val listenerComponent = ComponentName(context, NotificationReaderService::class.java)

    private var started = false
    private val watched = HashMap<MediaSession.Token, Pair<MediaController, MediaController.Callback>>()
    private var currentToken: MediaSession.Token? = null

    // Bitmap work is cached per metadata object, so position updates stay cheap.
    private var cachedMetadata: MediaMetadata? = null
    private var cachedArt: ImageBitmap? = null
    private var cachedAccent: Color? = null
    private var cachedPalette: List<Color> = emptyList()
    private val iconCache = HashMap<String, ImageBitmap?>()
    private val glyphCache = HashMap<String, ImageBitmap?>()
    // Queue thumbnails are cached per SONG identity (mediaId / art URI / title+subtitle), never per queue
    // id: some apps reuse or renumber queue ids, which showed one song's art in every box.
    private val queueArtCache = LinkedHashMap<String, ImageBitmap?>()
    private var queueArtSession: MediaSession.Token? = null
    private val remoteArtLru = android.util.LruCache<String, Bitmap>(48)
    private val remotePending = HashSet<String>()
    private val likeIconNames = HashMap<String, String?>()
    private val remoteArtPool = java.util.concurrent.Executors.newFixedThreadPool(4)

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { list ->
        onSessions(list ?: emptyList())
    }

    /** Starts watching; returns false while notification access is missing. */
    fun tryStart(): Boolean {
        if (started) return true
        return try {
            manager.addOnActiveSessionsChangedListener(sessionsListener, listenerComponent, handler)
            started = true
            IslandMedia.appContext = context.applicationContext
            IslandController.setMediaAccess(true)
            onSessions(manager.getActiveSessions(listenerComponent))
            true
        } catch (e: SecurityException) {
            IslandController.setMediaAccess(false)
            false
        } catch (e: Exception) {
            Log.e(TAG, "Could not start media watcher", e)
            IslandController.setMediaAccess(false)
            false
        }
    }

    fun stop() {
        if (started) {
            try {
                manager.removeOnActiveSessionsChangedListener(sessionsListener)
            } catch (_: Exception) {
            }
        }
        started = false
        for ((c, cb) in watched.values) {
            try {
                c.unregisterCallback(cb)
            } catch (_: Exception) {
            }
        }
        watched.clear()
        currentToken = null
        IslandMedia.controller = null
        IslandController.setMedia(null)
    }

    private fun onSessions(list: List<MediaController>) {
        val tokens = list.map { it.sessionToken }.toSet()
        val iterator = watched.entries.iterator()
        while (iterator.hasNext()) {
            val (token, pair) = iterator.next()
            if (token !in tokens) {
                try {
                    pair.first.unregisterCallback(pair.second)
                } catch (_: Exception) {
                }
                iterator.remove()
            }
        }
        for (c in list) {
            if (watched.containsKey(c.sessionToken)) continue
            val cb = object : MediaController.Callback() {
                override fun onPlaybackStateChanged(state: PlaybackState?) = reevaluate()
                override fun onMetadataChanged(metadata: MediaMetadata?) = reevaluate()
                override fun onQueueChanged(queue: MutableList<MediaSession.QueueItem>?) = reevaluate()
                override fun onSessionDestroyed() = reevaluate()
            }
            try {
                c.registerCallback(cb, handler)
                watched[c.sessionToken] = c to cb
            } catch (e: Exception) {
                Log.e(TAG, "registerCallback failed", e)
            }
        }
        reevaluate()
    }

    private fun reevaluate() {
        val controllers = watched.values.map { it.first }
        // 1) Any session that is playing wins. 2) Otherwise keep the shown one while it is paused.
        val chosen = controllers.firstOrNull { isPlayingState(it.playbackState?.state) }
            ?: controllers.firstOrNull {
                it.sessionToken == currentToken && it.playbackState?.state == PlaybackState.STATE_PAUSED
            }
        currentToken = chosen?.sessionToken
        IslandMedia.controller = chosen
        IslandController.setMedia(chosen?.let { buildInfo(it) })
    }

    private fun buildInfo(c: MediaController): IslandMediaInfo {
        val md = c.metadata
        val state = c.playbackState
        if (md !== cachedMetadata) {
            cachedMetadata = md
            val bmp = md?.let { loadArt(it) }
            cachedArt = bmp?.asImageBitmap()
            cachedAccent = bmp?.let { accentOf(it) }
            cachedPalette = bmp?.let { paletteOf(it) } ?: emptyList()
        }
        val title = md?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: md?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            ?: appLabel(c.packageName)
        val artist = md?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: md?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: md?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
            ?: ""
        return IslandMediaInfo(
            sessionKey = c.packageName + "#" + c.sessionToken.hashCode(),
            packageName = c.packageName,
            title = title,
            artist = artist,
            art = cachedArt,
            appIcon = iconCache.getOrPut(c.packageName) { loadIcon(c.packageName) },
            appGlyph = glyphCache.getOrPut(c.packageName) { loadGlyph(c.packageName) },
            accent = cachedAccent,
            playing = isPlayingState(state?.state),
            positionMs = state?.position ?: 0L,
            positionUpdateRealtimeMs = state?.lastPositionUpdateTime ?: 0L,
            speed = state?.playbackSpeed?.takeIf { it > 0f } ?: 1f,
            durationMs = md?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.takeIf { it > 0L } ?: 0L,
            queue = nextQueue(c, state),
            canSeek = (state?.actions ?: 0L) and PlaybackState.ACTION_SEEK_TO != 0L,
            palette = cachedPalette,
            likeAction = likeActionOf(state) { likeIconName(c.packageName, it) }?.action,
            liked = likedOf(c, state),
            debug = debugOf(c, state)
        )
    }

    /** Stable identity of one queue entry's song (never the queue id alone). */
    private fun songKey(desc: android.media.MediaDescription): String {
        desc.mediaId?.takeIf { it.isNotBlank() }?.let { return "m:$it" }
        queueArtUriOf(desc)?.let { return "u:$it" }
        return "t:" + (desc.title ?: "") + "|" + (desc.subtitle ?: "")
    }

    /** The 4 songs after the playing one in the app's queue (empty when the app shares no queue). */
    private fun nextQueue(c: MediaController, state: PlaybackState?): List<IslandQueueItem> {
        val q = try { c.queue } catch (_: Exception) { null }
        if (q.isNullOrEmpty()) return emptyList()
        if (queueArtSession != c.sessionToken) {
            queueArtSession = c.sessionToken
            queueArtCache.clear()
        }
        val activeId = state?.activeQueueItemId ?: MediaSession.QueueItem.UNKNOWN_ID.toLong()
        var idx = q.indexOfFirst { it.queueId == activeId }
        if (idx < 0) {
            // No usable active id: find the playing song by identity / title instead of guessing.
            val md = c.metadata
            val mediaId = md?.getString(MediaMetadata.METADATA_KEY_MEDIA_ID)
            val title = md?.getString(MediaMetadata.METADATA_KEY_TITLE)
            idx = q.indexOfFirst { mediaId != null && it.description.mediaId == mediaId }
            if (idx < 0 && title != null) idx = q.indexOfFirst { it.description.title?.toString() == title }
        }
        // Still unknown: the queue can't be placed, so the row stays hidden rather than guessing.
        if (idx < 0) return emptyList()
        val next = q.drop(idx + 1).take(4)
        val out = next.mapIndexed { slot, item ->
            val desc = item.description
            val key = songKey(desc)
            val art: ImageBitmap? = if (queueArtCache.containsKey(key)) {
                queueArtCache[key]
            } else {
                val uri = queueArtUriOf(desc)
                val local = desc.iconBitmap?.let { downscale(it, QUEUE_ART_PX) }
                    ?: uri?.takeIf { !isRemote(it) }?.let { loadUriThumb(it, QUEUE_ART_PX) }
                when {
                    local != null -> local.asImageBitmap().also { queueArtCache[key] = it }
                    uri != null && isRemote(uri) -> { requestRemoteQueueArt(c.sessionToken, key, uri); null }
                    else -> { queueArtCache[key] = null; null }
                }
            }
            IslandQueueItem(item.queueId, desc.title?.toString() ?: "", art, key = "$slot|$key")
        }
        while (queueArtCache.size > 48) queueArtCache.remove(queueArtCache.keys.first())
        return out
    }

    /** Queue art URI: the description's iconUri, else metadata-style URI keys some apps put in extras. */
    private fun queueArtUriOf(desc: android.media.MediaDescription): Uri? {
        desc.iconUri?.let { return it }
        val ex = desc.extras ?: return null
        val s = try {
            ex.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI)
                ?: ex.getString(MediaMetadata.METADATA_KEY_ART_URI)
                ?: ex.getString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI)
        } catch (_: Exception) { null } ?: return null
        return try { Uri.parse(s) } catch (_: Exception) { null }
    }

    private fun isRemote(uri: Uri): Boolean = uri.scheme == "http" || uri.scheme == "https"

    /** Downloads http(s) queue art off the main thread (max 4 at once), then refreshes the island. */
    private fun requestRemoteQueueArt(session: MediaSession.Token, songKey: String, uri: Uri) {
        val key = uri.toString()
        remoteArtLru.get(key)?.let { queueArtCache[songKey] = it.asImageBitmap(); return }
        synchronized(remotePending) { if (!remotePending.add(key)) return }
        remoteArtPool.execute {
            val bmp = fetchRemoteThumb(key, QUEUE_ART_PX)
            if (bmp != null) remoteArtLru.put(key, bmp)
            handler.post {
                synchronized(remotePending) { remotePending.remove(key) }
                if (queueArtSession == session) {
                    queueArtCache[songKey] = bmp?.asImageBitmap()
                    if (bmp != null) reevaluate()
                }
            }
        }
    }

    private fun fetchRemoteThumb(url: String, px: Int): Bitmap? {
        var conn: java.net.HttpURLConnection? = null
        return try {
            conn = (java.net.URL(url).openConnection() as java.net.HttpURLConnection).apply {
                connectTimeout = 4000
                readTimeout = 4000
                instanceFollowRedirects = true
            }
            if (conn.responseCode !in 200..299) return null
            val bytes = conn.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                var total = 0
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > 6 * 1024 * 1024) return null
                    out.write(buf, 0, n)
                }
                out.toByteArray()
            }
            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= px) sample *= 2
            val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.let { downscale(it, px) }
        } catch (e: Exception) {
            Log.w(TAG, "Queue art download failed: ${e.message}")
            null
        } finally {
            try { conn?.disconnect() } catch (_: Exception) {}
        }
    }

    /** Resource entry name of a custom action's icon in the app (e.g. "ic_heart_filled"), cached. */
    private fun likeIconName(pkg: String, a: PlaybackState.CustomAction): String? {
        val k = pkg + "#" + a.icon
        if (likeIconNames.containsKey(k)) return likeIconNames[k]
        val name = try {
            if (a.icon == 0) null
            else context.packageManager.getResourcesForApplication(pkg).getResourceEntryName(a.icon)
        } catch (_: Exception) { null }
        likeIconNames[k] = name
        return name
    }

    /** Is the playing song in the library? Like action wording / icon first, then the heart rating. */
    private fun likedOf(c: MediaController, state: PlaybackState?): Boolean? {
        val a = likeActionOf(state) { likeIconName(c.packageName, it) }
        likedStateOf(a, a?.let { likeIconName(c.packageName, it) })?.let { return it }
        return try {
            val r = c.metadata?.getRating(MediaMetadata.METADATA_KEY_USER_RATING)
            when {
                r == null || !r.isRated -> null
                r.ratingStyle == android.media.Rating.RATING_HEART -> r.hasHeart()
                r.ratingStyle == android.media.Rating.RATING_THUMB_UP_DOWN -> r.isThumbUp
                else -> null
            }
        } catch (_: Exception) { null }
    }

    private fun debugOf(c: MediaController, state: PlaybackState?): String = try {
        val q = c.queue
        val actions = state?.actions ?: 0L
        buildString {
            append("session: ").append(c.packageName).append('\n')
            append("queue: ").append(if (q == null) "null (app shares no queue)" else "${q.size} items").append('\n')
            q?.take(6)?.forEachIndexed { i, it ->
                val d = it.description
                val exUri = try {
                    d.extras?.let { ex ->
                        ex.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI)
                            ?: ex.getString(MediaMetadata.METADATA_KEY_ART_URI)
                            ?: ex.getString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI)
                    }
                } catch (_: Exception) { null }
                append("  ").append(i).append(". [").append(it.queueId).append("] ").append(d.title ?: "")
                    .append("  | mediaId: ").append(if (d.mediaId.isNullOrBlank()) "n" else "y")
                    .append(", iconBitmap: ").append(if (d.iconBitmap != null) "y" else "n")
                    .append(", iconUri: ").append(d.iconUri?.let { u -> (u.scheme ?: "?") + "://" + (u.host ?: "") + "/…/" + (u.lastPathSegment ?: "") } ?: "none")
                    .append(", extrasArtUri: ").append(exUri?.let { u -> Uri.parse(u).scheme ?: "?" } ?: "none")
                    .append(", extras keys: ").append(d.extras?.keySet()?.joinToString(",") ?: "none")
                    .append('\n')
            }
            append("activeQueueItemId: ").append(state?.activeQueueItemId ?: "none").append('\n')
            append("seek supported: ").append(actions and PlaybackState.ACTION_SEEK_TO != 0L).append('\n')
            append("skipToQueueItem supported: ").append(actions and PlaybackState.ACTION_SKIP_TO_QUEUE_ITEM != 0L).append('\n')
            val ca = state?.customActions.orEmpty()
            append("custom actions: ").append(if (ca.isEmpty()) "none" else ca.size.toString()).append('\n')
            ca.forEach {
                val icon = likeIconName(c.packageName, it)
                append("  • ").append(it.name).append(" (").append(it.action).append(")  icon: ").append(icon ?: "?")
                    .append("  → like-state if used: ").append(likedStateOf(it, icon)?.let { b -> if (b) "liked (✓)" else "not liked (+)" } ?: "unknown")
                    .append('\n')
            }
            val la = likeActionOf(state) { likeIconName(c.packageName, it) }
            append("like button uses: ").append(la?.action ?: "nothing (button hidden)").append('\n')
            val rating = try { c.metadata?.getRating(MediaMetadata.METADATA_KEY_USER_RATING) } catch (_: Exception) { null }
            append("user rating: ").append(rating?.toString() ?: "none").append('\n')
            append("liked now: ").append(likedOf(c, state)?.let { b -> if (b) "yes (✓)" else "no (+)" } ?: "unknown (+)")
        }
    } catch (e: Exception) {
        "inspector failed: ${e.message}"
    }

    private fun loadUriThumb(uri: Uri, px: Int): Bitmap? = try {
        if (uri.scheme == ContentResolver.SCHEME_CONTENT || uri.scheme == ContentResolver.SCHEME_ANDROID_RESOURCE) {
            context.contentResolver.loadThumbnail(uri, Size(px, px), null)
        } else null
    } catch (_: Exception) {
        null
    }

    private fun loadArt(md: MediaMetadata): Bitmap? {
        val direct = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: md.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: md.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        if (direct != null) return downscale(direct)
        val uriString = md.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI)
            ?: md.getString(MediaMetadata.METADATA_KEY_ART_URI)
            ?: md.getString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI)
            ?: return null
        return try {
            val uri = Uri.parse(uriString)
            if (uri.scheme == ContentResolver.SCHEME_CONTENT || uri.scheme == ContentResolver.SCHEME_ANDROID_RESOURCE) {
                context.contentResolver.loadThumbnail(uri, Size(ART_PX, ART_PX), null)
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun downscale(src: Bitmap, px: Int = ART_PX): Bitmap? = try {
        val soft = if (src.config == Bitmap.Config.HARDWARE) src.copy(Bitmap.Config.ARGB_8888, false) else src
        val largest = max(soft.width, soft.height)
        if (largest <= px) {
            soft
        } else {
            val scale = px.toFloat() / largest
            Bitmap.createScaledBitmap(
                soft,
                (soft.width * scale).roundToInt().coerceAtLeast(1),
                (soft.height * scale).roundToInt().coerceAtLeast(1),
                true
            )
        }
    } catch (e: Exception) {
        Log.e(TAG, "Art downscale failed", e)
        null
    }

    private fun accentOf(bmp: Bitmap): Color? = try {
        val soft = if (bmp.config == Bitmap.Config.HARDWARE) bmp.copy(Bitmap.Config.ARGB_8888, false) else bmp
        val p = Palette.from(soft).clearFilters().generate()
        val swatch = p.vibrantSwatch ?: p.lightVibrantSwatch ?: p.dominantSwatch
        swatch?.let { Color(it.rgb) }
    } catch (_: Exception) {
        null
    }

    /** Up to 3 clearly different colours from the art (vibrant first), for the ambient glow. */
    private fun paletteOf(bmp: Bitmap): List<Color> = try {
        val soft = if (bmp.config == Bitmap.Config.HARDWARE) bmp.copy(Bitmap.Config.ARGB_8888, false) else bmp
        val p = Palette.from(soft).clearFilters().maximumColorCount(16).generate()
        val candidates = listOfNotNull(
            p.vibrantSwatch, p.lightVibrantSwatch, p.darkVibrantSwatch,
            p.mutedSwatch, p.lightMutedSwatch, p.dominantSwatch, p.darkMutedSwatch
        )
        val out = ArrayList<Int>()
        for (sw in candidates) {
            val hsl = sw.hsl
            if (out.none { hueDistance(hslOf(it)[0], hsl[0]) < 28f }) out += sw.rgb
            if (out.size == 3) break
        }
        out.map { Color(it) }
    } catch (_: Exception) {
        emptyList()
    }

    private fun hslOf(rgb: Int): FloatArray {
        val out = FloatArray(3)
        androidx.core.graphics.ColorUtils.colorToHSL(rgb, out)
        return out
    }

    private fun hueDistance(a: Float, b: Float): Float {
        val d = kotlin.math.abs(a - b) % 360f
        return if (d > 180f) 360f - d else d
    }

    private fun loadIcon(pkg: String): ImageBitmap? = try {
        context.packageManager.getApplicationIcon(pkg).toBitmap(ICON_PX, ICON_PX).asImageBitmap()
    } catch (_: Exception) {
        null
    }

    /**
     * The app's monochrome layer (Android 13+ themed icon), drawn white on transparent, for the "Exact"
     * card's white app circle. The layer covers the adaptive icon's full 108 dp canvas, so the glyph sits
     * in its middle ~60 % like a launcher's themed icon. Null when the app ships no monochrome icon.
     */
    private fun loadGlyph(pkg: String): ImageBitmap? = try {
        if (Build.VERSION.SDK_INT < 33) null else {
            val adaptive = context.packageManager.getApplicationIcon(pkg) as? android.graphics.drawable.AdaptiveIconDrawable
            val mono = adaptive?.monochrome?.mutate()
            if (mono == null) null else {
                val bmp = Bitmap.createBitmap(ICON_PX, ICON_PX, Bitmap.Config.ARGB_8888)
                val cv = android.graphics.Canvas(bmp)
                mono.setBounds(0, 0, ICON_PX, ICON_PX)
                mono.setTint(android.graphics.Color.WHITE)
                mono.draw(cv)
                bmp.asImageBitmap()
            }
        }
    } catch (_: Exception) {
        null
    }

    private fun appLabel(pkg: String): String = try {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (_: Exception) {
        pkg
    }

    companion object {
        private const val TAG = "IslandMediaWatcher"
        private const val ART_PX = 192
        private const val ICON_PX = 96
        private const val QUEUE_ART_PX = 160
    }
}
