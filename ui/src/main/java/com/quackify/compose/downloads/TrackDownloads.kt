package com.quackify.compose.downloads

import android.Manifest
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import android.net.Uri
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.quackify.backend.connect.command.AudioFile
import com.quackify.backend.connect.command.CommandTrack
import com.quackify.backend.connect.command.ContentType
import com.quackify.backend.connect.command.DirectFile
import com.quackify.backend.player.YtMusicStreams
import com.quackify.compose.playlist.TrackItem
import com.quackify.compose.R
import com.quackify.compose.theme.EncoreColors
import com.quackify.compose.theme.EncoreTheme
import kotlin.math.roundToInt
import java.io.File
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap
import org.json.JSONArray
import org.json.JSONObject
import com.quackify.backend.core.log.Logs
import com.quackify.backend.core.util.runSuspendCatching
import com.quackify.backend.library.lyrics.LyricsRepository

private val restoreLog = Logs.of(Logs.Module.DOWNLOADS)

/**
 * The track download engine. A download always rides the YouTube Music
 * catalogue alone — the resolve never asks Settings > More's Source Stream
 * order or lock for permission — because the download wants one known-good
 * rendition, not whichever catalogue the playback stack happens to trust
 * today.
 *
 * Landed copies live where the user can see and keep them, under
 * `Download/Quackify/Local Files`, while the live progress rides a StateFlow
 * the row items read (their thin bottom bars) and a foreground service the
 * system keeps the process alive for — a download no longer dies with the
 * app's last visible window. One download runs at a time: the foreground
 * notification tracks one flight, never a race of many.
 */
object TrackDownloads {

    /** The bridge's queue marker while the local files list owns playback. */
    const val LOCAL_QUEUE_CONTEXT = "quackify:local-files"

    /** One landed local file, as the Local Files page and the check see it. */
    data class LocalFileEntry(
        val uri: String,
        val title: String,
        val artist: String,
        val imageUrl: String?,
        val fileName: String,
        val filePath: String,
        val bytes: Long,
        val downloadedAt: Long,
        val contentUri: String = "",
    ) {
        val imported: Boolean get() = contentUri.isNotBlank()
    }

    data class StoredLyricLine(
        val timeMs: Long,
        val text: String,
    )

    /** The live progress of one download, keyed by the track uri. */
    data class LiveProgress(
        val received: Long = 0,
        val total: Long = 0,
        val title: String = "",
        val artist: String = "",
        val imageUrl: String? = null,
        val failed: Boolean = false,
    ) {
        val fraction: Float
            get() = if (total > 0) (received.toFloat() / total).coerceIn(0f, 1f) else 0f
    }

    private const val STORE = "local_files.json"
    private const val LYRICS_STORE = "local_lyrics.json"
    private const val IMPORT_URI_PREFIX = "local:import:"
    private const val RESTORE_URI_PREFIX = "local:restore:"
    private const val CHANNEL_ID = "quackify.downloads"

    /** The foreground service's own face: the active flight's live progress. */
    internal const val FOREGROUND_NOTIFICATION_ID = 2001

    /** The settled notices ride apart, so the service's stop never wipes them. */
    private const val SETTLED_NOTIFICATION_ID = 2002
    private const val RELATIVE_DIR = "Download/Quackify/Local Files"

    /** The notification's content tap: open the app straight to Local Files. */
    const val EXTRA_OPEN_LOCAL_FILES = "quackify.extra.OPEN_LOCAL_FILES"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val flight = MutableStateFlow<Map<String, LiveProgress>>(emptyMap())
    private val landed = MutableStateFlow<List<LocalFileEntry>>(emptyList())
    private val gate = Mutex()
    private val jobs = ConcurrentHashMap<String, Job>()
    private val activeFlight = MutableStateFlow<String?>(null)
    private val lyricLines = LinkedHashMap<String, List<StoredLyricLine>>()

    @Volatile
    private var loaded = false
    private val loadLock = Any()

    /** The landed downloads, for anyone who wants to observe the list. */
    val registry: StateFlow<List<LocalFileEntry>> = landed.asStateFlow()

