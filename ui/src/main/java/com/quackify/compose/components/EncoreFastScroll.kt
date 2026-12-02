package com.quackify.compose.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.quackify.compose.theme.EncoreAnimation
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** The touch column at the list's edge: the thumb and its landing zone. */
private val RAIL_WIDTH = 12.dp
private val THUMB_THICKNESS = 6.dp
private val THUMB_INSET = 3.dp
private const val THUMB_MIN_FRACTION = 0.14f
private const val THUMB_MAX_FRACTION = 0.25f
private const val HIDE_DELAY_MS = 1000L
private const val FADE_MS = 250
private val THUMB_IDLE_COLOR = Color.White.copy(alpha = 0.30f)
private val THUMB_HELD_COLOR = Color.White.copy(alpha = 0.55f)

/**
 * A fast-scroll rail for the long LazyColumns — the playlist and album pages
 * with their tall headers and their walls of uniform rows. The thumb reads
 * real pixels: how tall the content measures, how much of it has passed,
 * how much viewport it has to pass through. Item-index bookkeeping — the
 * (index + fraction) / total kind — answers only for lists whose items are
 * all one height; against a five-hundred-dip header over fifty-six-dip rows
 * it leaves the thumb stranded mid-rail at the very bottom of the list,
 * which is exactly what these pages are.
 */
@Composable
fun EncoreFastScroll(
    listState: LazyListState,
    topInset: Dp = 0.dp,
    bottomInset: Dp = 0.dp,
    content: @Composable () -> Unit,
) {
    Box(modifier = Modifier.fillMaxSize()) {
        content()
        Box(
            modifier = Modifier
                .matchParentSize()
                .padding(top = topInset, bottom = bottomInset)
        ) {
            PixelScrollRail(state = listState)
        }
    }
}

@Composable
private fun PixelScrollRail(state: LazyListState, modifier: Modifier = Modifier) {
    // Every item the list has ever shown leaves its measured height here.
    // The tall header is only true once it has been seen; the rows below are
    // unknown until they scroll past, and stand in at the typical height.
    val heights = remember { mutableStateMapOf<Int, Int>() }
    LaunchedEffect(state) {
        snapshotFlow { state.layoutInfo.visibleItemsInfo }
            .collect { visible -> visible.forEach { heights[it.index] = it.size } }
    }
    val geometry by remember(state) {
        derivedStateOf { LazyScrollGeometry.from(state.layoutInfo, heights) }
    }

    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    var railPx by remember { mutableStateOf(0f) }
    var held by remember { mutableStateOf(false) }
    var hidden by remember { mutableStateOf(true) }

    // The rail steps forward whenever the list moves or the thumb is held,
    // and retreats after a quiet second — a held thumb keeps it in the light.
    LaunchedEffect(state.isScrollInProgress, held) {
        if (state.isScrollInProgress || held) {
            hidden = false
        } else {
            delay(HIDE_DELAY_MS)
            hidden = true
        }
    }
    val railAlpha by animateFloatAsState(
        targetValue = if (hidden) 0f else 1f,
        animationSpec = tween(FADE_MS, easing = EncoreAnimation.DecelerateInterpolator),
        label = "railAlpha"
    )

    val thumbPx by remember {
        derivedStateOf {
            val geo = geometry ?: return@derivedStateOf 0f
            if (railPx <= 0f) 0f else geo.thumbLengthFraction * railPx
        }
    }
    val thumbTop by remember {
        derivedStateOf {
            val geo = geometry ?: return@derivedStateOf 0f
            if (geo.rangePx <= 0f || railPx <= 0f) {
                0f
            } else {
                (geo.scrolledPx / geo.rangePx).coerceIn(0f, 1f) * (railPx - thumbPx)
            }
        }
    }
    val thumbHeight by animateDpAsState(
        targetValue = with(density) { thumbPx.toDp() },
        animationSpec = tween(FADE_MS, easing = EncoreAnimation.DecelerateInterpolator),
        label = "railThumbLength"
    )

    val geo = geometry
    if (geo == null || geo.rangePx <= 0f) return

    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(RAIL_WIDTH)
                .onSizeChanged { railPx = it.height.toFloat() }
            .pointerInput(state) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val current = geometry ?: return@awaitEachGesture
                    if (hidden || current.rangePx <= 0f || railPx <= 0f) return@awaitEachGesture
                    held = true
                    var job: Job? = null
                    try {
                        val thumbSize = thumbPx
                        val travel = (railPx - thumbSize).coerceAtLeast(1f)
                        fun scrub(pointY: Float) {
                            val target = (pointY / travel).coerceIn(0f, 1f) * current.rangePx
                            job?.cancel()
                            job = scope.launch {
                                val (index, offset) = current.positionFor(target)
                                state.scrollToItem(index, offset)
                            }
                        }
                        // Grabbing inside the thumb rides from where it was
                        // touched; a touch on the bare rail steps the thumb
                        // there whole — the point becomes its top edge.
                        var grab = down.position.y - thumbTop
                        if (grab < 0f || grab > thumbSize) {
                            grab = 0f
                            scrub(down.position.y)
                        }
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (change.changedToUp()) break
                            if (change.positionChange() != Offset.Zero) {
                                change.consume()
                                scrub(change.position.y - grab)
                            }
                        }
                    } finally {
                        job?.cancel()
                        held = false
                    }
                }
            }
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset { IntOffset(0, thumbTop.roundToInt()) }
                .padding(end = THUMB_INSET)
                .width(THUMB_THICKNESS)
                .height(thumbHeight)
                .graphicsLayer { alpha = railAlpha }
                .background(
                    color = if (held) THUMB_HELD_COLOR else THUMB_IDLE_COLOR,
                    shape = RoundedCornerShape(THUMB_THICKNESS / 2)
                )
        )
    }
    }
}

