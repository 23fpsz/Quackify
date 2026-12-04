package com.quackify.compose.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin

/**
 * The mesh gradient shimmer, in the small: the same four drifting colour
 * pools and diagonal light pass the tablet fullscreen backdrop runs, drawn
 * over the mini player's tint at a scale that suits a bar.
 *
 * The pools are fewer and tighter than the fullscreen mesh (a bar cannot
 * host four wide pools), the alphas sit lower so the tint still reads, and
 * the pass is slower — the mini player is a companion surface, and its
 * shimmer should whisper rather than announce.
 *
 * Cost: the mini player is on screen almost everywhere, so this has to be
 * cheap. The gradients are built once per palette and bar size (not per
 * frame), each pool paints only its own disc instead of the whole bar, and
 * per frame the draw only moves and fades the cached brushes. Pair it with
 * [rememberMiniMeshClock], which ticks at ~30 fps and only while playing.
 */
internal fun Modifier.miniMeshShimmer(
    palette: DeepFeelPalette,
    dominantColor: Color,
    clock: State<Float>?,
): Modifier = if (clock == null) this else drawWithCache {
    val w = size.width
    val h = size.height
    val poolColors = arrayOf(palette.base, palette.accent, palette.glow, dominantColor)
    val luma = poolColors
        .map { 0.299f * it.red + 0.587f * it.green + 0.114f * it.blue }
        .average().toFloat()
    val bright = luma > 0.66f
    // Unit-alpha shapes; each frame's alpha rides the draw call instead of
    // being baked into fresh stop lists.
    val poolBrushes = Array(poolColors.size) { i -> unitPoolBrush(poolColors[i]) }
    // The light pass: the same raised-cosine band, tinted dark over a
    // bright tint so it stays visible whatever the artwork.
    val sweepTint = if (bright) Color(0xFF0A0A0C) else Color.White
    val sweepAlpha = if (bright) 0.10f else 0.07f
    val sweepBrush = Brush.linearGradient(
        *raisedCosineStops(sweepTint, steps = 12),
        start = Offset(-w * 0.35f, 0f),
        end = Offset(w * 0.35f, h)
    )
    onDrawBehind {
        if (w <= 0f || h <= 0f) return@onDrawBehind
        val t = clock.value
        clipRect {
            for (i in poolBrushes.indices) {
                val phase = t * MINI_MESH_TAU + i * (MINI_MESH_TAU / 4f)
                val cx = w * (0.30f + 0.28f * sin(phase * 0.9f + i * 1.7f))
                val cy = h * (0.5f + 0.34f * sin(phase * 1.3f + i * 2.4f))
                val r = w * (0.30f + 0.08f * sin(phase * 0.7f + i))
                val poolAlpha = 0.12f + 0.06f * (0.5f + 0.5f * sin(phase * 1.1f))
                if (r <= 0f) continue
                // The falloff reaches zero at the rim, so a disc of radius r
                // paints exactly what a bar-wide rect of the same gradient did.
                val s = r / UNIT_POOL_RADIUS
                translate(cx, cy) {
                    scale(s, s, pivot = Offset.Zero) {
                        drawCircle(
                            brush = poolBrushes[i],
                            radius = UNIT_POOL_RADIUS,
                            center = Offset.Zero,
                            alpha = poolAlpha
                        )
                    }
                }
            }
            val sweepPhase = (t % 0.5f) / 0.5f
            val sweepCenterX = w * (-0.3f + 1.6f * sweepPhase)
            translate(left = sweepCenterX) {
                drawRect(
                    brush = sweepBrush,
                    topLeft = Offset(-sweepCenterX, 0f),
                    size = size,
                    alpha = sweepAlpha
                )
            }
        }
    }
}

/** Radius the cached pool gradients are built at; draws scale it to size. */
private const val UNIT_POOL_RADIUS = 100f

/**
 * One pool's falloff at full strength — the same 8-bit banding cure as the
 * fullscreen mesh: the falloff rebuilt as a fine ladder keeps each
 * quantisation step invisible.
 */
private fun unitPoolBrush(color: Color): Brush {
    val steps = 10
    val stops = Array(steps + 1) { step ->
        val u = step.toFloat() / steps
        val a = when {
            u <= 0.62f -> 1f - 0.45f * (u / 0.62f)
            else -> 0.55f * (1f - (u - 0.62f) / 0.38f)
        }
        u to color.copy(alpha = a.coerceIn(0f, 1f))
    }
    return Brush.radialGradient(*stops, center = Offset.Zero, radius = UNIT_POOL_RADIUS)
}

/** A raised-cosine band at full strength, as a fine stop ladder. */
private fun raisedCosineStops(tint: Color, steps: Int): Array<Pair<Float, Color>> =
    Array(steps + 1) { step ->
        val u = step.toFloat() / steps
        val a = 0.5f - 0.5f * cos(2f * Math.PI.toFloat() * u)
        u to tint.copy(alpha = a.coerceIn(0f, 1f))
    }

/** One loop of the mini mesh, in the same units as the fullscreen clock. */
private const val MINI_MESH_TAU = 2f * Math.PI.toFloat()

/** 26 s per loop: slower than the fullscreen wave, the bar is a companion. */
private const val MINI_MESH_LOOP_MS = 26_000

/**
 * Pause between mini mesh frames. The pools drift a few pixels a second, so
 * ~30 fps is indistinguishable from the display rate, at a fraction of the
 * redraws (a quarter of them on a 120 Hz panel).
 */
private const val MINI_MESH_FRAME_MS = 28L

/**
 * The mini mesh clock: 0..1 over 26 seconds, looping. It only advances
 * while [running]; paused, it holds its phase, so the bar keeps its last
 * pose instead of redrawing every frame for nothing.
 */
@Composable
internal fun rememberMiniMeshClock(running: Boolean): State<Float> =
    rememberLoopClock(
        loopMs = MINI_MESH_LOOP_MS,
        running = running,
        frameIntervalMs = MINI_MESH_FRAME_MS
    )

/** The longest step one frame may take, so a resume never jumps the loop. */
private const val LOOP_CLOCK_MAX_STEP_MS = 100L

/**
 * A 0..1 looping clock for ambient backdrops.
 *
 * Unlike an infinite transition it stops when [running] goes false (keeping
 * its phase for the resume), can be paced below the display rate with
 * [frameIntervalMs] (0 = every frame), and stands still when the system
 * turned animations off (animator duration scale 0).
 */
@Composable
internal fun rememberLoopClock(
    loopMs: Int,
    running: Boolean,
    frameIntervalMs: Long = 0L,
): State<Float> {
    val clock = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(running, loopMs, frameIntervalMs) {
        if (!running || loopMs <= 0) return@LaunchedEffect
        val durationScale = currentCoroutineContext()[MotionDurationScale]?.scaleFactor ?: 1f
        if (durationScale <= 0f) return@LaunchedEffect
        val loop = loopMs * durationScale
        var last = withFrameMillis { it }
        while (true) {
            if (frameIntervalMs > 0L) delay(frameIntervalMs)
            val now = withFrameMillis { it }
            val step = (now - last).coerceIn(0L, LOOP_CLOCK_MAX_STEP_MS)
            last = now
            clock.floatValue = (clock.floatValue + step / loop) % 1f
        }
    }
    return clock
}
