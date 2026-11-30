package com.quackify.compose.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * The floating scrollbar's fixed pill: always the same size no matter how long
 * the list is, so it never turns into a full-height sliver that is impossible
 * to grab once it sits flush against the screen's edge.
 */
private val THUMB_WIDTH = 4.dp
private val THUMB_HEIGHT = 40.dp

/** The pill floats clear of the screen edge and of the track's ends. */
private val EDGE_INSET = 4.dp
private val TRACK_END_INSET = 10.dp

/** The grab area is far wider than the pill itself, so a quick fling at it lands. */
private val GRAB_WIDTH = 28.dp
private val GRAB_EXTRA_HEIGHT = 12.dp

private const val FADE_MS = 250
private const val HIDE_DELAY_MS = 1_000L

private val THUMB_IDLE = Color.White.copy(alpha = 0.30f)
private val THUMB_DRAGGED = Color.White.copy(alpha = 0.55f)

/**
 * A transient, fixed-size pill floating beside a lazy list: it appears while
 * the list moves or while it is dragged, fades out once the reading settles,
 * and dragging it rides the whole list at the touched fraction.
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
    var shown by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    var dragTarget by remember { mutableStateOf<Float?>(null) }
    val scope = rememberCoroutineScope()
    var hideJob by remember { mutableStateOf<Job?>(null) }

    fun showNow() {
        shown = true
        hideJob?.cancel()
        hideJob = scope.launch {
            snapshotFlow { listState.isScrollInProgress }.first { !it }
            delay(HIDE_DELAY_MS)
            shown = false
        }
    }

    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }
            .collect { scrolling -> if (scrolling) showNow() }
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

    val fractionState = remember {
        derivedStateOf { scrollFraction(listState) }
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
            val thumbHeightPx = with(density) { THUMB_HEIGHT.toPx() }
            val trackEndInsetPx = with(density) { TRACK_END_INSET.toPx() }
            val travel = (trackHeightPx - 2 * trackEndInsetPx - thumbHeightPx).coerceAtLeast(0f)
            val thumbTop = trackEndInsetPx + fractionState.value * travel

            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = EDGE_INSET)
                    .width(GRAB_WIDTH)
                    .height(THUMB_HEIGHT + GRAB_EXTRA_HEIGHT)
                    .alpha(alpha)
                    .offset {
                        IntOffset(
                            x = 0,
                            y = (thumbTop - GRAB_EXTRA_HEIGHT.toPx() / 2).roundToInt(),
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
                                if (travel > 0f) {
                                    dragTarget = (fractionState.value + dragAmount.y / travel)
                                        .coerceIn(0f, 1f)
                                }
                            },
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(width = THUMB_WIDTH, height = THUMB_HEIGHT)
                        .background(
                            color = if (dragging) THUMB_DRAGGED else THUMB_IDLE,
                            shape = RoundedCornerShape(percent = 50),
                        )
                )
            }
        }
    }
}

/**
 * Where the first visible row sits across the whole content: 0 at the very
 * top, 1 at the very end. Rows are measured through the visible page and
 * scaled to the list's own length, which is all the precision a fast scroll
 * needs.
 */
private fun scrollFraction(listState: LazyListState): Float {
    val layoutInfo = listState.layoutInfo
    if (layoutInfo.visibleItemsInfo.isEmpty()) return 0f
    if (!listState.canScrollForward) return 1f
    if (layoutInfo.totalItemsCount <= 0) return 0f
    val rowSize = visibleRowSize(layoutInfo) ?: return 0f
    val maxScroll = contentExtent(layoutInfo, rowSize)
    if (maxScroll <= 0f) return 0f
    val scrolled = listState.firstVisibleItemIndex * rowSize +
        listState.firstVisibleItemScrollOffset
    return (scrolled / maxScroll).coerceIn(0f, 1f)
}

private suspend fun scrollToFraction(listState: LazyListState, target: Float) {
    val layoutInfo = listState.layoutInfo
    if (layoutInfo.totalItemsCount <= 0 || layoutInfo.visibleItemsInfo.isEmpty()) return
    val rowSize = visibleRowSize(layoutInfo) ?: return
    val maxScroll = contentExtent(layoutInfo, rowSize)
    if (maxScroll <= 0f) return
    val position = target.coerceIn(0f, 1f) * maxScroll
    val index = (position / rowSize).toInt().coerceIn(0, layoutInfo.totalItemsCount - 1)
    val offset = (position - index * rowSize).roundToInt()
    if (index != listState.firstVisibleItemIndex ||
        offset != listState.firstVisibleItemScrollOffset
    ) {
        listState.scrollToItem(index, offset)
    }
}

/** One row's share of the visible page's span, or null when it reads empty. */
private fun visibleRowSize(layoutInfo: LazyListLayoutInfo): Float? {
    val visible = layoutInfo.visibleItemsInfo
    if (visible.isEmpty()) return null
    val first = visible.first()
    val last = visible.last()
    val span = (last.offset + last.size - first.offset).coerceAtLeast(1)
    return (span.toFloat() / visible.size).takeIf { it > 0f }
}

/** How far the list can scroll, rows estimated through the visible page. */
private fun contentExtent(layoutInfo: LazyListLayoutInfo, rowSize: Float): Float {
    val viewport = (layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset)
        .coerceAtLeast(1)
    return (rowSize * layoutInfo.totalItemsCount - viewport).coerceAtLeast(0f)
}
