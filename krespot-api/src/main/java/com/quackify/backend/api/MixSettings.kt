/*
 *  _   __                          _
 * | | / /                         | |
 * | |/ / _ __ ___  ___ _ __   ___ | |_
 * |    \| '__| _ \/ __/ _ \ / _ \| __|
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

package com.quackify.backend.api

import android.content.Context
import com.quackify.backend.core.auth.EncoreAuth
import com.quackify.backend.core.log.Logs
import com.quackify.backend.core.net.Pathfinder

private val log = Logs.of(Logs.Module.SETTINGS)

/**
 * The mixing values on the account, for the mechanism that follows them.
 *
 * Spotify keeps automix and crossfade per device, in its own clients'
 * settings — the account carries no such values today — so the mechanism
 * that follows the account offers every change to it and adopts whatever
 * it carries, and this device's own answers stand whenever it carries
 * none: the fallback is the operative path today, and the channel is
 * laid the day the account starts carrying them.
 */
object MixSettings {

    private const val OP_READ = "accountAttributes"
    private const val FIELD_AUTOMIX = "automixEnabled"
    private const val FIELD_CROSSFADE_MS = "crossfadeMs"

    /** Whatever the account carries of the mixing values; null means neither. */
    data class AccountValues(val automix: Boolean?, val crossfadeMs: Int?)

    /** The account's mixing values, when it carries any. */
    suspend fun pull(context: Context): AccountValues? {
        val token = EncoreAuth.token(context)
        if (token.isBlank()) return null
        val data = Pathfinder.queryPost(context, token, OP_READ, "{}") ?: return null
        val attributes = data.optJSONObject("data")?.optJSONObject("me")
            ?.optJSONObject("account")?.optJSONObject("attributes") ?: return null
        val automix = attributes.takeIf { it.has(FIELD_AUTOMIX) && !it.isNull(FIELD_AUTOMIX) }
            ?.optBoolean(FIELD_AUTOMIX)
        val crossfadeMs = attributes.takeIf { it.has(FIELD_CROSSFADE_MS) && !it.isNull(FIELD_CROSSFADE_MS) }
            ?.optInt(FIELD_CROSSFADE_MS)
        if (automix == null && crossfadeMs == null) return null
        log.i("mix pull: automix=$automix crossfadeMs=$crossfadeMs")
        return AccountValues(automix = automix, crossfadeMs = crossfadeMs)
    }

    /**
     * Offers the mixing values to the account. Whether it takes them is its
     * answer — an account that carries no such values declines, and this
     * device's own values stand.
     */
    suspend fun push(context: Context, automix: Boolean? = null, crossfadeMs: Int? = null): Boolean {
        var ok = true
        automix?.let { ok = Settings.setAttribute(context, FIELD_AUTOMIX, it) && ok }
        crossfadeMs?.let { ok = Settings.setAttribute(context, FIELD_CROSSFADE_MS, it) && ok }
        return ok
    }
}
