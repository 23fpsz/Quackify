/*
 *  _   __                          _
 * | | / /                         | |
 * | |/ / _ __ ___  ___ _ __   ___ | |_
 * |    \| '__| _ \/ __| '_ \ / _ \| __|
 * |\  \ | |  __/\__ \ |_) | (_) | |_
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
 * into any other software or project is strictly prohibited without prior written
 * permission from the author (23fpsz).
 */

package com.quackify.app

import android.content.Context
import com.quackify.backend.core.store.AppPrefs
import org.json.JSONObject

/**
 * Where each half-watched episode stands, so the home page can draw the
 * same heard-share line the official client draws under an episode card.
 *
 * Two writers feed it: the playback service, which stamps the live
 * position of the episode on deck every few seconds while it plays, and
 * the show reader, which folds in the server's own remembered position
 * whenever a show page is opened. Reads ask for a fraction by uri; an
 * episode nobody started, or one the server already calls finished,
 * has nothing to draw.
 */
object EpisodeProgressStore {

    private const val PREFS = "quackify.client"
    private const val KEY = "episodeProgress"

    /** How many rows of the diary are kept; episodes are few. */
    private const val LIMIT = 60

    /** The heard share below which nothing is worth drawing. */
    private const val DRAWABLE_SHARE = 0.01f

    /** Stamps the live position of the episode on deck. */
    fun stamp(context: Context, episodeUri: String, positionMs: Long, durationMs: Long) {
        if (!episodeUri.startsWith("spotify:episode:")) return
        if (durationMs <= 0L) return
        write(context) { root ->
            // Re-inserted, not overwritten in place: the trim below drops the
            // first keys, and an in-place put keeps an old key at the front,
            // so the episode being listened to could be the one evicted.
            root.remove(episodeUri)
            root.put(episodeUri, JSONObject()
                .put("at", positionMs.coerceIn(0L, durationMs))
                .put("dur", durationMs)
            )
        }
    }

    /** Folds the server's remembered position for a show's episodes in. */
    fun absorb(context: Context, rows: List<Pair<String, Pair<Long, Long>>>) {
        if (rows.isEmpty()) return
        write(context) { root ->
            rows.forEach { (uri, pos) ->
                val (at, dur) = pos
                if (!uri.startsWith("spotify:episode:") || dur <= 0L) return@forEach
                val known = root.optJSONObject(uri)
                // The server's number wins ties: it is the one every other
                // client also shows.
                if (known == null || known.optLong("at", 0L) <= at) {
                    root.remove(uri)
                    root.put(uri, JSONObject()
                        .put("at", at.coerceIn(0L, dur))
                        .put("dur", dur)
                    )
                }
            }
        }
    }

    /** The heard share of an episode, or null when there is nothing to draw. */
    fun fractionOf(context: Context, episodeUri: String): Float? {
        if (!episodeUri.startsWith("spotify:episode:")) return null
        return fractionIn(read(context), episodeUri)
    }

    /**
     * The drawable heard shares of several episodes, reading and parsing the
     * store once instead of once per episode.
     */
    fun fractionsOf(context: Context, episodeUris: Collection<String>): Map<String, Float> {
        val wanted = episodeUris.filter { it.startsWith("spotify:episode:") }
        if (wanted.isEmpty()) return emptyMap()
        val root = read(context)
        val out = HashMap<String, Float>(wanted.size)
        wanted.forEach { uri -> fractionIn(root, uri)?.let { out[uri] = it } }
        return out
    }

    private fun fractionIn(root: JSONObject, episodeUri: String): Float? {
        val node = root.optJSONObject(episodeUri) ?: return null
        val dur = node.optLong("dur", 0L)
        if (dur <= 0L) return null
        val fraction = (node.optLong("at", 0L).toFloat() / dur).coerceIn(0f, 1f)
        return if (fraction >= DRAWABLE_SHARE && fraction < 1f) fraction else null
    }

    private fun read(context: Context): JSONObject {
        val raw = AppPrefs.prefs(context, PREFS).getString(keyFor(context), null) ?: return JSONObject()
        return runCatching { JSONObject(raw) }.getOrNull() ?: JSONObject()
    }

    private fun write(context: Context, mutate: (JSONObject) -> Unit) {
        val root = read(context)
        mutate(root)
        // Trim to the newest rows so the store cannot grow without end.
        while (root.length() > LIMIT) {
            val oldest = root.keys().asSequence().firstOrNull() ?: break
            root.remove(oldest)
        }
        AppPrefs.prefs(context, PREFS).edit()
            .putString(keyFor(context), root.toString())
            .apply()
    }

    /** Progress belongs to the account that heard it. */
    private fun keyFor(context: Context): String {
        val account = com.quackify.backend.core.auth.EncoreAuth.activeAccountId(context)
        return if (account.isBlank()) KEY else "$KEY.$account"
    }
}
