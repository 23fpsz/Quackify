package com.quackify.compose.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** The water-drop thumb: a fixed size no matter how long the list is, so it
 *  never turns into a full-height sliver that is impossible to grab once it
 *  sits flush against the screen's edge. */
private val DROP_WIDTH = 26.dp
private val DROP_HEIGHT = 46.dp

/** The drop hugs the screen's edge and keeps clear of the track's ends. */
private val EDGE_INSET = 2.dp
private val TRACK_END_INSET = 10.dp

/** The grab area is far wider than the drop itself, so a quick fling at it lands. */
private val GRAB_WIDTH = 40.dp
private val GRAB_EXTRA_HEIGHT = 12.dp

private const val FADE_MS = 250
private const val HIDE_DELAY_MS = 1_000L

private val DROP_IDLE = Color.White.copy(alpha = 0.28f)
private val DROP_DRAGGED = Color.White.copy(alpha = 0.45f)
private val DROP_ARROW = Color.White.copy(alpha = 0.95f)

/**
 * A transient water-drop floating beside a lazy list: it appears while the
 * list moves or while the drop is dragged, fades out once the reading
 * settles, and dragging it rides the whole list at the touched fraction.
 */
@Composable
fun EncoreFastScroll(
    listState: LazyListState,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(modifier = modifier.fillMaxSize()) {
        content()
        FloatingScrollThumb(listState)
    }
}

@Composable
private fun FloatingScrollThumb(listState: LazyListState) {
    var trackHeightPx by remember { mutableStateOf(0) }
    var shown by remember(listState) { mutableStateOf(false) }
    var dragging by remember(listState) { mutableStateOf(false) }
    var dragTarget by remember(listState) { mutableStateOf<Float?>(null) }
    val scope = rememberCoroutineScope()
    var hideJob by remember(listState) { mutableStateOf<Job?>(null) }

    fun showNow() {
        shown = true
        hideJob?.cancel()
        hideJob = scope.launch {
            delay(HIDE_DELAY_MS)
            shown = false
        }
    }

    val fractionState = remember(listState) {
        derivedStateOf { scrollFraction(listState) }
    }

    // The drop appears for any movement of the list — including the instant
    // jumps its own dragging makes, which never count as an animated scroll —
    // and the hide timer restarts on every movement, so it stays out under a
    // finger still holding it mid-screen instead of fading away mid-drag.
    LaunchedEffect(listState) {
        snapshotFlow { fractionState.value }
            .drop(1)
            .collect { showNow() }
    }

    LaunchedEffect(listState) {
        snapshotFlow { dragTarget }
            .collect { target ->
                if (target != null) {
                    scrollToFraction(listState, target)
                    dragTarget = null
                }
            }
    }

    val canScroll = listState.canScrollForward || listState.canScrollBackward
    val alpha by animateFloatAsState(
        targetValue = if (shown && canScroll && trackHeightPx > 0) 1f else 0f,
        animationSpec = tween(FADE_MS),
        label = "scrollThumbAlpha",
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { trackHeightPx = it.height }
    ) {
        if (alpha > 0.01f) {
            val density = LocalDensity.current
            val dropHeightPx = with(density) { DROP_HEIGHT.toPx() }
            val trackEndInsetPx = with(density) { TRACK_END_INSET.toPx() }
            val travel = (trackHeightPx - 2 * trackEndInsetPx - dropHeightPx).coerceAtLeast(0f)
            val dropTop = trackEndInsetPx + fractionState.value * travel

            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = EDGE_INSET)
                    .width(GRAB_WIDTH)
                    .height(DROP_HEIGHT + GRAB_EXTRA_HEIGHT)
                    .alpha(alpha)
                    .offset {
                        IntOffset(
                            x = 0,
                            y = (dropTop - GRAB_EXTRA_HEIGHT.toPx() / 2).roundToInt(),
                        )
                    }
                    .pointerInput(travel, listState, fractionState) {
                        detectDragGestures(
                            onDragStart = {
                                dragging = true
                                showNow()
                            },
                            onDragEnd = { dragging = false },
                            onDragCancel = { dragging = false },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                showNow()
                                if (travel > 0f) {
                                    dragTarget = (fractionState.value + dragAmount.y / travel)
                                        .coerceIn(0f, 1f)
                                }
                            },
                        )
                    },
                contentAlignment = Alignment.CenterEnd,
            ) {
                WaterDropThumb(dragging = dragging)
            }
        }
    }
}

