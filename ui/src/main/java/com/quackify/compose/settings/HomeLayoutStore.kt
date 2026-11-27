/*
 *  _   __                          _
 * | | / /                         | |
 * | |/ / _ __ ___  ___ _ __   ___ | |_
 * |    \| '__| _ \/ __| '_ \ / _ \| __|
 * |\  \ | |  __/\__ \ |_) | (_) | |_
 * \_| \/_|  \___||___/ .__/ \___/ \__|
 *                     | |
 *                     |_|
 *
 * Copyright (c) 2026 23fpsz (Quackify). All Rights Reserved.
 * Original repository: https://github.com/23fpsz/Quackify
 *
 * PROPRIETARY / SOURCE-AVAILABLE MODULE:
 * You may view and audit this source code for personal or educational inspection.
 * Copying, modifying, distributing, or integrating this module (in whole or in part)
 * into any other software or project is strictly prohibited without prior written
 * permission from the author (23fpsz).
 */

package com.quackify.compose.settings

import android.content.Context
import com.quackify.backend.core.store.AppPrefs

/**
 * The home screen's own layout knobs: whether the daypart greeting opens
 * the page and how large the shortcut grid may grow. The official client
 * keeps these fixed; here they are the user's to turn, read straight from
 * the store so the home screen rebuilds without a restart.
 */
object HomeLayoutStore {

    private const val PREFS = "quackify.client"

    private const val KEY_GREETING = "homeGreetingVisible"

    private const val KEY_SHORTCUTS = "homeShortcutCount"

    /** The greeting's default: shown, as it always was. */
    const val DEFAULT_GREETING = true

    /** The shortcut grid's default size: two rows of four tiles. */
    const val DEFAULT_SHORTCUTS = 8

    fun greetingVisible(context: Context): Boolean =
        AppPrefs.prefs(context, PREFS).getBoolean(KEY_GREETING, DEFAULT_GREETING)

    fun shortcutCount(context: Context): Int =
        AppPrefs.prefs(context, PREFS).getInt(KEY_SHORTCUTS, DEFAULT_SHORTCUTS)
            .coerceIn(MIN_SHORTCUTS, MAX_SHORTCUTS)

    fun setGreetingVisible(context: Context, visible: Boolean) {
        AppPrefs.prefs(context, PREFS).edit().putBoolean(KEY_GREETING, visible).apply()
    }

    fun setShortcutCount(context: Context, count: Int) {
        AppPrefs.prefs(context, PREFS).edit()
            .putInt(KEY_SHORTCUTS, count.coerceIn(MIN_SHORTCUTS, MAX_SHORTCUTS))
            .apply()
    }

    const val MIN_SHORTCUTS = 0

    const val MAX_SHORTCUTS = 16
}
