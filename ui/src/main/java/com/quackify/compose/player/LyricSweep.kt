package com.quackify.compose.player

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The song position, ticking every frame.
 *
 * The player reports where it is only about twice a second, which is fine for
 * a scrubber and far too coarse for a highlight that has to keep up with a
 * singer. Between readings this advances the last known position at one
 * millisecond per frame millisecond, and each new reading steers — rather
 * than sets — the clock: a reading only a little ahead of or behind the
 * estimate nudges it, one far away (a seek) snaps to it
 *
 * While paused, every reading is the truth, including a seek made while
 * paused.
 *
 * Returned as [State] rather than a plain value on purpose: read inside a
 * draw lambda or a [derivedStateOf], only the draw phase (or the derived
 * computation) re-runs each frame. Read in composition, the whole screen
 * would recompose sixty times a second — and a plain Long return would freeze
 * at whatever the first composition saw, which is exactly how the fullscreen
 * view once ended up stuck on the first line.
 */
@Composable
internal fun rememberLyricClock(
    reportedPositionMs: () -> Long,
    isPlaying: Boolean,
    trackKey: Any? = Unit,
    offsetMs: () -> Long = { LyricsOptions.offsetMs },
    /** Whether the frame loop runs at all. The player keeps a clock for the
     *  strips a fullscreen reader covers whole; while the reader is open
     *  its clock parks — no per-frame wakeups, no sweep repaints under the
     *  overlay — and the reader sweeps on its own. Resuming re-seeds from
     *  the live position, so the parked sweep lands true when it wakes. */
    ticking: Boolean = true,
): State<Long> {
    val clock = remember(trackKey) { mutableLongStateOf(0L) }
    var lastReported by remember(trackKey) { mutableLongStateOf(0L) }
    var lastFrameNanos by remember(trackKey) { mutableLongStateOf(0L) }
    // The frame loop is launched once per track, but the position lambda
    // comes from whatever composition first created it — capture it through
    // rememberUpdatedState so the loop keeps calling the freshest one and
    // keeps seeing the position state that lambda reads. Reading the position
    // through a derivedStateOf here instead froze the steering on the first
    // composition's value — the lambda reads no snapshot state of its own,
    // so the derived value computed once and never again: seeks were never
    // followed, drift was never corrected, and after the screen had been off
    // the sweep resumed from where it froze instead of where the song was.
    val currentReportPosition by rememberUpdatedState(reportedPositionMs)

    // The user's lyrics offset, applied where the clock is read rather than
    // where it is written — folding it into the stored value instead would
    // make every player reading look offset and poison the steering. Positive
    // (lyrics felt late) shifts the sweep earlier, negative (felt early)
    // later. Collected as state so dragging the offset slider retimes the
    // sweep mid-line, live.
    val offsetState = remember(trackKey) { mutableLongStateOf(0L) }
    LaunchedEffect(trackKey) {
        snapshotFlow { offsetMs() }.collect { offsetState.longValue = it }
    }

    // Paused: follow the readings exactly, so a seek while paused lands
    // immediately and nothing drifts.
    LaunchedEffect(isPlaying, trackKey, ticking) {
        if (isPlaying || !ticking) return@LaunchedEffect
        snapshotFlow { currentReportPosition() }.collect { reading ->
            clock.longValue = reading
        }
    }

    LaunchedEffect(isPlaying, trackKey, ticking) {
        if (!isPlaying || !ticking) return@LaunchedEffect
        lastFrameNanos = 0L
        lastReported = currentReportPosition()
        clock.longValue = lastReported
        while (true) {
            withFrameNanos { frameNanos ->
                if (lastFrameNanos != 0L) {
                    val elapsed = ((frameNanos - lastFrameNanos) / 1_000_000L).coerceIn(0L, 250L)
                    clock.longValue += elapsed
                }
                lastFrameNanos = frameNanos
            }
            val reading = currentReportPosition()
            if (reading != lastReported) {
                val estimate = clock.longValue
                // Steer, don't set: small corrections ease in, big jumps
                // (seeks) are taken whole. Reading jitter only ever nudges
                // the clock forward and in small steps, so the boundary
                // never snaps or rewinds mid-word — both read as a stutter
                // on fast words.
                val delta = reading - estimate
                clock.longValue = when {
                    abs(delta) <= 60L -> estimate + (delta / 4).coerceAtLeast(0L)
                    abs(delta) < 600L -> estimate + delta / 2
                    else -> reading
                }
                lastReported = reading
            }
        }
    }
    // Read-time offset: both states are re-created with the track, so the
    // derived computation is keyed to them.
    return remember(clock, offsetState) {
        derivedStateOf { clock.longValue + offsetState.longValue }
    }
}

