/*
 *  _   __                          _
 * | | / /                         | |
 * | |/ / _ __ ___  ___ _ __   ___ | |_
 * |    \| '__| _ \/ __| '_ \ / _ \| __|
 * |\  \ | |  __/\__ \ |_) | (_) | |_
 * \_| \_/_|  \___||___/ .__/ \___/ \__|
 *                     |_|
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

package com.quackify.backend.player

import android.content.Context
import com.quackify.backend.core.store.AppPrefs

/**
 * The runtime switches of the native analysis engine. Every switch defaults
 * to the native path; the persisted fallback keeps the old Kotlin analyzer
 * reachable for comparison and for devices the library refuses to load on.
 */
internal object AutomixToggles {

    private const val STORE = "quackify.automix"

    private const val KEY_ENABLE_BEAT = "automix.enableBeat"

    private const val KEY_KOTLIN_FALLBACK = "automix.kotlinFallback"

    fun enableBeat(context: Context): Boolean =
        AppPrefs.getBoolean(context, STORE, KEY_ENABLE_BEAT, true)

    fun kotlinFallback(context: Context): Boolean =
        AppPrefs.getBoolean(context, STORE, KEY_KOTLIN_FALLBACK, false)

    fun nativePreferred(context: Context): Boolean =
        enableBeat(context) && !kotlinFallback(context)
}