    /** The flights in the air, for the foreground service to show. */
    val flights: StateFlow<Map<String, LiveProgress>> = flight.asStateFlow()

    /** The uri of the flight the gate is currently transferring, if any. */
    val active: StateFlow<String?> = activeFlight.asStateFlow()

    /** Brings the persisted registry in once per process; safe to call often. */
    fun load(context: Context) {
        synchronized(loadLock) {
            if (loaded) return
            loaded = true
            val file = File(context.filesDir, STORE)
            if (!file.exists()) {
                loadLyrics(context)
                return
            }
            val entries = runSuspendCatching {
                val array = JSONArray(file.readText())
                buildList {
                    for (index in 0 until array.length()) {
                        val json = array.optJSONObject(index) ?: continue
                        add(
                            LocalFileEntry(
                                uri = json.optString("uri"),
                                title = json.optString("title"),
                                artist = json.optString("artist"),
                                imageUrl = json.optString("imageUrl").ifBlank { null },
                                fileName = json.optString("fileName"),
                                filePath = json.optString("filePath"),
                                bytes = json.optLong("bytes"),
                                downloadedAt = json.optLong("downloadedAt"),
                                contentUri = json.optString("contentUri"),
                            )
                        )
                    }
                }
            }.getOrDefault(emptyList())
            landed.value = entries
            loadLyrics(context)
        }
    }

    private fun loadLyrics(context: Context) {
        val file = File(context.filesDir, LYRICS_STORE)
        if (!file.exists()) return
        runSuspendCatching {
            val root = JSONObject(file.readText())
            synchronized(lyricLines) {
                lyricLines.clear()
                for (key in root.keys()) {
                    val array = root.optJSONArray(key) ?: continue
                    val lines = buildList {
                        for (index in 0 until array.length()) {
                            val line = array.optJSONObject(index) ?: continue
                            add(StoredLyricLine(line.optLong("t"), line.optString("x")))
                        }
                    }
                    lyricLines[key] = lines
                }
            }
        }
    }

    private fun persist(context: Context) {
        val array = JSONArray()
        landed.value.forEach { entry ->
            array.put(
                JSONObject()
                    .put("uri", entry.uri)
                    .put("title", entry.title)
                    .put("artist", entry.artist)
                    .put("imageUrl", entry.imageUrl.orEmpty())
                    .put("fileName", entry.fileName)
                    .put("filePath", entry.filePath)
                    .put("bytes", entry.bytes)
                    .put("downloadedAt", entry.downloadedAt)
                    .put("contentUri", entry.contentUri)
            )
        }
        runSuspendCatching { File(context.filesDir, STORE).writeText(array.toString()) }
    }

    /** Whether the track already has a landed local copy. */
    fun isDownloaded(uri: String): Boolean =
        uri.isNotBlank() && landed.value.any { it.uri == uri }

