package com.quackify.compose.downloads

import android.content.Context
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.quackify.compose.downloads.TrackDownloads.LocalFileEntry
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

object LocalFilesPlayer {

    data class Now(
        val uri: String,
        val title: String,
        val artist: String,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var engine: ExoPlayer? = null
    private var queue: List<LocalFileEntry> = emptyList()
    private val current = MutableStateFlow<Now?>(null)
    private val playing = MutableStateFlow(false)
    private val position = MutableStateFlow(0L)
    private val duration = MutableStateFlow(0L)

    val now: StateFlow<Now?> = current.asStateFlow()
    val isPlaying: StateFlow<Boolean> = playing.asStateFlow()
    val positionMs: StateFlow<Long> = position.asStateFlow()
    val durationMs: StateFlow<Long> = duration.asStateFlow()

    fun play(context: Context, entries: List<LocalFileEntry>, startIndex: Int) {
        if (entries.isEmpty()) return
        val playable = entries.mapNotNull { entry -> mediaItemOf(entry)?.let { entry to it } }
        if (playable.isEmpty()) return
        val app = context.applicationContext
        val player = engine ?: buildEngine(app).also { engine = it }
        queue = playable.map { it.first }
        player.clearMediaItems()
        player.setMediaItems(
            playable.map { it.second },
            startIndex.coerceIn(0, playable.size - 1),
            0L,
        )
        player.prepare()
        player.play()
        publishTrack(player.currentMediaItemIndex)
    }

    fun togglePlayPause() {
        val player = engine ?: return
        if (player.isPlaying) player.pause() else player.play()
    }

    private fun buildEngine(context: Context): ExoPlayer {
        val player = ExoPlayer.Builder(context).build()
        player.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build(),
            true,
        )
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                publishTrack(engine?.currentMediaItemIndex ?: 0)
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playing.value = isPlaying
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                val player = engine ?: return
                duration.value = player.duration.takeIf { it > 0 } ?: 0L
            }
        })
        scope.launch {
            while (isActive) {
                val player = engine
                if (player != null && player.isPlaying) {
                    position.value = player.currentPosition.coerceAtLeast(0L)
                    duration.value = player.duration.takeIf { it > 0 } ?: 0L
                }
                delay(500)
            }
        }
        return player
    }

    private fun publishTrack(index: Int) {
        val entry = queue.getOrNull(index) ?: return
        current.value = Now(
            uri = entry.uri,
            title = entry.title,
            artist = entry.artist,
        )
    }

    private fun mediaItemOf(entry: LocalFileEntry): MediaItem? = when {
        entry.contentUri.isNotBlank() -> runCatching {
            MediaItem.fromUri(android.net.Uri.parse(entry.contentUri))
        }.getOrNull()
        entry.filePath.isNotBlank() && File(entry.filePath).exists() -> MediaItem.fromUri(
            android.net.Uri.fromFile(File(entry.filePath))
        )
        else -> null
    }
}
