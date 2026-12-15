package com.quackify.compose.theme

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.quackify.compose.R
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Color tokens for a single app theme.
 *
 * Inspired by the Spotify Premium Suite theme system: every preset carries a
 * coordinated dark surface hierarchy (main background, secondary surface,
 * player/navigation surface, cards, elevated sheets, dividers, and high-contrast
 * text) paired with a signature accent color.
 */
@Immutable
data class AppThemePalette(
    val background: Color,
    val surface: Color,
    val playerSurface: Color,
    val card: Color,
    val cardElevated: Color,
    val divider: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textDisabled: Color,
    val accent: Color,
    val accentLight: Color,
    val accentDark: Color,
    val selected: Color,
    val onAccent: Color = contrastOnAccent(accent),
)

/**
 * Predefined app themes available in Settings -> Personalization.
 *
 * The stable [id] is persisted in [com.quackify.backend.core.store.AppPrefs]
 * so the chosen theme survives app restarts.
 */
enum class AppThemePreset(
    val id: String,
    @StringRes val labelRes: Int,
    @StringRes val descriptionRes: Int? = null,
    val previewBackground: Color,
    val previewCard: Color,
    val previewAccent: Color,
    internal val staticPalette: AppThemePalette? = null,
) {
    DEFAULT(
        id = "default",
        labelRes = R.string.theme_preset_default,
        descriptionRes = R.string.theme_preset_default_desc,
        previewBackground = Color(0xFF121212),
        previewCard = Color(0xFF282828),
        previewAccent = Color(0xFF1DB954),
        staticPalette = DefaultThemePalette,
    ),

    DYNAMIC(
        id = "dynamic",
        labelRes = R.string.theme_preset_dynamic,
        descriptionRes = R.string.theme_preset_dynamic_desc,
        previewBackground = Color(0xFF170822),
        previewCard = Color(0xFF271038),
        previewAccent = Color(0xFFE34CFF),
    ),

    HYPER_PLUM(
        id = "hyper-plum",
        labelRes = R.string.theme_preset_hyper_plum,
        previewBackground = Color(0xFF16051F),
        previewCard = Color(0xFF250B35),
        previewAccent = Color(0xFFFF3EDB),
        staticPalette = AppThemePalette(
            background = Color(0xFF16051F),
            surface = Color(0xFF100319),
            playerSurface = Color(0xFF12041C),
            card = Color(0xFF250B35),
            cardElevated = Color(0xFF2A0D3B),
            divider = Color(0xFF602779),
            textPrimary = Color(0xFFFFF5FF),
            textSecondary = Color(0xFFE6C5F3),
            textDisabled = Color(0xFF9F7CAE),
            accent = Color(0xFFFF3EDB),
            accentLight = Color(0xFFFF85EB),
            accentDark = Color(0xFFD12AB4),
            selected = Color(0xFF54145A),
        ),
    ),

    NEBULA_BLUE(
        id = "nebula-blue",
        labelRes = R.string.theme_preset_nebula_blue,
        previewBackground = Color(0xFF071333),
        previewCard = Color(0xFF0E2350),
        previewAccent = Color(0xFF38E8FF),
        staticPalette = AppThemePalette(
            background = Color(0xFF071333),
            surface = Color(0xFF050D24),
            playerSurface = Color(0xFF07102B),
            card = Color(0xFF0E2350),
            cardElevated = Color(0xFF102A5D),
            divider = Color(0xFF26538A),
            textPrimary = Color(0xFFF3F8FF),
            textSecondary = Color(0xFFB8D7FA),
            textDisabled = Color(0xFF7294BC),
            accent = Color(0xFF38E8FF),
            accentLight = Color(0xFF83F2FF),
            accentDark = Color(0xFF1FBED6),
            selected = Color(0xFF104B71),
        ),
    ),

    INFERNO_BLAST(
        id = "inferno-blast",
        labelRes = R.string.theme_preset_inferno_blast,
        previewBackground = Color(0xFF21070B),
        previewCard = Color(0xFF3A0C12),
        previewAccent = Color(0xFFFF4B25),
        staticPalette = AppThemePalette(
            background = Color(0xFF21070B),
            surface = Color(0xFF180509),
            playerSurface = Color(0xFF1D0609),
            card = Color(0xFF3A0C12),
            cardElevated = Color(0xFF430D12),
            divider = Color(0xFF762B2C),
            textPrimary = Color(0xFFFFF4F1),
            textSecondary = Color(0xFFF2BDB6),
            textDisabled = Color(0xFFB47C75),
            accent = Color(0xFFFF4B25),
            accentLight = Color(0xFFFF8054),
            accentDark = Color(0xFFD63918),
            selected = Color(0xFF6E1B1C),
        ),
    ),

    ELECTRIC_LIME(
        id = "electric-lime",
        labelRes = R.string.theme_preset_electric_lime,
        previewBackground = Color(0xFF071A0C),
        previewCard = Color(0xFF0D2A14),
        previewAccent = Color(0xFFB5FF00),
        staticPalette = AppThemePalette(
            background = Color(0xFF071A0C),
            surface = Color(0xFF041208),
            playerSurface = Color(0xFF06160A),
            card = Color(0xFF0D2A14),
            cardElevated = Color(0xFF123519),
            divider = Color(0xFF2E7339),
            textPrimary = Color(0xFFF3FFF2),
            textSecondary = Color(0xFFBDE9C0),
            textDisabled = Color(0xFF7AA77E),
            accent = Color(0xFFB5FF00),
            accentLight = Color(0xFFD0FF58),
            accentDark = Color(0xFF92CE00),
            selected = Color(0xFF245019),
        ),
    ),

    POLAR_FREEZE(
        id = "polar-freeze",
        labelRes = R.string.theme_preset_polar_freeze,
        previewBackground = Color(0xFF041B22),
        previewCard = Color(0xFF0A303A),
        previewAccent = Color(0xFF42E9FF),
        staticPalette = AppThemePalette(
            background = Color(0xFF041B22),
            surface = Color(0xFF03151B),
            playerSurface = Color(0xFF041920),
            card = Color(0xFF0A303A),
            cardElevated = Color(0xFF0C3944),
            divider = Color(0xFF247483),
            textPrimary = Color(0xFFF1FDFF),
            textSecondary = Color(0xFFBCEBF2),
            textDisabled = Color(0xFF75AAB3),
            accent = Color(0xFF42E9FF),
            accentLight = Color(0xFF8BF3FF),
            accentDark = Color(0xFF22C2D8),
            selected = Color(0xFF155565),
        ),
    ),

    LAVA_GLOW(
        id = "lava-glow",
        labelRes = R.string.theme_preset_lava_glow,
        previewBackground = Color(0xFF221007),
        previewCard = Color(0xFF3B1B0B),
        previewAccent = Color(0xFFFF941F),
        staticPalette = AppThemePalette(
            background = Color(0xFF221007),
            surface = Color(0xFF170C05),
            playerSurface = Color(0xFF1B0E06),
            card = Color(0xFF3B1B0B),
            cardElevated = Color(0xFF46200C),
            divider = Color(0xFF8C4C1C),
            textPrimary = Color(0xFFFFF6EA),
            textSecondary = Color(0xFFF2D0AF),
            textDisabled = Color(0xFFB38E6B),
            accent = Color(0xFFFF941F),
            accentLight = Color(0xFFFFB65C),
            accentDark = Color(0xFFD67811),
            selected = Color(0xFF713713),
        ),
    ),

    STARBURST(
        id = "starburst",
        labelRes = R.string.theme_preset_starburst,
        previewBackground = Color(0xFF220719),
        previewCard = Color(0xFF3D0C2D),
        previewAccent = Color(0xFFFF3FA8),
        staticPalette = AppThemePalette(
            background = Color(0xFF220719),
            surface = Color(0xFF180513),
            playerSurface = Color(0xFF1D0616),
            card = Color(0xFF3D0C2D),
            cardElevated = Color(0xFF480F36),
            divider = Color(0xFF8C2B6C),
            textPrimary = Color(0xFFFFF3FA),
            textSecondary = Color(0xFFF4C2DE),
            textDisabled = Color(0xFFB37E9C),
            accent = Color(0xFFFF3FA8),
            accentLight = Color(0xFFFF83BD),
            accentDark = Color(0xFFD42A89),
            selected = Color(0xFF741F59),
        ),
    ),

    CUSTOM(
        id = "custom",
        labelRes = R.string.theme_preset_custom,
        descriptionRes = R.string.theme_preset_custom_desc,
        previewBackground = Color(0xFF160722),
        previewCard = Color(0xFF280E3D),
        previewAccent = Color(0xFFC44DFF),
    );

    companion object {
        fun fromId(id: String?): AppThemePreset =
            entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}

internal const val DEFAULT_CUSTOM_HUE = 278
internal const val DEFAULT_CUSTOM_SATURATION = 92
internal const val MIN_CUSTOM_SATURATION = 45
internal const val MAX_CUSTOM_SATURATION = 100

internal val DefaultThemePalette = AppThemePalette(
    background = Color(0xFF121212),
    surface = Color(0xFF181818),
    playerSurface = Color(0xFF000000),
    card = Color(0xFF282828),
    cardElevated = Color(0xFF333333),
    divider = Color(0xFF535353),
    textPrimary = Color(0xFFFFFFFF),
    textSecondary = Color(0xFFB3B3B3),
    textDisabled = Color(0xFF7F7F7F),
    accent = Color(0xFF1DB954),
    accentLight = Color(0xFF1ED760),
    accentDark = Color(0xFF169C46),
    selected = Color(0xFF243B2B),
    onAccent = Color(0xFF000000),
)

/**
 * Rich violet fallback used for [AppThemePreset.DYNAMIC] until a track's
 * album artwork color is available.
 */
internal val DynamicFallbackPalette = AppThemePalette(
    background = Color(0xFF170822),
    surface = Color(0xFF100519),
    playerSurface = Color(0xFF13061D),
    card = Color(0xFF271038),
    cardElevated = Color(0xFF301243),
    divider = Color(0xFF77369A),
    textPrimary = Color(0xFFFFF7FF),
    textSecondary = Color(0xFFE4C9F1),
    textDisabled = Color(0xFFA080B2),
    accent = Color(0xFFE34CFF),
    accentLight = Color(0xFFF08AFF),
    accentDark = Color(0xFFBC31D9),
    selected = Color(0xFF4D1D68),
)

/**
 * Generates a custom dark palette from [hue] (0..360) and [saturation] (45..100),
 * following the userscript's `createCustomPalette` surface/accent ratios.
 */
fun createCustomThemePalette(hue: Int, saturation: Int): AppThemePalette {
    val safeHue = hue.coerceIn(0, 360).toFloat()
    val safeSaturation = saturation.coerceIn(MIN_CUSTOM_SATURATION, MAX_CUSTOM_SATURATION).toFloat()
    val surfaceSaturation = (safeSaturation * 0.86f).coerceIn(42f, 86f)
    val accentSaturation = (safeSaturation + 10f).coerceIn(76f, 100f)

    fun surface(lightness: Float, extraSaturation: Float = 0f): Color =
        hslToColor(safeHue, (surfaceSaturation + extraSaturation).coerceIn(0f, 100f), lightness)

    val accent = hslToColor(safeHue, accentSaturation, 63f)
    val accentLight = hslToColor(safeHue, accentSaturation, 72f)
    val accentDark = hslToColor(safeHue, accentSaturation, 52f)

    return AppThemePalette(
        background = surface(9f),
        surface = surface(7f, 2f),
        playerSurface = surface(8f, 1f),
        card = surface(15f),
        cardElevated = surface(17f, 1f),
        divider = surface(37f, -6f),
        textPrimary = Color(0xFFFFF9FF),
        textSecondary = Color(0xFFE4DAED),
        textDisabled = Color(0xFF9B8FA8),
        accent = accent,
        accentLight = accentLight,
        accentDark = accentDark,
        selected = surface(28f),
    )
}

/**
 * Derives a dark theme palette from the currently playing track's dominant
 * artwork [seedColor]. Monochrome/near-grayscale covers resolve to a sleek
 * charcoal palette rather than an awkward muddy tint; null falls back to
 * [DynamicFallbackPalette].
 */
fun createDynamicThemePalette(seedColor: Color?): AppThemePalette {
    if (seedColor == null) return DynamicFallbackPalette
    val hsl = rgbToHsl(seedColor)
    val hue = hsl[0]
    val rawSaturation = hsl[1]

    if (rawSaturation < 0.24f) {
        return AppThemePalette(
            background = hslToColor(0f, 0f, 9f),
            surface = hslToColor(0f, 0f, 7f),
            playerSurface = hslToColor(0f, 0f, 8f),
            card = hslToColor(0f, 0f, 15f),
            cardElevated = hslToColor(0f, 0f, 17f),
            divider = hslToColor(0f, 0f, 37f),
            textPrimary = Color(0xFFFFFFFF),
            textSecondary = Color(0xFFD9D9D9),
            textDisabled = Color(0xFF8E8E8E),
            accent = hslToColor(0f, 0f, 72f),
            accentLight = hslToColor(0f, 0f, 85f),
            accentDark = hslToColor(0f, 0f, 58f),
            selected = hslToColor(0f, 0f, 28f),
        )
    }

    val sampleSaturation = rawSaturation.coerceIn(0.24f, 1f)
    val surfaceSaturation = (48f + sampleSaturation * 30f).coerceIn(55f, 80f)
    val accentSaturation = (sampleSaturation * 100f + 12f).coerceIn(84f, 100f)

    val accent = hslToColor(hue, accentSaturation, 63f)
    val accentLight = hslToColor(hue, accentSaturation, 72f)
    val accentDark = hslToColor(hue, accentSaturation, 52f)

    return AppThemePalette(
        background = hslToColor(hue, surfaceSaturation, 9f),
        surface = hslToColor(hue, (surfaceSaturation + 2f).coerceAtMost(100f), 7f),
        playerSurface = hslToColor(hue, (surfaceSaturation + 1f).coerceAtMost(100f), 8f),
        card = hslToColor(hue, surfaceSaturation, 15f),
        cardElevated = hslToColor(hue, (surfaceSaturation + 1f).coerceAtMost(100f), 17f),
        divider = hslToColor(hue, (surfaceSaturation - 6f).coerceAtLeast(42f), 37f),
        textPrimary = Color(0xFFFFF9FF),
        textSecondary = Color(0xFFE8DDF0),
        textDisabled = Color(0xFF9F91AB),
        accent = accent,
        accentLight = accentLight,
        accentDark = accentDark,
        selected = hslToColor(hue, surfaceSaturation, 28f),
    )
}

internal fun contrastOnAccent(accent: Color): Color {
    val l = accent.luminance()
    val contrastBlack = (l + 0.05f) / 0.05f
    val contrastWhite = 1.05f / (l + 0.05f)
    return if (contrastBlack >= contrastWhite) Color(0xFF000000) else Color(0xFFFFFFFF)
}

internal fun hslToColor(
    hueDegrees: Float,
    saturationPercent: Float,
    lightnessPercent: Float,
): Color {
    val h = ((hueDegrees % 360f) + 360f) % 360f
    val s = (saturationPercent / 100f).coerceIn(0f, 1f)
    val l = (lightnessPercent / 100f).coerceIn(0f, 1f)
    val c = (1f - abs(2f * l - 1f)) * s
    val x = c * (1f - abs((h / 60f) % 2f - 1f))
    val m = l - c / 2f
    val (r1, g1, b1) = when {
        h < 60f -> Triple(c, x, 0f)
        h < 120f -> Triple(x, c, 0f)
        h < 180f -> Triple(0f, c, x)
        h < 240f -> Triple(0f, x, c)
        h < 300f -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    return Color(
        red = (r1 + m).coerceIn(0f, 1f),
        green = (g1 + m).coerceIn(0f, 1f),
        blue = (b1 + m).coerceIn(0f, 1f),
        alpha = 1f,
    )
}

private fun rgbToHsl(color: Color): FloatArray {
    val r = color.red
    val g = color.green
    val b = color.blue
    val cMax = max(r, max(g, b))
    val cMin = min(r, min(g, b))
    val delta = cMax - cMin
    val l = (cMax + cMin) / 2f
    val s = if (delta == 0f) {
        0f
    } else {
        delta / (1f - abs(2f * l - 1f))
    }
    val h = when {
        delta == 0f -> 0f
        cMax == r -> 60f * (((g - b) / delta) % 6f)
        cMax == g -> 60f * (((b - r) / delta) + 2f)
        else -> 60f * (((r - g) / delta) + 4f)
    }
    val normalizedHue = ((h % 360f) + 360f) % 360f
    return floatArrayOf(normalizedHue, s.coerceIn(0f, 1f), l.coerceIn(0f, 1f))
}
