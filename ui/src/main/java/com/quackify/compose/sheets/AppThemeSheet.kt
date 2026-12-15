package com.quackify.compose.sheets

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quackify.compose.R
import com.quackify.compose.components.animatedNavigationBarsPadding
import com.quackify.compose.theme.AppThemePreset
import com.quackify.compose.theme.EncoreColors
import com.quackify.compose.theme.EncoreTheme
import com.quackify.compose.theme.MAX_CUSTOM_SATURATION
import com.quackify.compose.theme.MIN_CUSTOM_SATURATION
import com.quackify.compose.theme.ThemeOptions
import com.quackify.compose.theme.createCustomThemePalette
import com.quackify.compose.theme.createDynamicThemePalette
import com.quackify.compose.theme.hslToColor
import kotlin.math.roundToInt

/**
 * In-app theme picker sheet inspired by Spotify Premium Suite's predefined
 * dark palettes, Dynamic (Album Art) mode, and Custom Hue/Saturation tinting.
 *
 * Selecting any preset persists it immediately via [ThemeOptions] and updates
 * the live UI (including this sheet) so the user can preview themes before
 * dismissing.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppThemeSheet(
    selectedPreset: AppThemePreset,
    customHue: Int,
    customSaturation: Int,
    onPresetSelected: (AppThemePreset) -> Unit,
    onCustomHueChange: (Int) -> Unit,
    onCustomSaturationChange: (Int) -> Unit,
    onResetCustomTint: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val customPalette = remember(customHue, customSaturation) {
        createCustomThemePalette(customHue, customSaturation)
    }
    val dynamicPalette = remember(ThemeOptions.dynamicSeedColor) {
        createDynamicThemePalette(ThemeOptions.dynamicSeedColor)
    }

    EncoreModalBottomSheet(
        onDismissRequest = onDismiss,
        properties = DarkSystemBarsSheet,
        sheetState = sheetState,
        containerColor = EncoreColors.Card,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(vertical = 10.dp)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color.White.copy(alpha = 0.3f))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .animatedNavigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Text(
                text = stringResource(R.string.app_theme),
                style = EncoreTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp
                ),
                modifier = Modifier.padding(bottom = 4.dp)
            )
            Text(
                text = stringResource(R.string.app_theme_subtitle),
                style = EncoreTheme.typography.bodySmall.copy(color = EncoreColors.TextSecondary),
                modifier = Modifier.padding(bottom = 12.dp)
            )

            AppThemePreset.entries.forEach { preset ->
                val isSelected = preset == selectedPreset
                val (swatchBg, swatchCard, swatchAccent) = when (preset) {
                    AppThemePreset.DYNAMIC -> Triple(
                        dynamicPalette.background,
                        dynamicPalette.card,
                        dynamicPalette.accent,
                    )
                    AppThemePreset.CUSTOM -> Triple(
                        customPalette.background,
                        customPalette.card,
                        customPalette.accent,
                    )
                    else -> Triple(
                        preset.previewBackground,
                        preset.previewCard,
                        preset.previewAccent,
                    )
                }

                ThemePresetRow(
                    preset = preset,
                    isSelected = isSelected,
                    swatchBackground = swatchBg,
                    swatchCard = swatchCard,
                    swatchAccent = swatchAccent,
                    onClick = { onPresetSelected(preset) },
                )
            }

            AnimatedVisibility(
                visible = selectedPreset == AppThemePreset.CUSTOM,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                CustomTintControls(
                    hue = customHue,
                    saturation = customSaturation,
                    palettePreview = listOf(
                        customPalette.background,
                        customPalette.card,
                        customPalette.divider,
                        customPalette.accent,
                    ),
                    onHueChange = onCustomHueChange,
                    onSaturationChange = onCustomSaturationChange,
                    onReset = onResetCustomTint,
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun ThemePresetRow(
    preset: AppThemePreset,
    isSelected: Boolean,
    swatchBackground: Color,
    swatchCard: Color,
    swatchAccent: Color,
    onClick: () -> Unit,
) {
    val rowShape = RoundedCornerShape(12.dp)
    val rowModifier = Modifier
        .fillMaxWidth()
        .padding(vertical = 3.dp)
        .clip(rowShape)
        .then(
            if (isSelected) {
                Modifier
                    .background(EncoreColors.Selected.copy(alpha = 0.55f))
                    .border(1.dp, EncoreColors.Green, rowShape)
            } else {
                Modifier
            }
        )
        .clickable(onClick = onClick)
        .padding(horizontal = 12.dp, vertical = 11.dp)

    Row(
        modifier = rowModifier,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ThemeSwatchBadge(
            background = swatchBackground,
            card = swatchCard,
            accent = swatchAccent,
            isRainbow = preset == AppThemePreset.CUSTOM,
        )

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(preset.labelRes),
                style = EncoreTheme.typography.bodyMedium.copy(
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    color = if (isSelected) EncoreColors.Green else EncoreColors.TextPrimary,
                ),
            )
            preset.descriptionRes?.let { descRes ->
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = stringResource(descRes),
                    style = EncoreTheme.typography.bodySmall.copy(color = EncoreColors.TextSecondary),
                )
            }
        }

        if (isSelected) {
            Icon(
                painter = painterResource(id = R.drawable.encore_icon_check_24),
                contentDescription = stringResource(R.string.selected),
                tint = EncoreColors.Green,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun ThemeSwatchBadge(
    background: Color,
    card: Color,
    accent: Color,
    isRainbow: Boolean,
) {
    val outerModifier = if (isRainbow) {
        Modifier
            .size(30.dp)
            .clip(CircleShape)
            .background(
                Brush.sweepGradient(
                    listOf(
                        Color(0xFFFF3B6B),
                        Color(0xFFFFB800),
                        Color(0xFF34E89E),
                        Color(0xFF38E8FF),
                        Color(0xFFC44DFF),
                        Color(0xFFFF3B6B),
                    )
                )
            )
            .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape)
    } else {
        Modifier
            .size(30.dp)
            .clip(CircleShape)
            .background(
                Brush.linearGradient(
                    listOf(background, card)
                )
            )
            .border(1.5.dp, Color.White.copy(alpha = 0.28f), CircleShape)
    }

    Box(
        modifier = outerModifier,
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(14.dp)
                .clip(CircleShape)
                .background(accent)
                .border(1.dp, Color.Black.copy(alpha = 0.35f), CircleShape)
        )
    }
}

@Composable
private fun CustomTintControls(
    hue: Int,
    saturation: Int,
    palettePreview: List<Color>,
    onHueChange: (Int) -> Unit,
    onSaturationChange: (Int) -> Unit,
    onReset: () -> Unit,
) {
    val hueSpectrum = remember {
        Brush.horizontalGradient(
            listOf(
                hslToColor(0f, 95f, 60f),
                hslToColor(60f, 95f, 60f),
                hslToColor(120f, 95f, 60f),
                hslToColor(180f, 95f, 60f),
                hslToColor(240f, 95f, 60f),
                hslToColor(300f, 95f, 60f),
                hslToColor(360f, 95f, 60f),
            )
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
    ) {
        HorizontalDivider(
            color = EncoreColors.Divider.copy(alpha = 0.5f),
            thickness = 1.dp,
            modifier = Modifier.padding(bottom = 12.dp),
        )

        Text(
            text = stringResource(R.string.theme_custom_tint_title),
            style = EncoreTheme.typography.bodySmallBold.copy(color = EncoreColors.TextSecondary),
            modifier = Modifier.padding(bottom = 8.dp),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.theme_custom_hue),
                style = EncoreTheme.typography.bodySmall.copy(
                    color = EncoreColors.TextPrimary,
                    fontWeight = FontWeight.Medium,
                ),
            )
            Text(
                text = "${hue}\u00B0",
                style = EncoreTheme.typography.bodySmallBold.copy(color = EncoreColors.Green),
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(hueSpectrum)
        )
        Slider(
            value = hue.toFloat(),
            onValueChange = { onHueChange(it.roundToInt()) },
            valueRange = 0f..360f,
            colors = SliderDefaults.colors(
                thumbColor = EncoreColors.Green,
                activeTrackColor = EncoreColors.Green,
                inactiveTrackColor = EncoreColors.Divider.copy(alpha = 0.45f),
            ),
            modifier = Modifier.fillMaxWidth(),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.theme_custom_saturation),
                style = EncoreTheme.typography.bodySmall.copy(
                    color = EncoreColors.TextPrimary,
                    fontWeight = FontWeight.Medium,
                ),
            )
            Text(
                text = "${saturation}%",
                style = EncoreTheme.typography.bodySmallBold.copy(color = EncoreColors.Green),
            )
        }
        Slider(
            value = saturation.toFloat(),
            onValueChange = { onSaturationChange(it.roundToInt()) },
            valueRange = MIN_CUSTOM_SATURATION.toFloat()..MAX_CUSTOM_SATURATION.toFloat(),
            colors = SliderDefaults.colors(
                thumbColor = EncoreColors.Green,
                activeTrackColor = EncoreColors.Green,
                inactiveTrackColor = EncoreColors.Divider.copy(alpha = 0.45f),
            ),
            modifier = Modifier.fillMaxWidth(),
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp, bottom = 10.dp)
                .height(10.dp)
                .clip(RoundedCornerShape(999.dp))
                .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(999.dp)),
        ) {
            palettePreview.forEach { swatch ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(10.dp)
                        .background(swatch)
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(EncoreColors.CardElevated)
                .clickable(onClick = onReset)
                .padding(vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(R.string.theme_custom_reset),
                style = EncoreTheme.typography.bodySmallBold.copy(color = EncoreColors.TextSecondary),
            )
        }
    }
}
