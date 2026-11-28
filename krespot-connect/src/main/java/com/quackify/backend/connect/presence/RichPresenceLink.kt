package com.quackify.backend.connect.presence

import android.content.Context
import android.os.Build
import com.quackify.backend.core.log.Logs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private val log = Logs.of(Logs.Module.PRESENCE)

/** What is playing, as the presence wants it: plain values, no player types. */
data class PresenceTrack(
    val title: String,
    val artist: String,
    val artworkUrl: String?,
    val openUrl: String?,
    val positionMs: Long,
    val durationMs: Long,
    val rate: Float = 1f,
)

/** Where the publisher stands with the linked session. */
enum class PresencePhase {
    /** Nothing is linked; there is nothing to publish. */
    Idle,

    /** A session is linked but its gateway connection is not up yet. */
    Connecting,

    /** A live session could carry a card right now. */
    Live,
}

/**
 * The process-wide publisher for the "listening to" card.
 *
 * One socket per linked session, created lazily and torn down when the link
 * is removed. The app pushes playback state at it whenever something changes
 * (track, play/pause, seek); timestamps are absolute instants computed from
 * the position, so the countdown stays right for the whole track without a
 * push every second — and the rate is divided out first, because at 1.5x the
 * wall-clock time left is not the media time left.
 */
object RichPresenceLink {

    /** The application the card presents itself as. */
    private const val APPLICATION_ID = "1543679166967193620"

    private var socket: GatewaySocket? = null
    private var linkedToken: String? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val swap = Mutex()

    private val phaseState = MutableStateFlow(PresencePhase.Idle)

    /** Whether a session is linked and its socket is in a publishable state. */
    val connected: Boolean get() = socket != null

    /** The link's connection state, so a screen can say more than "linked". */
    val phase: StateFlow<PresencePhase> get() = phaseState

    /**
     * Points the publisher at a linked session token, or drops the link.
     *
     * A token change (first link, re-link, unlink) is the only thing that
     * rebuilds the socket; a mismatch means the old card belongs to an account
     * the user no longer wants published to.
     */
    fun retarget(context: Context, token: String?) {
        scope.launch { swap.withLock { socketForLocked(token) } }
    }

    /**
     * The socket carrying [token], rebuilt when the target moved.
     *
     * Runs under the swap lock so a publish that lands a heartbeat after a
     * fresh link still finds its socket: the old flow read the field outside
     * the lock and could drop the first push of a session on the floor.
     */
    private fun socketForLocked(token: String?): GatewaySocket? {
        if (token == linkedToken) {
            socket?.let { return it }
            if (token == null) return null
        }
        socket?.shutdown()
        socket = null
        linkedToken = token
        if (token.isNullOrBlank()) {
            phaseState.value = PresencePhase.Idle
            return null
        }
        phaseState.value = PresencePhase.Connecting
        val fresh = GatewaySocket(
            token = token,
            device = Build.DEVICE,
            onSession = ::onSocketSession,
        )
        socket = fresh
        fresh.start()
        log.i("publisher retargeted")
        return fresh
    }

    private fun onSocketSession(up: Boolean) {
        phaseState.value = when {
            up -> PresencePhase.Live
            phaseState.value == PresencePhase.Live -> PresencePhase.Connecting
            else -> phaseState.value
        }
    }

    /** Publishes a playing track as the live card. */
    fun publish(context: Context, track: PresenceTrack) {
        val linked = PresenceLinkStore.linked(context) ?: run {
            log.i("publish skipped: no linked session")
            return
        }
        log.i("publishing '${track.title}' by '${track.artist}' " +
                "pos=${track.positionMs}/${track.durationMs} rate=${track.rate}")
        scope.launch {
            val link = swap.withLock { socketForLocked(linked.token) } ?: return@launch
            val now = System.currentTimeMillis()
            val rate = track.rate.takeIf { it > 0f } ?: 1f
            // Whole seconds only: the card draws no finer grain, and rounding
            // keeps two pushes of the same track identical so the socket's
            // own dedupe absorbs a repeat instead of spending a frame on it.
            val consumedWallMs = (track.positionMs / rate).toLong() / 1000L * 1000L
            val leftWallMs = ((track.durationMs - track.positionMs).coerceAtLeast(0) / rate)
                .toLong() / 1000L * 1000L

            val artwork = track.artworkUrl
                ?.takeIf { it.startsWith("http") }
                ?.let {
                    val handle = PresenceApi.registerArtwork(linked.token, APPLICATION_ID, it)
                    log.i("artwork ${if (handle != null) "registered" else "refused"} for $it")
                    handle
                }

            val title = if (rate != 1f) {
                "${track.title} [${"%.2fx".format(rate)}]"
            } else {
                track.title
            }

            val buttons = buildList {
                track.openUrl?.let { add("Listen" to it) }
            }

            link.publish(
                PresencePayload(
                    activities = listOf(
                        PresenceActivity(
                            name = "SpotiDuck",
                            state = track.artist,
                            details = title,
                            type = PresenceActivity.TYPE_LISTENING,
                            startMs = now - consumedWallMs,
                            endMs = now + leftWallMs,
                            largeImage = artwork,
                            buttons = buttons.takeIf { it.isNotEmpty() },
                            applicationId = APPLICATION_ID,
                            displayType = PresenceActivity.DISPLAY_STATE,
                        ),
                    ),
                    status = linked.statusOverride.ifBlank { "online" },
                    sinceMs = now,
                ),
            )
        }
    }

    /**
     * Clears the card. Called on pause rather than on teardown so a paused
     * profile does not keep advertising a stopped track; the empty payload is
     * also what a reconnect replays, so a socket that dropped mid-pause cannot
     * come back showing stale playback.
     */
    fun quiet(context: Context) {
        val link = socket ?: return
        scope.launch { runCatching { link.clear() } }
    }

    /** Drops the socket and forgets the link; the settings unlink calls this. */
    fun unlink(context: Context) {
        PresenceLinkStore.clear(context)
        retarget(context, null)
    }

    fun shutdown() {
        socket?.shutdown()
        socket = null
        linkedToken = null
        scope.cancel()
    }
}