/** The drop itself: a rounded teardrop tip-up, with a quiet pair of arrows
 *  hinting that it can be ridden both ways. */
@Composable
private fun WaterDropThumb(dragging: Boolean) {
    val fill by animateColorAsState(
        targetValue = if (dragging) DROP_DRAGGED else DROP_IDLE,
        animationSpec = tween(FADE_MS),
        label = "scrollDropFill",
    )
    Canvas(modifier = Modifier.size(DROP_WIDTH, DROP_HEIGHT)) {
        val w = size.width
        val h = size.height
        val radius = w / 2f
        val sideY = h - radius
        val kappa = 0.5523f
        val drop = Path().apply {
            moveTo(w / 2f, 0f)
            cubicTo(w * 0.75f, h * 0.30f, w, h * 0.55f, w, sideY)
            cubicTo(w, sideY + kappa * radius, w / 2f + kappa * radius, h, w / 2f, h)
            cubicTo(w / 2f - kappa * radius, h, 0f, sideY + kappa * radius, 0f, sideY)
            cubicTo(0f, h * 0.55f, w * 0.25f, h * 0.30f, w / 2f, 0f)
            close()
        }
        drawPath(drop, fill)
        val stroke = 2.dp.toPx()
        val arm = 4.5.dp.toPx()
        val lift = arm * 0.72f
        val upperY = h * 0.52f
        drawLine(DROP_ARROW, Offset(w / 2f - arm, upperY), Offset(w / 2f, upperY - lift), stroke, StrokeCap.Round)
        drawLine(DROP_ARROW, Offset(w / 2f, upperY - lift), Offset(w / 2f + arm, upperY), stroke, StrokeCap.Round)
        val lowerY = h * 0.72f
        drawLine(DROP_ARROW, Offset(w / 2f - arm, lowerY), Offset(w / 2f, lowerY + lift), stroke, StrokeCap.Round)
        drawLine(DROP_ARROW, Offset(w / 2f, lowerY + lift), Offset(w / 2f + arm, lowerY), stroke, StrokeCap.Round)
    }
}

/**
 * Where the first visible row sits across the whole content: 0 at the very
 * top, 1 at the very end. Measured in rows rather than estimated pixels:
 * the old pixel estimate divided by the visible page's average row height,
 * which a mixed-height page — a playlist's giant header over short track
 * rows — inflated while the header was on screen and collapsed the moment
 * it left, snapping the thumb from mid-screen back to the top.
 */
private fun scrollFraction(listState: LazyListState): Float {
    val layoutInfo = listState.layoutInfo
    val total = layoutInfo.totalItemsCount
    if (total <= 0) return 0f
    if (!listState.canScrollForward) return 1f
    val visible = layoutInfo.visibleItemsInfo
    val firstSize = visible.firstOrNull()?.size?.takeIf { it > 0 } ?: 1
    val within = (listState.firstVisibleItemScrollOffset.toFloat() / firstSize).coerceIn(0f, 1f)
    val span = (total - visible.size.coerceAtLeast(1)).coerceAtLeast(1)
    return ((listState.firstVisibleItemIndex + within) / span).coerceIn(0f, 1f)
}

private suspend fun scrollToFraction(listState: LazyListState, target: Float) {
    val layoutInfo = listState.layoutInfo
    val total = layoutInfo.totalItemsCount
    if (total <= 0) return
    val visible = layoutInfo.visibleItemsInfo
    val span = (total - visible.size.coerceAtLeast(1)).coerceAtLeast(1)
    val position = target.coerceIn(0f, 1f) * span
    val index = position.toInt().coerceIn(0, total - 1)
    val offset = ((position - index) * (visible.firstOrNull()?.size ?: 0)).roundToInt()
    if (index != listState.firstVisibleItemIndex ||
        offset != listState.firstVisibleItemScrollOffset
    ) {
        listState.scrollToItem(index, offset)
    }
}
