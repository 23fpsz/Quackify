package com.quackify.compose.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import com.quackify.compose.R
import com.quackify.compose.theme.EncoreColors
import com.quackify.compose.theme.EncoreTheme

/** The speeds the video sheet offers, matching the podcast controls. */
internal val VIDEO_SPEED_OPTIONS = listOf(0.5f, 0.8f, 1f, 1.2f, 1.5f, 2f, 2.5f, 3f, 3.5f)

/**
 * The video player's settings, as a bottom sheet instead of a cramped corner
 * menu: one row per choice, the current pick highlighted, and the transcript
 * toggles only present when an episode actually has one.
 *
 * Both entry points open this same sheet — the gear on the inline video card
 * (which only used to offer quality) and the three-dot in fullscreen (which
 * crammed transcript, translation, language and quality into a dropdown) —
 * so the two no longer teach different models of the same player.
 *
 * [showSpeed] is set for the fullscreen entry, where the transport row has
 * no speed pill of its own; the inline card sits next to the podcast
 * controls that already carry one.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VideoSettingsSheet(
    onDismiss: () -> Unit,
    hasTranscript: Boolean,
    transcriptShown: Boolean,
    onTranscriptToggle: (Boolean) -> Unit,
    translationEnabled: Boolean,
    onTranslationToggle: (Boolean) -> Unit,
    translationLanguageLabel: String,
    onPickTranslationLanguage: () -> Unit,
    videoQualities: List<Int>,
    selectedQuality: Int,
    onVideoQuality: (Int) -> Unit,
    playbackSpeed: Float = 1f,
    onPlaybackSpeed: ((Float) -> Unit)? = null,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = EncoreColors.Card
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 24.dp)
        ) {
            item {
                SheetTitle(text = stringResource(R.string.video_settings))
            }
            if (hasTranscript) {
                item {
                    SheetLabel(text = stringResource(R.string.transcript))
                    SheetSwitchRow(
                        title = if (transcriptShown) {
                            stringResource(R.string.hide_transcript)
                        } else {
                            stringResource(R.string.show_transcript)
                        },
                        checked = transcriptShown,
                        onChange = onTranscriptToggle
                    )
                    if (transcriptShown) {
                        SheetSwitchRow(
                            title = stringResource(R.string.transcript_translation),
                            checked = translationEnabled,
                            onChange = onTranslationToggle
                        )
                        SheetPickRow(
                            title = stringResource(R.string.lyrics_translation_language),
                            value = translationLanguageLabel,
                            onClick = onPickTranslationLanguage
                        )
                    }
                }
            }
            if (onPlaybackSpeed != null) {
                item {
                    SheetLabel(text = stringResource(R.string.playback_speed))
                    VIDEO_SPEED_OPTIONS.forEach { speed ->
                        SheetPickRow(
                            title = speedLabel(speed),
                            selected = playbackSpeed == speed,
                            onClick = { onPlaybackSpeed(speed) }
                        )
                    }
                }
            }
            item {
                SheetLabel(text = stringResource(R.string.video_quality))
                SheetPickRow(
                    title = stringResource(R.string.auto),
                    selected = selectedQuality == 0,
                    onClick = { onVideoQuality(0) }
                )
                videoQualities.forEach { height ->
                    SheetPickRow(
                        title = "${height}p",
                        selected = selectedQuality == height,
                        onClick = { onVideoQuality(height) }
                    )
                }
            }
        }
    }
}

internal fun speedLabel(speed: Float): String =
    if (speed == 1f) "1x" else "${speed}x"

@Composable
private fun SheetTitle(text: String) {
    BasicText(
        text = text,
        style = EncoreTheme.typography.titleMedium.copy(
            fontWeight = FontWeight.Bold,
            color = EncoreColors.TextPrimary
        ),
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
    )
}

@Composable
private fun SheetLabel(text: String) {
    BasicText(
        text = text,
        style = EncoreTheme.typography.marginal.copy(
            color = EncoreColors.TextSecondary,
            fontSize = 12.sp
        ),
        modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp)
    )
}

@Composable
private fun SheetSwitchRow(
    title: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BasicText(
            text = title,
            style = EncoreTheme.typography.bodyMedium.copy(color = EncoreColors.TextPrimary),
            modifier = Modifier.weight(1f)
        )
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedTrackColor = EncoreColors.Green,
                checkedThumbColor = EncoreColors.PureBlack,
                uncheckedTrackColor = EncoreColors.Card,
                uncheckedThumbColor = EncoreColors.TextSecondary
            )
        )
    }
}

@Composable
private fun SheetPickRow(
    title: String,
    value: String? = null,
    selected: Boolean = false,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BasicText(
            text = title,
            style = EncoreTheme.typography.bodyMedium.copy(
                color = if (selected) EncoreColors.Green else EncoreColors.TextPrimary,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
            ),
            modifier = Modifier.weight(1f)
        )
        if (value != null) {
            BasicText(
                text = value,
                style = EncoreTheme.typography.bodyMedium.copy(color = EncoreColors.TextSecondary)
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        if (selected) {
            Icon(
                painter = androidx.compose.ui.res.painterResource(R.drawable.encore_icon_check_24),
                contentDescription = null,
                tint = EncoreColors.Green,
                modifier = Modifier.padding(end = 4.dp)
            )
        }
    }
}
