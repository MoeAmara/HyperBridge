package com.d4viddf.hyperbridge.island

import android.content.res.Configuration
import android.os.SystemClock
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.PI
import kotlin.math.sqrt

/** Colours of the island (sizes live in IslandLayout). */
object IslandSpec {
    val Fill = Color(0xFF000000)
    /** Expanded cards are a very dark grey (HyperOS 3), compact pills pure black. */
    val CardFill = Color(0xFF1C1C1E)
    val TextPrimary = Color(0xFFFFFFFF)
    val TextSecondary = Color(0xFF8E8E93)
    val CallGreen = Color(0xFF34C759)
    val ChargeGreen = Color(0xFF4CD964)
    val HangUpRed = Color(0xFFFF3B30)
    val RecRed = Color(0xFFFF4A1C)
    val ButtonGrey = Color(0xFF3A3A3C)
    val MusicGreen = Color(0xFF1DB954)
    val TimerBlue = Color(0xFF3D7BFF)
    val HandleGrey = Color(0x40FFFFFF)
}

/** Where pill content sits (camera position inside the pill, padding at both ends, icon / text sizes). */
private val LocalPillFrame = compositionLocalOf<PillFrame?> { null }

/** Mock timer contents (Island Test / Layout) draw as a stopwatch. */
private val LocalMockStopwatch = compositionLocalOf { false }

/** Mock music card (Island Test "Music (with queue)") shows the next-songs row. */
private val LocalMockMusicQueue = compositionLocalOf { false }

/** Corner radius (px) of the shape the content is laid out for (music card rim glow). */
private val LocalContentRadius = compositionLocalOf { 0f }

/** Expanded card fill: frosted tint over the real blur, or dark translucent when blur is unavailable. */
private val CardFallbackFill = Color(0xE01C1C1E)

// Grow out of the camera / shrink back into it (unchanged since Phase 1.1 — Moe likes it).
private val GROW_W: AnimationSpec<Float> = spring(dampingRatio = 0.74f, stiffness = 540f)
private val GROW_H: AnimationSpec<Float> = spring(dampingRatio = 0.80f, stiffness = 420f)
private val GROW_POS: AnimationSpec<Float> = spring(dampingRatio = 0.82f, stiffness = 460f)
// Shrink-then-grow switch between unrelated contents: quick contraction toward the camera.
private val CONTRACT: AnimationSpec<Float> = spring(dampingRatio = 1f, stiffness = 1100f)
// Dismiss: springs back into the camera without overshoot.
private val SHRINK: AnimationSpec<Float> = spring(dampingRatio = 1f, stiffness = 620f)

/** Pill <-> its own expanded card: one liquid morph (no contraction step). */
private fun isOwnMorph(a: IslandMode, b: IslandMode): Boolean =
    a != b && ((b.isCard() && b.compact() == a) || (a.isCard() && a.compact() == b))

/**
 * A running pill <-> card morph. Both contents are drawn: the old one is stretched with the
 * shape and melts away, the new one grows with the shape out of blur. Their scale is always
 * shape width / their own laid-out width, so content never leads or lags the shape.
 */
private data class Morph(
    val from: IslandMode,
    val fromPlan: IslandPlan,
    val fromW: Float,
    val toW: Float,
    val startW: Float,
    val endW: Float,
    val startH: Float,
    val endH: Float
)

/** All animated values of the single morphing shape, in px. */
private class IslandAnim(start: IslandRectPx, private val blurPx: Float) {
    val cx = Animatable(start.cx)
    val top = Animatable(start.top)
    val w = Animatable(start.w)
    val h = Animatable(start.h)
    val r = Animatable(start.r)
    val shapeAlpha = Animatable(0f)
    val contentAlpha = Animatable(0f)
    val contentScale = Animatable(1f)
    val contentBlur = Animatable(0f)

    /** Liquid morph: 0 = old content, 1 = new content (fast, no bounce). */
    val fade = Animatable(1f)

    /** Jelly squash of the whole shape. */
    val jx = Animatable(1f)
    val jy = Animatable(1f)

    /** 0 = black pill, 1 = card fill. */
    val cardness = Animatable(0f)

    suspend fun snapShape(t: IslandRectPx) {
        cx.snapTo(t.cx)
        top.snapTo(t.top)
        w.snapTo(t.w)
        h.snapTo(t.h)
        r.snapTo(t.r)
    }

    suspend fun animateShape(
        t: IslandRectPx,
        wSpec: AnimationSpec<Float>,
        hSpec: AnimationSpec<Float>,
        posSpec: AnimationSpec<Float>
    ) {
        coroutineScope {
            launch { cx.animateTo(t.cx, posSpec) }
            launch { top.animateTo(t.top, posSpec) }
            launch { w.animateTo(t.w, wSpec) }
            launch { h.animateTo(t.h, hSpec) }
            launch { r.animateTo(t.r, posSpec) }
        }
    }

    suspend fun contentOut() {
        coroutineScope {
            launch { contentAlpha.animateTo(0f, tween(80, easing = LinearEasing)) }
            launch { contentBlur.animateTo(blurPx, tween(80)) }
        }
    }

    /** "Jelly": squash (expanding: narrower + taller) then spring back. */
    suspend fun jelly(expanding: Boolean, amount: Float, bounce: Float) {
        val a = amount.coerceIn(0f, 0.2f)
        if (a <= 0.001f) return
        val dir = if (expanding) 1f else -1f
        val rebound = spring<Float>(dampingRatio = (bounce * 0.65f).coerceIn(0.3f, 1f), stiffness = 260f)
        coroutineScope {
            launch {
                jx.animateTo(1f - a * dir, tween(110))
                jx.animateTo(1f, rebound)
            }
            launch {
                jy.animateTo(1f + a * dir, tween(110))
                jy.animateTo(1f, rebound)
            }
        }
    }
}

/** The second-activity circle: position, size, visibility and its content fade. */
private class BubbleAnim {
    val cx = Animatable(0f)
    val top = Animatable(0f)
    val size = Animatable(0f)
    val alpha = Animatable(0f)
    val content = Animatable(0f)
}

/** Content widths of a pill (null for cards / hidden / the mock charging pill), at its type's icon / text size. */
private fun pillSlots(
    mode: IslandMode,
    live: IslandLive?,
    mockSeconds: Int,
    tm: TextMeasurer,
    d: Float,
    g: IslandGeometry,
    c: IslandCalibration,
    stopwatch: Boolean,
    outgoing: Boolean = false
): PillSlots? {
    val type = IslandLayout.pillTypeOf(mode, stopwatch, outgoing) ?: return null
    if (mode.isCard()) return null
    val res = IslandLayout.pillResolved(type, g, c, d)
    val icon = res.iconDp
    val text = res.textSp
    fun textW(t: String, size: TextUnit, tnum: Boolean): Float = tm.measure(
        t,
        TextStyle(fontSize = size, fontWeight = FontWeight.SemiBold, fontFeatureSettings = if (tnum) "tnum" else null),
        softWrap = false,
        maxLines = 1
    ).size.width.toFloat()
    if (type == PillType.OUTGOING) {
        // Left: phone icon + gap + "Ringing". The right (name) never widens the pill; it is shortened instead.
        return PillSlots(icon * d + OUTGOING_ICON_GAP_DP * d + textW(RINGING_TEXT, text.sp, false) + 1.5f * d, 0f)
    }
    return when (mode) {
        IslandMode.COMPACT, IslandMode.TIMER_PILL, IslandMode.REC_PILL -> {
            val t = pillTimeText(mode, live, mockSeconds) ?: return null
            // Every digit counted as "0" so the width doesn't change every second.
            val digits = t.any { it.isDigit() }
            val tmpl = if (digits) t.map { if (it.isDigit()) '0' else it }.joinToString("") else t
            PillSlots(pillLeftDp(mode, icon) * d, textW(tmpl, text.sp, digits) + 1.5f * d)
        }
        IslandMode.COMPACT_MUSIC -> PillSlots(icon * d, waveWidthDp(text) * d)
        IslandMode.INCOMING_PILL -> PillSlots(icon * d, textW("Incoming call", text.sp, false) + 1.5f * d)
        else -> null
    }
}

