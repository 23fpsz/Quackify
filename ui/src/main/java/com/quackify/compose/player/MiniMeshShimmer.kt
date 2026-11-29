package com.quackify.compose.player

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
 */
internal fun Modifier.miniMeshShimmer(
    palette: DeepFeelPalette,
    dominantColor: Color,
    clock: State<Float>?,
): Modifier = drawBehind {
    if (clock == null) return@drawBehind
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) return@drawBehind

    val t = clock.value
    val poolColors = listOf(palette.base, palette.accent, palette.glow, dominantColor)

    val luma = poolColors.map {
        0.299f * it.red + 0.587f * it.green + 0.114f * it.blue
    }.average().toFloat()
    val bright = luma > 0.66f

    for (i in poolColors.indices) {
        val phase = t * MINI_MESH_TAU + i * (MINI_MESH_TAU / 4f)
        val cx = w * (0.30f + 0.28f * sin(phase * 0.9f + i * 1.7f))
        val cy = h * (0.5f + 0.34f * sin(phase * 1.3f + i * 2.4f))
        val r = w * (0.30f + 0.08f * sin(phase * 0.7f + i))
        val poolAlpha = 0.12f + 0.06f * (0.5f + 0.5f * sin(phase * 1.1f))
        // The same 8-bit banding cure as the fullscreen mesh: the falloff
        // rebuilt as a fine ladder keeps each quantisation step invisible.
        val stops = buildList {
            val steps = 10
            for (step in 0..steps) {
                val u = step.toFloat() / steps
                val a = when {
                    u <= 0.62f -> poolAlpha * (1f - 0.45f * (u / 0.62f))
                    else -> poolAlpha * 0.55f * (1f - (u - 0.62f) / 0.38f)
                }
                add(u to poolColors[i].copy(alpha = a.coerceIn(0f, poolAlpha)))
            }
        }
        drawRect(
            brush = Brush.radialGradient(
                *stops.toTypedArray(),
                center = Offset(cx, cy),
                radius = r
            )
        )
    }

    // The light pass: the same raised-cosine band, tinted dark over a
    // bright tint so it stays visible whatever the artwork.
    val sweepTint = if (bright) Color(0xFF0A0A0C) else Color.White
    val sweepAlpha = if (bright) 0.10f else 0.07f
    val sweepPhase = (t % 0.5f) / 0.5f
    val sweepCenterX = w * (-0.3f + 1.6f * sweepPhase)
    val sweepStops = buildList {
        val steps = 12
        for (step in 0..steps) {
            val u = step.toFloat() / steps
            val a = sweepAlpha * (0.5f - 0.5f * cos(2f * Math.PI.toFloat() * u))
            add(u to sweepTint.copy(alpha = a.coerceIn(0f, sweepAlpha)))
        }
    }
    drawRect(
        brush = Brush.linearGradient(
            *sweepStops.toTypedArray(),
            start = Offset(sweepCenterX - w * 0.35f, 0f),
            end = Offset(sweepCenterX + w * 0.35f, h)
        )
    )
}

/** One loop of the mini mesh, in the same units as the fullscreen clock. */
private const val MINI_MESH_TAU = 2f * Math.PI.toFloat()

/**
 * The mini mesh clock: 0..1 over 26 seconds, restarting forever. Slower
 * than the fullscreen wave (18s) because the surface it animates is a
 * companion, not the show.
 */
@Composable
internal fun rememberMiniMeshClock(): State<Float> {
    val transition = rememberInfiniteTransition(label = "miniMesh")
    return transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 26_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "miniMeshClock"
    )
}
