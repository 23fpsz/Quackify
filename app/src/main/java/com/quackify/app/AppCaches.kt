package com.quackify.app

import android.content.Context
import com.quackify.backend.library.lyrics.LyricsTranslation
import com.quackify.backend.player.OfflineSongs
import com.quackify.backend.player.PlayerCaches
import com.quackify.backend.player.SongCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object AppCaches {

    /**
     * Wipes every cache the app keeps on this device. The song cache goes
     * through its own API first — raw-deleting a media3 index under a live
     * instance corrupts it — and the same pass also empties the offline
     * song copies, the lyric translations and the analysis answers the
     * player keeps in its own stores. The rest of the cache directory
     * follows: video manifests, canvas art, widget art, share cards and
     * the stream scratch files, along with anything else the app parked
     * there. The update APKs are left alone — the installer owns those —
     * and Local Files downloads live in the files directory, so a sweep
     * never touches user data.
     */
    suspend fun clear(context: Context) = withContext(Dispatchers.IO) {
        // A fresh process holds no cache instance yet, and SongCache.clear
        // only drops what the live instance indexes — so the sweep builds
        // it first and the spans a previous session left come off too.
        SongCache.warm(context)
        SongCache.clear(context)
        OfflineSongs.clear(context)
        PlayerCaches.clear(context)
        LyricsTranslation.clear(context)
        context.cacheDir.listFiles()?.forEach { entry ->
            when {
                entry.name == "song_cache" -> Unit
                entry.name.startsWith("update-") -> Unit
                entry.isDirectory -> entry.deleteRecursively()
                else -> entry.delete()
            }
        }
    }
}