/**
 * The rail's truth: the full measured span of the content, the viewport it
 * shows through, and how far the content has already climbed. Offsets here
 * share the layout's own coordinate space, so the paddings need no special
 * pleading — the numbers come out exact however the list is padded.
 */
private class LazyScrollGeometry(
    val contentPx: Float,
    val viewportPx: Float,
    val scrolledPx: Float,
    private val heights: Map<Int, Int>,
    private val typical: Int,
    private val spacing: Int,
    private val total: Int,
) {
    /** Everything the list can still travel: content minus viewport. */
    val rangePx: Float get() = contentPx - viewportPx

    /** The thumb's share of the rail, clamped to the same bounds as before. */
    val thumbLengthFraction: Float
        get() = if (contentPx > 0f) {
            (viewportPx / contentPx).coerceIn(THUMB_MIN_FRACTION, THUMB_MAX_FRACTION)
        } else {
            THUMB_MIN_FRACTION
        }

    /**
     * Walks the measured (or typical) heights to the (index, offset) that
     * puts [targetPx] of content above the viewport — the inverse of the
     * geometry, so dragging the thumb lands where it points.
     */
    fun positionFor(targetPx: Float): Pair<Int, Int> {
        val target = targetPx.coerceIn(0f, rangePx)
        var index = 0
        var walked = 0f
        while (index < total - 1) {
            val step = heightOf(index) + spacing
            if (walked + step > target) break
            walked += step
            index++
        }
        return index to (target - walked).roundToInt().coerceAtLeast(0)
    }

    private fun heightOf(index: Int) = (heights[index] ?: typical).coerceAtLeast(1)

    companion object {
        @OptIn(ExperimentalFoundationApi::class)
        fun from(layout: LazyListLayoutInfo, heights: Map<Int, Int>): LazyScrollGeometry? {
            val total = layout.totalItemsCount
            val visible = layout.visibleItemsInfo
            if (total == 0 || visible.isEmpty()) return null
            val spacing = layout.mainAxisItemSpacing
            val first = visible.first()
            // The most frequent measured height stands in for the rows the
            // rail has not met; ties lean to the shorter size, which the
            // uniform rows always are.
            val typical = heights.values.groupingBy { it }.eachCount()
                .maxWithOrNull(compareBy({ -it.value }, { it.key }))?.key
                ?: first.size
            var content = (layout.beforeContentPadding + layout.afterContentPadding +
                    spacing * (total - 1).coerceAtLeast(0)).toFloat()
            var scrolled = -first.offset.toFloat()
            var index = 0
            while (index < total) {
                val size = (heights[index] ?: typical).coerceAtLeast(1)
                content += size
                if (index < first.index) scrolled += size + spacing
                index++
            }
            return LazyScrollGeometry(
                contentPx = content,
                viewportPx = (layout.viewportEndOffset - layout.viewportStartOffset).toFloat(),
                scrolledPx = scrolled,
                heights = heights,
                typical = typical,
                spacing = spacing,
                total = total,
            )
        }
    }
}
