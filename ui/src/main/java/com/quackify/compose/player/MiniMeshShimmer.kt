package com.quackify.compose.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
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
 * The kit and the sweep brush are built in the cache block; a tick costs
 * positions, image draws and one canvas translate.
 */
internal fun Modifier.miniMeshShimmer(
    palette: DeepFeelPalette,
    dominantColor: Color,
    clock: State<Float>?,
): Modifier = drawWithCache {
    val kit = MeshShimmerKit(palette, dominantColor, brightSweepAlpha = 0.10f, darkSweepAlpha = 0.07f)
    val mask = meshPoolMask()
    val w = size.width
    val h = size.height
    val bandHalf = w * 0.35f
    val sweep = Brush.linearGradient(
        *kit.sweepStops,
        start = Offset(-bandHalf, 0f),
        end = Offset(bandHalf, h)
    )
    onDrawBehind {
        if (clock == null) return@onDrawBehind
        if (w <= 0f || h <= 0f) return@onDrawBehind

        val t = clock.value
        // The same baked falloff the fullscreen pools read: the mask carries
        // the banding cure, the tint the colour, the draw alpha the bloom.
        for (i in kit.poolColors.indices) {
            val phase = t * MINI_MESH_TAU + i * (MINI_MESH_TAU / 4f)
            val cx = w * (0.30f + 0.28f * sin(phase * 0.9f + i * 1.7f))
            val cy = h * (0.5f + 0.34f * sin(phase * 1.3f + i * 2.4f))
            val r = w * (0.30f + 0.08f * sin(phase * 0.7f + i))
            val poolAlpha = 0.12f + 0.06f * (0.5f + 0.5f * sin(phase * 1.1f))
            val side = (r * 2f).toInt().coerceAtLeast(1)
            drawImage(
                image = mask,
                dstOffset = IntOffset((cx - r).toInt(), (cy - r).toInt()),
                dstSize = IntSize(side, side),
                alpha = poolAlpha,
                colorFilter = kit.poolFilters[i]
            )
        }

        // The light pass: the same raised-cosine band, tinted dark over a
        // bright tint so it stays visible whatever the artwork. Translating
        // the fixed band brush beats rebuilding the gradient every tick.
        // The clip keeps the band inside the bar: the mini player is a
        // small surface riding over page content, so an unclipped band
        // paints a white slab over whatever sits above it.
        val sweepPhase = (t % 0.5f) / 0.5f
        val sweepCenterX = w * (-0.3f + 1.6f * sweepPhase)
        val bandLeft = (sweepCenterX - bandHalf).coerceIn(0f, w)
        val bandRight = (sweepCenterX + bandHalf).coerceIn(0f, w)
        if (bandRight > bandLeft) {
            clipRect(left = bandLeft, top = 0f, right = bandRight, bottom = h) {
                translate(left = sweepCenterX) {
                    drawRect(
                        brush = sweep,
                        topLeft = Offset(-bandHalf, 0f),
                        size = Size(bandHalf * 2f, h)
                    )
                }
            }
        }
    }
}

/** One loop of the mini mesh, in the same units as the fullscreen clock. */
private const val MINI_MESH_TAU = 2f * Math.PI.toFloat()

/**
 * The mini mesh clock: 0..1 over 26 seconds, restarting forever. Slower
 * than the fullscreen wave (18s) because the surface it animates is a
 * companion, not the show. It rides the same capped wall-clock the
 * fullscreen backdrops do — the bar used to redraw at the display's full
 * frame rate, which a 120Hz panel turned into constant ambient work.
 */
@Composable
internal fun rememberMiniMeshClock(running: Boolean = true): State<Float> =
    rememberAmbientClock("miniMesh", MINI_MESH_LOOP_MS, running)

/** One full pass of the mini mesh loop, in milliseconds. */
private const val MINI_MESH_LOOP_MS = 26_000L
