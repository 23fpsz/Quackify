package com.quackify.app

import android.content.Context
import com.quackify.backend.connect.presence.PresenceLinkStore
import com.quackify.backend.connect.presence.PresenceTrack
import com.quackify.backend.connect.presence.RichPresenceLink
import com.quackify.compose.shell.ComposePlaybackState
import com.quackify.compose.shell.PlaybackProgress
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch
import androidx.compose.runtime.snapshotFlow

/**
 * Feeds the listening-presence publisher from the live playback state.
 *
 * The card is refreshed only when something it shows changes — track, play
 * state, rate — never on a timer. Each publish carries absolute timestamps
 * built from the current position, so the countdown the service draws stays
 * correct for the rest of the track on its own clock.
 *
 * The link is per-install (see [PresenceLinkStore]): playback from any app
 * account lands on the one linked chat session, which is what makes the
 * feature survive account switching.
 */
object PresenceWatcher {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private const val OPEN_URL = "https://open.spotify.com/track/"

    /**
     * Starts watching playback and publishing; safe to call once per process.
     * [readState] and [readProgress] read the same objects the UI reads, so
     * the snapshot system notifies this watcher exactly when the player
     * mutates them.
     */
    fun start(
        context: Context,
        readState: () -> ComposePlaybackState?,
        readProgress: () -> PlaybackProgress?,
    ) {
        val app = context.applicationContext

        // Adopt the stored link before the first track so a linked install
        // shows its card from the first play, not from the second.
        RichPresenceLink.retarget(app, PresenceLinkStore.linked(app)?.token)

        scope.launch {
            snapshotFlow {
                val state = readState()
                val progress = readProgress()
                if (state == null) null else CardInputs(
                    title = state.title,
                    artist = state.artist,
                    trackUri = state.trackUri,
                    coverUrl = state.coverUrl,
                    isPlaying = state.isPlaying && !state.isBuffering,
                    rate = state.playbackSpeed,
                    positionMs = progress?.positionMs ?: 0L,
                    durationMs = progress?.durationMs ?: 0L,
                )
            }
                .conflate()
                .collect { inputs ->
                    if (inputs == null) return@collect
                    if (PresenceLinkStore.linked(app) == null) return@collect

                    val episode = inputs.trackUri.startsWith("spotify:episode:")
                    if (episode || !inputs.isPlaying ||
                        inputs.title.isBlank() || inputs.artist.isBlank()
                    ) {
                        RichPresenceLink.quiet(app)
                        return@collect
                    }

                    RichPresenceLink.publish(
                        context = app,
                        track = PresenceTrack(
                            title = inputs.title,
                            artist = inputs.artist,
                            artworkUrl = inputs.coverUrl.takeIf { it.isNotBlank() },
                            openUrl = inputs.trackUri
                                .takeIf { it.startsWith("spotify:track:") }
                                ?.removePrefix("spotify:track:")
                                ?.takeIf { it.isNotBlank() }
                                ?.let { OPEN_URL + it },
                            positionMs = inputs.positionMs,
                            durationMs = inputs.durationMs,
                            rate = inputs.rate,
                        ),
                    )
                }
        }
    }

    /** The inputs the card shows; anything else changing is not a republish. */
    private data class CardInputs(
        val title: String,
        val artist: String,
        val trackUri: String,
        val coverUrl: String,
        val isPlaying: Boolean,
        val rate: Float,
        val positionMs: Long,
        val durationMs: Long,
    )
}
