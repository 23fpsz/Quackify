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

package com.quackify.backend.player.loudness

import com.quackify.backend.core.log.Logs

private val log = Logs.of(Logs.Module.PLAYER)

/**
 * The JNI face of the native loudness core. The measurement streams: the
 * state opens with the sample rate, the decoded PCM walks through in
 * chunks as it arrives, and the final call returns the integrated
 * loudness and the true peak with the status riding first. Nothing here
 * shares code or state with the automix engine — the decibel answers
 * the limiter trusts come from this library alone.
 */
internal object LoudnessNative {

    data class Measure(
        val status: Int,
        val lufs: Double,
        val truePeakDb: Double,
        val blocks: Long,
    ) {
        fun ok(): Boolean = status == STATUS_OK
        fun silent(): Boolean = status == STATUS_SILENT
    }

    const val STATUS_OK = 0
    const val STATUS_SILENT = 4

    @Volatile
    private var available: Boolean? = null

    fun available(): Boolean = available ?: run {
        val loaded = runCatching { System.loadLibrary("loudnessnative") }
            .onFailure { error -> log.w("loudness native unavailable: ${error.message}") }
            .isSuccess
        available = loaded
        loaded
    }

    /**
     * One window's integrated loudness and true peak over the chunked
     * mono PCM. Null means the arguments never reached the core — a dead
     * rate or an empty window — which the caller reads as "nothing to
     * say", never as a failure to surface.
     */
    fun measure(chunks: List<FloatArray>, sampleRate: Int): Measure? {
        if (!available()) return null
        if (chunks.isEmpty() || sampleRate <= 0) return null
        return runCatching {
            val handle = beginMeasurement(sampleRate)
            if (handle == 0L) return null
            var finished = false
            try {
                for (chunk in chunks) {
                    if (chunkMeasurement(handle, chunk) != 0) return null
                }
                val packed = finishMeasurement(handle) ?: return null.also { finished = true }
                finished = true
                if (packed.size != MEASURE_DOUBLES) return null
                Measure(
                    status = packed[0].toInt(),
                    lufs = packed[1],
                    truePeakDb = packed[2],
                    blocks = packed[3].toLong(),
                )
            } finally {
                if (!finished) discard(handle)
            }
        }.onFailure { error ->
            log.w("loudness native call failed: ${error.message}")
        }.getOrNull()
    }

    private external fun beginMeasurement(sampleRate: Int): Long

    private external fun chunkMeasurement(handle: Long, pcm: FloatArray): Int

    private external fun finishMeasurement(handle: Long): DoubleArray?

    /**
     * The escape hatch for a measurement abandoned mid-stream: the state
     * holds buffers the end call would otherwise free, so a cancelled
     * walk still closes them.
     */
    private external fun discard(handle: Long)

    private const val MEASURE_DOUBLES = 4
}
