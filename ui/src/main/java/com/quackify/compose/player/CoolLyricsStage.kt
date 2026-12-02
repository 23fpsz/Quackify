package com.quackify.compose.player

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quackify.compose.theme.EncoreAnimation
import com.quackify.compose.theme.EncoreTheme

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
internal fun CoolLyricsStage(
    lyrics: List<TimeSyncedLyric>,
    clockMs: State<Long>,
    activeIndex: Int,
    ink: Color,
    palette: DeepFeelPalette,
    glowPhases: DeepFeelGlowPhases?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    DisposableEffect(Unit) {
        val activity = context.findActivity()
        val previous = activity?.requestedOrientation
        if (activity != null) {
            runCatching {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }
        }
        onDispose {
            if (activity != null && previous != null) {
                runCatching { activity.requestedOrientation = previous }
            }
        }
    }
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val edgePx = with(density) { 8.dp.toPx() }
        val availablePx = (constraints.maxWidth - edgePx * 2).coerceAtLeast(1f)
        val reserveTranslation = remember(lyrics) { lyrics.any { it.translation.isNotBlank() } }
        val textMeasurer = rememberTextMeasurer()
        val wordGapPx = with(density) { 13.dp.toPx() }
        val wordStyle = EncoreTheme.typography.titleLarge.copy(
            fontSize = 34.sp,
            lineHeight = 40.sp,
            fontWeight = FontWeight.Bold,
        )
        AnimatedContent(
            targetState = activeIndex,
            transitionSpec = {
                (
                    fadeIn(
                        tween(
                            durationMillis = 340,
                            delayMillis = 300,
                            easing = EncoreAnimation.DecelerateInterpolator
                        )
                    ) + slideInVertically(
                        tween(
                            durationMillis = 340,
                            delayMillis = 300,
                            easing = EncoreAnimation.DecelerateInterpolator
                        )
                    ) { full -> full / 12 } + scaleIn(
                        initialScale = 0.94f,
                        animationSpec = tween(
                            durationMillis = 340,
                            delayMillis = 300,
                            easing = EncoreAnimation.DecelerateInterpolator
                        )
                    )
                    ) togetherWith (
                    fadeOut(tween(durationMillis = 300, easing = EncoreAnimation.DecelerateInterpolator)) +
                        slideOutVertically(tween(durationMillis = 300, easing = EncoreAnimation.DecelerateInterpolator)) { full -> -full / 14 } +
                        scaleOut(
                            targetScale = 0.94f,
                            animationSpec = tween(durationMillis = 300, easing = EncoreAnimation.DecelerateInterpolator)
                        )
                    )
            },
            label = "coolLineCrossfade",
            modifier = Modifier.fillMaxSize(),
        ) { index ->
            val line = lyrics.getOrNull(index)
            if (line == null) {
                Box(modifier = Modifier.fillMaxSize())
            } else {
                val revealWords = remember(line) {
                    if (line.isWordSynced) {
                        line.words.map { it.text to it.startMs }
                    } else {
                        listOf(line.text to line.startTimeMs)
                    }
                }
                val visibleCount by remember(line) {
                    derivedStateOf { revealWords.count { clockMs.value >= it.second } }
                }
                val naturalWidthPx = remember(line) {
                    val widths = revealWords.map { word ->
                        textMeasurer.measure(word.first, wordStyle).size.width
                    }
                    widths.sum() + wordGapPx * (widths.size - 1).coerceAtLeast(0)
                }.toFloat()
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .deepFeelLineGlow(
                                palette = palette,
                                phases = glowPhases,
                                progress = 1f
                            )
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(13.dp),
                            modifier = Modifier
                                .wrapContentWidth(unbounded = true)
                                .animateContentSize(
                                    animationSpec = tween(
                                        durationMillis = 320,
                                        easing = EncoreAnimation.DecelerateInterpolator
                                    )
                                )
                                .graphicsLayer {
                                    val fit = availablePx / naturalWidthPx.coerceAtLeast(1f)
                                    scaleX = fit
                                    scaleY = fit
                                },
                        ) {
                            revealWords.take(visibleCount).forEach { (word, startMs) ->
                                CoolWordReveal(
                                    text = word,
                                    startMs = startMs,
                                    clockMs = clockMs,
                                    ink = ink,
                                    style = wordStyle,
                                )
                            }
                        }
                    }
                    if (reserveTranslation) {
                        CoolTranslationSlot(
                            translation = line.translation,
                            completeAtMs = line.words.lastOrNull()?.endMs ?: line.startTimeMs,
                            clockMs = clockMs,
                            ink = ink,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CoolWordReveal(
    text: String,
    startMs: Long,
    clockMs: State<Long>,
    ink: Color,
    style: TextStyle,
) {
    val revealed by remember(startMs) { derivedStateOf { clockMs.value >= startMs } }
    val progress by animateFloatAsState(
        targetValue = if (revealed) 1f else 0f,
        animationSpec = tween(durationMillis = 360, easing = EncoreAnimation.DecelerateInterpolator),
        label = "coolWordReveal",
    )
    Text(
        text = text,
        style = style.copy(color = ink),
        softWrap = false,
        maxLines = 1,
        overflow = TextOverflow.Visible,
        modifier = Modifier.graphicsLayer {
            alpha = progress
            translationY = (1f - progress) * size.height * 0.18f
            val scale = 0.86f + 0.14f * progress
            scaleX = scale
            scaleY = scale
        },
    )
}

@Composable
private fun ColumnScope.CoolTranslationSlot(
    translation: String,
    completeAtMs: Long,
    clockMs: State<Long>,
    ink: Color,
) {
    val complete by remember(completeAtMs) {
        derivedStateOf { clockMs.value >= completeAtMs }
    }
    AnimatedVisibility(
        visible = complete && translation.isNotBlank(),
        modifier = Modifier.heightIn(min = 46.dp),
        enter = fadeIn(
            tween(durationMillis = 420, easing = EncoreAnimation.DecelerateInterpolator)
        ) + slideInVertically(
            tween(durationMillis = 420, easing = EncoreAnimation.DecelerateInterpolator)
        ) { full -> full / 4 },
        exit = fadeOut(
            tween(durationMillis = 240, easing = EncoreAnimation.DecelerateInterpolator)
        ) + slideOutVertically(
            tween(durationMillis = 240, easing = EncoreAnimation.DecelerateInterpolator)
        ) { full -> full / 4 },
    ) {
        Text(
            text = translation,
            style = EncoreTheme.typography.bodyMedium.copy(
                fontSize = 15.sp,
                lineHeight = 21.sp,
                color = ink.copy(alpha = 0.55f),
            ),
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp, start = 16.dp, end = 16.dp),
        )
    }
}
