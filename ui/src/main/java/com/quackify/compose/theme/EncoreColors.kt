package com.quackify.compose.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color

/**
 * Live color tokens for the Encore Compose UI.
 *
 * Every theme-driven token reads [ThemeOptions.activePalette] (Compose snapshot
 * state), so picking a new theme preset or toggling Pure Black Mode updates
 * every screen, card, sheet, and accent live without restarting the app.
 */
object EncoreColors {
    val Green: Color
        get() = ThemeOptions.activePalette.accent

    val GreenLight: Color
        get() = ThemeOptions.activePalette.accentLight

    val GreenDark: Color
        get() = ThemeOptions.activePalette.accentDark

    val OnAccent: Color
        get() = ThemeOptions.activePalette.onAccent

    val Selected: Color
        get() = ThemeOptions.activePalette.selected

    val PureBlack = Color(0xFF000000)

    /**
     * The app background. Reads Pure Black Mode and the active theme palette
     * as live state: `#000000` with Pure Black Mode on (AMOLED pixels fully
     * off), otherwise the selected theme's main background.
     */
    val Background: Color
        @Composable
        @ReadOnlyComposable
        get() = if (ThemeOptions.pureBlack) PureBlack else ThemeOptions.activePalette.background

    /** Section surface on top of the background; black too under Pure Black Mode. */
    val Surface: Color
        @Composable
        @ReadOnlyComposable
        get() = if (ThemeOptions.pureBlack) PureBlack else ThemeOptions.activePalette.surface

    /** Bottom navigation / player bar surface; black under Pure Black Mode. */
    val PlayerSurface: Color
        @Composable
        @ReadOnlyComposable
        get() = if (ThemeOptions.pureBlack) PureBlack else ThemeOptions.activePalette.playerSurface

    // The static card tones: what non-composable readers (state defaults,
    // color math) keep using when the dynamic properties cannot be read.
    val CardGray = Color(0xFF282828)            // gray_15: Floating mini-player, elevated cards
    val CardElevatedGray = Color(0xFF333333)    // gray_20: Dialogs, sheets, bottom navigation

    /** Card surface; black under Pure Black Mode so cards, sheets and menus follow the background. */
    val Card: Color
        @Composable
        @ReadOnlyComposable
        get() = if (ThemeOptions.pureBlack) PureBlack else ThemeOptions.activePalette.card

    /** Elevated card surface; black under Pure Black Mode like [Card]. */
    val CardElevated: Color
        @Composable
        @ReadOnlyComposable
        get() = if (ThemeOptions.pureBlack) PureBlack else ThemeOptions.activePalette.cardElevated

    val Divider: Color
        get() = ThemeOptions.activePalette.divider

    val Outline = Color(0x33FFFFFF)         // 20% white outline

    val TextPrimary: Color
        get() = ThemeOptions.activePalette.textPrimary

    val TextSecondary: Color
        get() = ThemeOptions.activePalette.textSecondary

    val TextDisabled: Color
        get() = ThemeOptions.activePalette.textDisabled

    val Error = Color(0xFFE91429)
    val Beta = Color(0xFFFFD54F)

    val HeartActive: Color
        get() = ThemeOptions.activePalette.accent

    val ProgressBarBackground = Color(0x33FFFFFF)
    val ScrubberThumb = Color(0xFFFFFFFF)
}

@Immutable
data class EncoreColorScheme(
    val background: Color = Color(0xFF121212),
    val surface: Color = Color(0xFF181818),
    val card: Color = EncoreColors.CardGray,
    val cardElevated: Color = EncoreColors.CardElevatedGray,
    val primary: Color = EncoreColors.Green,
    val onPrimary: Color = EncoreColors.OnAccent,
    val textPrimary: Color = EncoreColors.TextPrimary,
    val textSecondary: Color = EncoreColors.TextSecondary,
    val divider: Color = EncoreColors.Divider,
    val error: Color = EncoreColors.Error
)
