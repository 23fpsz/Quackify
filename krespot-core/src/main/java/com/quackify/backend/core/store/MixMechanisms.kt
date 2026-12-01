package com.quackify.backend.core.store

import android.content.Context

/**
 * Where the mixing values — the automix toggle and the crossfade
 * duration — answer from.
 */
enum class MixMechanism(val raw: Int) {
    /** This device's own settings answer, alone. */
    LOCAL(0),

    /** The account's settings answer when it carries them, this device's otherwise. */
    SERVER_FALLBACK_LOCAL(1);

    companion object {
        fun fromRaw(raw: Int): MixMechanism =
            entries.firstOrNull { it.raw == raw } ?: LOCAL
    }
}

object MixMechanisms {

    const val STORE = "quackify.client"

    const val KEY = "mixMechanism"

    fun current(context: Context): MixMechanism =
        MixMechanism.fromRaw(AppPrefs.getInt(context, STORE, KEY, MixMechanism.LOCAL.raw))

    fun save(context: Context, mechanism: MixMechanism) {
        AppPrefs.putInt(context, STORE, KEY, mechanism.raw)
    }
}
