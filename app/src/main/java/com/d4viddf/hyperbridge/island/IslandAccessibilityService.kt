package com.d4viddf.hyperbridge.island

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Draws our own island as TYPE_ACCESSIBILITY_OVERLAY windows aligned to the
 * display cutout (the punch-hole camera).
 *
 * Two windows:
 *  - a large, fixed, NON-touchable draw window (the morphing island is drawn here;
 *    it is never relaid out per frame, so animation stays smooth);
 *  - a small transparent touch window sized to the island's target bounds (swipe, tap,
 *    pull-down, outside-touch to collapse). It is resized only when the mode / calibration
 *    changes. While hidden it shrinks to a restore zone around the camera only if there is
 *    something to bring back; otherwise it is non-touchable, so nothing else eats touches.
 */
class IslandAccessibilityService : AccessibilityService(), LifecycleOwner, ViewModelStoreOwner,
    SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val store = ViewModelStore()
    private val savedStateRegistryController = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val viewModelStore: ViewModelStore get() = store
    override val savedStateRegistry: SavedStateRegistry get() = savedStateRegistryController.savedStateRegistry

    private var windowManager: WindowManager? = null
    private var overlay: ComposeView? = null
    private var touchView: View? = null
    private var touchParams: WindowManager.LayoutParams? = null
    private var touchJob: Job? = null
    private var mediaJob: Job? = null
    private var mediaWatcher: IslandMediaWatcher? = null
    private var lockReceiver: BroadcastReceiver? = null
    private var iconJob: Job? = null
    private var cleanupJob: Job? = null
    private var blurJob: Job? = null
    private var blurDialog: android.app.Dialog? = null
    private var blurListener: java.util.function.Consumer<Boolean>? = null

    /** Bumped on screen-on: re-check the status-bar flags (SystemUI may have reset them). */
    private val iconRecheck = MutableStateFlow(0)

    /** The disable flags the service last applied ("" = none / restored). */
    private var appliedFlags: String = ""

    /** True while WE (the automatic hide) have the notification icons hidden. */
    @Volatile
    private var iconsHiddenByUs = false

    private fun refreshLocked() {
        val km = getSystemService(KeyguardManager::class.java)
        IslandController.setLocked(km?.isKeyguardLocked == true)
    }

    private fun registerLockReceiver() {
        if (lockReceiver != null) return
        val r = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (intent.action) {
                    Intent.ACTION_USER_PRESENT -> IslandController.setLocked(false)
                    else -> {
                        if (intent.action == Intent.ACTION_SCREEN_ON) iconRecheck.value = iconRecheck.value + 1
                        refreshLocked()
                        // The keyguard may engage a moment after the screen turns off / on.
                        overlay?.postDelayed({ refreshLocked() }, 600L)
                    }
                }
            }
        }
        val f = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        try {
            registerReceiver(r, f)
            lockReceiver = r
        } catch (e: Exception) {
            Log.e(TAG, "Failed to register lock receiver", e)
        }
    }

    override fun onCreate() {
        super.onCreate()
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        windowManager = getSystemService(WindowManager::class.java)
        IslandController.setCalibration(IslandCalibrationStore.load(this))
        IslandController.setMotion(IslandCalibrationStore.loadMotion(this))
        IslandController.setShowOnLock(IslandCalibrationStore.loadShowOnLock(this))
        IslandController.setIconHide(IslandCalibrationStore.loadIconHide(this))
        IslandController.setLook(IslandCalibrationStore.loadLook(this))
        IslandMedia.appContext = applicationContext
        IslandController.setServiceRunning(true)
        // Order matters: the blur window must sit BELOW the island's draw window, so add it first.
        addBlurWindow()
        addOverlay()
        addTouchWindow()
        registerLockReceiver()
        refreshLocked()
        touchJob?.cancel()
        touchJob = lifecycleScope.launch {
            combine(
                IslandController.mode,
                IslandController.geometry,
                IslandController.calibration,
                IslandController.restorable,
                combine(IslandController.layoutMain, IslandController.layoutBubble) { a, b -> a to b }
            ) { m, g, c, r, lay -> TouchState(m, g, c, r, lay.first, lay.second) }
                .collect { updateTouchWindow(it) }
        }
        startIconHide()
        startLeftoverRestore()
        startBlur()
        // Real music: watch media sessions; retry until notification access is granted.
        val watcher = mediaWatcher ?: IslandMediaWatcher(this).also { mediaWatcher = it }
        mediaJob?.cancel()
        mediaJob = lifecycleScope.launch {
            while (isActive && !watcher.tryStart()) {
                delay(3000)
            }
        }
    }

    /**
     * Opt-in (Island Test switches, all OFF by default): while the island shows a call /
     * timer / recorder whose switch is ON, hide the status-bar notification icons via Shizuku
     * (`cmd statusbar send-disable-flag notification-icons`), and restore (`none`) as soon as
     * that stops being true. Debounced so switching contents doesn't flicker. Never touches
     * the notifications themselves.
     */
    private fun startIconHide() {
        iconJob?.cancel()
        iconJob = lifecycleScope.launch {
            var lastTick = -1
            // Any call live right now (real, or a mock call pill from Island Test) — for the "during calls" options.
            val callActive = combine(IslandController.live, IslandController.mode, IslandController.shownLive) { list, m, l ->
                list.any { it.kind == LiveKind.CALL || it.kind == LiveKind.INCOMING_CALL } ||
                        (l == null && m != IslandMode.HIDDEN &&
                                (m.mockLiveKind() == LiveKind.CALL || m.mockLiveKind() == LiveKind.INCOMING_CALL))
            }.distinctUntilChanged()
            val ticks = combine(iconRecheck, IslandController.iconRecheck) { a, b -> a + b }
            combine(
                combine(
                    IslandController.mode,
                    IslandController.shownLive,
                    IslandController.iconHide,
                    IslandController.bubble
                ) { m, l, prefs, b ->
                    // Only the KIND matters: the live object changes every second (timer / recorder
                    // ticks), which used to cancel the debounce below before the command could run.
                    // "Two activities at once": a second content shown as the bubble beside the pill / card.
                    val two = prefs.multi && b != null
                    Pair(m != IslandMode.HIDDEN && (prefs.wants(l?.kind ?: m.mockLiveKind()) || two), prefs)
                }.distinctUntilChanged(),
                callActive,
                ticks
            ) { (icons, prefs), call, tick ->
                // One union of every reason: send-disable-flag replaces the whole set each time.
                val flags = sortedSetOf<String>()
                if (icons) flags += "notification-icons"
                if (call) flags += prefs.callFlags()
                Pair(flags.joinToString(" "), tick)
            }
                .distinctUntilChanged()
                .collectLatest { (flags, tick) ->
                    val recheck = lastTick != -1 && tick != lastTick
                    lastTick = tick
                    if (!recheck && flags == appliedFlags) return@collectLatest
                    if (flags.isEmpty() && appliedFlags.isEmpty() && !IslandStatusBar.modified) return@collectLatest
                    delay(if (flags.isNotEmpty()) 150L else 600L)
                    val state = IslandStatusBar.state()
                    if (state != IslandStatusBar.ShizukuState.GRANTED) {
                        IslandController.setIconHideStatus("error: skipped (" + state.label + ")")
                        return@collectLatest
                    }
                    val cmd = if (flags.isEmpty()) IslandStatusBar.CMD_RESTORE else "cmd statusbar send-disable-flag $flags"
                    val out = try {
                        IslandStatusBar.run(cmd)
                    } catch (e: Throwable) {
                        "error: ${e.javaClass.simpleName}: ${e.message}"
                    }
                    if (out.startsWith("exit=0")) {
                        appliedFlags = flags
                        iconsHiddenByUs = flags.isNotEmpty()
                    }
                    IslandController.setIconHideStatus(
                        (if (flags.isNotEmpty()) "auto hide [$flags]" else "auto restore") + " → " + out.trim().ifEmpty { "(no output)" }
                    )
                }
        }
    }

    /**
     * Phase 4 removed the "hide incoming popup" (heads-up) and "minimal status bar" switches.
     * If an older build left either setting changed, put it back once (retrying while Shizuku is
     * unavailable), then the saved flag is cleared by the restore itself.
     */
    private fun startLeftoverRestore() {
        cleanupJob?.cancel()
        val ctx = this@IslandAccessibilityService
        if (!IslandCallControl.headsUpChangedByUs(ctx) && !IslandStatusMinimal.changedByUs(ctx)) return
        cleanupJob = lifecycleScope.launch {
            while (isActive) {
                if (IslandCallControl.headsUpChangedByUs(ctx)) IslandCallControl.restoreHeadsUp(ctx, "leftover from 3.2")
                if (IslandStatusMinimal.changedByUs(ctx)) IslandStatusMinimal.restore(ctx, "leftover from 3.2")
                if (!IslandCallControl.headsUpChangedByUs(ctx) && !IslandStatusMinimal.changedByUs(ctx)) break
                delay(20_000L)
            }
        }
    }

    // ---- Real blur behind expanded cards ----------------------------------------------------

    /**
     * A transparent overlay window (via a Dialog, so it has a real Window) placed BELOW the island's
     * draw window, with Window.setBackgroundBlurRadius and a rounded background.
     *
     * Phase 4.1 — blur from the first frame: the window is laid out ONCE at the draw window's size and
     * never resized while animating. The blurred region is the window background (DecorView's
     * background = blur drawable + our rounded GradientDrawable), whose bounds are the DecorView's own
     * frame. Every animation frame the overlay publishes the card's current rect; we move the
     * DecorView's frame (View.setLeft/Top/Right/Bottom — a View property, no window relayout) to it,
     * so the blur region follows the shape on the same spring, frame by frame. Corner radius changes
     * re-set the background drawable (cheap, no relayout).
     *
     * Fallback ("Blur follow: window"): the old way, resizing the window to the rect each frame —
     * visible from frame 1 too, but it steps because every resize is a window relayout.
     */
    private fun addBlurWindow() {
        if (blurDialog != null) return
        try {
            val dlg = android.app.Dialog(this, android.R.style.Theme_Translucent_NoTitleBar)
            val w = dlg.window ?: return
            w.setType(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY)
            w.addFlags(
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
            )
            w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            w.setDimAmount(0f)
            w.setBackgroundDrawable(blurShape(0f))
            w.setWindowAnimations(0)
            w.attributes = w.attributes.apply {
                gravity = Gravity.TOP or Gravity.START
                x = 0
                y = 0
                width = 1
                height = 1
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                fitInsetsTypes = 0
                title = "HyperBridgeIslandBlur"
            }
            dlg.setCancelable(false)
            dlg.setContentView(View(this))
            dlg.show()
            blurDialog = dlg
            // A layout pass resets the DecorView to the window size; put it back on the current rect.
            // Runs inside the layout pass, before the frame is drawn, so the region never flashes full-size.
            w.decorView.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                if (blurFollowView && blurWindowFull) applyBlurFrame(lastBlurRect)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to add blur window", e)
            blurDialog = null
        }
    }

    private fun blurShape(radius: Float) = android.graphics.drawable.GradientDrawable().apply {
        // Nearly transparent: only there to give the blur region its rounded corners.
        setColor(0x01000000)
        cornerRadius = radius
    }

    /** Current state of the blur window (main thread only). */
    private var lastBlurRect: IslandRectPx? = null
    private var blurRadiusPx = -1
    private var blurCornerPx = -1f
    private var blurWindowFull = false
    private var blurWindowHeight = 0
    private var blurFollowView = true

    private fun startBlur() {
        val wm = windowManager ?: return
        fun publish(enabled: Boolean) {
            IslandController.setBlurState(
                when {
                    blurDialog == null -> BlurState(false, "fallback — blur window could not be created")
                    !enabled -> BlurState(false, "fallback — system cross-window blur is OFF on this phone")
                    else -> BlurState(true, "real — cross-window blur available")
                }
            )
        }
        publish(wm.isCrossWindowBlurEnabled)
        if (blurListener == null) {
            val l = java.util.function.Consumer<Boolean> { publish(it) }
            try {
                wm.addCrossWindowBlurEnabledListener(mainExecutor, l)
                blurListener = l
            } catch (e: Exception) {
                Log.e(TAG, "blur listener failed", e)
            }
        }
        blurJob?.cancel()
        blurJob = lifecycleScope.launch {
            combine(
                IslandController.blurFrame,
                IslandController.look,
                IslandController.geometry
            ) { r, look, g -> Triple(r, look, g) }
                .collect { (r, look, g) -> placeBlur(r, look, g) }
        }
    }

    private fun placeBlur(rect: IslandRectPx?, look: IslandLook, g: IslandGeometry?) {
        val w = blurDialog?.window ?: return
        try {
            if (blurFollowView != look.blurFollowView) {
                // Switching technique: start from a clean, hidden window.
                hideBlur(w)
                blurFollowView = look.blurFollowView
                blurWindowFull = false
            }
            if (blurFollowView && g != null) {
                // Laid out ONCE at the draw window's size (with no blur and an empty region), never resized
                // while a card animates.
                val h = windowHeightPx(g)
                if (!blurWindowFull || blurWindowHeight != h) {
                    lastBlurRect = null
                    w.attributes = w.attributes.apply {
                        x = 0
                        y = 0
                        width = WindowManager.LayoutParams.MATCH_PARENT
                        height = h
                    }
                    blurWindowFull = true
                    blurWindowHeight = h
                    applyBlurFrame(null)
                }
            }
            val radius = (look.blurDp.coerceIn(0f, 80f) * resources.displayMetrics.density).roundToInt()
            if (rect == null || look.solid || g == null || radius <= 0) {
                hideBlur(w)
                return
            }
            setCorner(w, rect.r)
            if (blurFollowView) {
                lastBlurRect = rect
                applyBlurFrame(rect)
            } else {
                w.attributes = w.attributes.apply {
                    x = rect.left.roundToInt()
                    y = rect.top.roundToInt()
                    width = rect.w.roundToInt().coerceAtLeast(1)
                    height = rect.h.roundToInt().coerceAtLeast(1)
                }
                lastBlurRect = rect
            }
            if (blurRadiusPx != radius) {
                w.setBackgroundBlurRadius(radius)
                blurRadiusPx = radius
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to place blur window", e)
        }
    }

    /** Re-sets the rounded background only when the corner really changed (keeps the blur's corners). */
    private fun setCorner(w: android.view.Window, r: Float) {
        if (abs(r - blurCornerPx) < 0.75f) return
        w.setBackgroundDrawable(blurShape(r))
        blurCornerPx = r
        // setBackgroundDrawable rebuilds the decor background; re-apply the blur radius on top of it.
        if (blurRadiusPx > 0) w.setBackgroundBlurRadius(blurRadiusPx)
    }

    /** Moves the blur region (the DecorView's frame) to [rect] without relaying out the window. */
    private fun applyBlurFrame(rect: IslandRectPx?) {
        val decor = blurDialog?.window?.decorView ?: return
        if (rect == null) {
            decor.left = 0; decor.top = 0; decor.right = 0; decor.bottom = 0
            return
        }
        val l = rect.left.roundToInt()
        val t = rect.top.roundToInt()
        val r = (rect.left + rect.w).roundToInt().coerceAtLeast(l + 1)
        val b = (rect.top + rect.h).roundToInt().coerceAtLeast(t + 1)
        if (decor.left == l && decor.top == t && decor.right == r && decor.bottom == b) return
        // Order avoids a transient negative size.
        if (l < decor.right) { decor.left = l; decor.right = r } else { decor.right = r; decor.left = l }
        if (t < decor.bottom) { decor.top = t; decor.bottom = b } else { decor.bottom = b; decor.top = t }
        decor.invalidate()
    }

    private fun hideBlur(w: android.view.Window) {
        if (blurRadiusPx != 0) {
            w.setBackgroundBlurRadius(0)
            blurRadiusPx = 0
        }
        lastBlurRect = null
        applyBlurFrame(null)
        if (!blurFollowView && w.attributes.width != 1) {
            // Window-resize fallback: park the window at 1x1.
            w.attributes = w.attributes.apply {
                x = 0
                y = 0
                width = 1
                height = 1
            }
        }
    }

    private fun removeBlurWindow() {
        blurJob?.cancel()
        blurJob = null
        blurListener?.let { l -> try { windowManager?.removeCrossWindowBlurEnabledListener(l) } catch (_: Exception) {} }
        blurListener = null
        try { blurDialog?.dismiss() } catch (_: Exception) {}
        blurDialog = null
    }

    private data class TouchState(
        val mode: IslandMode,
        val geometry: IslandGeometry?,
        val calibration: IslandCalibration,
        val restorable: IslandMode?,
        /** Target shapes published by the overlay (main pill / card, bubble). */
        val main: IslandRectPx? = null,
        val bubble: IslandRectPx? = null
    )

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Track the foreground app so the island hides while you're inside the app that owns it.
        if (event == null || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg.isEmpty() || pkg in IGNORED_PACKAGES || pkg == currentImePackage()) return
        IslandController.onForegroundPackage(pkg)
    }

    private fun currentImePackage(): String? = try {
        android.provider.Settings.Secure.getString(
            contentResolver, android.provider.Settings.Secure.DEFAULT_INPUT_METHOD
        )?.substringBefore('/')
    } catch (_: Exception) {
        null
    }

    override fun onInterrupt() {}

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val view = overlay ?: return
        val geometry = computeGeometry() ?: return
        IslandController.setGeometry(geometry)
        try {
            windowManager?.updateViewLayout(view, buildParams(geometry))
        } catch (e: Exception) {
            Log.e(TAG, "Failed to update island window", e)
        }
    }

    override fun onDestroy() {
        iconJob?.cancel()
        iconJob = null
        cleanupJob?.cancel()
        cleanupJob = null
        removeBlurWindow()
        if (IslandStatusMinimal.changedByUs(this)) {
            val c = applicationContext
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { IslandStatusMinimal.restore(c, "service stopped") }
        }
        if (IslandCallControl.headsUpChangedByUs(this)) {
            val ctx = applicationContext
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                IslandCallControl.restoreHeadsUp(ctx, "service stopped")
            }
        }
        // Never leave status bar icons hidden (automatic hide or the Shizuku test).
        if (IslandStatusBar.modified || iconsHiddenByUs) {
            iconsHiddenByUs = false
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                IslandStatusBar.run(IslandStatusBar.CMD_RESTORE)
            }
        }
        lockReceiver?.let { try { unregisterReceiver(it) } catch (_: Exception) {} }
        lockReceiver = null
        touchJob?.cancel()
        touchJob = null
        mediaJob?.cancel()
        mediaJob = null
        mediaWatcher?.stop()
        mediaWatcher = null
        removeTouchWindow()
        removeOverlay()
        IslandController.setServiceRunning(false)
        IslandController.setGeometry(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        store.clear()
        super.onDestroy()
    }

    private fun addOverlay() {
        if (overlay != null) return
        val geometry = computeGeometry() ?: return
        IslandController.setGeometry(geometry)

        val view = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@IslandAccessibilityService)
            setViewTreeViewModelStoreOwner(this@IslandAccessibilityService)
            setViewTreeSavedStateRegistryOwner(this@IslandAccessibilityService)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                val mode by IslandController.mode.collectAsState()
                val geo by IslandController.geometry.collectAsState()
                val cal by IslandController.calibration.collectAsState()
                val media by IslandController.media.collectAsState()
                geo?.let { IslandOverlay(geometry = it, mode = mode, calibration = cal, media = media) }
            }
        }

        try {
            windowManager?.addView(view, buildParams(geometry))
            overlay = view
        } catch (e: Exception) {
            Log.e(TAG, "Failed to add island window", e)
        }
    }

    private fun removeOverlay() {
        val view = overlay ?: return
        try {
            windowManager?.removeViewImmediate(view)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to remove island window", e)
        }
        overlay = null
    }

    private fun addTouchWindow() {
        if (touchView != null) return
        val params = WindowManager.LayoutParams(
            1,
            1,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
            layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            fitInsetsTypes = 0
            title = "HyperBridgeIslandTouch"
        }
        val view = IslandTouchView()
        try {
            windowManager?.addView(view, params)
            touchView = view
            touchParams = params
        } catch (e: Exception) {
            Log.e(TAG, "Failed to add island touch window", e)
        }
    }

    private fun removeTouchWindow() {
        val view = touchView ?: return
        try {
            windowManager?.removeViewImmediate(view)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to remove island touch window", e)
        }
        touchView = null
        touchParams = null
    }

    /** Resizes the touch window to the island's TARGET bounds (not per animation frame). */
    private fun updateTouchWindow(state: TouchState) {
        val view = touchView ?: return
        val params = touchParams ?: return
        val notTouchable = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        val geometry = state.geometry
        val density = resources.displayMetrics.density
        val rect: IslandRectPx? = when {
            geometry == null -> null
            state.mode != IslandMode.HIDDEN -> {
                // Cover the pill AND the bubble (union), from the overlay's published layout.
                val main = state.main ?: IslandLayout.target(state.mode, geometry, state.calibration, density)
                val b = state.bubble
                if (b == null) main else {
                    val left = minOf(main.left, b.left)
                    val right = maxOf(main.left + main.w, b.left + b.w)
                    val top = minOf(main.top, b.top)
                    val bottom = maxOf(main.top + main.h, b.top + b.h)
                    IslandRectPx((left + right) / 2f, top, right - left, bottom - top, 0f)
                }
            }
            state.restorable != null ->
                IslandLayout.restoreZone(geometry, state.calibration, density)
            else -> null
        }
        if (rect == null) {
            params.flags = params.flags or notTouchable
            params.x = 0
            params.y = 0
            params.width = 1
            params.height = 1
        } else {
            params.flags = params.flags and notTouchable.inv()
            params.x = rect.left.roundToInt()
            params.y = rect.top.roundToInt()
            params.width = rect.w.roundToInt().coerceAtLeast(1)
            params.height = rect.h.roundToInt().coerceAtLeast(1)
        }
        try {
            windowManager?.updateViewLayout(view, params)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to update island touch window", e)
        }
    }

    /**
     * Transparent view on top of the island:
     *  - horizontal swipe (no finger-follow) -> IslandController.onSwipe(), fired once per gesture;
     *  - pull down -> expand; tap -> expand / card buttons;
     *  - any touch outside the island -> collapse an expanded card.
     */
    private inner class IslandTouchView : View(this@IslandAccessibilityService) {
        private val LONG_PRESS_MS = 400L
        private val density = resources.displayMetrics.density
        private val swipeSlop = 24f * density
        private val flingMinDistance = 8f * density
        private val flingVelocity = 600f * density
        private val tapSlop = ViewConfiguration.get(this@IslandAccessibilityService).scaledTouchSlop.toFloat()
        private var downX = 0f
        private var downY = 0f
        private var fired = false
        /** This gesture drags the music card's progress bar (no tap / swipe / long-press). */
        private var scrubbing = false
        private var tracker: VelocityTracker? = null
        private val longPress = Runnable {
            if (!fired && IslandController.onLongPress(downX, downY)) {
                // Consumed: the release must not also count as a tap / swipe.
                fired = true
                performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
            }
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_OUTSIDE -> {
                    IslandController.onOutsideTouch()
                    return false
                }
                MotionEvent.ACTION_DOWN -> {
                    scrubbing = IslandController.musicTouchDown(event.rawX, event.rawY)
                    if (scrubbing) {
                        removeCallbacks(longPress)
                        fired = true
                        return true
                    }
                    tracker?.recycle()
                    tracker = VelocityTracker.obtain().also { it.addMovement(event) }
                    downX = event.rawX
                    downY = event.rawY
                    fired = false
                    removeCallbacks(longPress)
                    postDelayed(longPress, LONG_PRESS_MS)
                    if (IslandController.mode.value != IslandMode.HIDDEN) IslandController.onPress(true)
                }
                MotionEvent.ACTION_MOVE -> {
                    IslandController.musicTouchMove(event.rawX, event.rawY, scrubbing)
                    if (scrubbing) return true
                    tracker?.addMovement(event)
                    if (!fired) {
                        val dx = event.rawX - downX
                        val dy = event.rawY - downY
                        if (abs(dx) > tapSlop || abs(dy) > tapSlop) {
                            removeCallbacks(longPress)
                            IslandController.onPress(false)
                        }
                        if (abs(dx) > swipeSlop && abs(dx) > abs(dy) * 1.2f) {
                            fired = true
                            IslandController.onSwipe(downX, downY)
                        } else if (dy > swipeSlop && dy > abs(dx) * 1.2f) {
                            fired = true
                            IslandController.onPullDown(downX, downY)
                        }
                    }
                }
                MotionEvent.ACTION_UP -> {
                    IslandController.musicTouchUp(event.rawX, event.rawY, scrubbing)
                    if (scrubbing) {
                        scrubbing = false
                        fired = false
                        return true
                    }
                    removeCallbacks(longPress)
                    IslandController.onPress(false)
                    val t = tracker
                    var vx = 0f
                    if (t != null) {
                        t.addMovement(event)
                        t.computeCurrentVelocity(1000)
                        vx = t.xVelocity
                    }
                    t?.recycle()
                    tracker = null
                    if (!fired) {
                        val dx = event.rawX - downX
                        val dy = event.rawY - downY
                        if (abs(vx) > flingVelocity && abs(dx) > flingMinDistance && abs(dx) > abs(dy)) {
                            IslandController.onSwipe(downX, downY)
                        } else if (abs(dx) <= tapSlop && abs(dy) <= tapSlop) {
                            IslandController.onTap(event.rawX, event.rawY)
                        }
                    }
                    fired = false
                }
                MotionEvent.ACTION_CANCEL -> {
                    IslandController.musicTouchCancel()
                    scrubbing = false
                    removeCallbacks(longPress)
                    IslandController.onPress(false)
                    tracker?.recycle()
                    tracker = null
                    fired = false
                }
            }
            return true
        }
    }

    /**
     * Height of the draw window and of the blur window: the tallest card the Layout screen allows
     * (0.62 x screen width) below the status bar, plus room for the vertical calibration offset.
     */
    private fun windowHeightPx(geometry: IslandGeometry): Int =
        (geometry.statusBarHeightPx +
                geometry.screenWidthPx * IslandLayout.MAX_WINDOW_CARD_RATIO +
                96f * resources.displayMetrics.density).toInt()

    private fun buildParams(geometry: IslandGeometry): WindowManager.LayoutParams {
        val heightPx = windowHeightPx(geometry)

        return WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            heightPx,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                    WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
            layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            fitInsetsTypes = 0
            title = "HyperBridgeIsland"
        }
    }

    private fun computeGeometry(): IslandGeometry? {
        val wm = windowManager ?: return null
        return try {
            val metrics = wm.maximumWindowMetrics
            val bounds = metrics.bounds
            val insets = metrics.windowInsets
            val statusBar = insets.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top
            val density = resources.displayMetrics.density
            val cutoutRect = insets.displayCutout?.boundingRectTop

            if (cutoutRect != null && !cutoutRect.isEmpty) {
                IslandGeometry(
                    screenWidthPx = bounds.width(),
                    statusBarHeightPx = statusBar,
                    cameraCenterXPx = cutoutRect.exactCenterX(),
                    cameraCenterYPx = cutoutRect.exactCenterY(),
                    cameraDiameterPx = minOf(cutoutRect.width(), cutoutRect.height()).toFloat(),
                    fromCutout = true
                )
            } else {
                // Fallback: centred at the top, inside the status bar.
                val sb = if (statusBar > 0) statusBar else (28f * density).toInt()
                IslandGeometry(
                    screenWidthPx = bounds.width(),
                    statusBarHeightPx = sb,
                    cameraCenterXPx = bounds.width() / 2f,
                    cameraCenterYPx = sb / 2f,
                    cameraDiameterPx = sb * 0.5f,
                    fromCutout = false
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to compute island geometry", e)
            null
        }
    }

    companion object {
        private const val TAG = "IslandService"

        /** Window events from these never count as "the user switched apps". */
        private val IGNORED_PACKAGES = setOf(
            "com.android.systemui",
            "android",
            "com.miui.securitycenter.overlay",
            "com.lbe.security.miui"
        )
    }
}