/**
 * The line currently being sung, as a fraction of the whole lyrics list.
 * A [derivedStateOf] over the frame clock, so it only recomposes the lines
 * whose "active" bit actually flipped (a handful of times per song) rather
 * than everything reading the clock.
 */
@Composable
internal fun rememberActiveLyricIndex(
    clock: State<Long>,
    lyrics: List<TimeSyncedLyric>,
): State<Int> = remember(lyrics, clock) {
    derivedStateOf { lyrics.indexOfLast { clock.value >= it.startTimeMs }.coerceAtLeast(0) }
}

/**
 * A word-synced lyric line with the sung part lit, the rest dimmed, and the
 * boundary travelling smoothly across the words in time with the vocal.
 *
 * Two copies of the same text stacked: a dim one, and a bright one clipped in
 * the draw phase to whatever fraction of the width corresponds to
 * [TimeSyncedLyric.revealedChars]. Same string, same style, same layout, so
 * the bright copy lands exactly on top of the dim one and the boundary moves
 * at a steady sub-letter rate instead of jumping a character at a time. Both
 * copies fill the layout width so a centered style (the under-cover preview)
 * keeps them overlaid; a copy that only wrapped its own glyphs would sit at
 * the leading edge while the other centered, and the dimmed words would drift
 * off the highlight.
 *
 * A wrapped line is handled a visual line at a time: the ones the boundary
 * has already passed are lit whole, the one holding the boundary is cut at
 * it, and the ones after it stay with the dim copy. Clipping at a single x
 * across the whole block instead lit the second row of a two-row line in
 * lock-step with the first, which read as two lines sweeping together.
 *
 * The clip is recomputed in the draw phase only; a frame costs one clip and
 * one redraw of already-measured text, no recomposition.
 */
@Composable
internal fun WordSyncedLyricSweepText(
    lyric: TimeSyncedLyric,
    positionMs: State<Long>,
    sungColor: Color,
    unsungColor: Color,
    style: TextStyle,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    textAlign: TextAlign = TextAlign.Left,
) {
    var layout by remember(lyric.text) { mutableStateOf<TextLayoutResult?>(null) }
    Box(modifier = modifier.fillMaxWidth()) {
        Text(
            text = lyric.text,
            style = style.copy(color = unsungColor, textAlign = textAlign),
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { layout = it },
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            text = lyric.text,
            style = style.copy(color = sungColor, textAlign = textAlign),
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { layout = it },
            modifier = Modifier
                .matchParentSize()
                .drawWithContent {
                    val measured = layout ?: return@drawWithContent
                    val now = positionMs.value
                    val revealed = lyric.revealedChars(now)
                    if (revealed <= 0f) return@drawWithContent
                    val textLength = lyric.text.length
                    if (revealed >= textLength) {
                        drawContent()
                        return@drawWithContent
                    }
                    val revealedIndex = revealed.toInt().coerceIn(0, textLength - 1)
                    // Find the visual row holding the boundary: rows before it
                    // are lit whole, rows after it not at all, and only the
                    // boundary row is cut. A single rect spanning the block's
                    // full height instead lit every row at the same x — which
                    // read as two wrapped rows sweeping together.
                    var row = 0
                    while (row < measured.lineCount - 1 &&
                        revealedIndex >= measured.getLineEnd(row, visibleEnd = false)
                    ) {
                        row++
                    }
                    // Interpolate the boundary's x within the character it is
                    // passing through, so the sweep moves continuously rather
                    // than a letter at a time.
                    val fraction = revealed - revealedIndex
                    val left = measured.getHorizontalPosition(revealedIndex, usePrimaryDirection = true)
                    val right = measured.getHorizontalPosition(
                        (revealedIndex + 1).coerceAtMost(textLength),
                        usePrimaryDirection = true,
                    )
                    val boundary = left + (right - left) * fraction
                    val boundaryTop = measured.getLineTop(row)
                    val boundaryBottom = measured.getLineBottom(row)
                    // The boundary row, cut at the boundary.
                    clipRect(left = 0f, top = boundaryTop, right = boundary, bottom = boundaryBottom) {
                        this@drawWithContent.drawContent()
                    }
                    if (row > 0) {
                        // Everything above it is already sung: lit whole.
                        clipRect(left = 0f, top = 0f, right = size.width, bottom = boundaryTop) {
                            this@drawWithContent.drawContent()
                        }
                    }
                },
        )
    }
}

