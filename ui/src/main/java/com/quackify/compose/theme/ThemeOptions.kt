package com.quackify.compose.theme

import android.content.Context
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import com.quackify.backend.core.store.AppPrefs

/**
 * Appearance switches and theme selection held as live Compose snapshot state
 * so every surface reading the theme colors updates immediately without a
 * restart, and persisted in [AppPrefs] under `"quackify.client"`.
 *
 * [pureBlack] swaps backgrounds and card surfaces for true `#000000` so AMOLED
 * panels switch those pixels off entirely, while preserving the active theme's
 * accent and text palette.
 */
object ThemeOptions {

    private const val PREFS = "quackify.client"

    private const val KEY_PURE_BLACK = "pureBlackBackground"
    private const val KEY_THEME_PRESET = "appThemePreset"
    private const val KEY_CUSTOM_HUE = "appThemeCustomHue"
    private const val KEY_CUSTOM_SATURATION = "appThemeCustomSaturation"

    var pureBlack by mutableStateOf(false)
        private set

    var themePreset by mutableStateOf(AppThemePreset.DEFAULT)
        private set

    var customHue by mutableIntStateOf(DEFAULT_CUSTOM_HUE)
        private set

    var customSaturation by mutableIntStateOf(DEFAULT_CUSTOM_SATURATION)
        private set

    /**
     * Dominant artwork color of the currently playing track, fed by the shell
     * so [AppThemePreset.DYNAMIC] adapts live as tracks change.
     */
    var dynamicSeedColor by mutableStateOf<Color?>(null)
        private set

    val activePalette: AppThemePalette by derivedStateOf {
        when (themePreset) {
            AppThemePreset.DYNAMIC -> createDynamicThemePalette(dynamicSeedColor)
            AppThemePreset.CUSTOM -> createCustomThemePalette(customHue, customSaturation)
            else -> themePreset.staticPalette ?: DefaultThemePalette
        }
    }

    fun load(context: Context) {
        val prefs = AppPrefs.prefs(context, PREFS)
        pureBlack = prefs.getBoolean(KEY_PURE_BLACK, false)
        themePreset = AppThemePreset.fromId(prefs.getString(KEY_THEME_PRESET, AppThemePreset.DEFAULT.id))
        customHue = prefs.getInt(KEY_CUSTOM_HUE, DEFAULT_CUSTOM_HUE).coerceIn(0, 360)
        customSaturation = prefs.getInt(KEY_CUSTOM_SATURATION, DEFAULT_CUSTOM_SATURATION)
            .coerceIn(MIN_CUSTOM_SATURATION, MAX_CUSTOM_SATURATION)
    }

    fun setPureBlack(context: Context, value: Boolean) {
        pureBlack = value
        AppPrefs.edit(context, PREFS).putBoolean(KEY_PURE_BLACK, value).apply()
    }

    fun setThemePreset(context: Context, preset: AppThemePreset) {
        themePreset = preset
        AppPrefs.edit(context, PREFS).putString(KEY_THEME_PRESET, preset.id).apply()
    }

    fun setCustomHue(context: Context, hue: Int) {
        val clamped = hue.coerceIn(0, 360)
        customHue = clamped
        AppPrefs.edit(context, PREFS).putInt(KEY_CUSTOM_HUE, clamped).apply()
    }

    fun setCustomSaturation(context: Context, saturation: Int) {
        val clamped = saturation.coerceIn(MIN_CUSTOM_SATURATION, MAX_CUSTOM_SATURATION)
        customSaturation = clamped
        AppPrefs.edit(context, PREFS).putInt(KEY_CUSTOM_SATURATION, clamped).apply()
    }

    fun resetCustomTint(context: Context) {
        customHue = DEFAULT_CUSTOM_HUE
        customSaturation = DEFAULT_CUSTOM_SATURATION
        AppPrefs.edit(context, PREFS)
            .putInt(KEY_CUSTOM_HUE, DEFAULT_CUSTOM_HUE)
            .putInt(KEY_CUSTOM_SATURATION, DEFAULT_CUSTOM_SATURATION)
            .apply()
    }

    fun updateDynamicSeed(color: Color?) {
        if (dynamicSeedColor != color) {
            dynamicSeedColor = color
        }
    }
}
