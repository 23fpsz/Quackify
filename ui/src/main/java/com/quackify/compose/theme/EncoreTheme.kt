package com.quackify.compose.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf

private val LocalEncoreColors = staticCompositionLocalOf { EncoreColorScheme() }
private val LocalEncoreTypography = staticCompositionLocalOf { EncoreTypography() }

object EncoreTheme {
    val colors: EncoreColorScheme
        @Composable
        @ReadOnlyComposable
        get() = LocalEncoreColors.current

    val typography: EncoreTypography
        @Composable
        @ReadOnlyComposable
        get() = LocalEncoreTypography.current
}

@Composable
fun EncoreAppTheme(
    content: @Composable () -> Unit
) {
    val colors = EncoreColorScheme(
        background = EncoreColors.Background,
        surface = EncoreColors.Surface,
        card = EncoreColors.Card,
        cardElevated = EncoreColors.CardElevated,
        primary = EncoreColors.Green,
        onPrimary = EncoreColors.OnAccent,
        textPrimary = EncoreColors.TextPrimary,
        textSecondary = EncoreColors.TextSecondary,
        divider = EncoreColors.Divider,
        error = EncoreColors.Error,
    )
    val typography = EncoreTypography()

    val materialColorScheme = darkColorScheme(
        primary = EncoreColors.Green,
        onPrimary = EncoreColors.OnAccent,
        background = EncoreColors.Background,
        surface = EncoreColors.Surface,
        onBackground = EncoreColors.TextPrimary,
        onSurface = EncoreColors.TextPrimary,
        surfaceVariant = EncoreColors.Card,
        onSurfaceVariant = EncoreColors.TextSecondary,
        outline = EncoreColors.Divider,
    )

    CompositionLocalProvider(
        LocalEncoreColors provides colors,
        LocalEncoreTypography provides typography
    ) {
        MaterialTheme(
            colorScheme = materialColorScheme,
            content = content
        )
    }
}