@Composable
fun IslandOverlay(
    geometry: IslandGeometry,
    mode: IslandMode,
    calibration: IslandCalibration,
    media: IslandMediaInfo?
) {
    val density = LocalDensity.current
    val d = density.density
    val blurPx = with(density) { 6.dp.toPx() }
    val motion by IslandController.motion.collectAsState()
    val look by IslandController.look.collectAsState()
    val live by IslandController.shownLive.collectAsState()
    val bubble by IslandController.bubble.collectAsState()
    val blurState by IslandController.blurState.collectAsState()
    val mockStopwatch by IslandController.mockStopwatch.collectAsState()
    val mockOutgoing by IslandController.mockOutgoing.collectAsState()
    val swap by IslandController.swap.collectAsState()
    val layoutPreview by IslandController.layoutPreview.collectAsState()
    val mockMusicQueue by IslandController.mockMusicQueue.collectAsState()
    // Music card height: + the next-songs row when there is a queue to show (animated on the island spring).
    val musicQueueNow = look.musicStyle == 0 && look.musicQueue && (media?.queue?.isNotEmpty() ?: mockMusicQueue)
    val latestMusicQueue by rememberUpdatedState(musicQueueNow)
    val latestPreview by rememberUpdatedState(layoutPreview)
    val textMeasurer = rememberTextMeasurer()

    // Shared mock clock so mock timers keep running across compact <-> expanded.
    val mockSeconds by produceState(initialValue = 5) {
        while (true) {
            delay(1000)
            value += 1
        }
    }

    val latestGeometry by rememberUpdatedState(geometry)
    val latestCalibration by rememberUpdatedState(calibration)
    val latestMotion by rememberUpdatedState(motion)
    val latestLive by rememberUpdatedState(live)
    val latestMock by rememberUpdatedState(mockSeconds)
    val latestBubble by rememberUpdatedState(bubble)
    val latestStopwatch by rememberUpdatedState(mockStopwatch)
    val latestOutgoing by rememberUpdatedState(mockOutgoing)
    val latestSwap by rememberUpdatedState(swap)

    fun isStopwatch(l: IslandLive?, mock: Boolean) = l?.kind == LiveKind.STOPWATCH || (l == null && mock)

    fun isOutgoing(l: IslandLive?, mock: Boolean) = l?.outgoing == true || (l == null && mock)

    fun withBubble(m: IslandMode, b: IslandBubble?): Boolean = b != null && m != IslandMode.HIDDEN

    fun planOf(m: IslandMode): IslandPlan {
        val sw = isStopwatch(latestLive, latestStopwatch)
        val og = isOutgoing(latestLive, latestOutgoing)
        return IslandLayout.plan(
            m, latestGeometry, latestCalibration, d,
            pillSlots(m, latestLive, latestMock, textMeasurer, d, latestGeometry, latestCalibration, sw, og),
            withBubble(m, latestBubble),
            sw, og, latestMusicQueue
        )
    }

    fun targetOf(m: IslandMode): IslandRectPx = planOf(m).main

    fun islandSpring(): AnimationSpec<Float> = spring(
        dampingRatio = latestMotion.bounce.coerceIn(0.3f, 1f),
        stiffness = latestMotion.speed.coerceIn(60f, 3000f)
    )

    val anim = remember { IslandAnim(IslandLayout.camera(geometry, calibration, d), blurPx) }
    val bAnim = remember { BubbleAnim() }
    val ghost = remember { GhostAnim() }
    val glow = remember { Animatable(0f) }
    var displayedMode by remember { mutableStateOf(IslandMode.HIDDEN) }
    var transitioning by remember { mutableStateOf(false) }
    var morph by remember { mutableStateOf<Morph?>(null) }
    var shownBubble by remember { mutableStateOf<IslandBubble?>(null) }
    /** A liquid swap is running: the bubble effect waits, the ghost shape is drawn. */
    var swapping by remember { mutableStateOf<GhostInfo?>(null) }
    var handledSwap by remember { mutableIntStateOf(swap?.seq ?: 0) }
    /** Velocity (cx, top, size) a settled ghost hands to the bubble, so it keeps moving smoothly. */
    var bubbleCarry by remember { mutableStateOf<FloatArray?>(null) }

    /**
     * A swap that was interrupted (its effect cancelled mid-flight) leaves its ghost on screen. Before
     * any non-swap animation, the ghost turns into the real bubble right where it is, so nothing can
     * stay frozen; the bubble effect then springs it to its slot. (No suspend work in `finally`: a
     * cancelled coroutine throws at the first suspend call, which used to skip this hand-over.)
     */
    suspend fun settleLeftoverSwap() {
        val g = swapping ?: return
        val size = minOf(ghost.w.value, ghost.h.value).coerceAtLeast(1f)
        val vSize = if (ghost.w.value <= ghost.h.value) ghost.w.velocity else ghost.h.velocity
        val vx = ghost.cx.velocity
        val vy = ghost.top.velocity
        bAnim.cx.snapTo(ghost.cx.value)
        bAnim.top.snapTo(ghost.top.value + (ghost.h.value - size) / 2f)
        bAnim.size.snapTo(size)
        bAnim.content.snapTo(ghost.newContent.value)
        bAnim.alpha.snapTo(if (latestBubble != null) 1f else 0f)
        bubbleCarry = floatArrayOf(vx, vy, vSize)
        shownBubble = g.bubble
        swapping = null
    }

    LaunchedEffect(mode, swap?.seq) {
        val sw = latestSwap
        // The swap is published one moment before its mode: wait for the mode instead of animating twice.
        if (sw != null && sw.seq != handledSwap && sw.newMain != sw.oldMain && mode == sw.oldMain && mode != sw.newMain) {
            return@LaunchedEffect
        }
        transitioning = true
        morph = null
        val from = displayedMode
        if (sw != null && sw.seq != handledSwap) {
            handledSwap = sw.seq
            val newBubble = latestBubble
            val bubbleSlot = planOf(mode).bubble
            val prevGhost = swapping
            val bubbleVisible = prevGhost != null || bAnim.alpha.value > 0.5f
            if (mode != IslandMode.HIDDEN && from == sw.oldMain && anim.shapeAlpha.value > 0.5f &&
                bubbleVisible && newBubble != null && bubbleSlot != null
            ) {
                // ---- Liquid swap: the bubble grows into the main shape while the main shrinks into the slot.
                // Interruptible: every shape starts from where it is NOW, with its current velocity,
                // so tapping again mid-swap simply reverses / retargets the motion (no jumps, no restarts).
                val mo = latestMotion
                val damping = mo.bounce.coerceIn(0.3f, 1f)
                val stiffness = mo.speed.coerceIn(60f, 3000f)
                val sp = spring<Float>(dampingRatio = damping, stiffness = stiffness)
                val fadeSpec = spring<Float>(dampingRatio = 1f, stiffness = (stiffness * 4f).coerceIn(300f, 8000f))

                // Where the tapped item is right now: the in-flight ghost (interrupted swap) or the bubble.
                val tapRect: IslandRectPx
                val tapV: FloatArray // cx, top, w, h, r
                val tapContent: Float
                val tapCard: Float
                if (prevGhost != null) {
                    tapRect = IslandRectPx(ghost.cx.value, ghost.top.value, ghost.w.value, ghost.h.value, ghost.r.value)
                    tapV = floatArrayOf(ghost.cx.velocity, ghost.top.velocity, ghost.w.velocity, ghost.h.velocity, ghost.r.velocity)
                    tapContent = ghost.oldContent.value
                    tapCard = ghost.cardness.value
                } else {
                    val bs = bAnim.size.value
                    tapRect = IslandRectPx(bAnim.cx.value, bAnim.top.value, bs, bs, bs / 2f)
                    tapV = floatArrayOf(bAnim.cx.velocity, bAnim.top.velocity, bAnim.size.velocity, bAnim.size.velocity, bAnim.size.velocity / 2f)
                    tapContent = 0f
                    tapCard = 0f
                }
                // Where the old main is right now (jelly included), with its velocity.
                val oldMainRect = IslandRectPx(
                    anim.cx.value, anim.top.value,
                    anim.w.value * anim.jx.value, anim.h.value * anim.jy.value, anim.r.value
                )
                val mainV = floatArrayOf(anim.cx.velocity, anim.top.velocity, anim.w.velocity, anim.h.velocity, anim.r.velocity)
                val mainContent = if (anim.contentAlpha.value.isNaN()) 1f else anim.contentAlpha.value
                val mainCard = anim.cardness.value

                val info = GhostInfo(
                    mode = sw.oldMain,
                    stopwatch = sw.oldMainStopwatch,
                    live = newBubble.live,
                    bubble = newBubble,
                    fromPlan = IslandLayout.plan(
                        sw.oldMain, latestGeometry, latestCalibration, d,
                        pillSlots(
                            sw.oldMain, newBubble.live, latestMock, textMeasurer, d, latestGeometry, latestCalibration,
                            sw.oldMainStopwatch, isOutgoing(newBubble.live, latestOutgoing)
                        ),
                        true, sw.oldMainStopwatch, isOutgoing(newBubble.live, latestOutgoing), latestMusicQueue
                    )
                )
                // Ghost = the old main, exactly where it is now.
                ghost.snap(oldMainRect, mainCard)
                ghost.oldContent.snapTo(mainContent.coerceIn(0f, 1f))
                ghost.newContent.snapTo(0f)
                swapping = info
                bAnim.alpha.snapTo(0f)
                shownBubble = newBubble
                // Main = the tapped item, exactly where it is now.
                anim.snapShape(tapRect)
                anim.jx.snapTo(1f)
                anim.jy.snapTo(1f)
                anim.cardness.snapTo(tapCard)
                anim.shapeAlpha.snapTo(1f)
                anim.contentAlpha.snapTo(tapContent.coerceIn(0f, 1f))
                anim.contentBlur.snapTo(blurPx * (1f - tapContent.coerceIn(0f, 1f)))
                anim.contentScale.snapTo(1f)
                displayedMode = mode
                val tgt = targetOf(mode)
                coroutineScope {
                    launch { anim.cx.animateTo(tgt.cx, sp, tapV[0]) }
                    launch { anim.top.animateTo(tgt.top, sp, tapV[1]) }
                    launch { anim.w.animateTo(tgt.w, sp, tapV[2]) }
                    launch { anim.h.animateTo(tgt.h, sp, tapV[3]) }
                    launch { anim.r.animateTo(tgt.r, sp, tapV[4]) }
                    launch { anim.cardness.animateTo(if (mode.isCard()) 1f else 0f, tween(220)) }
                    launch {
                        if (tapContent < 0.5f) delay(60)
                        coroutineScope {
                            launch { anim.contentAlpha.animateTo(1f, fadeSpec) }
                            launch { anim.contentBlur.animateTo(0f, tween(220)) }
                        }
                    }
                    launch { ghost.cx.animateTo(bubbleSlot.cx, sp, mainV[0]) }
                    launch { ghost.top.animateTo(bubbleSlot.top, sp, mainV[1]) }
                    launch { ghost.w.animateTo(bubbleSlot.w, sp, mainV[2]) }
                    launch { ghost.h.animateTo(bubbleSlot.h, sp, mainV[3]) }
                    launch { ghost.r.animateTo(bubbleSlot.r, sp, mainV[4]) }
                    launch { ghost.cardness.animateTo(0f, tween(200)) }
                    launch { ghost.oldContent.animateTo(0f, tween(130, easing = LinearEasing)) }
                    launch {
                        delay(110)
                        ghost.newContent.animateTo(1f, tween(170))
                    }
                }
                // Completed (not interrupted): hand over to the real bubble at the same place, same content.
                bAnim.cx.snapTo(ghost.cx.value)
                bAnim.top.snapTo(ghost.top.value)
                bAnim.size.snapTo(ghost.w.value)
                bAnim.content.snapTo(1f)
                bAnim.alpha.snapTo(1f)
                swapping = null
                transitioning = false
                return@LaunchedEffect
            }
        }
        // Not a swap: an interrupted swap's ghost becomes the real bubble first (never left frozen).
        settleLeftoverSwap()
        if (mode == IslandMode.HIDDEN) {
            if (from != IslandMode.HIDDEN && anim.shapeAlpha.value > 0f) {
                anim.contentOut()
                val cam = targetOf(IslandMode.HIDDEN)
                coroutineScope {
                    launch { anim.cardness.animateTo(0f, tween(160)) }
                    launch { anim.animateShape(cam, SHRINK, SHRINK, SHRINK) }
                    launch {
                        // Only disappear once the shape is (almost) back inside the camera hole.
                        snapshotFlow { anim.w.value }.first { it <= cam.w * 1.25f + 1f }
                        anim.shapeAlpha.animateTo(0f, tween(90))
                    }
                }
            }
            anim.shapeAlpha.snapTo(0f)
            anim.contentAlpha.snapTo(0f)
            anim.cardness.snapTo(0f)
            anim.jx.snapTo(1f)
            anim.jy.snapTo(1f)
            displayedMode = IslandMode.HIDDEN
        } else {
            if (from == IslandMode.HIDDEN || anim.shapeAlpha.value < 0.05f) {
                // Start as a camera-sized black dot sitting on the camera.
                anim.snapShape(targetOf(IslandMode.HIDDEN))
                anim.contentAlpha.snapTo(0f)
                anim.cardness.snapTo(0f)
                anim.shapeAlpha.snapTo(1f)
            } else if (isOwnMorph(from, mode)) {
                // Pill <-> its own card: ONE spring for width, height, position and corners.
                anim.shapeAlpha.snapTo(1f)
                val tgt = targetOf(mode)
                val srcPlan = planOf(from)
                val mo = latestMotion
                val expanding = mode.isCard()
                val damping = mo.bounce.coerceIn(0.3f, 1f)
                val stiffness = mo.speed.coerceIn(60f, 3000f)
                val shapeSpec = spring<Float>(dampingRatio = damping, stiffness = stiffness)
                // Content fades on the same "speed" but much faster and without bounce.
                val fadeSpec = spring<Float>(dampingRatio = 1f, stiffness = (stiffness * 6f).coerceIn(300f, 10000f))
                morph = Morph(
                    from = from,
                    fromPlan = srcPlan,
                    fromW = srcPlan.main.w,
                    toW = tgt.w,
                    startW = anim.w.value,
                    endW = tgt.w,
                    startH = anim.h.value,
                    endH = tgt.h
                )
                displayedMode = mode
                anim.contentAlpha.snapTo(1f)
                anim.contentBlur.snapTo(0f)
                anim.contentScale.snapTo(1f)
                anim.fade.snapTo(0f)
                try {
                    coroutineScope {
                        launch { anim.animateShape(tgt, shapeSpec, shapeSpec, shapeSpec) }
                        launch { anim.fade.animateTo(1f, fadeSpec) }
                        launch { anim.cardness.animateTo(if (expanding) 1f else 0f, tween(220)) }
                        if (mo.jelly) launch { anim.jelly(expanding, mo.jellyAmount, damping) }
                    }
                } finally {
                    // Non-suspending only: a suspend call here would throw if this run was cancelled.
                    morph = null
                }
                anim.fade.snapTo(1f)
                transitioning = false
                return@LaunchedEffect
            } else if (from != mode) {
                anim.contentOut()
                if (!(from.isCard() && !mode.isCard()) && !(latestPreview && sameFamily(from, mode))) {
                    // Unrelated contents: contract toward the camera, then grow into the new shape.
                    coroutineScope {
                        launch { anim.cardness.animateTo(0f, tween(120)) }
                        launch {
                            anim.animateShape(
                                IslandLayout.contracted(latestGeometry, latestCalibration, d),
                                CONTRACT, CONTRACT, CONTRACT
                            )
                        }
                    }
                }
                anim.shapeAlpha.snapTo(1f)
            }
            displayedMode = mode
            anim.contentScale.snapTo(0.9f)
            anim.contentBlur.snapTo(blurPx)
            val tgt = targetOf(mode)
            val sameShapeFamily = latestPreview && from != IslandMode.HIDDEN && sameFamily(from, mode)
            coroutineScope {
                launch { anim.cardness.animateTo(if (mode.isCard()) 1f else 0f, tween(220)) }
                launch {
                    // Small pill -> small pill of another type: straight to its own size on the island spring.
                    if (sameShapeFamily) {
                        val sp = islandSpring()
                        anim.animateShape(tgt, sp, sp, sp)
                    } else anim.animateShape(tgt, GROW_W, GROW_H, GROW_POS)
                }
                launch {
                    // Content appears only once the shape is ~70% grown.
                    val useH = abs(tgt.h - anim.h.value) > abs(tgt.w - anim.w.value)
                    val start = if (useH) anim.h.value else anim.w.value
                    val end = if (useH) tgt.h else tgt.w
                    if (abs(end - start) > 1f) {
                        withTimeoutOrNull(450) {
                            snapshotFlow { if (useH) anim.h.value else anim.w.value }
                                .first { (it - start) / (end - start) >= 0.7f }
                        }
                    }
                    coroutineScope {
                        launch { anim.contentAlpha.animateTo(1f, tween(160)) }
                        launch { anim.contentBlur.animateTo(0f, tween(180)) }
                        launch { anim.contentScale.animateTo(1f, spring(dampingRatio = 0.8f, stiffness = 420f)) }
                    }
                }
            }
        }
        transitioning = false
    }

    // The plan for what is requested right now (measured content + bubble), used for following,
    // for the touch window and for the bubble.
    val stopwatchNow = isStopwatch(live, mockStopwatch)
    val outgoingNow = isOutgoing(live, mockOutgoing)
    val livePlan = IslandLayout.plan(
        mode, geometry, calibration, d,
        pillSlots(mode, live, mockSeconds, textMeasurer, d, geometry, calibration, stopwatchNow, outgoingNow),
        withBubble(mode, bubble),
        stopwatchNow, outgoingNow, musicQueueNow
    )
    LaunchedEffect(livePlan, mode) {
        IslandController.setLayout(if (mode == IslandMode.HIDDEN) null else livePlan.main, livePlan.bubble)
    }

    // Calibration / Layout edits, a bubble arriving / leaving, or a counter growing (59:59 -> 1:00:00):
    // follow with the island spring. Keyed on `transitioning` too, so a change that lands mid-animation
    // is applied after it.
    LaunchedEffect(livePlan.main, transitioning, displayedMode) {
        if (!transitioning && displayedMode == mode && mode != IslandMode.HIDDEN) {
            val sp = islandSpring()
            anim.animateShape(livePlan.main, sp, sp, sp)
        }
    }

    // Second activity: splits out of the pill's side (left or right), merges back into it when it ends.
    val bubbleTarget = livePlan.bubble
    val bubbleRight = calibration.bubbleRight
    LaunchedEffect(bubbleTarget, bubble?.kind, bubble?.id, swapping == null) {
        if (swapping != null) return@LaunchedEffect
        val b = bubble
        if (bubbleTarget != null && b != null) {
            val sp = islandSpring()
            if (bAnim.alpha.value < 0.5f) {
                shownBubble = b
                // Split out of the matching edge of the pill row (for a card: of the pill it came from).
                val pill = if (mode.isCard()) planOf(mode.compact()).main else livePlan.main
                val startCx = if (bubbleRight) pill.left + pill.w - bubbleTarget.w / 2f else pill.left + bubbleTarget.w / 2f
                bAnim.cx.snapTo(startCx)
                bAnim.top.snapTo(bubbleTarget.top)
                bAnim.size.snapTo(bubbleTarget.w)
                bAnim.content.snapTo(0f)
                bAnim.alpha.snapTo(1f)
                coroutineScope {
                    launch { bAnim.cx.animateTo(bubbleTarget.cx, sp) }
                    launch {
                        delay(110)
                        bAnim.content.animateTo(1f, tween(170))
                    }
                }
            } else {
                val prev = shownBubble
                if (prev == null || prev.kind != b.kind || prev.id != b.id) {
                    bAnim.content.animateTo(0f, tween(70))
                    shownBubble = b
                    coroutineScope {
                        launch { bAnim.content.animateTo(1f, tween(150)) }
                        launch { bAnim.cx.animateTo(bubbleTarget.cx, sp) }
                        launch { bAnim.top.animateTo(bubbleTarget.top, sp) }
                        launch { bAnim.size.animateTo(bubbleTarget.w, sp) }
                    }
                } else {
                    // Keeps the velocity a settled (interrupted) swap ghost handed over, if any.
                    val carry = bubbleCarry
                    bubbleCarry = null
                    coroutineScope {
                        launch { bAnim.cx.animateTo(bubbleTarget.cx, sp, carry?.get(0) ?: bAnim.cx.velocity) }
                        launch { bAnim.top.animateTo(bubbleTarget.top, sp, carry?.get(1) ?: bAnim.top.velocity) }
                        launch { bAnim.size.animateTo(bubbleTarget.w, sp, carry?.get(2) ?: bAnim.size.velocity) }
                    }
                }
            }
        } else if (bAnim.alpha.value > 0f) {
            bAnim.content.animateTo(0f, tween(70))
            val into = if (anim.cardness.value > 0.5f) {
                // Its partner is a card: shrink into the camera instead.
                IslandLayout.camera(geometry, calibration, d).cx
            } else if (bubbleRight) anim.cx.value + anim.w.value / 2f - bAnim.size.value / 2f
            else anim.cx.value - anim.w.value / 2f + bAnim.size.value / 2f
            coroutineScope {
                launch { bAnim.cx.animateTo(into, spring(dampingRatio = 1f, stiffness = 700f)) }
                launch {
                    delay(140)
                    bAnim.alpha.animateTo(0f, tween(90))
                }
            }
            bAnim.alpha.snapTo(0f)
            shownBubble = null
        }
    }

    // Glow around the bubble while its partner is an open card (creative extra, can be turned off).
    val glowOn = look.bubbleGlow && mode.isCard() && bubble != null
    LaunchedEffect(glowOn) {
        glow.animateTo(if (glowOn) 1f else 0f, tween(if (glowOn) 380 else 160))
    }

    // ---- Blur from the first frame -------------------------------------------------------------
    // Every frame while a card is growing / open / shrinking, publish the card's current shape; the
    // service moves the blur region to it (no window relayout), so the blur follows the spring.
    val blurOn = blurState.real && !look.solid
    LaunchedEffect(blurOn) {
        if (!blurOn) {
            IslandController.setBlurFrame(null)
            return@LaunchedEffect
        }
        try {
            snapshotFlow {
                val g = swapping
                val mainCard = anim.cardness.value
                val ghostCard = if (g != null) ghost.cardness.value else 0f
                when {
                    anim.shapeAlpha.value < 0.05f && ghostCard < 0.01f -> null
                    mainCard >= ghostCard && mainCard > 0.01f -> {
                        // The shape is scaled from its top centre by the jelly.
                        val w = anim.w.value * anim.jx.value
                        val h = anim.h.value * anim.jy.value
                        val inset = 1f * d
                        IslandRectPx(
                            anim.cx.value, anim.top.value + inset * 0.5f,
                            (w - 2f * inset).coerceAtLeast(1f), (h - inset).coerceAtLeast(1f),
                            (anim.r.value.coerceIn(0f, minOf(w, h) / 2f) - inset).coerceAtLeast(0f)
                        )
                    }
                    ghostCard > 0.01f -> IslandRectPx(
                        ghost.cx.value, ghost.top.value, ghost.w.value.coerceAtLeast(1f), ghost.h.value.coerceAtLeast(1f),
                        ghost.r.value.coerceIn(0f, minOf(ghost.w.value, ghost.h.value) / 2f)
                    )
                    else -> null
                }
            }.collect { IslandController.setBlurFrame(it) }
        } finally {
            IslandController.setBlurFrame(null)
        }
    }

    val blurMax = with(density) { motion.blurDp.coerceIn(0f, 40f).dp.toPx() }
    // Card fill over the blur: black tint at the chosen opacity. Without real blur: dark translucent.
    // Solid: plain black. A pill (cardness 0) is always opaque black, so the blur shows in with the card.
    val cardFill = when {
        look.solid -> IslandSpec.Fill
        blurState.real -> Color(0xFF0E0E10).copy(alpha = look.tint.coerceIn(0f, 1f))
        else -> CardFallbackFill
    }
    val glowColor = when ((bubble ?: shownBubble)?.kind) {
        BubbleKind.TIMER, BubbleKind.STOPWATCH -> IslandSpec.TimerBlue
        BubbleKind.RECORDER -> IslandSpec.RecRed
        BubbleKind.CALL, BubbleKind.INCOMING -> IslandSpec.CallGreen
        BubbleKind.MUSIC -> media?.accent ?: IslandSpec.MusicGreen
        null -> IslandSpec.TimerBlue
    }

    // Keyline (Phase 4.8): light edge inside the island, so it reads over dark apps. Dark-only mode
    // follows the system night mode live (LocalConfiguration updates on a uiMode change).
    val nightNow = (LocalConfiguration.current.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    val keylineOn = look.keylineMode == 0 || (look.keylineMode == 1 && nightNow)
    val keylineFade by animateFloatAsState(if (keylineOn) 1f else 0f, tween(260), label = "keyline")
    val keylineWidthPx = with(density) { look.keylineWidthDp.coerceIn(0.5f, 2f).dp.toPx() }
    val keylineOpacity = look.keylineOpacity.coerceIn(0.05f, 0.4f)
    val camDiameterPx = geometry.cameraDiameterPx.coerceAtLeast(1f)
    val mainKeyline = keylineColour(if (look.keylineTint) keylineTintOf(displayedMode, media) else null, keylineOpacity)
    val bubbleKeyline = keylineColour(if (look.keylineTint) keylineTintOf((bubble ?: shownBubble)?.kind, media) else null, keylineOpacity)
    val ghostKeyline = keylineColour(if (look.keylineTint) keylineTintOf(swapping?.mode ?: displayedMode, media) else null, keylineOpacity)
    /** 0 while the shape is (almost) the camera dot, 1 once it is clearly a pill: no ring around the camera. */
    fun dotFade(wPx: Float): Float = ((wPx - camDiameterPx * 1.15f) / (camDiameterPx * 0.85f)).coerceIn(0f, 1f)

    Box(Modifier.fillMaxSize()) {
        // Soft glow behind the bubble.
        Canvas(Modifier.fillMaxSize()) {
            val a = glow.value * bAnim.alpha.value
            if (a > 0.01f) {
                val s = bAnim.size.value
                val c = Offset(bAnim.cx.value, bAnim.top.value + s / 2f)
                val r = s / 2f + 7.dp.toPx()
                drawCircle(
                    brush = Brush.radialGradient(
                        0f to glowColor.copy(alpha = 0.55f * a),
                        (s / 2f / r) to glowColor.copy(alpha = 0.38f * a),
                        1f to Color.Transparent,
                        center = c,
                        radius = r
                    ),
                    radius = r,
                    center = c
                )
            }
        }

        // Bubble: it sits behind the pill, so it can split out of the pill's side.
        Box(
            Modifier
                .layout { measurable, _ ->
                    val s = bAnim.size.value.coerceAtLeast(0f).roundToInt()
                    val placeable = measurable.measure(Constraints.fixed(s, s))
                    layout(s, s) { placeable.place(0, 0) }
                }
                .graphicsLayer {
                    val s = bAnim.size.value.coerceAtLeast(0f)
                    translationX = bAnim.cx.value - s / 2f
                    translationY = bAnim.top.value
                    alpha = bAnim.alpha.value
                    shape = CircleShape
                    clip = true
                }
                .background(IslandSpec.Fill)
                .drawWithContent {
                    drawContent()
                    val sz = bAnim.size.value
                    val grow = ((sz - 6.dp.toPx()) / (6.dp.toPx())).coerceIn(0f, 1f)
                    drawKeyline(bubbleKeyline, keylineWidthPx, sz / 2f, keylineFade * grow)
                }
        ) {
            val shown = bubble ?: shownBubble
            if (shown != null) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = bAnim.content.value
                            val b = blurMax * 0.6f * (1f - bAnim.content.value)
                            renderEffect = if (b > 0.5f) BlurEffect(b, b, TileMode.Decal) else null
                        },
                    contentAlignment = Alignment.Center
                ) { BubbleContent(shown, media, mockSeconds) }
            }
        }

        // Liquid swap ghost: the old main shrinking into the bubble slot (old content out, bubble content in).
        val gi = swapping
        if (gi != null) {
            Box(
                Modifier
                    .layout { measurable, _ ->
                        val wPx = ghost.w.value.coerceAtLeast(0f).roundToInt()
                        val hPx = ghost.h.value.coerceAtLeast(0f).roundToInt()
                        val placeable = measurable.measure(Constraints.fixed(wPx, hPx))
                        layout(wPx, hPx) { placeable.place(0, 0) }
                    }
                    .graphicsLayer {
                        val w = ghost.w.value.coerceAtLeast(0f)
                        val h = ghost.h.value.coerceAtLeast(0f)
                        translationX = ghost.cx.value - w / 2f
                        translationY = ghost.top.value
                        shape = RoundedCornerShape(ghost.r.value.coerceIn(0f, minOf(w, h) / 2f))
                        clip = true
                    }
                    .drawBehind {
                        drawRect(lerp(IslandSpec.Fill, cardFill, ghost.cardness.value.coerceIn(0f, 1f)))
                    }
                    .drawWithContent {
                        drawContent()
                        val w = ghost.w.value
                        val h = ghost.h.value
                        drawKeyline(
                            ghostKeyline, keylineWidthPx,
                            ghost.r.value.coerceIn(0f, minOf(w, h) / 2f),
                            keylineFade * dotFade(maxOf(w, h))
                        )
                    }
            ) {
                ContentLayer(gi.fromPlan.main, Alignment.TopCenter, Modifier.graphicsLayer {
                    transformOrigin = TransformOrigin(0.5f, 0f)
                    val k = (ghost.w.value / gi.fromPlan.main.w.coerceAtLeast(1f)).coerceIn(0.2f, 3f)
                    scaleX = k
                    scaleY = k
                    val o = ghost.oldContent.value.coerceIn(0f, 1f)
                    alpha = o
                    val b = blurMax * 0.7f * (1f - o)
                    renderEffect = if (b > 0.5f) BlurEffect(b, b, TileMode.Decal) else null
                }) {
                    CompositionLocalProvider(
                        LocalPillFrame provides gi.fromPlan.frame,
                        LocalMockStopwatch provides gi.stopwatch,
                        LocalMockMusicQueue provides mockMusicQueue
                    ) {
                        ModeContent(gi.mode, gi.live, media, mockSeconds)
                    }
                }
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val n = ghost.newContent.value.coerceIn(0f, 1f)
                            alpha = n
                            val b = blurMax * 0.6f * (1f - n)
                            renderEffect = if (b > 0.5f) BlurEffect(b, b, TileMode.Decal) else null
                        },
                    contentAlignment = Alignment.Center
                ) { BubbleContent(gi.bubble, media, mockSeconds) }
            }
        }

        Box(
            Modifier
                .layout { measurable, _ ->
                    val wPx = anim.w.value.coerceAtLeast(0f).roundToInt()
                    val hPx = anim.h.value.coerceAtLeast(0f).roundToInt()
                    val placeable = measurable.measure(Constraints.fixed(wPx, hPx))
                    layout(wPx, hPx) { placeable.place(0, 0) }
                }
                .graphicsLayer {
                    val w = anim.w.value.coerceAtLeast(0f)
                    val h = anim.h.value.coerceAtLeast(0f)
                    translationX = anim.cx.value - w / 2f
                    translationY = anim.top.value
                    alpha = anim.shapeAlpha.value
                    transformOrigin = TransformOrigin(0.5f, 0f)
                    scaleX = anim.jx.value
                    scaleY = anim.jy.value
                    shape = RoundedCornerShape(anim.r.value.coerceIn(0f, minOf(w, h) / 2f))
                    clip = true
                }
                .drawBehind {
                    drawRect(lerp(IslandSpec.Fill, cardFill, anim.cardness.value.coerceIn(0f, 1f)))
                }
                .drawWithContent {
                    drawContent()
                    // Drawn after the content, inside the clipped + jelly-scaled layer, so it follows
                    // every frame of the morph. Fades out as the shape shrinks into the camera dot.
                    val w = anim.w.value
                    val h = anim.h.value
                    val hiddenNow = mode == IslandMode.HIDDEN && displayedMode == IslandMode.HIDDEN
                    drawKeyline(
                        mainKeyline, keylineWidthPx,
                        anim.r.value.coerceIn(0f, minOf(w, h) / 2f),
                        if (hiddenNow) 0f else keylineFade * dotFade(w)
                    )
                }
        ) {
            CompositionLocalProvider(
                LocalMockStopwatch provides mockStopwatch,
                LocalMockMusicQueue provides mockMusicQueue
            ) {
                val m = morph
                if (m != null) {
                    // The old content: stretched with the shape, melting away.
                    ContentLayer(m.fromPlan.main, Alignment.TopCenter, Modifier.graphicsLayer {
                        transformOrigin = TransformOrigin(0.5f, 0f)
                        val k = (anim.w.value / m.fromW.coerceAtLeast(1f)).coerceIn(0.25f, 3f)
                        scaleX = k
                        scaleY = k
                        alpha = (1f - anim.fade.value).coerceIn(0f, 1f)
                        val p = morphProgress(m, anim)
                        val b = blurMax * 0.7f * p * sqrt(p)
                        renderEffect = if (b > 0.5f) BlurEffect(b, b, TileMode.Decal) else null
                    }) {
                        CompositionLocalProvider(LocalPillFrame provides m.fromPlan.frame) {
                            ModeContent(m.from, live, media, mockSeconds)
                        }
                    }
                }
                val shownPlan = if (displayedMode == mode) livePlan else IslandLayout.plan(
                    displayedMode, geometry, calibration, d,
                    pillSlots(displayedMode, live, mockSeconds, textMeasurer, d, geometry, calibration, stopwatchNow, outgoingNow),
                    withBubble(displayedMode, bubble),
                    stopwatchNow, outgoingNow, musicQueueNow
                )
                val rect = shownPlan.main
                val cardContent = displayedMode.isCard()
                val swapGrow = swapping != null
                ContentLayer(
                    rect,
                    if (m != null || swapGrow) Alignment.TopCenter else Alignment.Center,
                    Modifier.graphicsLayer {
                        val mm = morph
                        if (mm != null) {
                            // The new content grows out of the old one with the shape, out of blur.
                            transformOrigin = TransformOrigin(0.5f, 0f)
                            val k = (anim.w.value / mm.toW.coerceAtLeast(1f)).coerceIn(0.25f, 3f)
                            scaleX = k
                            scaleY = k
                            alpha = anim.fade.value.coerceIn(0f, 1f)
                            val rest = 1f - morphProgress(mm, anim)
                            val b = blurMax * rest * sqrt(rest)
                            renderEffect = if (b > 0.5f) BlurEffect(b, b, TileMode.Decal) else null
                        } else if (swapGrow) {
                            // Liquid swap: the content grows with the shape out of the bubble, out of blur.
                            transformOrigin = TransformOrigin(0.5f, 0f)
                            val k = (anim.w.value / rect.w.coerceAtLeast(1f)).coerceIn(0.2f, 1.05f)
                            scaleX = k
                            scaleY = k
                            alpha = anim.contentAlpha.value
                            val b = anim.contentBlur.value / blurPx.coerceAtLeast(0.1f) * blurMax * 0.7f
                            renderEffect = if (b > 0.5f) BlurEffect(b, b, TileMode.Decal) else null
                        } else {
                            transformOrigin = TransformOrigin.Center
                            // Cards: content grows with the shape, gently clamped. Pills: content keeps its size.
                            val fit = if (cardContent && rect.w > 1f)
                                (anim.w.value / rect.w).coerceIn(0.85f, 1.02f) else 1f
                            alpha = anim.contentAlpha.value
                            val s = anim.contentScale.value * fit
                            scaleX = s
                            scaleY = s
                            val b = anim.contentBlur.value
                            renderEffect = if (b > 0.5f) BlurEffect(b, b, TileMode.Decal) else null
                        }
                    }
                ) {
                    CompositionLocalProvider(LocalPillFrame provides shownPlan.frame) {
                        ModeContent(displayedMode, live, media, mockSeconds)
                    }
                }
            }
        }
    }
}

