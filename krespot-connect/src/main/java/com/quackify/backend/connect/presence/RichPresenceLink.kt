package com.quackify.backend.connect.presence

import android.content.Context
import android.os.Build
import com.quackify.backend.core.log.Logs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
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

    /** Whether a session is linked and its socket is in a publishable state. */
    val connected: Boolean get() = socket != null

    /**
     * Points the publisher at a linked session token, or drops the link.
     *
     * A token change (first link, re-link, unlink) is the only thing that
     * rebuilds the socket; a mismatch means the old card belongs to an account
     * the user no longer wants published to.
     */
    fun retarget(context: Context, token: String?) {
        val app = context.applicationContext
        scope.launch {
            swap.withLock {
                if (token == linkedToken) return@withLock
                socket?.shutdown()
                socket = null
                linkedToken = token
                if (token.isNullOrBlank()) return@withLock
                val fresh = GatewaySocket(
                    token = token,
                    device = Build.DEVICE,
                    onReady = {},
                )
                socket = fresh
                fresh.start()
                log.i("publisher retargeted")
            }
        }
    }

    /** Publishes a playing track as the live card. */
    fun publish(context: Context, track: PresenceTrack) {
        val token = linkedToken ?: PresenceLinkStore.linked(context)?.token ?: return
        val status = PresenceLinkStore.linked(context)?.statusOverride ?: "online"
        val app = context.applicationContext
        retargetIfChanged(app, token)
        val link = socket ?: return
        scope.launch {
            val now = System.currentTimeMillis()
            val rate = track.rate.takeIf { it > 0f } ?: 1f
            val consumedWallMs = (track.positionMs / rate).toLong()
            val leftWallMs = ((track.durationMs - track.positionMs).coerceAtLeast(0) / rate).toLong()

            val artwork = track.artworkUrl
                ?.takeIf { it.startsWith("http") }
                ?.let { PresenceApi.registerArtwork(token, APPLICATION_ID, it) }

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
                            applicationId = APPLICATION_ID.takeIf { buttons.isNotEmpty() },
                        ),
                    ),
                    status = status,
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

    private fun retargetIfChanged(context: Context, token: String) {
        if (token != linkedToken) retarget(context, token)
    }

    fun shutdown() {
        socket?.shutdown()
        socket = null
        linkedToken = null
        scope.cancel()
    }
}