    /**
     * Asks the system to show the progress notification, politely: on
     * Android 13+ the POST_NOTIFICATIONS grant decides, and a first download
     * is the natural moment to ask for it. A refusal costs the notification
     * alone — the rows' thin bars keep telling the story either way.
     */
    fun ensureNotificationPermission(context: Context) {
        if (Build.VERSION.SDK_INT < 33) return
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            == PackageManager.PERMISSION_GRANTED
        ) return
        val activity = context.findActivity() ?: return
        runSuspendCatching {
            ActivityCompat.requestPermissions(
                activity,
                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                5001,
            )
        }
    }

    /**
     * Queues the track for a YTM-only download. Already-landed and in-flight
     * tracks are quietly skipped, so the three-place triggers can fire
     * freely: the queue never double-books a track.
     */
    fun enqueue(context: Context, track: TrackItem) {
        if (!track.uri.startsWith("spotify:track:")) return
        load(context)
        if (isDownloaded(track.uri)) return
        if (flight.value.containsKey(track.uri)) return
        ensureNotificationPermission(context)
        // The seat is claimed on the spot: the service always finds a
        // flight to hold in the foreground, and a queued row shows its
        // waiting sliver before its own bytes ever move.
        flight.value = flight.value + (
            track.uri to LiveProgress(title = track.title, artist = track.artist, imageUrl = track.imageUrl)
            )
        val app = context.applicationContext
        TrackDownloadService.start(app)
        jobs[track.uri] = scope.launch {
            gate.withLock { run(app, track) }
        }
    }

    /**
     * Drops a flight: a queued one never starts, an active one aborts on
     * the next chunk and discards its partial file. The row leaves the
     * map at once, so the preview and the service both see it gone.
     */
    fun cancel(uri: String) {
        jobs.remove(uri)?.cancel()
        if (flight.value.containsKey(uri)) {
            flight.value = flight.value - uri
        }
        if (activeFlight.value == uri) {
            activeFlight.value = null
        }
    }

    /**
     * The notification's Cancel: every flight drops at once — the active one
     * aborts on its next chunk and discards its partial file, and the queued
     * ones never start. The queue empties in one move.
     */
    fun cancelAll() {
        flight.value.keys.toList().forEach(::cancel)
    }

    /**
     * The notification's Skip: only the flight the gate is currently on drops,
     * and the queue moves straight to the next track.
     */
    fun skipCurrent(): Boolean {
        val active = flight.value.entries.firstOrNull()?.key ?: return false
        cancel(active)
        return true
    }

    /** The row items' read: the track's live fraction, or null when idle. */
    @Composable
    fun progressOf(uri: String?): Float? {
        if (uri.isNullOrBlank()) return null
        val live by flight.collectAsState()
        val progress = live[uri] ?: return null
        if (progress.failed) return null
        // The resolve leg has no total yet; the bar still owes the row a
        // sign of life, so it shows a sliver until the first bytes land.
        return if (progress.total > 0) progress.fraction else 0.04f
    }

    /** The registry as a composable would have it: loaded and observable. */
    @Composable
    fun rememberRegistry(context: Context): List<LocalFileEntry> {
        LaunchedEffect(Unit) { load(context) }
        val entries by registry.collectAsState()
        return entries
    }

    /**
     * How many landed files have gone missing from the Downloads folder.
     */
    fun missingCount(context: Context): Int {
        load(context)
        return landed.value.count { !entryExists(context, it) }
    }

    /** Whether the entry's own copy still opens: an imported SAF grant the
     *  provider took back, a moved file — the same checks [missingCount]
     *  tallies, answered for one entry. */
    fun entryOpens(context: Context, entry: LocalFileEntry): Boolean =
        entryExists(context, entry)

    /** The entry's playable source as a Uri: the imported grant as it
     *  stands, the plain file while the filesystem still answers for it,
     *  and otherwise the MediaStore Downloads row the download landed
     *  as — scoped storage keeps the raw path unreadable while a row the
     *  app itself inserted stays open through the content resolver. Null
     *  when nothing plays. */
    fun playableSource(context: Context, entry: LocalFileEntry): Uri? {
        if (entry.imported) {
            return runSuspendCatching { Uri.parse(entry.contentUri) }.getOrNull()
        }
        if (entry.filePath.isNotBlank() && File(entry.filePath).exists()) {
            return Uri.fromFile(File(entry.filePath))
        }
        if (Build.VERSION.SDK_INT >= 29) {
            val row = runSuspendCatching { downloadsRow(context, entry) }.getOrNull()
            if (row != null) {
                return ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, row)
            }
        }
        return null
    }

    private fun entryExists(context: Context, entry: LocalFileEntry): Boolean {
        if (entry.imported) {
            return runSuspendCatching {
                context.contentResolver.openInputStream(Uri.parse(entry.contentUri))?.close()
                true
            }.getOrDefault(false)
        }
        if (entry.filePath.isNotBlank() && File(entry.filePath).exists()) return true
        // Scoped storage keeps its own book: the recorded path is what the
        // insert-time query said, and a pending row moves once it settles,
        // so a healthy file can wear a stale path. The row itself is the
        // second opinion the check deserves before it calls a file missing.
        if (Build.VERSION.SDK_INT >= 29) {
            return runSuspendCatching { downloadsRow(context, entry) != null }.getOrDefault(false)
        }
        return false
    }

    /**
     * The Downloads row this entry landed as: by its recorded path or —
     * when the path trails the truth — by its own name in the folder both
     * know. Null when MediaStore holds no such row.
     */
    private fun downloadsRow(context: Context, entry: LocalFileEntry): Long? {
        val resolver = context.contentResolver
        val byPath: Long? = runSuspendCatching {
            resolver.query(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.MediaColumns._ID),
                "${MediaStore.MediaColumns.DATA}=?",
                arrayOf(entry.filePath),
                null,
            )?.use { cursor -> if (cursor.moveToFirst()) cursor.getLong(0) else null }
        }.getOrNull()
        if (byPath != null) return byPath
        val byName: Long? = runSuspendCatching {
            resolver.query(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.MediaColumns._ID),
                "${MediaStore.MediaColumns.DISPLAY_NAME}=? AND ${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?",
                arrayOf(entry.fileName, "$RELATIVE_DIR/%"),
                null,
            )?.use { cursor -> if (cursor.moveToFirst()) cursor.getLong(0) else null }
        }.getOrNull()
        return byName
    }

    /**
     * Takes one landed file off the device and out of the registry: the
     * MediaStore row (or the plain file on the pre-scoped years) goes first,
     * and the registry's book follows only once the disk agreed — an entry
     * whose file had already wandered off still leaves, for the check would
     * only keep counting it as missing.
     */
    fun delete(context: Context, entry: LocalFileEntry): Boolean {
        load(context)
        if (entry.imported) {
            runSuspendCatching {
                context.contentResolver.releasePersistableUriPermission(
                    Uri.parse(entry.contentUri),
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            landed.value = landed.value - entry
            persist(context)
            return true
        }
        val diskAgreed = runSuspendCatching {
            if (Build.VERSION.SDK_INT >= 29) {
                val row = downloadsRow(context, entry)
                row == null || context.contentResolver.delete(
                    ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, row),
                    null,
                    null,
                ) > 0
            } else {
                val file = File(entry.filePath)
                !file.exists() || file.delete()
            }
        }.getOrDefault(false)
        if (!diskAgreed) return false
        landed.value = landed.value - entry
        persist(context)
        return true
    }

    fun importUris(context: Context, uris: List<Uri>): Int {
        if (uris.isEmpty()) return 0
        load(context)
        val app = context.applicationContext
        var added = 0
        val stamp = System.currentTimeMillis()
        uris.forEachIndexed { index, pick ->
            if (landed.value.any { it.contentUri == pick.toString() }) return@forEachIndexed
            runSuspendCatching {
                app.contentResolver.takePersistableUriPermission(
                    pick,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            val displayName = runSuspendCatching {
                app.contentResolver.query(
                    pick,
                    arrayOf(MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.SIZE),
                    null,
                    null,
                    null,
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        cursor.getString(0) to cursor.getLong(1)
                    } else {
                        null
                    }
                }
            }.getOrNull()
            val name = displayName?.first?.takeIf { it.isNotBlank() }
                ?: pick.lastPathSegment.orEmpty().ifBlank { "Import" }
            val meta = readAudioMeta(app, pick, name)
            landed.value = landed.value + LocalFileEntry(
                uri = "$IMPORT_URI_PREFIX${stamp.toString(36)}-$index",
                title = meta.first,
                artist = meta.second,
                imageUrl = null,
                fileName = name,
                filePath = "",
                bytes = displayName?.second ?: 0L,
                downloadedAt = System.currentTimeMillis(),
                contentUri = pick.toString(),
            )
            added++
        }
        if (added > 0) persist(app)
        return added
    }

    suspend fun restoreFromDisk(context: Context): Int = withContext(Dispatchers.IO) {
        load(context)
        val resolver = context.contentResolver
        var restored = 0
        if (Build.VERSION.SDK_INT >= 29) {
            var rows = 0
            var known = 0
            val scanned = runSuspendCatching {
                resolver.query(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    arrayOf(
                        MediaStore.MediaColumns._ID,
                        MediaStore.MediaColumns.DISPLAY_NAME,
                        MediaStore.MediaColumns.DATA,
                        MediaStore.MediaColumns.SIZE,
                        MediaStore.MediaColumns.DATE_MODIFIED,
                    ),
                    "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ? AND " +
                        "(${MediaStore.MediaColumns.IS_PENDING}=0 OR ${MediaStore.MediaColumns.IS_PENDING} IS NULL)",
                    arrayOf("$RELATIVE_DIR/%"),
                    "${MediaStore.MediaColumns.DATE_MODIFIED} ASC",
                )
            }
            scanned.fold(
                { held ->
                    held?.use { moving ->
                        rows = moving.count
                        while (moving.moveToNext()) {
                            val rowId = moving.getLong(0)
                            val name = moving.getString(1).orEmpty()
                            val path = moving.getString(2).orEmpty()
                            if (name.isBlank()) continue
                            if (landed.value.any { it.fileName == name || (path.isNotBlank() && it.filePath == path) }) {
                                known++
                                continue
                            }
                            val contentUri = ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, rowId)
                            val meta = readAudioMeta(context, contentUri, name)
                            landed.value = landed.value + LocalFileEntry(
                                uri = "$RESTORE_URI_PREFIX$rowId",
                                title = meta.first,
                                artist = meta.second,
                                imageUrl = null,
                                fileName = name,
                                filePath = path,
                                bytes = moving.getLong(3),
                                downloadedAt = moving.getLong(4) * 1000L,
                            )
                            restored++
                        }
                    }
                },
                { error ->
                    restoreLog.w("restore: the downloads query refused to answer: ${error.message}")
                },
            )
            restoreLog.i("restore: the index scan saw $rows row(s), $known already known, $restored re-added")
            if (restored == 0) {
                // The provider may hide the folder's rows from the query —
                // ownership quirks after a reinstall, an OEM's visibility
                // rules — while the folder itself still answers on the
                // filesystem, so the scan falls back to walking it.
                restored = scanLandedFolder(context)
            }
        } else {
            restored = scanLandedFolder(context)
        }
        if (restored > 0) persist(context)
        restored
    }

    private fun scanLandedFolder(context: Context): Int {
        val dir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "Quackify/Local Files",
        )
        val files = runSuspendCatching { dir.listFiles().orEmpty().filter { it.isFile } }
            .onFailure { error -> restoreLog.w("restore: the landed folder could not be walked: ${error.message}") }
            .getOrDefault(emptyList())
        var restored = 0
        files.forEach { file ->
            if (landed.value.any { it.fileName == file.name || it.filePath == file.absolutePath }) return@forEach
            val meta = readAudioMeta(context, Uri.fromFile(file), file.name)
            landed.value = landed.value + LocalFileEntry(
                uri = "$RESTORE_URI_PREFIX${file.name.hashCode()}",
                title = meta.first,
                artist = meta.second,
                imageUrl = null,
                fileName = file.name,
                filePath = file.absolutePath,
                bytes = file.length(),
                downloadedAt = file.lastModified(),
            )
            restored++
        }
        restoreLog.i("restore: the folder walk saw ${files.size} file(s), $restored re-added")
        return restored
    }

    private fun readAudioMeta(context: Context, uri: Uri, displayName: String): Pair<String, String> {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                ?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: displayName.substringBeforeLast('.')
            val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.trim()
                ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)?.trim()
                ?: ""
            title to artist.orEmpty()
        } catch (error: Exception) {
            displayName.substringBeforeLast('.') to ""
        } finally {
            runSuspendCatching { retriever.release() }
        }
    }

    fun saveLyrics(context: Context, uri: String, lines: List<StoredLyricLine>) {
        if (uri.isBlank() || lines.isEmpty()) return
        load(context)
        synchronized(lyricLines) {
            lyricLines[uri] = lines
            val root = JSONObject()
            lyricLines.forEach { (key, value) ->
                root.put(key, JSONArray().apply {
                    value.forEach { line ->
                        put(JSONObject().put("t", line.timeMs).put("x", line.text))
                    }
                })
            }
            runSuspendCatching {
                File(context.filesDir, LYRICS_STORE).writeText(root.toString())
            }
        }
    }

    fun storedLyrics(context: Context, uri: String): List<StoredLyricLine> {
        if (uri.isBlank()) return emptyList()
        load(context)
        synchronized(lyricLines) { return lyricLines[uri].orEmpty() }
    }

    private suspend fun run(context: Context, track: TrackItem) {
        val job = currentCoroutineContext()[Job]
        val initial = flight.value[track.uri] ?: LiveProgress(title = track.title)
        activeFlight.value = track.uri
        ensureChannel(context)
        try {
            val command = CommandTrack(
                uri = track.uri,
                name = track.title,
                artists = track.artist,
                album = track.albumName,
                albumUri = track.albumUri,
                durationMs = track.durationMs,
                imageUrl = track.imageUrl.orEmpty(),
                explicit = track.isExplicit,
                contentType = ContentType.TRACK,
                files = emptyList(),
                dualFiles = emptyList(),
                directFiles = emptyList(),
            )
            // YTM only: the download never consults the Source Stream stack.
            val stream = runSuspendCatching { YtMusicStreams.resolve(context, command) }.getOrNull()
            if (stream == null) {
                throw IllegalStateException("the YTM resolve came back empty")
            }
            val extension = when {
                stream.mime.contains("webm") -> "webm"
                else -> "m4a"
            }
            val displayName = fileName(track, extension)
            val target = openTarget(context, track.uri, displayName, stream.mime)
            val connection = openWire(stream)
            try {
                val total = stream.total.takeIf { it > 0 } ?: connection.contentLengthLong
                val input = connection.inputStream
                var received = 0L
                var lastPush = 0L
                val buffer = ByteArray(64 * 1024)
                target.first.use { out ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        out.write(buffer, 0, read)
                        received += read
                        // The flight state moves no faster than the eye
                        // reads it: the row bars and the notification see
                        // a steady tick, not one push per chunk.
                        val now = System.currentTimeMillis()
                        if (now - lastPush > 250) {
                            lastPush = now
                            flight.value = flight.value +
                                (track.uri to initial.copy(received = received, total = total))
                        }
                    }
                    flight.value = flight.value +
                        (track.uri to initial.copy(received = received, total = total))
                }
                val settledPath = settleTarget(context, track.uri)
                landed.value = landed.value + LocalFileEntry(
                    uri = track.uri,
                    title = track.title,
                    artist = track.artist,
                    imageUrl = track.imageUrl,
                    fileName = displayName,
                    filePath = settledPath ?: target.second,
                    bytes = received,
                    downloadedAt = System.currentTimeMillis(),
                )
                persist(context)
                saveLyricsFor(context, track)
                notifySettled(context, track.title, true)
            } finally {
                connection.disconnect()
            }
        } catch (cancelled: CancellationException) {
            discardTarget(context, track.uri)
            throw cancelled
        } catch (error: Exception) {
            discardTarget(context, track.uri)
            notifySettled(context, track.title, false)
        } finally {
            if (jobs[track.uri] === job) {
                jobs.remove(track.uri)
                flight.value = flight.value - track.uri
                if (activeFlight.value == track.uri) {
                    activeFlight.value = null
                }
            }
        }
    }

    private suspend fun saveLyricsFor(context: Context, track: TrackItem) {
        val result = runSuspendCatching {
            LyricsRepository.lyrics(
                context = context,
                trackUri = track.uri,
                title = track.title,
                artist = track.artist,
                durationMs = track.durationMs,
            )
        }.getOrNull() ?: return
        if (result.lines.isEmpty()) return
        saveLyrics(
            context,
            track.uri,
            result.lines.map { StoredLyricLine(it.timeMs, it.text) },
        )
    }

    /** `Artist - Title.ext`, with the characters a filename cannot carry gone. */
    private fun fileName(track: TrackItem, extension: String): String {
        val base = "${track.artist.ifBlank { "Unknown" }} - ${track.title}"
            .replace(Regex("[\\\\/:*?\"<>|\\u0000]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(120)
            .ifBlank { track.uri.takeLast(22) }
        return "$base.$extension"
    }

    /**
     * The landing spot. On scoped storage the file is born inside MediaStore
     * under `Download/Quackify/Local Files` — no permission asked — while the
     * pre-scoped years fall back on the public Downloads folder directly,
     * where the WRITE_EXTERNAL_STORAGE grant decides what may land.
     */
    private fun openTarget(
        context: Context,
        trackUri: String,
        displayName: String,
        mime: String,
    ): Pair<OutputStream, String> {
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, displayName)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.RELATIVE_PATH, RELATIVE_DIR)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("MediaStore refused the insert")
            val path = runSuspendCatching {
                resolver.query(uri, arrayOf(MediaStore.MediaColumns.DATA), null, null, null)
                    ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
            }.getOrNull().orEmpty()
            pendingByUri[trackUri] = uri
            return resolver.openOutputStream(uri)!! to path
        }
        val dir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "Quackify/Local Files",
        )
        if (!dir.exists() && !dir.mkdirs()) {
            throw IllegalStateException("the Local Files folder could not be made")
        }
        var file = File(dir, displayName)
        var counter = 1
        while (file.exists()) {
            val base = displayName.substringBeforeLast('.')
            val dot = displayName.substringAfterLast('.', "m4a")
            file = File(dir, "$base ($counter).$dot")
            counter++
        }
        return file.outputStream() to file.absolutePath
    }

    /** The pending MediaStore rows this flight opened, for teardown on failure. */
    private val pendingByUri = HashMap<String, Uri>()

    /**
     * Publishes a landed MediaStore copy: the pending veil lifts and the
     * file becomes the user's own, visible in `Download/Quackify/Local
     * Files` for any file browser to see. The settle is also the move —
     * a pending row lives under its own interim name, so the path is
     * asked of the row only once the veil has lifted, and the answer is
     * handed back as the entry's own path.
     */
    private fun settleTarget(context: Context, trackUri: String): String? {
        val uri = pendingByUri.remove(trackUri) ?: return null
        return runSuspendCatching {
            context.contentResolver.update(
                uri,
                ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) },
                null,
                null,
            )
            context.contentResolver.query(
                uri,
                arrayOf(MediaStore.MediaColumns.DATA),
                null,
                null,
                null,
            )?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        }.getOrNull()
    }

    /**
     * Cleans the half-landed copy away: a failed download leaves nothing
     * behind but its notification.
     */
    private fun discardTarget(context: Context, uri: String) {
        val pending = pendingByUri.remove(uri)
        if (pending != null) {
            runSuspendCatching { context.contentResolver.delete(pending, null, null) }
        }
    }

    private fun openWire(stream: com.quackify.backend.player.YtStream): HttpURLConnection {
        val connection = URL(stream.url).openConnection() as HttpURLConnection
        stream.headers.forEach { (name, value) ->
            connection.setRequestProperty(name, value)
        }
        connection.connectTimeout = 15_000
        connection.readTimeout = 20_000
        connection.connect()
        if (connection.responseCode !in 200..299) {
            connection.disconnect()
            throw IllegalStateException("the wire answered ${connection.responseCode}")
        }
        return connection
    }

    /**
     * The flight's notification face, shared with the foreground service:
     * the track's title over the flight's own percent — "Downloading… 42%"
     * — with the bar riding the same fraction. A flight still resolving
     * has no total, so the text stays bare and the bar indeterminate.
     *
     * The body tap opens Local Files, Cancel drops the whole queue, and
     * Skip — only offered with another flight waiting behind the active
     * one — hands the gate to the next track instead.
     */
    internal fun progressNotification(
        context: Context,
        title: String,
        received: Long,
        total: Long,
    ): Notification {
        val fraction = if (total > 0) (received.toFloat() / total).coerceIn(0f, 1f) else 0f
        val text = if (total > 0) {
            context.getString(R.string.downloading_percent, (fraction * 100).toInt())
        } else {
            context.getString(R.string.downloading)
        }
        // The flights keep their queueing order, so the first entry is the
        // one the gate is on: Skip needs a later flight to hand the gate to,
        // and never makes sense on the queue's last item.
        val queue = flight.value.entries.toList()
        val activeKey = queue.firstOrNull()?.key
        val canSkip = queue.size > 1 && activeKey != null && activeKey != queue.last().key
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.encore_icon_download_24)
            .setContentTitle(title)
            .setContentText(text)
            .setProgress(100, (fraction * 100).toInt(), total <= 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openLocalFilesPending(context))
            .addAction(
                R.drawable.encore_icon_x_24,
                context.getString(R.string.cancel),
                cancelAllPending(context),
            )
        if (canSkip) {
            builder.addAction(
                R.drawable.encore_icon_skip_forward_24,
                context.getString(R.string.skip),
                skipPending(context),
            )
        }
        return builder.build()
    }

    private fun pendingFlags(): Int =
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    /** The body tap: into the app and straight onto the Local Files page.
     * An implicit MAIN/LAUNCHER shape leaves the system to resolve the
     * app's launcher entry at fire time — and that entry is an
     * activity-alias, which at least one OEM stack declines to resolve,
     * so the tap died in "unable to resolve Intent" with nothing
     * happening on screen. The launch intent carries its resolved
     * component explicitly instead, which never needs resolving; the
     * implicit shape stays only as the last-resort fallback. */
    private fun openLocalFilesPending(context: Context): PendingIntent {
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?: Intent(Intent.ACTION_MAIN)
                .setPackage(context.packageName)
                .addCategory(Intent.CATEGORY_LAUNCHER)
        open.putExtra(EXTRA_OPEN_LOCAL_FILES, true)
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(context, 0, open, pendingFlags())
    }

    private fun cancelAllPending(context: Context): PendingIntent = PendingIntent.getService(
        context,
        1,
        Intent(context, TrackDownloadService::class.java)
            .setAction(TrackDownloadService.ACTION_CANCEL_ALL),
        pendingFlags(),
    )

    private fun skipPending(context: Context): PendingIntent = PendingIntent.getService(
        context,
        2,
        Intent(context, TrackDownloadService::class.java)
            .setAction(TrackDownloadService.ACTION_SKIP),
        pendingFlags(),
    )

    private fun notifySettled(context: Context, title: String, ok: Boolean) {
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.encore_icon_download_24)
            .setContentTitle(context.getString(if (ok) R.string.download_complete else R.string.download_failed))
            .setContentText(title)
            .setProgress(0, 0, false)
            .setOngoing(false)
            .setAutoCancel(true)
            .build()
        runSuspendCatching { manager.notify(SETTLED_NOTIFICATION_ID, notification) }
    }

    /** The channel the download notifications ride, made once, on demand. */
    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.downloads_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            )
        )
    }

    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
}

/**
 * The thin bar a track row wears while its download runs: two dips tall,
 * glued to the row's bottom edge, filling with the flight's fraction,
 * with the flight's percent riding at the bar's right end — the same
 * number the notification carries, where the track itself lives. It
 * rides inside the row's own side inset so it never reads as a strip
 * laid across the whole screen. A row whose track is not in flight
 * renders nothing at all.
 */
@Composable
fun ThinDownloadBar(uri: String?, modifier: Modifier = Modifier) {
    val fraction = TrackDownloads.progressOf(uri) ?: return
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .height(2.dp)
                .background(EncoreColors.TextSecondary.copy(alpha = 0.25f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .fillMaxHeight()
                    .background(EncoreColors.Green)
            )
        }
        Text(
            text = "${(fraction * 100f).roundToInt().coerceIn(0, 100)}%",
            style = EncoreTheme.typography.bodySmall,
            color = EncoreColors.Green,
            modifier = Modifier.padding(start = 8.dp)
        )
    }
}