/** Two small pills (or two cards): switching between them is a plain resize, no contraction step. */
private fun sameFamily(a: IslandMode, b: IslandMode): Boolean {
    fun small(m: IslandMode) = m != IslandMode.HIDDEN && m != IslandMode.WIDE && !m.isCard()
    return small(a) && small(b)
}

/** What the swap ghost shows (the old main content and the bubble it turns into). */
private data class GhostInfo(
    val mode: IslandMode,
    val stopwatch: Boolean,
    val live: IslandLive?,
    val bubble: IslandBubble,
    val fromPlan: IslandPlan
)

/** The shape that shrinks from the old main into the bubble slot during a liquid swap. */
private class GhostAnim {
    val cx = Animatable(0f)
    val top = Animatable(0f)
    val w = Animatable(0f)
    val h = Animatable(0f)
    val r = Animatable(0f)
    val cardness = Animatable(0f)
    val oldContent = Animatable(1f)
    val newContent = Animatable(0f)

    suspend fun snap(t: IslandRectPx, card: Float) {
        cx.snapTo(t.cx)
        top.snapTo(t.top)
        w.snapTo(t.w)
        h.snapTo(t.h)
        r.snapTo(t.r)
        cardness.snapTo(card)
    }

    suspend fun animateTo(t: IslandRectPx, spec: AnimationSpec<Float>) {
        coroutineScope {
            launch { cx.animateTo(t.cx, spec) }
            launch { top.animateTo(t.top, spec) }
            launch { w.animateTo(t.w, spec) }
            launch { h.animateTo(t.h, spec) }
            launch { r.animateTo(t.r, spec) }
        }
    }
}

/** 0..1 progress of the shape along a morph (by height when it changes, else width). */
private fun morphProgress(m: Morph, anim: IslandAnim): Float {
    val p = if (abs(m.endH - m.startH) > 1f) (anim.h.value - m.startH) / (m.endH - m.startH)
    else if (abs(m.endW - m.startW) > 1f) (anim.w.value - m.startW) / (m.endW - m.startW)
    else 1f
    return p.coerceIn(0f, 1f)
}

/** Content laid out once at its final size (no reflow per frame), positioned inside the shape. */
@Composable
private fun ContentLayer(
    rect: IslandRectPx,
    align: Alignment,
    layer: Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val density = LocalDensity.current
    val w = with(density) { rect.w.toDp() }
    val h = with(density) { rect.h.toDp() }
    Box(
        Modifier
            .fillMaxSize()
            .wrapContentSize(align = align, unbounded = true)
            .requiredSize(w, h)
            .then(layer)
    ) {
        CompositionLocalProvider(LocalContentRadius provides rect.r) { content() }
    }
}

@Composable
private fun ModeContent(mode: IslandMode, live: IslandLive?, media: IslandMediaInfo?, mockSeconds: Int) {
    val mockClock = formatClock(mockSeconds)
    when (mode) {
        IslandMode.HIDDEN -> Box(Modifier.fillMaxSize())
        IslandMode.COMPACT -> CompactCallContent(live, mockClock)
        IslandMode.WIDE -> WideChargingContent()
        IslandMode.EXPANDED -> CardFrame { ExpandedCallContent(live, mockClock) }
        IslandMode.MUSIC -> MusicContent(media, mockElapsedSeconds = 44 + mockSeconds - 5)
        IslandMode.COMPACT_MUSIC -> CompactMusicContent(media)
        IslandMode.INCOMING_PILL -> IncomingPillContent()
        IslandMode.TIMER_PILL -> TimerPillContent(live, mockSeconds)
        IslandMode.TIMER_CARD -> CardFrame { TimerCardContent(live, mockSeconds) }
        IslandMode.REC_PILL -> RecPillContent(live, mockClock)
        IslandMode.REC_CARD -> CardFrame { RecCardContent(live, mockClock) }
    }
}

private fun formatClock(totalSeconds: Int): String {
    val m = totalSeconds / 60
    val s = totalSeconds % 60
    return "%02d:%02d".format(m, s)
}

private val DigitsStyle = TextStyle(fontFeatureSettings = "tnum")

/** Icon size of the pill being drawn (its type's Layout value, else [default]). */
@Composable
private fun pillIconDp(default: Float): Dp = (LocalPillFrame.current?.iconDp ?: default).dp

/** Time / text size of the pill being drawn (its type's Layout value, else [default]). */
@Composable
private fun pillTextSp(default: Float): TextUnit = (LocalPillFrame.current?.textSp ?: default).sp

/** The live time a counter pill shows on the right of the camera (null for non-counter modes). */
private fun pillTimeText(mode: IslandMode, live: IslandLive?, mockSeconds: Int): String? {
    val now = System.currentTimeMillis()
    return when (mode) {
        IslandMode.COMPACT -> callPillText(live, mockSeconds, IslandController.mockOutgoing.value, now)
        IslandMode.TIMER_PILL -> timerText(live, now, mockSeconds, live?.kind == LiveKind.STOPWATCH)
        IslandMode.REC_PILL -> recText(live, now, formatClock(mockSeconds))
        else -> null
    }
}

private const val MOCK_OUTGOING_NAME = "Mohamed Ahmed Ali"