/**
 * A word-synced line under whichever effect the reader picked: the karaoke
 * sweep that fills the sung part across the words, or the word-scale pop
 * that grows the word being sung and settles it back once it is done.
 * Every surface — the fullscreen reader, the preview strip, the card and
 * the tablet's under-cover strip — renders through here, so the pick in
 * Settings retimes them all at once.
 */
@Composable
internal fun WordSyncedLyricText(
    lyric: TimeSyncedLyric,
    positionMs: State<Long>,
    sungColor: Color,
    unsungColor: Color,
    style: TextStyle,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    textAlign: TextAlign = TextAlign.Left,
) {
    if (LyricsOptions.wordSyncEffect == WordSyncEffect.SWEEP) {
        WordSyncedLyricSweepText(
            lyric = lyric,
            positionMs = positionMs,
            sungColor = sungColor,
            unsungColor = unsungColor,
            style = style,
            modifier = modifier,
            maxLines = maxLines,
            textAlign = textAlign,
        )
    } else {
        WordSyncedLyricScaleText(
            lyric = lyric,
            positionMs = positionMs,
            sungColor = sungColor,
            unsungColor = unsungColor,
            style = style,
            modifier = modifier,
            maxLines = maxLines,
            textAlign = textAlign,
        )
    }
}

/**
 * The word-scale effect: the word being sung grows and each finished word
 * settles back, so the highlight climbs the line one word at a time.
 */
@Composable
internal fun WordSyncedLyricScaleText(
    lyric: TimeSyncedLyric,
    positionMs: State<Long>,
    sungColor: Color,
    unsungColor: Color,
    style: TextStyle,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    textAlign: TextAlign = TextAlign.Left,
) {
    val segments = remember(lyric) { lyricScaleSegments(lyric) }
    WordScaleFlowText(
        segments = segments,
        positionMs = positionMs,
        sungColor = sungColor,
        unsungColor = unsungColor,
        style = style,
        modifier = modifier,
        maxLines = maxLines,
        textAlign = textAlign,
    )
}

/** One renderable chunk of a word-synced line: a word with whatever
 *  whitespace trails it, or a run of text no word timing covers. */
internal class WordScaleSegment(
    val text: String,
    val startMs: Long,
    val endMs: Long,
    val isWord: Boolean,
)

private data class WordFlowState(val active: Int, val started: Int)

/**
 * The line as word segments with their timings, splitting on the same
 * text-search rules the reveal curve uses so both effects agree on where
 * each word starts.
 */
internal fun lyricScaleSegments(lyric: TimeSyncedLyric): List<WordScaleSegment> {
    val text = lyric.text
    val words = lyric.words
    if (words.isEmpty()) {
        return listOf(WordScaleSegment(text, lyric.startTimeMs, Long.MAX_VALUE, text.isNotEmpty()))
    }
    val segments = ArrayList<WordScaleSegment>(words.size + 1)
    val firstStart = text.indexOf(words.first().text).takeIf { it >= 0 } ?: 0
    if (firstStart > 0) {
        segments += WordScaleSegment(text.substring(0, firstStart), Long.MAX_VALUE, Long.MAX_VALUE, false)
    }
    var cursor = 0
    words.forEachIndexed { index, word ->
        val start = text.indexOf(word.text, cursor).takeIf { it >= 0 } ?: cursor
        val end = (start + word.text.length).coerceAtMost(text.length)
        val nextStart = if (index + 1 < words.size) {
            text.indexOf(words[index + 1].text, end).takeIf { it >= 0 } ?: text.length
        } else {
            text.length
        }
        val to = nextStart.coerceAtLeast(end).coerceAtMost(text.length)
        val from = start.coerceAtMost(to)
        if (from < to) {
            segments += WordScaleSegment(
                text.substring(from, to),
                word.startMs,
                word.endMs,
                word.text.isNotEmpty(),
            )
        }
        cursor = end
    }
    return segments
}

