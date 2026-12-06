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

import com.quackify.backend.core.log.Logs

private val log = Logs.of(Logs.Module.PLAYER)

/**
 * The JNI face of the native analysis engine: one call per decoded window,
 * the whole window handed over in a single pass and answered as one packed
 * probe. The library carries the arena, the vendored kissfft and the NEON
 * kernels today; the beat grid, key, section and loudness stages land on the
 * same entry in later stages. Nothing calls this yet — the analysis still
 * runs its Kotlin path — and the native flag keeps the door shut until the
 * native grid is proven against the analyzer's own output.
 */
internal object AutomixNative {

    data class WindowProbe(
        val status: Int,
        val frames: Long,
        val sampleRate: Int,
        val startOffsetSeconds: Double,
        val rms: Double,
        val peak: Double,
        val peakDb: Double,
        val dominantHz: Double,
        val energyBlocks: Long,
        val energyMean: Double,
        val arenaBytes: Double,
    ) {
        fun ok(): Boolean = status == 0
    }

    @Volatile
    private var available: Boolean? = null

    fun available(): Boolean = available ?: run {
        val loaded = runCatching { System.loadLibrary("automixnative") }
            .onFailure { error -> log.i("automix native unavailable: ${error.message}") }
            .isSuccess
        available = loaded
        loaded
    }

    /**
     * The window probe over a mono PCM window. Null means the arguments
     * never reached the core — a window shorter than a second, a dead
     * sample rate — which the caller treats as "nothing to say", never as
     * an error to surface.
     */
    fun probe(
        pcm: FloatArray,
        sampleRate: Int,
        startOffsetSeconds: Double,
        flags: Int = 0,
    ): WindowProbe? {
        if (!available()) return null
        if (pcm.size < sampleRate || sampleRate <= 0) return null
        val packed = runCatching {
            automixProbe(pcm, sampleRate, startOffsetSeconds, flags)
        }.onFailure { error -> log.w("automix native probe failed: ${error.message}") }.getOrNull()
            ?: return null
        if (packed.size != PROBE_FLOATS) return null
        return WindowProbe(
            status = packed[0].toInt(),
            frames = packed[1].toLong(),
            sampleRate = packed[2].toInt(),
            startOffsetSeconds = packed[3].toDouble(),
            rms = packed[4].toDouble(),
            peak = packed[5].toDouble(),
            peakDb = packed[6].toDouble(),
            dominantHz = packed[7].toDouble(),
            energyBlocks = packed[8].toLong(),
            energyMean = packed[9].toDouble(),
            arenaBytes = packed[10].toDouble(),
        )
    }

    private external fun automixProbe(
        pcm: FloatArray,
        sampleRate: Int,
        startOffsetSeconds: Double,
        flags: Int,
    ): FloatArray

    private const val PROBE_FLOATS = 11
}