/** Right side of the call pill: the timer, or (outgoing, not answered yet) the first two words of the name. */
private fun callPillText(live: IslandLive?, mockSeconds: Int, mockOutgoing: Boolean, now: Long): String = when {
    live == null -> if (mockOutgoing) firstTwoWords(MOCK_OUTGOING_NAME) else formatClock(mockSeconds)
    live.outgoing -> firstTwoWords(live.title.ifBlank { live.text.ifBlank { "Calling" } })
    else -> live.timeText(now) ?: live.text.ifBlank { "Call" }
}

/** Width of the left-hand icon / waveform of a counter pill ([iconDp] = icon size / waveform height). */
private fun pillLeftDp(mode: IslandMode, iconDp: Float): Float = if (mode == IslandMode.REC_PILL) iconDp * 34f / 16f else iconDp

/** Width of the music pill's sound wave for a wave height of [heightDp] (4 bars, 3 dp wide, 2 dp apart at 14 dp). */
private fun waveWidthDp(heightDp: Float): Float = 18f * heightDp / 14f

/** Wall clock that ticks while the composable is visible (for live timers). */
@Composable
private fun rememberNow(periodMs: Long = 250L): Long {
    val now by produceState(initialValue = System.currentTimeMillis()) {
        while (true) {
            delay(periodMs)
            value = System.currentTimeMillis()
        }
    }
    return now
}

/** Per-frame clock (uptime ms) for animated icons; frozen while [running] is false. Read it in draw. */
@Composable
private fun rememberFrameClock(running: Boolean): State<Long> {
    val st = remember { mutableLongStateOf(SystemClock.uptimeMillis()) }
    LaunchedEffect(running) {
        if (running) {
            while (true) {
                withFrameMillis { st.longValue = SystemClock.uptimeMillis() }
            }
        }
    }
    return st
}

/** Soft pulse 0..1 (incoming-call icon). */
@Composable
private fun rememberPulse(periodMs: Int = 700): Float {
    val t = rememberInfiniteTransition(label = "pulse")
    val v by t.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(periodMs, easing = LinearEasing), RepeatMode.Reverse),
        label = "pulseV"
    )
    return v
}

/**
 * Compact pill layout from the [PillFrame] the layout computed: a fixed black padding at both rounded
 * ends, the camera hole kept clear, and content pinned to the outer sides (left content starts after
 * the padding, right content ends before it). With a bubble, a counter pill puts both right of the camera.
 */
@Composable
private fun PillSides(
    left: @Composable BoxScope.() -> Unit,
    right: @Composable BoxScope.() -> Unit
) {
    val frame = LocalPillFrame.current
    Layout(
        content = {
            Box(contentAlignment = Alignment.CenterStart, content = left)
            Box(contentAlignment = Alignment.CenterEnd, content = right)
        },
        modifier = Modifier.fillMaxSize()
    ) { measurables, constraints ->
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight
        val pad = frame?.padPx ?: (12f * density)
        val gap = frame?.gapPx ?: (30f * density)
        val cam = frame?.camLocalPx ?: (w / 2f)
        val (lx, lw, rx, rw) = if (frame?.rightOfCamera == true) {
            val start = cam + gap / 2f
            val avail = (w - pad - start).coerceAtLeast(0f)
            listOf(start, avail, start, avail)
        } else {
            listOf(pad, (cam - gap / 2f - pad).coerceAtLeast(0f), cam + gap / 2f, (w - pad - cam - gap / 2f).coerceAtLeast(0f))
        }
        val lp = measurables[0].measure(Constraints(0, lw.roundToInt(), 0, h))
        val rightMax = if (frame?.rightOfCamera == true) (rw - lp.width).coerceAtLeast(0f) else rw
        val rp = measurables[1].measure(Constraints(0, rightMax.roundToInt(), 0, h))
        layout(constraints.maxWidth, h) {
            lp.place(lx.roundToInt(), (h - lp.height) / 2)
            rp.place((rx + rw - rp.width).roundToInt(), (h - rp.height) / 2)
        }
    }
}

/** Expanded card frame: the content plus the small grey handle bar at the bottom centre. */
@Composable
private fun CardFrame(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().padding(bottom = 6.dp)) { content() }
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 7.dp)
                .width(34.dp)
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(IslandSpec.HandleGrey)
        )
    }
}

// ---- Calls ------------------------------------------------------------------------------------

@Composable
private fun CompactCallContent(live: IslandLive?, mockTime: String) {
    val now = rememberNow()
    val mockOutgoing by IslandController.mockOutgoing.collectAsState()
    val outgoing = if (live == null) mockOutgoing else live.outgoing
    if (outgoing) {
        val name = if (live == null) MOCK_OUTGOING_NAME else live.title.ifBlank { live.text.ifBlank { "Calling" } }
        OutgoingPillContent(name)
        return
    }
    val right = if (live == null) mockTime else callPillText(live, 0, false, now)
    PillSides(
        left = {
            Icon(Icons.Rounded.Call, null, tint = IslandSpec.CallGreen, modifier = Modifier.size(pillIconDp(18f)))
        },
        right = {
            Text(
                text = right,
                color = IslandSpec.TextPrimary,
                fontSize = pillTextSp(15f),
                fontWeight = FontWeight.SemiBold,
                style = DigitsStyle,
                maxLines = 1,
                softWrap = false,
                overflow = if (right.any { it.isDigit() }) TextOverflow.Clip else TextOverflow.Ellipsis
            )
        }
    )
}

private const val RINGING_TEXT = "Ringing"
private const val OUTGOING_ICON_GAP_DP = 6f

/**
 * Name shown right of the camera on the outgoing pill: the first two words when they fit at [style] in
 * [maxPx], else the first word (ellipsized by the Text when even that doesn't fit). A number stays whole.
 */
private fun outgoingName(full: String, tm: TextMeasurer, style: TextStyle, maxPx: Int): String {
    val t = full.trim()
    if (t.isEmpty() || looksLikeNumber(t)) return t
    val words = t.split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.size <= 1) return t
    val two = words[0] + " " + words[1]
    val w = tm.measure(two, style, softWrap = false, maxLines = 1).size.width
    return if (w <= maxPx) two else words[0]
}

/**
 * Outgoing call, the other side is ringing. Left of the camera: phone icon + "Ringing"; right: the name.
 * The pill keeps one fixed width; nothing is drawn outside it and there is no coloured frame.
 * Style 0 "Shimmer + wiggle": the handset wiggles like a ringing phone, a soft light glides through the
 * letters of "Ringing". Style 1 "Sonar inside": faint green waves leave the phone icon inside the pill only,
 * fading out before the camera / name. Draw-phase animation only (no relayout per frame).
 */