/** The transcript line as word segments, splitting on the word spans' own
 *  character ranges and holding each word lit until the next one starts —
 *  the same window the sweep's boundary travels. */
internal fun transcriptScaleSegments(line: TranscriptLine): List<WordScaleSegment> {
    val text = line.text
    val words = line.words
    if (words.isEmpty()) {
        return listOf(WordScaleSegment(text, line.startMs, Long.MAX_VALUE, text.isNotEmpty()))
    }
    val segments = ArrayList<WordScaleSegment>(words.size + 1)
    val firstStart = words.first().startChar.coerceIn(0, text.length)
    if (firstStart > 0) {
        segments += WordScaleSegment(text.substring(0, firstStart), Long.MAX_VALUE, Long.MAX_VALUE, false)
    }
    words.forEachIndexed { index, word ->
        val start = word.startChar.coerceIn(0, text.length)
        val next = words.getOrNull(index + 1)
        val to = (next?.startChar ?: text.length).coerceIn(start, text.length)
        val segmentText = text.substring(start, to)
        if (segmentText.isNotEmpty()) {
            segments += WordScaleSegment(
                segmentText,
                word.startMs,
                next?.startMs ?: Long.MAX_VALUE,
                segmentText.isNotBlank(),
            )
        }
    }
    return segments
}

private const val WORD_SCALE_PEAK = 1.2f

/**
 * Word-synced text under the scale effect, laid out as a flow of word
 * segments: each word grows while it is being sung and settles back once
 * it is done, the sung words lit and the coming ones dimmed. The grown
 * word's slot widens with the scale, so it pushes its neighbours apart
 * instead of drawing over them. The per-word state is derived from the
 * frame clock, so a word changing hands costs one recomposition, not one
 * per frame.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WordScaleFlowText(
    segments: List<WordScaleSegment>,
    positionMs: State<Long>,
    sungColor: Color,
    unsungColor: Color,
    style: TextStyle,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    textAlign: TextAlign = TextAlign.Left,
) {
    val flow by remember(segments, positionMs) {
        derivedStateOf {
            val now = positionMs.value
            var active = -1
            var started = -1
            segments.forEachIndexed { index, segment ->
                if (segment.isWord && now >= segment.startMs) {
                    started = index
                    if (now < segment.endMs) active = index
                }
            }
            WordFlowState(active, started)
        }
    }
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(2.dp, textAlign.toFlowAlignment()),
        maxLines = maxLines,
    ) {
        segments.forEachIndexed { index, segment ->
            if (segment.text.isEmpty()) return@forEachIndexed
            val sung = segment.isWord && index <= flow.started
            val scale by animateFloatAsState(
                targetValue = if (index == flow.active) WORD_SCALE_PEAK else 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium,
                ),
                label = "wordScale",
            )
            Text(
                text = segment.text,
                style = style.copy(color = if (sung) sungColor else unsungColor),
                modifier = Modifier
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                        val width = (placeable.width * scale).roundToInt()
                        // The slot widens with the scale and the word rides
                        // centred in it, so the grown word lands on its own
                        // glyphs instead of shifting as it grows.
                        layout(width, placeable.height) {
                            placeable.placeRelative(
                                ((width - placeable.width) / 2f).roundToInt(),
                                0,
                            )
                        }
                    }
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    },
            )
        }
    }
}

private fun TextAlign.toFlowAlignment(): Alignment.Horizontal = when (this) {
    TextAlign.Center -> Alignment.CenterHorizontally
    TextAlign.Right, TextAlign.End -> Alignment.End
    else -> Alignment.Start
}
