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
 * You may view and audit this source code for personal and educational inspection.
 * Copying, modifying, distributing, or integrating this module (in whole or in part)
 * into any other software or project is strictly prohibited without prior written
 * permission from the author (23fpsz).
 */

package com.quackify.backend.api

import android.content.Context
import com.quackify.backend.core.auth.EncoreAuth
import com.quackify.backend.core.log.Logs
import com.quackify.backend.core.net.Net
import java.net.URLEncoder

private val log = Logs.of(Logs.Module.MELODY)

/**
 * One queued report waiting for its turn on the wire. Reports are tiny and
 * order-free, so a failure costs nothing but a retry of a single line.
 */
internal data class PendingPlayReport(
    val eventName: String,
    val fields: Map<String, String>,
)

/**
 * Serialises finished-listen reports into the flat key=value wire format
 * the account's event ingestion endpoint expects: every field is a
 * percent-encoded pair, fields are joined by newlines, and the event name
 * rides along as the `event` field of the payload.
 *
 * The endpoint is the same one the official clients post their listening
 * telemetry to; filing an equivalent record here is what moves a track
 * into the account's server-side recents after it was listened to — the
 * stream itself only ever proved the audio was fetched.
 */
internal object ListenReportCodec {

    fun encode(report: PendingPlayReport): String =
        (listOf("event" to report.eventName) + report.fields.entries
            .sortedBy { it.key }
            .map { it.key to it.value })
            .joinToString("\n") { (key, value) -> "${enc(key)}=${enc(value)}" }

    private fun enc(raw: String): String =
        URLEncoder.encode(raw, "UTF-8")
}

/**
 * Posts encoded reports to the event ingestion endpoint, one request per
 * report, with the same credentials every other call carries.
 */
internal object ListenReportTransport {

    private const val INGEST_URL = "https://gae-eventserver.spotify.com/events"

    suspend fun deliver(context: Context, report: PendingPlayReport): Boolean {
        val token = EncoreAuth.token(context)
        if (token.isBlank()) {
            log.w("listen report dropped, no token")
            return false
        }
        val headers = buildMap {
            put("Authorization", "Bearer $token")
            put("Content-Type", "application/x-www-form-urlencoded")
            EncoreAuth.clientToken(context).takeIf { it.isNotBlank() }?.let {
                put("client-token", it)
            }
            put("app-platform", "WebPlayer")
            put("Accept", "*/*")
            put("Origin", "https://open.spotify.com")
            put("Referer", "https://open.spotify.com/")
        }
        val response = Net.postJson(
            INGEST_URL,
            ListenReportCodec.encode(report),
            headers,
            tag = "listen-report",
        )
        val ok = response?.ok == true
        if (!ok) {
            log.w("listen report '${report.eventName}' failed " +
                "${response?.code ?: "no response"} ${response?.body?.take(120).orEmpty()}")
        }
        return ok
    }
}