@Composable
private fun OutgoingPillContent(name: String) {
    val look by IslandController.look.collectAsState()
    val amount = look.outgoingAmount.coerceIn(0f, 1f)
    val style = look.outgoingStyle
    val clock = rememberFrameClock(true)
    val textSize = pillTextSp(13f)
    val iconSize = pillIconDp(18f)
    val frame = LocalPillFrame.current
    val tm = rememberTextMeasurer()
    Box(Modifier.fillMaxSize()) {
        if (style == 1 && amount > 0f) {
            // Sonar: rings centred on the phone icon, clipped to the pill, gone before the camera gap.
            Canvas(Modifier.fillMaxSize().clip(RoundedCornerShape(percent = 50))) {
                val pad = frame?.padPx ?: (12f * density)
                val cam = frame?.camLocalPx ?: (size.width / 2f)
                val gap = frame?.gapPx ?: (30f * density)
                val iconPx = iconSize.toPx()
                val c = Offset(pad + iconPx / 2f, size.height / 2f)
                val reach = (cam - gap / 2f - c.x).coerceAtLeast(iconPx)
                val t = clock.value
                val period = 1600f
                for (i in 0..1) {
                    val q = ((t % period.toLong()) / period + i * 0.5f) % 1f
                    val e = 1f - (1f - q) * (1f - q) * (1f - q) // ease-out cubic
                    val radius = iconPx * 0.55f + (reach - iconPx * 0.55f) * e
                    val fade = (1f - q) * (1f - q)
                    val a = (0.25f * amount * fade).coerceIn(0f, 0.25f)
                    if (a < 0.003f) continue
                    // Soft ring: a radial gradient band instead of a hard stroke.
                    val band = 7f * density
                    drawCircle(
                        brush = Brush.radialGradient(
                            0f to Color.Transparent,
                            ((radius - band) / (radius + band)).coerceIn(0f, 1f) to Color.Transparent,
                            (radius / (radius + band)).coerceIn(0f, 1f) to IslandSpec.CallGreen.copy(alpha = a),
                            1f to Color.Transparent,
                            center = c,
                            radius = radius + band
                        ),
                        radius = radius + band,
                        center = c
                    )
                }
            }
        }
        PillSides(
            left = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.Call, null, tint = IslandSpec.CallGreen,
                        modifier = Modifier
                            .size(iconSize)
                            .graphicsLayer {
                                if (style == 0 && amount > 0f) {
                                    // Ringing handset: ~4 quick shakes in 0.5 s, then rest ~1 s.
                                    val p = (clock.value % 1500L).toFloat()
                                    rotationZ = if (p < 500f) {
                                        val k = p / 500f
                                        val env = sin(PI.toFloat() * k) // ease in & out of the shake
                                        (6f + 6f * amount) * env * sin(2f * PI.toFloat() * 4f * k)
                                    } else 0f
                                    transformOrigin = TransformOrigin(0.5f, 0.6f)
                                }
                            }
                    )
                    Spacer(Modifier.width(OUTGOING_ICON_GAP_DP.dp))
                    if (style == 0 && amount > 0f) {
                        val ringStyle = TextStyle(fontSize = textSize, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = RINGING_TEXT,
                            color = Color.White,
                            maxLines = 1,
                            softWrap = false,
                            style = ringStyle,
                            modifier = Modifier
                                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                                .drawWithContent {
                                    drawContent()
                                    // Light glides through the letters (~2 s a pass): dim the text, brighten a soft band.
                                    val p = (clock.value % 2000L) / 2000f
                                    val e = p * p * (3f - 2f * p) // smoothstep
                                    val w = size.width
                                    val band = w * 0.55f
                                    val x = -band + (w + 2f * band) * e
                                    val dim = 1f - 0.38f * amount
                                    drawRect(
                                        brush = Brush.horizontalGradient(
                                            0f to Color.White.copy(alpha = dim),
                                            0.5f to Color.White,
                                            1f to Color.White.copy(alpha = dim),
                                            startX = x - band / 2f,
                                            endX = x + band / 2f,
                                            tileMode = TileMode.Clamp
                                        ),
                                        blendMode = BlendMode.DstIn
                                    )
                                }
                        )
                    } else {
                        Text(
                            text = RINGING_TEXT,
                            color = IslandSpec.TextPrimary,
                            fontSize = textSize,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            },
            right = {
                BoxWithConstraints(contentAlignment = Alignment.CenterEnd) {
                    val nameStyle = TextStyle(fontSize = textSize, fontWeight = FontWeight.SemiBold)
                    val maxPx = constraints.maxWidth
                    val shown = remember(name, maxPx, textSize) { outgoingName(name, tm, nameStyle, maxPx) }
                    Text(
                        text = shown,
                        color = IslandSpec.TextPrimary,
                        style = nameStyle,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        )
    }
}

/** Incoming call, first stage: long pill, green phone with a green glow + "Incoming call". */
@Composable
private fun IncomingPillContent() {
    val pulse = rememberPulse(650)
    Box(Modifier.fillMaxSize()) {
        // Green glow bleeding in from the left edge.
        Box(
            Modifier
                .fillMaxHeight()
                .width(84.dp)
                .graphicsLayer { alpha = 0.55f + 0.45f * pulse }
                .background(
                    Brush.horizontalGradient(
                        listOf(IslandSpec.CallGreen.copy(alpha = 0.55f), Color.Transparent)
                    )
                )
        )
        PillSides(
            left = {
                Icon(
                    Icons.Rounded.Call, null, tint = IslandSpec.CallGreen,
                    modifier = Modifier.size(pillIconDp(19f)).graphicsLayer {
                        rotationZ = (pulse - 0.5f) * 22f
                    }
                )
            },
            right = {
                Text(
                    text = "Incoming call",
                    color = IslandSpec.TextPrimary,
                    fontSize = pillTextSp(12.5f),
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        )
    }
}

@Composable
private fun WideChargingContent() {
    Box(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
        Text(
            text = "Quick charging",
            color = IslandSpec.TextPrimary.copy(alpha = 0.88f),
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            modifier = Modifier.align(Alignment.CenterStart)
        )
        Row(
            modifier = Modifier.align(Alignment.CenterEnd),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "69%",
                color = IslandSpec.ChargeGreen,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                style = DigitsStyle,
                maxLines = 1,
                softWrap = false
            )
            Spacer(Modifier.width(3.dp))
            Icon(
                imageVector = Icons.Rounded.Bolt,
                contentDescription = null,
                tint = IslandSpec.ChargeGreen,
                modifier = Modifier.size(15.dp)
            )
        }
    }
}

/** Tappable area whose bounds are reported for tap routing. */
@Composable
private fun ButtonBox(button: IslandButton, sizeDp: Int, content: @Composable BoxScope.() -> Unit) {
    val touchPad = with(LocalDensity.current) { 6.dp.toPx() }
    Box(
        modifier = Modifier.size(sizeDp.dp).reportButton(button, touchPad),
        contentAlignment = Alignment.Center,
        content = content
    )
}

/** Round filled icon button. */
@Composable
private fun RoundButton(
    button: IslandButton,
    sizeDp: Int,
    fill: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconTint: Color = IslandSpec.TextPrimary
) {
    ButtonBox(button, sizeDp) {
        Box(Modifier.fillMaxSize().clip(CircleShape).background(fill), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = iconTint, modifier = Modifier.size((sizeDp * 0.48f).dp))
        }
    }
}

@Composable
private fun ExpandedCallContent(live: IslandLive?, mockTime: String) {
    val now = rememberNow()
    val mockOutgoing by IslandController.mockOutgoing.collectAsState()
    val name = live?.title?.ifBlank { null } ?: if (live == null) {
        if (mockOutgoing) MOCK_OUTGOING_NAME else "Xiaomi"
    } else "Call"
    val time = when {
        live == null -> if (mockOutgoing) "Calling…" else mockTime
        live.outgoing -> "Calling…"
        else -> live.timeText(now) ?: live.text
    }
    val speakerUnsupported by IslandCallControl.speakerUnsupported.collectAsState()
    val showSpeaker = live == null || live.action(ActionRole.SPEAKER) != null ||
            (live.kind == LiveKind.CALL && live.sbnKey !in speakerUnsupported)
    Row(
        modifier = Modifier.fillMaxSize().padding(start = 22.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        live?.avatar?.let {
            Image(bitmap = it, contentDescription = null, modifier = Modifier.size(40.dp).clip(CircleShape))
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = name,
                color = IslandSpec.TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(text = time, color = IslandSpec.TextSecondary, fontSize = 14.sp, style = DigitsStyle, maxLines = 1)
        }
        if (showSpeaker) {
            RoundButton(IslandButton.SPEAKER, 48, IslandSpec.ButtonGrey, Icons.AutoMirrored.Rounded.VolumeUp)
            Spacer(Modifier.width(12.dp))
        }
        RoundButton(IslandButton.HANG_UP, 48, IslandSpec.HangUpRed, Icons.Rounded.CallEnd)
    }
}

// ---- Timer / stopwatch --------------------------------------------------------------------------

private const val MOCK_TIMER_TOTAL_S = 300L

private fun timerText(live: IslandLive?, now: Long, mockSeconds: Int, stopwatch: Boolean): String =
    if (live == null) formatDuration(if (stopwatch) mockSeconds.toLong() else (MOCK_TIMER_TOTAL_S - mockSeconds).coerceAtLeast(0L))
    else live.timeText(now) ?: "00:00"

/** Animated blue hourglass: sand drains top -> bottom, then it flips. */
@Composable
private fun AnimatedHourglass(sizeDp: Dp, running: Boolean, color: Color = IslandSpec.TimerBlue) {
    val clock = rememberFrameClock(running)
    Canvas(Modifier.size(sizeDp)) {
        val s = size.minDimension
        val cycle = 3200L
        val drainMs = 2700f
        val t = (clock.value % cycle).toFloat()
        val drained: Float
        val angle: Float
        if (!running) {
            drained = 0.45f
            angle = 0f
        } else if (t < drainMs) {
            drained = t / drainMs
            angle = 0f
        } else {
            drained = 1f
            angle = 180f * ((t - drainMs) / (cycle - drainMs))
        }
        val ox = (size.width - s) / 2f
        val oy = (size.height - s) / 2f
        fun p(x: Float, y: Float) = Offset(ox + x * s, oy + y * s)
        rotate(angle, pivot = p(0.5f, 0.5f)) {
            // Frame bars
            drawRoundRect(color, topLeft = p(0.16f, 0.05f), size = Size(0.68f * s, 0.09f * s), cornerRadius = CornerRadius(0.04f * s))
            drawRoundRect(color, topLeft = p(0.16f, 0.86f), size = Size(0.68f * s, 0.09f * s), cornerRadius = CornerRadius(0.04f * s))
            // Glass outline
            val glass = Path().apply {
                moveTo(ox + 0.22f * s, oy + 0.14f * s)
                lineTo(ox + 0.78f * s, oy + 0.14f * s)
                lineTo(ox + 0.53f * s, oy + 0.5f * s)
                lineTo(ox + 0.78f * s, oy + 0.86f * s)
                lineTo(ox + 0.22f * s, oy + 0.86f * s)
                lineTo(ox + 0.47f * s, oy + 0.5f * s)
                close()
            }
            drawPath(glass, color.copy(alpha = 0.55f), style = Stroke(width = 0.06f * s))
            // Top sand (shrinking triangle near the neck)
            val a = 1f - drained
            if (a > 0.02f) {
                val top = 0.5f - 0.33f * a
                val hw = 0.26f * a
                drawPath(Path().apply {
                    moveTo(ox + (0.5f - hw) * s, oy + top * s)
                    lineTo(ox + (0.5f + hw) * s, oy + top * s)
                    lineTo(ox + 0.5f * s, oy + 0.5f * s)
                    close()
                }, color)
            }
            // Bottom pile
            val b = drained
            if (b > 0.02f) {
                val apex = 0.86f - 0.3f * b
                val hw = 0.27f * minOf(1f, 0.4f + b)
                drawPath(Path().apply {
                    moveTo(ox + (0.5f - hw) * s, oy + 0.86f * s)
                    lineTo(ox + (0.5f + hw) * s, oy + 0.86f * s)
                    lineTo(ox + 0.5f * s, oy + apex * s)
                    close()
                }, color)
            }
            // Falling stream
            if (running && angle == 0f && a > 0.02f) {
                drawLine(color, p(0.5f, 0.5f), p(0.5f, 0.86f - 0.3f * b), strokeWidth = 0.035f * s)
            }
        }
    }
}

/** Animated blue stopwatch: the hand sweeps once per second while running. */
@Composable
private fun AnimatedStopwatch(sizeDp: Dp, running: Boolean, elapsedMs: () -> Long) {
    val clock = rememberFrameClock(running)
    Canvas(Modifier.size(sizeDp)) {
        clock.value // redraw every frame while running
        val s = size.minDimension
        val ox = (size.width - s) / 2f
        val oy = (size.height - s) / 2f
        val c = Offset(ox + 0.5f * s, oy + 0.56f * s)
        val blue = IslandSpec.TimerBlue
        val dark = Color(0xFF0B1D45)
        // crown + side button
        drawRoundRect(blue, topLeft = Offset(ox + 0.4f * s, oy + 0.03f * s), size = Size(0.2f * s, 0.08f * s), cornerRadius = CornerRadius(0.03f * s))
        drawRect(blue, topLeft = Offset(ox + 0.465f * s, oy + 0.1f * s), size = Size(0.07f * s, 0.08f * s))
        rotate(42f, pivot = c) {
            drawRoundRect(blue, topLeft = Offset(c.x - 0.04f * s, c.y - 0.47f * s), size = Size(0.08f * s, 0.1f * s), cornerRadius = CornerRadius(0.02f * s))
        }
        drawCircle(blue, radius = 0.4f * s, center = c)
        val frac = ((elapsedMs() % 1000L).toFloat() / 1000f)
        rotate(frac * 360f, pivot = c) {
            drawLine(dark, c, Offset(c.x, c.y - 0.27f * s), strokeWidth = 0.08f * s, cap = StrokeCap.Round)
        }
        drawCircle(dark, radius = 0.06f * s, center = c)
    }
}

/** Pause/play inside a blue ring that depletes with the remaining time (timer). */
@Composable
private fun ProgressRingButton(button: IslandButton, sizeDp: Int, fraction: Float, paused: Boolean) {
    ButtonBox(button, sizeDp) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 3.dp.toPx()
            val inset = stroke / 2f + 1f
            val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
            drawArc(
                IslandSpec.TimerBlue.copy(alpha = 0.25f), 0f, 360f, false,
                topLeft = Offset(inset, inset), size = arcSize, style = Stroke(stroke)
            )
            drawArc(
                IslandSpec.TimerBlue, -90f, 360f * fraction.coerceIn(0f, 1f), false,
                topLeft = Offset(inset, inset), size = arcSize, style = Stroke(stroke, cap = StrokeCap.Round)
            )
        }
        Icon(
            if (paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, null,
            tint = IslandSpec.TimerBlue,
            modifier = Modifier.size((sizeDp * 0.46f).dp)
        )
    }
}

@Composable
private fun TimerPillContent(live: IslandLive?, mockSeconds: Int) {
    val now = rememberNow()
    val stopwatch = live?.kind == LiveKind.STOPWATCH || (live == null && LocalMockStopwatch.current)
    val paused = live?.paused == true
    val iconSize = pillIconDp(18f)
    PillSides(
        left = {
            if (stopwatch) AnimatedStopwatch(iconSize, !paused) { live?.elapsedMs() ?: (mockSeconds * 1000L) }
            else AnimatedHourglass(iconSize, !paused)
        },
        right = {
            Text(
                text = timerText(live, now, mockSeconds, stopwatch),
                color = if (paused) IslandSpec.TextSecondary else IslandSpec.TextPrimary,
                fontSize = pillTextSp(15f),
                fontWeight = FontWeight.SemiBold,
                style = DigitsStyle,
                maxLines = 1,
                softWrap = false
            )
        }
    )
}

@Composable
private fun TimerCardContent(live: IslandLive?, mockSeconds: Int) {
    val now = rememberNow(200L)
    val stopwatch = live?.kind == LiveKind.STOPWATCH || (live == null && LocalMockStopwatch.current)
    val paused = live?.paused == true
    Row(
        modifier = Modifier.fillMaxSize().padding(start = 20.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (stopwatch) {
            AnimatedStopwatch(40.dp, !paused) { live?.elapsedMs() ?: (mockSeconds * 1000L) }
        } else {
            AnimatedHourglass(40.dp, !paused)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = timerText(live, now, mockSeconds, stopwatch),
                color = if (paused) IslandSpec.TextSecondary else IslandSpec.TextPrimary,
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                style = DigitsStyle,
                maxLines = 1,
                softWrap = false
            )
            Text(if (stopwatch) "Stopwatch" else "Timer", color = IslandSpec.TextSecondary, fontSize = 14.sp, maxLines = 1)
        }
        if (stopwatch) {
            // Lap (running) / reset (paused), then pause / resume — grey circles like HyperOS 3.
            RoundButton(
                IslandButton.SECONDARY, 50, IslandSpec.ButtonGrey,
                if (paused) Icons.Rounded.Refresh else Icons.Rounded.Flag
            )
            Spacer(Modifier.width(12.dp))
            RoundButton(
                IslandButton.PRIMARY, 50, IslandSpec.ButtonGrey,
                if (paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause
            )
        } else {
            val fraction = if (live == null) {
                ((MOCK_TIMER_TOTAL_S - mockSeconds).coerceAtLeast(0L).toFloat() / MOCK_TIMER_TOTAL_S)
            } else live.remainingFraction(now) ?: 1f
            ProgressRingButton(IslandButton.PRIMARY, 52, fraction, paused)
            Spacer(Modifier.width(12.dp))
            RoundButton(IslandButton.SECONDARY, 50, IslandSpec.ButtonGrey, Icons.Rounded.Close)
        }
    }
}

// ---- Recorder -----------------------------------------------------------------------------------

private fun hash01(i: Long): Float {
    val v = sin(i.toDouble() * 12.9898) * 43758.5453
    return (v - floor(v)).toFloat()
}

/**
 * Live recording waveform: white bars (already recorded) scroll left past a red playhead;
 * to the right of it only small grey stubs. Frozen while paused.
 */
@Composable
private fun LiveWaveform(
    widthDp: Dp,
    heightDp: Dp,
    running: Boolean,
    playhead: Float = 0.62f,
    stepDp: Dp = 4.dp,
    barDp: Dp = 2.dp,
    headDp: Dp = 2.dp
) {
    val clock = rememberFrameClock(running)
    Canvas(Modifier.width(widthDp).height(heightDp)) {
        val step = stepDp.toPx()
        val barW = barDp.toPx()
        val count = (size.width / step).toInt() + 2
        val phase = clock.value / 110.0 // one bar every 110 ms
        val whole = floor(phase).toLong()
        val frac = (phase - whole).toFloat()
        val headX = size.width * playhead
        val headSlot = (headX / step).toInt()
        for (i in 0 until count) {
            val x = (i - frac) * step
            if (x < -barW || x > size.width) continue
            val g = whole + (i - headSlot)
            val h: Float
            val col: Color
            if (x + barW / 2f <= headX) {
                val amp = 0.22f + 0.78f * hash01(g)
                // a gentle envelope so it looks like speech
                h = size.height * amp * (0.55f + 0.45f * hash01(g / 5))
                col = Color.White.copy(alpha = if (x < size.width * 0.15f) (x / (size.width * 0.15f)).coerceIn(0.15f, 1f) else 1f)
            } else {
                h = size.height * 0.2f
                col = Color.White.copy(alpha = 0.35f)
            }
            val top = (size.height - h) / 2f
            drawLine(col, Offset(x + barW / 2f, top), Offset(x + barW / 2f, top + h), strokeWidth = barW, cap = StrokeCap.Round)
        }
        drawLine(IslandSpec.RecRed, Offset(headX, 0f), Offset(headX, size.height), strokeWidth = headDp.toPx(), cap = StrokeCap.Round)
    }
}

private fun recText(live: IslandLive?, now: Long, mockTime: String): String =
    if (live == null) mockTime else live.timeText(now) ?: "00:00"

@Composable
private fun RecPillContent(live: IslandLive?, mockTime: String) {
    val now = rememberNow()
    val paused = live?.paused == true
    val waveH = LocalPillFrame.current?.iconDp ?: 16f
    PillSides(
        left = { LiveWaveform((waveH * 34f / 16f).dp, waveH.dp, running = !paused) },
        right = {
            Text(
                text = recText(live, now, mockTime),
                color = if (paused) IslandSpec.TextSecondary else IslandSpec.TextPrimary,
                fontSize = pillTextSp(15f),
                fontWeight = FontWeight.SemiBold,
                style = DigitsStyle,
                maxLines = 1,
                softWrap = false
            )
        }
    )
}

/** Stop: red rounded square inside a white ring. */
@Composable
private fun StopRingButton(button: IslandButton, sizeDp: Int) {
    ButtonBox(button, sizeDp) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 2.5.dp.toPx()
            drawCircle(Color.White, radius = size.minDimension / 2f - stroke / 2f, style = Stroke(stroke))
            val sq = size.minDimension * 0.36f
            drawRoundRect(
                IslandSpec.RecRed,
                topLeft = Offset((size.width - sq) / 2f, (size.height - sq) / 2f),
                size = Size(sq, sq),
                cornerRadius = CornerRadius(sq * 0.22f)
            )
        }
    }
}

@Composable
private fun RecCardContent(live: IslandLive?, mockTime: String) {
    val now = rememberNow()
    val paused = live?.paused == true
    Row(
        modifier = Modifier.fillMaxSize().padding(start = 20.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LiveWaveform(74.dp, 40.dp, running = !paused, playhead = 0.68f)
        Spacer(Modifier.width(14.dp))
        Text(
            text = recText(live, now, mockTime),
            color = if (paused) IslandSpec.TextSecondary else IslandSpec.TextPrimary,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            style = DigitsStyle,
            maxLines = 1,
            modifier = Modifier.weight(1f)
        )
        RoundButton(
            IslandButton.PRIMARY, 50, IslandSpec.ButtonGrey,
            if (paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause
        )
        Spacer(Modifier.width(12.dp))
        StopRingButton(IslandButton.SECONDARY, 52)
    }
}

/** Reports a control's on-screen bounds so taps on the touch window can be routed to it. */
private fun Modifier.reportButton(button: IslandButton, paddingPx: Float): Modifier =
    this.onGloballyPositioned { IslandController.setButtonRect(button, it.boundsInWindow(), paddingPx) }

/** Rounded album art, or a neutral placeholder with a note. */
@Composable
private fun AlbumArt(art: androidx.compose.ui.graphics.ImageBitmap?, sizeDp: Float, radiusDp: Float) {
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(RoundedCornerShape(radiusDp.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF3A3A3C), Color(0xFF111111)))),
        contentAlignment = Alignment.Center
    ) {
        if (art != null) {
            Image(
                bitmap = art,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = IslandSpec.TextPrimary.copy(alpha = 0.7f),
                modifier = Modifier.size((sizeDp * 0.5f).dp)
            )
        }
    }
}

/** Sound-wave bars; they move only while music is playing. */
@Composable
private fun SoundWave(playing: Boolean, color: Color, heightDp: Float = 14f) {
    val heights = if (playing) {
        val transition = rememberInfiniteTransition(label = "wave")
        listOf(420, 300, 520, 360).mapIndexed { i, period ->
            val v by transition.animateFloat(
                initialValue = 0.25f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(period, delayMillis = i * 60, easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "bar$i"
            )
            v
        }
    } else {
        listOf(0.3f, 0.45f, 0.3f, 0.4f)
    }
    val k = heightDp / 14f
    Row(
        modifier = Modifier.height(heightDp.dp),
        horizontalArrangement = Arrangement.spacedBy((2f * k).dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        heights.forEach { h ->
            Box(
                Modifier
                    .width((3f * k).dp)
                    .fillMaxHeight(h)
                    .clip(RoundedCornerShape((1.5f * k).dp))
                    .background(color)
            )
        }
    }
}

@Composable
private fun CompactMusicContent(media: IslandMediaInfo?) {
    val accent = media?.accent ?: IslandSpec.MusicGreen
    val playing = media?.playing ?: true
    val frame = LocalPillFrame.current
    val art = frame?.iconDp ?: 22f
    PillSides(
        left = { AlbumArt(media?.art, sizeDp = art, radiusDp = 6f * art / 22f) },
        right = { SoundWave(playing = playing, color = accent, heightDp = frame?.textSp ?: 14f) }
    )
}

// ---- Music card (Phase 4.6) -------------------------------------------------------------------
//
// Three styles (Island Test / Layout "Music card style"):
//  0 "Exact"        - a copy of Moe's reference image (dark glass card, big white play circle, next 4 songs).
//  1 "Classic"      - the 4.4 card, unchanged.
//  2 "Classic Glow" - the 4.4 black card with a slightly stronger album-colour glow at the bottom.

@Composable
private fun MusicContent(media: IslandMediaInfo?, mockElapsedSeconds: Int) {
    val look by IslandController.look.collectAsState()
    when (look.musicStyle) {
        1 -> ClassicMusicContent(media, mockElapsedSeconds, glow = 0f)
        2 -> ClassicMusicContent(
            media, mockElapsedSeconds, glow = look.musicClassicGlow.coerceIn(0f, 1f),
            liquid = true, motion = look.musicClassicMotion.coerceIn(0f, 1f)
        )
        else -> ExactMusicContent(media, mockElapsedSeconds)
    }
}

/**
 * The 4.4 music card (restored as "Classic"). [glow] > 0 = "Classic Glow": the same black card, only the
 * album-colour glow at the bottom is a little stronger and a little taller.
 */
@Composable
private fun ClassicMusicContent(
    media: IslandMediaInfo?,
    mockElapsedSeconds: Int,
    glow: Float,
    liquid: Boolean = false,
    motion: Float = 0f
) {
    val touchPad = with(LocalDensity.current) { 10.dp.toPx() }
    // Real media: extrapolate the position from the last PlaybackState (ticks 4x/s while playing).
    val positionMs by produceState(initialValue = media?.currentPositionMs() ?: 0L, media) {
        val m = media ?: return@produceState
        value = m.currentPositionMs()
        while (m.playing) {
            delay(250)
            value = m.currentPositionMs(SystemClock.elapsedRealtime())
        }
    }
    val elapsedSeconds: Int
    val totalSeconds: Int
    if (media != null) {
        elapsedSeconds = (positionMs / 1000L).toInt()
        totalSeconds = (media.durationMs / 1000L).toInt()
    } else {
        elapsedSeconds = mockElapsedSeconds
        totalSeconds = 324
    }
    val progress = if (totalSeconds > 0) (elapsedSeconds.toFloat() / totalSeconds).coerceIn(0f, 1f) else 0f
    val accent = media?.accent ?: IslandSpec.MusicGreen
    val playing = media?.playing ?: true
    val title = media?.title ?: "Wicked Games"
    val artist = media?.artist ?: "The Weeknd"
    // Classic: 0.22 alpha over the bottom 45 %. Classic Glow: up to 0.60 alpha over up to 65 %.
    val glowAlpha = 0.22f + 0.38f * glow
    val glowHeight = 0.45f + 0.20f * glow

    Box(Modifier.fillMaxSize()) {
        if (liquid) {
            // "Classic Glow" (4.7): luminous album colours moving like water, breathing with the song.
            val cols = musicColours(media, 0.55f)
            val lc1 by animateColorAsState(cols[0], tween(900), label = "lq1")
            val lc2 by animateColorAsState(cols[1], tween(900), label = "lq2")
            LiquidGlow(lc1, lc2, strength = glow, motion = motion, playing = playing)
        } else {
            // Soft accent glow at the bottom, tinted by the album art (green in the reference).
            Box(
                Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(glowHeight)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, accent.copy(alpha = glowAlpha))
                        )
                    )
            )
        }
        Column(
            modifier = Modifier.fillMaxSize().padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AlbumArt(media?.art, sizeDp = 44f, radiusDp = 8f)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = title,
                        color = IslandSpec.TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = artist,
                        color = IslandSpec.TextSecondary,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                val icon = media?.appIcon
                if (icon != null) {
                    Image(
                        bitmap = icon,
                        contentDescription = null,
                        modifier = Modifier.size(26.dp).clip(CircleShape)
                    )
                } else {
                    Box(
                        modifier = Modifier.size(26.dp).clip(CircleShape).background(IslandSpec.MusicGreen),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = Color.Black,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Rounded.SkipPrevious, null, tint = IslandSpec.TextPrimary,
                    modifier = Modifier.size(30.dp).reportButton(IslandButton.PREV, touchPad)
                )
                Spacer(Modifier.width(44.dp))
                Icon(
                    if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null,
                    tint = IslandSpec.TextPrimary,
                    modifier = Modifier.size(38.dp).reportButton(IslandButton.PLAY_PAUSE, touchPad)
                )
                Spacer(Modifier.width(44.dp))
                Icon(
                    Icons.Rounded.SkipNext, null, tint = IslandSpec.TextPrimary,
                    modifier = Modifier.size(30.dp).reportButton(IslandButton.NEXT, touchPad)
                )
            }

            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = formatClock(elapsedSeconds),
                        color = IslandSpec.TextSecondary,
                        fontSize = 11.sp,
                        style = DigitsStyle
                    )
                    Spacer(Modifier.width(10.dp))
                    Box(
                        Modifier
                            .weight(1f)
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(IslandSpec.TextPrimary.copy(alpha = 0.2f))
                    ) {
                        Box(
                            Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(progress)
                                .clip(RoundedCornerShape(2.dp))
                                .background(IslandSpec.TextPrimary)
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = if (totalSeconds > 0) formatClock(totalSeconds) else "--:--",
                        color = IslandSpec.TextSecondary,
                        fontSize = 11.sp,
                        style = DigitsStyle
                    )
                }
                Spacer(Modifier.height(8.dp))
                Box(
                    Modifier
                        .align(Alignment.CenterHorizontally)
                        .width(36.dp)
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(accent.copy(alpha = 0.55f))
                )
            }
        }
    }
}

