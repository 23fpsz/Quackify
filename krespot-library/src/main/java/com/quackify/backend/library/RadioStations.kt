/*
 *  _   __                          _
 * | | / /                         | |
 * | |/ / _ __ ___  ___ _ __   ___ | |_
 * |    \| '__/ _ \/ __/ _ \ / _ \| __|
 * | |\  \ | |  __/\__ \ |_) | (_) | |_
 * \_| \_/_|  \___||___/ .__/ \___/ \__|
 *                     | |
 *                     |_|
 *
 * Copyright (c) 2026 23fpsz (Quackify). All Rights Reserved.
 * Original repository: https://github.com/23fpsz/Quackify
 *
 * PROPRIETARY / SOURCE-AVAILABLE MODULE:
 * You may view and audit this source code for personal or educational inspection.
 * Copying, modifying, distributing, or integrating this module (in whole or in part)
 * into any other software or project is strictly prohibited without the prior
 * written permission of the author (23fpsz).
 */

package com.quackify.backend.library

import android.content.Context
import com.quackify.backend.core.store.AppPrefs
import com.quackify.backend.model.TrackRow

/**
 * The station playlists the radio flows generate, remembered by URI.
 *
 * A station is born with every generated row landing at its top, so the
 * raw position order the catalogue answers runs newest-first — while
 * Spotify's own radio reads a station the other way round, the seed
 * first and each generation in the order it was made. Stations wear
 * ordinary spotify:playlist: URIs, indistinguishable from a made one on
 * sight, so every URI the radio flows resolve is remembered here, and
 * the playlist pages turn around for those alone.
 */
internal object RadioStations {

    private const val STORE = "quackify.client"
    private const val KEY = "radioStationUris"

    /** The set's join on the wire, the same one the prefs migration uses. */
    private const val SEP = ""

    /** Remembers a station the radio flows resolved; repeated URIs land once. */
    fun register(context: Context, uri: String) {
        if (uri.isBlank() || isStation(context, uri)) return
        val current = AppPrefs.getString(context, STORE, KEY, "").orEmpty()
        AppPrefs.putString(context, STORE, KEY, if (current.isBlank()) uri else "$current$SEP$uri")
    }

    /** Whether a playlist URI is one of the app's remembered stations. */
    fun isStation(context: Context, uri: String): Boolean {
        if (uri.isBlank()) return false
        val known = AppPrefs.getString(context, STORE, KEY, "").orEmpty()
        return known.isNotBlank() && known.split(SEP).contains(uri)
    }

    /**
     * One page of station rows in generation order: the raw page runs
     * newest-first, so each page turns around on its own, and later
     * pages append behind earlier ones the way the generations were
     * made — the seed first. Ordinary playlists pass through as they
     * came.
     */
    fun inGenerationOrder(context: Context, uri: String, rows: List<TrackRow>): List<TrackRow> =
        if (rows.size > 1 && isStation(context, uri)) rows.asReversed() else rows
}