// ---- Music card colour helpers (Phase 4.5 code, restored in 4.7) ------------------------------

/** Mock palette for the preview card (pink / purple / blue, like Moe's image). */
private val MockMusicPalette = listOf(Color(0xFFE65A9A), Color(0xFF8A5CFF), Color(0xFF3B6BFF))

/** Pushes a colour toward vivid: [k] 0 = as is, 1 = fully saturated and bright. */
private fun vivid(c: Color, k: Float): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.RGBToHSV(
        (c.red * 255f).roundToInt(), (c.green * 255f).roundToInt(), (c.blue * 255f).roundToInt(), hsv
    )
    val kk = k.coerceIn(0f, 1f)
    hsv[1] = hsv[1] + (max(hsv[1], 0.92f) - hsv[1]) * kk
    hsv[2] = hsv[2] + (max(hsv[2], 0.95f) - hsv[2]) * kk
    return Color(android.graphics.Color.HSVToColor(hsv))
}

/** Rotates the hue of [c] by [deg] (fills a palette that has fewer than 3 colours). */
private fun hueShift(c: Color, deg: Float): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.RGBToHSV(
        (c.red * 255f).roundToInt(), (c.green * 255f).roundToInt(), (c.blue * 255f).roundToInt(), hsv
    )
    hsv[0] = (hsv[0] + deg + 360f) % 360f
    return Color(android.graphics.Color.HSVToColor(hsv))
}

/** Three glow colours from the art palette (or the accent), pushed toward vivid by [colourfulness]. */
private fun musicColours(media: IslandMediaInfo?, colourfulness: Float): List<Color> {
    val base = when {
        media == null -> MockMusicPalette
        media.palette.isNotEmpty() -> media.palette
        else -> listOf(media.accent ?: IslandSpec.MusicGreen)
    }
    val three = when (base.size) {
        1 -> listOf(base[0], hueShift(base[0], 38f), hueShift(base[0], -42f))
        2 -> listOf(base[0], base[1], hueShift(base[0], 40f))
        else -> base.take(3)
    }
    return three.map { vivid(it, colourfulness) }
}

/** Holds card-origin coordinates without recomposing (read in draw / effects only). */
private class CardOrigin {
    var x = 0f
    var y = 0f
}

/**
 * Liquid light for "Classic Glow" (AGSL, Android 13+): two album colours flowing like lit water in the
 * lower part of the black card, a soft moving surface line, faint caustics. Premultiplied output, drawn
 * with BlendMode.Plus so it only ever ADDS light (the card stays black, text stays crisp on top).
 */
private const val LIQUID_AGSL = """
uniform float2 uSize;
uniform float uTime;
uniform float uStrength;
uniform float uPulse;
uniform half4 uC1;
uniform half4 uC2;

half4 main(float2 fc) {
    float2 uv = fc / uSize;
    float aspect = uSize.x / max(uSize.y, 1.0);
    float2 p = float2(uv.x * aspect, uv.y) * 2.6;
    float t = uTime;
    // Two passes of domain warping = slow liquid flow.
    float2 q = p;
    q += 0.42 * float2(sin(q.y * 1.55 + t * 0.71), cos(q.x * 1.25 - t * 0.63));
    q += 0.26 * float2(sin(q.y * 2.70 - t * 0.83), cos(q.x * 2.10 + t * 0.77));
    float flow = sin(q.x * 1.4 + t * 0.52) * cos(q.y * 1.7 - t * 0.44);
    // Caustics: thin bright ridges where two wave fields cross.
    float c1 = pow(1.0 - abs(sin(q.x * 2.1 + q.y * 1.3 + t * 0.66)), 7.0);
    float c2 = pow(1.0 - abs(sin(-q.x * 1.6 + q.y * 2.4 - t * 0.58)), 9.0);
    float caust = c1 * 0.55 + c2 * 0.45;
    // Water surface: a gently moving line; light lives below it, densest at the bottom.
    float surface = 0.40 + 0.035 * sin(uv.x * 5.5 + t * 0.9) + 0.022 * sin(uv.x * 11.0 - t * 1.3) + 0.03 * uPulse;
    float body = smoothstep(surface - 0.16, surface + 0.34, uv.y);
    float dd = (uv.y - surface) * 18.0;
    float rim = exp(-dd * dd) * 0.35;
    half3 col = mix(uC1.rgb, uC2.rgb, half(0.5 + 0.5 * flow));
    float a = body * (0.50 + 0.30 * (0.5 + 0.5 * flow) + 0.35 * caust) + rim * body;
    a *= uStrength * (0.86 + 0.22 * uPulse);
    half3 light = col + half3(caust * 0.30 * body);
    return half4(light * half(a), half(a));
}
"""

/**
 * "Classic Glow" light: luminous album colours moving slowly like water in the lower part of the black
 * card, breathing with a soft pseudo-rhythm while the song plays (no audio capture). [motion] 0 = still.
 * Time only advances while playing, so the water calms and stops when the song is paused.
 */
@Composable
private fun LiquidGlow(c1: Color, c2: Color, strength: Float, motion: Float, playing: Boolean) {
    val running = playing && motion > 0.01f
    val frame = rememberFrameClock(running = running)
    // Accumulated "water time" (s), advanced by frame deltas scaled by Motion; never jumps on resume.
    val acc = remember { floatArrayOf(7.3f) }
    val lastMs = remember { longArrayOf(0L) }
    val pulseA = remember { Animatable(if (playing) 1f else 0f) }
    LaunchedEffect(playing) { pulseA.animateTo(if (playing) 1f else 0f, tween(900)) }
    val shader = remember {
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            try { android.graphics.RuntimeShader(LIQUID_AGSL) } catch (_: Exception) { null }
        } else null
    }
    val brush = remember(shader) { shader?.let { ShaderBrush(it) } }
    Canvas(Modifier.fillMaxSize()) {
        val now = frame.value
        val last = lastMs[0]
        if (running && last > 0L) {
            val dt = ((now - last).coerceIn(0L, 64L)) / 1000f
            acc[0] += dt * (0.25f + 0.95f * motion)
        }
        lastMs[0] = now
        val t = acc[0]
        // Pseudo-rhythm: slow breath (~4.2 s) + a faint beat (~2 Hz), faded out when paused.
        val breath = 0.5f + 0.5f * sin(t * 1.5f)
        val beatPhase = (t * 2.0f) % 1f
        val beat = (1f - beatPhase) * (1f - beatPhase) * (1f - beatPhase)
        val pulse = (0.65f * breath + 0.35f * beat * motion) * pulseA.value
        val s = strength.coerceIn(0f, 1f)
        if (shader != null && brush != null) {
            shader.setFloatUniform("uSize", size.width, size.height)
            shader.setFloatUniform("uTime", t)
            shader.setFloatUniform("uStrength", 0.25f + 0.95f * s)
            shader.setFloatUniform("uPulse", pulse)
            shader.setFloatUniform("uC1", c1.red, c1.green, c1.blue, 1f)
            shader.setFloatUniform("uC2", c2.red, c2.green, c2.blue, 1f)
            drawRect(brush, blendMode = BlendMode.Plus)
        } else {
            // Fallback (no AGSL): two drifting radial lights at the bottom.
            val w = size.width
            val h = size.height
            val a = (0.25f + 0.55f * s) * (0.85f + 0.2f * pulse)
            listOf(
                c1 to Offset(w * (0.30f + 0.12f * sin(t * 0.7f)), h * (0.95f + 0.04f * sin(t * 0.5f))),
                c2 to Offset(w * (0.72f + 0.12f * sin(t * 0.6f + 2f)), h * (1.0f + 0.04f * sin(t * 0.8f + 1f)))
            ).forEach { (col, c) ->
                val r = w * 0.55f
                drawCircle(
                    Brush.radialGradient(0f to col.copy(alpha = a), 1f to Color.Transparent, center = c, radius = r),
                    radius = r, center = c, blendMode = BlendMode.Plus
                )
            }
        }
    }
}

private data class TrackFace(
    val title: String,
    val artist: String,
    val art: androidx.compose.ui.graphics.ImageBitmap?
)

/**
 * Reference image geometry, in the image's own pixels (card = 705 x 305 without the songs row, top-left
 * of the card = 0,0). Horizontal positions scale with the card width, vertical anchors with the card's
 * base height, sizes with the smaller of the two scales (so nothing overlaps at an odd Layout size).
 */
private object Exact {
    const val W = 705f
    const val H = 305f
    // header
    const val ART_X = 34f; const val ART_CY = 79.5f; const val ART = 93f; const val ART_R = 15f
    const val TEXT_X = 142f; const val TEXT_CY = 81.5f
    const val TITLE = 35f; const val ARTIST = 29.5f; const val TEXT_GAP = 8f
    const val ICON_X = 622f; const val ICON_CY = 59.5f; const val ICON = 48f
    // progress row
    const val BAR_CY = 158f; const val BAR_X0 = 101f; const val BAR_X1 = 601f; const val BAR_T = 7f
    const val TIME = 20f; const val TIME_L = 35f; const val TIME_R = 666f
    // controls row
    const val CTRL_CY = 231f
    const val OUT_CX = 77.5f; const val PREV_CX = 216.5f; const val PLAY_CX = 350f; const val NEXT_CX = 483.5f; const val ADD_CX = 624.5f
    const val PLAY = 89f
}

private val ExactPlayWhite = Color(0xFFEFF1F7)
private val ExactGlyphDark = Color(0xFF121214)
private val ExactFillStart = Color(0xFFE5BFE6) // pinkish white at the start of the progress fill
private val ExactHalo = Color(0xFFF07DB8)      // soft pink glow behind the fill head

/** "Exact": a copy of Moe's reference image. Motion = only the glow at the bar head and a track crossfade. */
@Composable
private fun ExactMusicContent(media: IslandMediaInfo?, mockElapsedSeconds: Int) {
    val density = LocalDensity.current
    val look by IslandController.look.collectAsState()
    val mockQueue = LocalMockMusicQueue.current
    val playing = media?.playing ?: true
    val clock = rememberFrameClock(running = playing)
    val d = density.density
    val cornerPx = LocalContentRadius.current

    // ---- album colours (4.7: the base card is a little tinted by the cover; extras push it further) ----
    val glow = look.musicGlow.coerceIn(0f, 1f)
    val target = musicColours(media, look.musicColour)
    val c0 by animateColorAsState(target[0], tween(700), label = "ec0")
    val c1 by animateColorAsState(target[1], tween(700), label = "ec1")
    val c2 by animateColorAsState(target[2], tween(700), label = "ec2")
    val origin = remember { CardOrigin() }

    // ---- optional: diffuse light under the finger ----
    val touch by IslandController.cardTouch.collectAsState()
    val lx = remember { Animatable(0f) }
    val ly = remember { Animatable(0f) }
    val la = remember { Animatable(0f) }
    LaunchedEffect(touch, look.musicDiffuse) {
        val t = touch
        if (!look.musicDiffuse || t == null) {
            la.animateTo(0f, tween(300)); return@LaunchedEffect
        }
        val x = t.x - origin.x
        val y = t.y - origin.y
        if (t.down) {
            if (la.value < 0.05f) { lx.snapTo(x); ly.snapTo(y) }
            coroutineScope {
                launch { lx.animateTo(x, spring(dampingRatio = 0.8f, stiffness = 900f)) }
                launch { ly.animateTo(y, spring(dampingRatio = 0.8f, stiffness = 900f)) }
                launch { la.animateTo(1f, tween(180)) }
            }
        } else {
            delay(380) // lingers briefly under the pressed button
            la.animateTo(0f, tween(650))
        }
    }

    // ---- optional: ripple from a tapped control ----
    val ripple by IslandController.ripple.collectAsState()
    val rp = remember { Animatable(1f) }
    val rippleAt = remember { CardOrigin() }
    LaunchedEffect(ripple?.seq) {
        val r = ripple ?: return@LaunchedEffect
        if (!look.musicRipple) return@LaunchedEffect
        rippleAt.x = r.x - origin.x
        rippleAt.y = r.y - origin.y
        rp.snapTo(0f)
        rp.animateTo(1f, tween(720, easing = FastOutSlowInEasing))
    }

    // ---- "+" <-> check: the song is already in the library ----
    val mockLiked by IslandController.mockLiked.collectAsState()
    val liked = if (media != null) media.liked == true else mockLiked
    val likeP by animateFloatAsState(
        if (liked) 1f else 0f, spring(dampingRatio = 0.62f, stiffness = 420f), label = "likeP"
    )

    // ---- position, scrub, seek hold ----
    val positionMs by produceState(initialValue = media?.currentPositionMs() ?: 0L, media) {
        val m = media ?: return@produceState
        value = m.currentPositionMs()
        while (m.playing) {
            delay(250)
            value = m.currentPositionMs(SystemClock.elapsedRealtime())
        }
    }
    val scrub by IslandController.scrub.collectAsState()
    val seekHold by IslandController.seekHold.collectAsState()
    val totalMs = if (media != null) media.durationMs else 178_000L
    // Mock card: starts at 0:49 of 2:58 like the image, then ticks with the preview clock.
    val mockS = if (totalMs > 0L) ((10 + mockElapsedSeconds) % (totalMs / 1000L).toInt().coerceAtLeast(1)) else 0
    fun heldFraction(): Float? {
        val h = seekHold ?: return null
        val now = SystemClock.elapsedRealtime()
        if (now - h.atUptime > 3000L) return null
        if (media != null && media.positionUpdateRealtimeMs >= h.atUptime) return null
        return h.fraction
    }
    /** Progress 0..1 right now (called in draw, so the head glow moves smoothly). */
    fun liveFraction(): Float {
        scrub?.let { return it }
        heldFraction()?.let { return it }
        if (totalMs <= 0L) return 0f
        val pos = if (media != null) media.currentPositionMs(SystemClock.elapsedRealtime()) else mockS * 1000L
        return (pos.toFloat() / totalMs).coerceIn(0f, 1f)
    }
    val shownElapsedS: Int = when {
        scrub != null -> ((scrub ?: 0f) * totalMs / 1000L).toInt()
        media != null -> (heldFraction()?.let { (it * totalMs).toLong() } ?: positionMs).div(1000L).toInt()
        else -> mockS
    }
    val totalS = (totalMs / 1000L).toInt()

    // Plain white knob, only while dragging.
    val knob = remember { Animatable(0f) }
    LaunchedEffect(scrub != null) {
        if (scrub != null) knob.animateTo(1f, tween(120)) else knob.animateTo(0f, tween(220))
    }

    // ---- track change: soft crossfade (blur out -> swap -> blur in) ----
    val face = TrackFace(media?.title ?: "Cruel Summer", media?.artist ?: "Taylor Swift", media?.art)
    var shownFace by remember { mutableStateOf(face) }
    val faceFade = remember { Animatable(0f) }
    LaunchedEffect(face.title, face.artist, face.art) {
        if (shownFace == face) return@LaunchedEffect
        if (look.musicTrackBlur && shownFace.title != face.title) {
            faceFade.animateTo(1f, tween(170, easing = LinearEasing))
            shownFace = face
            faceFade.animateTo(0f, tween(300, easing = FastOutSlowInEasing))
        } else {
            shownFace = face
        }
    }

    // ---- queue (next 4 songs) ----
    val queue: List<IslandQueueItem> = when {
        !look.musicQueue -> emptyList()
        media != null -> media.queue
        mockQueue -> MockQueue
        else -> emptyList()
    }
    // Slot -> (queue id, bounds): keyed by slot, so two entries with the same id never share a box.
    val queueRects = remember { HashMap<Int, Pair<Long, androidx.compose.ui.geometry.Rect>>() }
    DisposableEffect(queue.map { it.key }) {
        queueRects.keys.retainAll(queue.indices.toSet())
        IslandController.setQueueRects(queueRects)
        onDispose { IslandController.setQueueRects(emptyMap()) }
    }
    DisposableEffect(Unit) {
        onDispose {
            IslandController.setSeekRect(null)
            IslandController.clearButtonRect(IslandButton.LIKE)
            IslandController.clearButtonRect(IslandButton.OUTPUT)
        }
    }

    val canLike = media == null || media.likeAction != null
    val canSeek = media == null || media.canSeek
    val touchPad = with(density) { 8.dp.toPx() }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned {
                val b = it.boundsInWindow()
                origin.x = b.left
                origin.y = b.top
            }
    ) {
        val wPx = constraints.maxWidth.toFloat()
        val hPx = constraints.maxHeight.toFloat()
        val showQueue = queue.isNotEmpty()
        val queueRowPx = if (showQueue) IslandLayout.queueRowHeightPx(wPx, density.density) else 0f
        val baseHPx = (hPx - queueRowPx).coerceAtLeast(1f)
        val sx = wPx / Exact.W
        val sy = baseHPx / Exact.H
        val sc = min(sx, sy).coerceAtLeast(0.01f)
        fun xOf(v: Float) = v * sx
        fun yOf(v: Float) = v * sy
        fun dpOf(px: Float): Dp = with(density) { px.toDp() }
        fun spOf(px: Float): TextUnit = with(density) { px.toSp() }
        fun Modifier.at(xPx: Float, yPx: Float) = this.offset { IntOffset(xPx.roundToInt(), yPx.roundToInt()) }

        // 4.7 base: a light wash of the cover colours (stronger toward the bottom), always on.
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val k = 0.55f + 0.6f * glow
            drawRect(Brush.verticalGradient(0.35f to Color.Transparent, 1f to c0.copy(alpha = 0.22f * k)))
            listOf(Triple(c0, Offset(w * 0.08f, h * 1.02f), 0.70f), Triple(c1, Offset(w * 0.95f, h * 0.92f), 0.62f)).forEach { (col, c, rr) ->
                val r = max(w, h) * rr
                drawCircle(
                    Brush.radialGradient(0f to col.copy(alpha = 0.26f * k), 1f to Color.Transparent, center = c, radius = r),
                    radius = r, center = c
                )
            }
            // Optional aurora: drifting colour blobs (restored from 4.5).
            if (look.musicAmbient) {
                val t = clock.value / 1000f
                val a = 0.30f + 0.45f * glow
                listOf(
                    Triple(c0, Offset(w * (0.22f + 0.10f * sin(t * 0.31f)), h * (0.86f + 0.06f * sin(t * 0.43f))), 0.78f),
                    Triple(c1, Offset(w * (0.78f + 0.09f * sin(t * 0.27f + 1.7f)), h * (0.74f + 0.08f * sin(t * 0.36f + 0.6f))), 0.70f),
                    Triple(c2, Offset(w * (0.50f + 0.16f * sin(t * 0.21f + 3.1f)), h * (1.02f + 0.05f * sin(t * 0.33f + 2.2f))), 0.66f)
                ).forEach { (col, c, rr) ->
                    val r = max(w, h) * rr
                    drawCircle(
                        Brush.radialGradient(
                            0f to col.copy(alpha = a), 0.45f to col.copy(alpha = a * 0.45f), 1f to Color.Transparent,
                            center = c, radius = r
                        ),
                        radius = r, center = c
                    )
                }
                drawRect(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.55f), 0.42f to Color.Black.copy(alpha = 0.25f), 0.75f to Color.Transparent,
                        endY = h
                    )
                )
            }
        }

        // Glass shading over the card's blur: darker top-left, the wallpaper shows more toward the bottom.
        Canvas(Modifier.fillMaxSize()) {
            drawRect(
                Brush.linearGradient(
                    0f to Color.Black.copy(alpha = 0.42f),
                    0.55f to Color.Black.copy(alpha = 0.18f),
                    1f to Color.Transparent,
                    start = Offset.Zero,
                    end = Offset(size.width, size.height)
                )
            )
        }

        // Optional: soft colour rim INSIDE the card edge, diffuse finger light, button ripple.
        Canvas(Modifier.fillMaxSize()) {
            if (look.musicRim) {
                val rimA = 0.22f + 0.4f * glow
                val brush = Brush.sweepGradient(listOf(c0, c1, c2, c0), center = Offset(size.width / 2f, size.height / 2f))
                for (i in 0 until 3) {
                    val inset = (1f + i * 2.5f) * d
                    val sw = (2f + i * 2.5f) * d
                    val cr = (cornerPx - inset).coerceAtLeast(0f)
                    drawRoundRect(
                        brush = brush,
                        topLeft = Offset(inset, inset),
                        size = Size(size.width - 2 * inset, size.height - 2 * inset),
                        cornerRadius = CornerRadius(cr, cr),
                        style = Stroke(width = sw),
                        alpha = rimA * (0.55f - i * 0.16f)
                    )
                }
            }
            val a = la.value
            if (a > 0.01f) {
                val c = Offset(lx.value, ly.value)
                val r = 70f * d
                val col = lerp(Color.White, c0, 0.55f)
                drawCircle(
                    Brush.radialGradient(0f to col.copy(alpha = (0.35f + 0.3f * glow) * a), 1f to Color.Transparent, center = c, radius = r),
                    radius = r, center = c
                )
            }
            val p = rp.value
            if (look.musicRipple && p < 1f) {
                val c = Offset(rippleAt.x, rippleAt.y)
                val r = (18f + 60f * p) * d
                val fade = 1f - p
                drawCircle(
                    color = lerp(Color.White, c1, 0.45f).copy(alpha = (0.55f + 0.35f * glow) * fade),
                    radius = r, center = c,
                    style = Stroke(width = (3f * fade + 0.8f) * d)
                )
                drawCircle(
                    Brush.radialGradient(0f to c0.copy(alpha = 0.35f * glow * fade), 1f to Color.Transparent, center = c, radius = r),
                    radius = r, center = c
                )
            }
        }

        val faceLayer = Modifier.graphicsLayer {
            val b = faceFade.value
            alpha = 1f - 0.85f * b
            val px = 12f * density.density * b
            renderEffect = if (px > 0.5f) BlurEffect(px, px, TileMode.Decal) else null
        }

        // ---- header: art, title + artist, app circle ----
        val artPx = Exact.ART * sc
        Box(
            Modifier
                .at(xOf(Exact.ART_X), yOf(Exact.ART_CY) - artPx / 2f)
                .then(faceLayer)
                .drawBehind {
                    // Soft cover-colour glow behind the art (inside the card).
                    val r = size.minDimension * 0.95f
                    drawCircle(
                        Brush.radialGradient(0f to c0.copy(alpha = 0.16f + 0.34f * glow), 1f to Color.Transparent, center = center, radius = r),
                        radius = r, center = center
                    )
                }
        ) { AlbumArt(shownFace.art, sizeDp = dpOf(artPx).value, radiusDp = dpOf(Exact.ART_R * sc).value) }

        val iconPx = Exact.ICON * sc
        val textLeft = xOf(Exact.TEXT_X)
        val textRight = xOf(Exact.ICON_X) - 12f * sc
        val textBoxH = 120f * sc
        Box(
            Modifier
                .at(textLeft, yOf(Exact.TEXT_CY) - textBoxH / 2f)
                .size(dpOf((textRight - textLeft).coerceAtLeast(1f)), dpOf(textBoxH))
                .then(faceLayer),
            contentAlignment = Alignment.CenterStart
        ) {
            Column {
                Text(
                    text = shownFace.title,
                    color = Color.White,
                    fontSize = spOf(Exact.TITLE * sc),
                    lineHeight = spOf(Exact.TITLE * sc * 1.18f),
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(dpOf(Exact.TEXT_GAP * sc)))
                Text(
                    text = shownFace.artist,
                    color = Color.White.copy(alpha = 0.82f),
                    fontSize = spOf(Exact.ARTIST * sc),
                    lineHeight = spOf(Exact.ARTIST * sc * 1.18f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Box(
            Modifier
                .at(xOf(Exact.ICON_X), yOf(Exact.ICON_CY) - iconPx / 2f)
                .size(dpOf(iconPx))
                .clip(CircleShape)
                .background(if (media?.appGlyph == null && media?.appIcon != null) Color.Transparent else Color.White),
            contentAlignment = Alignment.Center
        ) {
            val glyph = media?.appGlyph
            val icon = media?.appIcon
            when {
                glyph != null -> Image(
                    bitmap = glyph, contentDescription = null,
                    colorFilter = ColorFilter.tint(ExactGlyphDark),
                    modifier = Modifier.fillMaxSize()
                )
                icon != null -> Image(bitmap = icon, contentDescription = null, modifier = Modifier.fillMaxSize())
                else -> Icon(Icons.Rounded.MusicNote, null, tint = ExactGlyphDark, modifier = Modifier.size(dpOf(iconPx * 0.55f)))
            }
        }

        // ---- progress row ----
        val timeBoxH = 34f * sc
        val barCy = yOf(Exact.BAR_CY)
        Box(
            Modifier.at(xOf(Exact.TIME_L), barCy - timeBoxH / 2f).size(dpOf(xOf(Exact.BAR_X0 - Exact.TIME_L) - 4f * sc), dpOf(timeBoxH)),
            contentAlignment = Alignment.CenterStart
        ) {
            Text(
                exactClock(shownElapsedS.coerceAtLeast(0)), color = Color.White.copy(alpha = 0.9f),
                fontSize = spOf(Exact.TIME * sc), fontWeight = FontWeight.Medium, style = DigitsStyle, maxLines = 1
            )
        }
        val totalBoxW = xOf(Exact.TIME_R - Exact.BAR_X1) - 4f * sc
        Box(
            Modifier.at(xOf(Exact.TIME_R) - totalBoxW, barCy - timeBoxH / 2f).size(dpOf(totalBoxW), dpOf(timeBoxH)),
            contentAlignment = Alignment.CenterEnd
        ) {
            Text(
                if (totalS > 0) exactClock(totalS) else "--:--", color = Color.White.copy(alpha = 0.9f),
                fontSize = spOf(Exact.TIME * sc), fontWeight = FontWeight.Medium, style = DigitsStyle, maxLines = 1
            )
        }
        val barW = xOf(Exact.BAR_X1 - Exact.BAR_X0)
        val barBoxH = 30f * sc
        Canvas(
            Modifier
                .at(xOf(Exact.BAR_X0), barCy - barBoxH / 2f)
                .size(dpOf(barW), dpOf(barBoxH))
                .onGloballyPositioned {
                    if (canSeek) IslandController.setSeekRect(it.boundsInWindow()) else IslandController.setSeekRect(null)
                }
        ) {
            clock.value // redraw every frame while playing
            val f = liveFraction()
            val y = size.height / 2f
            val th = Exact.BAR_T * sc
            val x = size.width * f
            drawLine(Color.White.copy(alpha = 0.22f), Offset(0f, y), Offset(size.width, y), th, StrokeCap.Round)
            if (x > 0.5f) {
                // Soft pink halo trailing the head (as in the image), faded in over the first few px.
                val haloA = (x / (60f * sc)).coerceIn(0f, 1f)
                val hc = Offset((x - 45f * sc).coerceAtLeast(0f), y)
                scale(scaleX = 1f, scaleY = 0.22f, pivot = hc) {
                    val r = 62f * sc
                    drawCircle(
                        Brush.radialGradient(
                            0f to lerp(ExactHalo, c0, 0.45f).copy(alpha = 0.7f * haloA),
                            1f to Color.Transparent,
                            center = hc, radius = r
                        ),
                        radius = r, center = hc
                    )
                }
                drawLine(
                    Brush.horizontalGradient(listOf(ExactFillStart, Color.White), startX = 0f, endX = x.coerceAtLeast(1f)),
                    Offset(0f, y), Offset(x, y), th * 1.08f, StrokeCap.Round
                )
                // Bright core at the head.
                val cc = Offset((x - 8f * sc).coerceAtLeast(0f), y)
                scale(scaleX = 1f, scaleY = 0.34f, pivot = cc) {
                    val r = 22f * sc
                    drawCircle(
                        Brush.radialGradient(
                            0f to Color.White.copy(alpha = 0.85f * haloA),
                            1f to Color.Transparent,
                            center = cc, radius = r
                        ),
                        radius = r, center = cc
                    )
                }
            }
            if (look.musicChase && x > 0.5f) {
                // Optional comet + bloom (restored from 4.5).
                val ca = 1f - knob.value
                val fill = Brush.horizontalGradient(listOf(c1, c0, lerp(c0, Color.White, 0.35f)), endX = x.coerceAtLeast(1f))
                drawLine(fill, Offset(0f, y), Offset(x, y), th * 3.2f, StrokeCap.Round, alpha = 0.16f * glow)
                drawLine(fill, Offset(0f, y), Offset(x, y), th * 1.9f, StrokeCap.Round, alpha = 0.30f * glow)
                val tail = 46f * d
                drawLine(
                    Brush.horizontalGradient(
                        0f to Color.Transparent, 1f to lerp(c0, Color.White, 0.5f).copy(alpha = 0.9f * ca),
                        startX = x - tail, endX = x
                    ),
                    Offset((x - tail).coerceAtLeast(0f), y), Offset(x, y), th * 1.3f, StrokeCap.Round
                )
                val r = (10f + 6f * glow) * d
                drawCircle(
                    Brush.radialGradient(
                        0f to Color.White.copy(alpha = 0.95f * ca),
                        0.25f to lerp(c0, Color.White, 0.3f).copy(alpha = 0.75f * ca),
                        1f to Color.Transparent,
                        center = Offset(x, y), radius = r
                    ),
                    radius = r, center = Offset(x, y)
                )
            }
            val kv = knob.value
            if (kv > 0.01f && look.musicChase) {
                val hr = 22f * d
                drawCircle(
                    Brush.radialGradient(
                        0f to Color.White.copy(alpha = 0.55f * kv),
                        0.4f to lerp(Color.White, c0, 0.5f).copy(alpha = 0.3f * kv),
                        1f to Color.Transparent,
                        center = Offset(x, y), radius = hr
                    ),
                    radius = hr, center = Offset(x, y)
                )
            }
            if (kv > 0.01f) drawCircle(Color.White.copy(alpha = kv), radius = 9f * sc, center = Offset(x, y))
        }

        // ---- controls row ----
        val cy = yOf(Exact.CTRL_CY)
        val ctrlBox = 60f * sc
        fun Modifier.ctrlAt(cxImg: Float, boxPx: Float = ctrlBox) =
            this.at(xOf(cxImg) - boxPx / 2f, cy - boxPx / 2f).size(dpOf(boxPx))

        Canvas(Modifier.ctrlAt(Exact.OUT_CX).reportButton(IslandButton.OUTPUT, touchPad)) {
            drawOutputDevice(center, sc)
        }
        Canvas(Modifier.ctrlAt(Exact.PREV_CX).reportButton(IslandButton.PREV, touchPad)) {
            drawSkip(center, sc, next = false)
        }
        val playPx = Exact.PLAY * sc
        Box(
            Modifier
                .ctrlAt(Exact.PLAY_CX, playPx)
                .drawBehind {
                    if (look.musicAmbient) {
                        val r = size.minDimension * 0.85f
                        drawCircle(
                            Brush.radialGradient(0f to lerp(Color.White, c0, 0.4f).copy(alpha = 0.35f * glow), 1f to Color.Transparent, center = center, radius = r),
                            radius = r, center = center
                        )
                    }
                }
                .clip(CircleShape)
                .background(ExactPlayWhite)
                .reportButton(IslandButton.PLAY_PAUSE, touchPad)
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val c = center
                val glyph = ExactGlyphDark.copy(alpha = 0.45f)
                if (playing) {
                    val bw = 7f * sc
                    val bh = 32f * sc
                    for (dx in listOf(-10f * sc, 10f * sc)) {
                        drawLine(glyph, Offset(c.x + dx, c.y - bh / 2f + bw / 2f), Offset(c.x + dx, c.y + bh / 2f - bw / 2f), bw, StrokeCap.Round)
                    }
                } else {
                    val p = Path().apply {
                        moveTo(c.x - 10f * sc, c.y - 15f * sc)
                        lineTo(c.x + 15f * sc, c.y)
                        lineTo(c.x - 10f * sc, c.y + 15f * sc)
                        close()
                    }
                    drawPath(p, glyph)
                    drawPath(p, glyph, style = Stroke(width = 4f * sc, join = StrokeJoin.Round))
                }
            }
        }
        Canvas(Modifier.ctrlAt(Exact.NEXT_CX).reportButton(IslandButton.NEXT, touchPad)) {
            drawSkip(center, sc, next = true)
        }
        if (canLike) {
            Canvas(Modifier.ctrlAt(Exact.ADD_CX).reportButton(IslandButton.LIKE, touchPad)) {
                val c = center
                val sw = 4f * sc
                val p = likeP
                val pc = p.coerceIn(0f, 1f)
                // Circle: outlined (as in the image); fills softly white when the song is in the library.
                if (pc > 0.01f) drawCircle(Color.White.copy(alpha = 0.20f * pc), radius = 22f * sc, center = c)
                drawCircle(Color.White, radius = 22f * sc * (1f + 0.06f * sin(PI.toFloat() * pc)), center = c, style = Stroke(sw))
                // "+" turns and shrinks away...
                if (pc < 0.99f) {
                    val a = 12f * sc * (1f - pc)
                    rotate(90f * pc, c) {
                        drawLine(Color.White.copy(alpha = 1f - pc), Offset(c.x - a, c.y), Offset(c.x + a, c.y), sw, StrokeCap.Round)
                        drawLine(Color.White.copy(alpha = 1f - pc), Offset(c.x, c.y - a), Offset(c.x, c.y + a), sw, StrokeCap.Round)
                    }
                }
                // ...while the check draws itself in (short stroke, then the long one; overshoot allowed by p).
                if (p > 0.01f) {
                    val a0 = Offset(c.x - 10f * sc, c.y + 0.5f * sc)
                    val a1 = Offset(c.x - 3f * sc, c.y + 7.5f * sc)
                    val a2 = Offset(c.x + 11f * sc, c.y - 7f * sc)
                    val l1 = (a1 - a0).getDistance()
                    val l2 = (a2 - a1).getDistance()
                    val drawn = (l1 + l2) * pc
                    val e1 = if (drawn < l1) a0 + (a1 - a0) * (drawn / l1) else a1
                    drawLine(Color.White, a0, e1, sw, StrokeCap.Round)
                    if (drawn > l1) {
                        val f = ((drawn - l1) / l2).coerceIn(0f, 1f)
                        drawLine(Color.White, a1, a1 + (a2 - a1) * f, sw, StrokeCap.Round)
                    }
                }
            }
        } else {
            DisposableEffect(Unit) {
                IslandController.clearButtonRect(IslandButton.LIKE)
                onDispose { }
            }
        }

        // ---- next 4 songs ----
        if (showQueue) {
            val thumbPx = IslandLayout.queueThumbPx(wPx, density.density)
            val pad = wPx * IslandLayout.EXACT_QUEUE_PAD
            val gap = wPx * IslandLayout.EXACT_QUEUE_GAP
            val radius = dpOf(thumbPx * 19f / 139f)
            queue.take(4).forEachIndexed { i, item ->
                key(item.key) {
                Box(
                    Modifier
                        .at(pad + i * (thumbPx + gap), baseHPx)
                        .size(dpOf(thumbPx))
                        .clip(RoundedCornerShape(radius))
                        .onGloballyPositioned {
                            queueRects[i] = item.id to it.boundsInWindow()
                            IslandController.setQueueRects(queueRects)
                        }
                ) {
                    val art = item.art
                    if (art != null) {
                        Image(art, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    } else {
                        val mockIdx = MockQueue.indexOfFirst { it.id == item.id }
                        Box(
                            Modifier.fillMaxSize().background(
                                if (mockIdx >= 0) MockQueueColors[mockIdx] else Color(0xFF2C2C2E)
                            ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (mockIdx < 0) {
                                Icon(
                                    Icons.Rounded.MusicNote, null, tint = Color.White.copy(alpha = 0.6f),
                                    modifier = Modifier.size(dpOf(thumbPx * 0.4f))
                                )
                            }
                        }
                    }
                }
                }
            }
        }
    }
}

/** Time as in the image: two-digit minutes ("00:49", "02:58"); hours when needed. */
private fun exactClock(totalSeconds: Int): String {
    val h = totalSeconds / 3600
    val m = (totalSeconds / 60) % 60
    val sec = totalSeconds % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%02d:%02d".format(m, sec)
}

/** Output-device mark from the image: a phone outline with a foot, and a speaker (small dot + ring). */
private fun DrawScope.drawOutputDevice(c: Offset, s: Float) {
    val w = Color.White
    val sw = 4.2f * s
    fun p(x: Float, y: Float) = Offset(c.x + x * s, c.y + y * s)
    // phone / screen: open on the right where the speaker overlaps it
    val phone = Path().apply {
        moveTo(c.x - 9.5f * s, c.y - 21.5f * s)
        lineTo(c.x - 18f * s, c.y - 21.5f * s)
        quadraticTo(c.x - 21.5f * s, c.y - 21.5f * s, c.x - 21.5f * s, c.y - 18f * s)
        lineTo(c.x - 21.5f * s, c.y + 7f * s)
        quadraticTo(c.x - 21.5f * s, c.y + 10.5f * s, c.x - 18f * s, c.y + 10.5f * s)
        lineTo(c.x - 7.5f * s, c.y + 10.5f * s)
    }
    drawPath(phone, w, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawLine(w, p(-15.5f, 20f), p(-8.5f, 20f), 3.4f * s, StrokeCap.Round)
    // speaker
    drawRoundRect(
        w, topLeft = p(-2.5f, -20f), size = Size(24f * s, 40f * s),
        cornerRadius = CornerRadius(5f * s, 5f * s), style = Stroke(sw)
    )
    drawCircle(w, radius = 3.6f * s, center = p(9.5f, -10.5f))
    drawCircle(w, radius = 6.4f * s, center = p(9.5f, 8f), style = Stroke(3.6f * s))
}

/** Previous / next mark from the image: a rounded bar and a filled rounded triangle. */
private fun DrawScope.drawSkip(c: Offset, s: Float, next: Boolean) {
    val w = Color.White
    val dir = if (next) -1f else 1f // drawn for "previous", mirrored for "next"
    fun x(v: Float) = c.x + dir * v * s
    drawLine(w, Offset(x(-12.5f), c.y - 13f * s), Offset(x(-12.5f), c.y + 12f * s), 6f * s, StrokeCap.Round)
    val tri = Path().apply {
        moveTo(x(-6.5f), c.y - 0.5f * s)
        lineTo(x(13.5f), c.y - 14.5f * s)
        lineTo(x(13.5f), c.y + 13.5f * s)
        close()
    }
    drawPath(tri, w)
    drawPath(tri, w, style = Stroke(width = 3.2f * s, join = StrokeJoin.Round))
}

/** Mock next-songs row for the "Music (with queue)" preview (solid-colour placeholders). */
private val MockQueue = listOf(
    IslandQueueItem(-101L, "Mock 1", null),
    IslandQueueItem(-102L, "Mock 2", null),
    IslandQueueItem(-103L, "Mock 3", null),
    IslandQueueItem(-104L, "Mock 4", null)
)

private val MockQueueColors = listOf(
    Color(0xFFE8552E),
    Color(0xFF4FC3D9),
    Color(0xFFA996E8),
    Color(0xFF6FA8DC)
)

// ---- Second-activity bubble ------------------------------------------------------------------

/** Content of the black circle left of the pill. */
/**
 * What the second-activity circle shows: the SAME animated icons as the pills / cards, scaled to the
 * circle (so a bigger bubble from Layout gets bigger icons): album art, green phone (pulsing when
 * ringing), draining hourglass inside a depleting ring, ticking stopwatch, live recorder waveform.
 */
@Composable
private fun BubbleContent(b: IslandBubble, media: IslandMediaInfo?, mockSeconds: Int) {
    val live = b.live
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val s = minOf(maxWidth, maxHeight).let { if (it.value <= 0f) 32.dp else it }
        when (b.kind) {
            BubbleKind.MUSIC -> {
                val art = media?.art
                if (art != null) {
                    Image(
                        bitmap = art,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().padding(s * 0.09f).clip(CircleShape)
                    )
                } else {
                    Icon(Icons.Rounded.MusicNote, null, tint = media?.accent ?: IslandSpec.MusicGreen, modifier = Modifier.size(s * 0.56f))
                }
            }
            BubbleKind.CALL -> Icon(Icons.Rounded.Call, null, tint = IslandSpec.CallGreen, modifier = Modifier.size(s * 0.54f))
            BubbleKind.INCOMING -> {
                val pulse = rememberPulse(650)
                // Soft green glow breathing behind the phone, like the incoming pill.
                Box(
                    Modifier
                        .size(s * 0.82f)
                        .graphicsLayer { alpha = 0.25f + 0.45f * pulse }
                        .background(
                            Brush.radialGradient(listOf(IslandSpec.CallGreen.copy(alpha = 0.6f), Color.Transparent)),
                            CircleShape
                        )
                )
                Icon(
                    Icons.Rounded.Call, null, tint = IslandSpec.CallGreen,
                    modifier = Modifier.size(s * 0.54f).graphicsLayer { rotationZ = (pulse - 0.5f) * 22f }
                )
            }
            BubbleKind.TIMER -> {
                val now = rememberNow()
                val paused = live?.paused == true
                val fraction = bubbleTimerFraction(live, now, mockSeconds)
                Canvas(Modifier.size(s * 0.78f)) {
                    val stroke = (size.minDimension * 0.085f).coerceAtLeast(1.5f)
                    drawCircle(IslandSpec.TimerBlue.copy(alpha = 0.25f), radius = size.minDimension / 2f - stroke / 2f, style = Stroke(stroke))
                    drawArc(
                        color = IslandSpec.TimerBlue,
                        startAngle = -90f,
                        sweepAngle = 360f * fraction,
                        useCenter = false,
                        topLeft = Offset(stroke / 2f, stroke / 2f),
                        size = Size(size.width - stroke, size.height - stroke),
                        style = Stroke(stroke, cap = StrokeCap.Round)
                    )
                }
                AnimatedHourglass(s * 0.42f, !paused)
            }
            BubbleKind.STOPWATCH -> {
                val paused = live?.paused == true
                AnimatedStopwatch(s * 0.6f, !paused) { live?.elapsedMs() ?: (mockSeconds * 1000L) }
            }
            BubbleKind.RECORDER -> {
                // The recorder pill's live waveform, fitted inside the circle: bars scroll past the red playhead.
                val paused = live?.paused == true
                LiveWaveform(
                    widthDp = s * 0.64f,
                    heightDp = s * 0.44f,
                    running = !paused,
                    playhead = 0.6f,
                    stepDp = (s * 0.095f).coerceIn(2.4.dp, 4.dp),
                    barDp = (s * 0.05f).coerceIn(1.2.dp, 2.dp),
                    headDp = (s * 0.05f).coerceIn(1.2.dp, 2.dp)
                )
            }
        }
    }
}

/** Remaining fraction (1 = full, 0 = done) of a timer, for the bubble's depleting ring. */
private fun bubbleTimerFraction(live: IslandLive?, now: Long, mockSeconds: Int): Float {
    if (live == null) {
        val left = (MOCK_TIMER_TOTAL_S - mockSeconds % MOCK_TIMER_TOTAL_S).toFloat()
        return (left / MOCK_TIMER_TOTAL_S).coerceIn(0f, 1f)
    }
    val total = live.totalMs ?: return 1f
    val left = live.remainingMs(now) ?: return 1f
    if (total <= 0L) return 1f
    return (left.toFloat() / total).coerceIn(0f, 1f)
}


// ---- Keyline (Phase 4.8) ------------------------------------------------------------------------

/** Content colour for the tinted keyline (Apple's keylineTint idea), per mode. */
private fun keylineTintOf(mode: IslandMode, media: IslandMediaInfo?): Color = when (mode) {
    IslandMode.COMPACT, IslandMode.EXPANDED, IslandMode.INCOMING_PILL -> IslandSpec.CallGreen
    IslandMode.TIMER_PILL, IslandMode.TIMER_CARD -> IslandSpec.TimerBlue
    IslandMode.REC_PILL, IslandMode.REC_CARD -> IslandSpec.RecRed
    IslandMode.MUSIC, IslandMode.COMPACT_MUSIC -> media?.accent ?: IslandSpec.MusicGreen
    IslandMode.WIDE -> IslandSpec.ChargeGreen
    IslandMode.HIDDEN -> Color.White
}

private fun keylineTintOf(kind: BubbleKind?, media: IslandMediaInfo?): Color = when (kind) {
    BubbleKind.TIMER, BubbleKind.STOPWATCH -> IslandSpec.TimerBlue
    BubbleKind.RECORDER -> IslandSpec.RecRed
    BubbleKind.CALL, BubbleKind.INCOMING -> IslandSpec.CallGreen
    BubbleKind.MUSIC -> media?.accent ?: IslandSpec.MusicGreen
    null -> Color.White
}

/** Lighten a tint toward white a little, so a dark album colour still reads as an edge. */
private fun keylineColour(tint: Color?, opacity: Float): Color {
    val base = if (tint == null) Color.White else lerp(tint, Color.White, 0.25f)
    return base.copy(alpha = opacity.coerceIn(0f, 1f))
}

/**
 * Thin stroke drawn fully INSIDE the current rounded shape (nothing outside it, no glow).
 * [radiusPx] = the shape's corner radius in this layer's pixels; [fade] 0..1 multiplies the alpha.
 */
private fun DrawScope.drawKeyline(colour: Color, widthPx: Float, radiusPx: Float, fade: Float) {
    val a = colour.alpha * fade.coerceIn(0f, 1f)
    if (a < 0.004f || widthPx <= 0f) return
    val w = size.width
    val h = size.height
    if (w < widthPx * 4f || h < widthPx * 4f) return
    val half = widthPx / 2f
    val r = (radiusPx.coerceIn(0f, minOf(w, h) / 2f) - half).coerceAtLeast(0f)
    drawRoundRect(
        color = colour.copy(alpha = a),
        topLeft = Offset(half, half),
        size = Size(w - widthPx, h - widthPx),
        cornerRadius = CornerRadius(r, r),
        style = Stroke(width = widthPx)
    )
}
