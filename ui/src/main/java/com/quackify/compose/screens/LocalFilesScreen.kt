package com.quackify.compose.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quackify.compose.R
import com.quackify.compose.components.EncoreArtworkImage
import com.quackify.compose.components.EncoreIconButton
import com.quackify.compose.components.QuackifyToastHost
import com.quackify.compose.components.rememberQuackifyToastState
import com.quackify.compose.downloads.LocalFilesPlayer
import com.quackify.compose.downloads.LocalPlaylists
import com.quackify.compose.downloads.ThinDownloadBar
import com.quackify.compose.downloads.TrackDownloads
import com.quackify.compose.sheets.DarkSystemBarsSheet
import com.quackify.compose.sheets.DeleteConfirmDialog
import com.quackify.compose.sheets.EncoreCreateNameDialog
import com.quackify.compose.sheets.EncoreModalBottomSheet
import com.quackify.compose.theme.EncoreColors
import com.quackify.compose.theme.EncoreTheme
import com.quackify.compose.theme.rememberBottomPadding
import com.quackify.compose.util.rememberIsOffline
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import java.text.DateFormat

@Composable
fun LocalFilesScreen(onBackClick: () -> Unit) {
    val context = LocalContext.current
    val toast = rememberQuackifyToastState()
    val restoreScope = rememberCoroutineScope()
    val allEntries = TrackDownloads.rememberRegistry(context)
    val bottomPadding = rememberBottomPadding()
    val isOffline = rememberIsOffline().value
    var openEntry by remember { mutableStateOf<TrackDownloads.LocalFileEntry?>(null) }
    var restoreSheetOpen by remember { mutableStateOf(false) }
    var restoreBusy by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<TrackDownloads.LocalFileEntry?>(null) }
    var addToPlaylist by remember { mutableStateOf<TrackDownloads.LocalFileEntry?>(null) }
    var selectedPlaylistId by remember { mutableStateOf<String?>(null) }
    var playlistOptions by remember { mutableStateOf<LocalPlaylists.Playlist?>(null) }
    var confirmDeletePlaylist by remember { mutableStateOf<LocalPlaylists.Playlist?>(null) }
    var nameRequest by remember { mutableStateOf<NameRequest?>(null) }

    LaunchedEffect(Unit) { LocalPlaylists.load(context) }
    val playlists by LocalPlaylists.playlists.collectAsState()
    val playerNow by LocalFilesPlayer.now.collectAsState()
    val playerPlaying by LocalFilesPlayer.isPlaying.collectAsState()
    val playerPosition by LocalFilesPlayer.positionMs.collectAsState()
    val playerDuration by LocalFilesPlayer.durationMs.collectAsState()

    // A refused tap used to be a silent one: the file would not open and
    // nothing anywhere said so. The player now reports the refusal; the
    // toast says it out loud and the row keeps its place.
    val playError by LocalFilesPlayer.error.collectAsState()
    LaunchedEffect(playError) {
        if (playError != null) {
            toast.show(playError!!)
            LocalFilesPlayer.consumeError()
        }
    }

    val entries = remember(allEntries, selectedPlaylistId, playlists) {
        val selected = selectedPlaylistId ?: return@remember allEntries
        val order = playlists.firstOrNull { it.id == selected }?.trackUris.orEmpty()
        val byUri = allEntries.associateBy { it.uri }
        order.mapNotNull { byUri[it] }
    }

    val flights by TrackDownloads.flights.collectAsState()
    val activeFlight by TrackDownloads.active.collectAsState()
    val flightRows = remember(flights, activeFlight, selectedPlaylistId) {
        if (selectedPlaylistId != null) emptyList()
        else flights.entries.toList().sortedBy { it.key != activeFlight }
    }

    val importPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            val added = TrackDownloads.importUris(context, uris)
            toast.show(
                if (added > 0) {
                    context.getString(R.string.local_files_imported_count, added)
                } else {
                    context.getString(R.string.local_files_import_none)
                }
            )
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(EncoreColors.Background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                EncoreIconButton(
                    iconRes = R.drawable.encore_icon_arrow_left_24,
                    contentDescription = stringResource(R.string.back),
                    onClick = onBackClick,
                    tint = EncoreColors.TextPrimary
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.local_files),
                    style = EncoreTheme.typography.titleLarge.copy(fontSize = 20.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.weight(1f))
                EncoreIconButton(
                    iconRes = R.drawable.encore_icon_plus_24,
                    contentDescription = stringResource(R.string.import_from_device),
                    onClick = { importPicker.launch(arrayOf("audio/*")) },
                    tint = EncoreColors.TextPrimary
                )
                Text(
                    text = stringResource(R.string.check_local_files),
                    style = EncoreTheme.typography.bodySmallBold.copy(color = EncoreColors.Green),
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            val missing = TrackDownloads.missingCount(context)
                            if (missing > 0) {
                                toast.show(
                                    context.getString(R.string.local_files_missing_count, missing)
                                )
                            } else {
                                toast.show(context.getString(R.string.local_files_all_present))
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                )
                EncoreIconButton(
                    iconRes = R.drawable.encore_icon_reload_24,
                    contentDescription = stringResource(R.string.local_files_restore),
                    onClick = { if (!restoreBusy) restoreSheetOpen = true },
                    tint = EncoreColors.TextPrimary
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PlaylistPill(
                    label = stringResource(R.string.all_files),
                    selected = selectedPlaylistId == null,
                    onClick = { selectedPlaylistId = null }
                )
                playlists.forEach { playlist ->
                    PlaylistPill(
                        label = playlist.name,
                        selected = selectedPlaylistId == playlist.id,
                        onClick = { selectedPlaylistId = playlist.id },
                        onLongClick = { playlistOptions = playlist }
                    )
                }
                PlaylistPill(
                    label = stringResource(R.string.new_local_playlist),
                    selected = false,
                    leadingPlus = true,
                    onClick = {
                        nameRequest = NameRequest(
                            title = context.getString(R.string.give_your_playlist_a_name),
                            initial = "",
                            onConfirm = { name -> LocalPlaylists.create(context, name) }
                        )
                    }
                )
            }

            if (entries.isEmpty() && flightRows.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 96.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        painter = painterResource(
                            if (selectedPlaylistId == null) {
                                R.drawable.encore_icon_downloaded_24
                            } else {
                                R.drawable.encore_icon_playlist_24
                            }
                        ),
                        contentDescription = null,
                        tint = EncoreColors.TextSecondary,
                        modifier = Modifier.size(40.dp)
                    )
                    Text(
                        text = stringResource(
                            if (selectedPlaylistId == null) {
                                R.string.local_files_empty
                            } else {
                                R.string.local_playlist_empty
                            }
                        ),
                        style = EncoreTheme.typography.bodyMedium.copy(
                            color = EncoreColors.TextSecondary
                        )
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(bottom = bottomPadding)
                ) {
                    items(flightRows, key = { (uri, _) -> "flight:$uri" }) { (uri, progress) ->
                        LocalFlightRow(
                            progress = progress,
                            active = uri == activeFlight,
                            onCancel = { TrackDownloads.cancel(uri) }
                        )
                    }
                    itemsIndexed(entries, key = { _, entry -> entry.uri }) { index, entry ->
                        LocalFileRow(
                            entry = entry,
                            isNow = playerNow?.uri == entry.uri,
                            isPlaying = playerNow?.uri == entry.uri && playerPlaying,
                            playFraction = if (playerNow?.uri == entry.uri && playerDuration > 0) {
                                (playerPosition.toFloat() / playerDuration).coerceIn(0f, 1f)
                            } else {
                                null
                            },
                            onRowClick = {
                                if (playerNow?.uri == entry.uri) {
                                    LocalFilesPlayer.togglePlayPause()
                                } else if (isOffline) {
                                    LocalFilesPlayer.play(context, entries, index)
                                } else {
                                    toast.show(context.getString(R.string.local_files_offline_only))
                                }
                            },
                            onMoreClick = { openEntry = entry }
                        )
                    }
                }
            }
        }

        if (toast.entries.isNotEmpty()) {
            QuackifyToastHost(
                state = toast,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(bottom = bottomPadding + 24.dp)
            )
        }
    }

    openEntry?.let { entry ->
        LocalFileInfoSheet(
            entry = entry,
            onDismiss = { openEntry = null },
            onAddToPlaylist = {
                openEntry = null
                addToPlaylist = entry
            },
            onDelete = {
                openEntry = null
                confirmDelete = entry
            }
        )
    }

    addToPlaylist?.let { entry ->
        LocalPlaylistPickerSheet(
            entry = entry,
            playlists = playlists,
            onDismiss = { addToPlaylist = null },
            onToggle = { playlistId ->
                val contains = LocalPlaylists.toggleTrack(context, playlistId, entry.uri)
                toast.show(
                    context.getString(
                        if (contains) {
                            R.string.added_to_local_playlist
                        } else {
                            R.string.removed_from_local_playlist
                        }
                    )
                )
            },
            onCreateNew = {
                nameRequest = NameRequest(
                    title = context.getString(R.string.give_your_playlist_a_name),
                    initial = "",
                    onConfirm = { name ->
                        LocalPlaylists.create(context, name)?.let { playlist ->
                            LocalPlaylists.toggleTrack(context, playlist.id, entry.uri)
                        }
                    }
                )
            }
        )
    }

    playlistOptions?.let { playlist ->
        LocalPlaylistOptionsSheet(
            playlist = playlist,
            onDismiss = { playlistOptions = null },
            onRename = {
                playlistOptions = null
                nameRequest = NameRequest(
                    title = context.getString(R.string.rename_local_playlist),
                    initial = playlist.name,
                    onConfirm = { name -> LocalPlaylists.rename(context, playlist.id, name) }
                )
            },
            onDelete = {
                playlistOptions = null
                confirmDeletePlaylist = playlist
            }
        )
    }

    confirmDeletePlaylist?.let { playlist ->
        DeleteConfirmDialog(
            title = stringResource(R.string.delete_playlist_title),
            message = stringResource(R.string.delete_local_playlist_message, playlist.name),
            onConfirm = {
                confirmDeletePlaylist = null
                LocalPlaylists.delete(context, playlist.id)
                if (selectedPlaylistId == playlist.id) selectedPlaylistId = null
            },
            onDismiss = { confirmDeletePlaylist = null }
        )
    }

    nameRequest?.let { request ->
        EncoreCreateNameDialog(
            isOpen = true,
            title = request.title,
            initialName = request.initial,
            onConfirm = { name ->
                nameRequest = null
                request.onConfirm(name)
            },
            onDismiss = {
                nameRequest = null
                request.onDismiss()
            }
        )
    }

    confirmDelete?.let { entry ->
        DeleteConfirmDialog(
            title = stringResource(
                if (entry.imported) R.string.remove_from_local_files_title else R.string.delete_local_file_title
            ),
            message = stringResource(
                if (entry.imported) R.string.remove_from_local_files_message else R.string.delete_local_file_message,
                entry.title
            ),
            onConfirm = {
                confirmDelete = null
                val ok = TrackDownloads.delete(context, entry)
                toast.show(
                    context.getString(
                        if (ok) R.string.local_file_deleted else R.string.local_file_delete_failed
                    )
                )
            },
            onDismiss = { confirmDelete = null }
        )
    }

    if (restoreSheetOpen) {
        LocalRestoreSheet(
            busy = restoreBusy,
            onDismiss = { if (!restoreBusy) restoreSheetOpen = false },
            onRestore = {
                if (restoreBusy) return@LocalRestoreSheet
                restoreBusy = true
                restoreScope.launch {
                    val restored = TrackDownloads.restoreFromDisk(context)
                    restoreBusy = false
                    restoreSheetOpen = false
                    toast.show(
                        if (restored > 0) {
                            context.getString(R.string.local_files_restored_count, restored)
                        } else {
                            context.getString(R.string.local_files_restore_none)
                        }
                    )
                }
            }
        )
    }
}

private class NameRequest(
    val title: String,
    val initial: String,
    val onConfirm: (String) -> Unit,
    val onDismiss: () -> Unit = {},
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PlaylistPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    leadingPlus: Boolean = false
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(
                if (selected) {
                    EncoreColors.Green.copy(alpha = 0.18f)
                } else {
                    EncoreColors.TextSecondary.copy(alpha = 0.12f)
                }
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (leadingPlus) {
            Icon(
                painter = painterResource(R.drawable.encore_icon_plus_24),
                contentDescription = null,
                tint = EncoreColors.Green,
                modifier = Modifier.size(16.dp)
            )
        }
        Text(
            text = label,
            style = EncoreTheme.typography.bodySmall.copy(
                fontWeight = FontWeight.SemiBold,
                color = if (selected) EncoreColors.Green else EncoreColors.TextPrimary
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun LocalFileRow(
    entry: TrackDownloads.LocalFileEntry,
    isNow: Boolean,
    isPlaying: Boolean,
    playFraction: Float?,
    onRowClick: () -> Unit,
    onMoreClick: () -> Unit
) {
    Box(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .clickable(onClick = onRowClick)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(EncoreColors.TextSecondary.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center
            ) {
                EncoreArtworkImage(
                    imageUrl = entry.imageUrl,
                    contentDescription = entry.title,
                    modifier = Modifier.fillMaxSize(),
                    cornerRadius = 4.dp
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp)
            ) {
                Text(
                    text = entry.title,
                    style = EncoreTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        color = if (isNow) EncoreColors.Green else EncoreColors.TextPrimary
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = entry.artist.ifBlank { stringResource(R.string.imported_file) },
                    style = EncoreTheme.typography.bodySmall.copy(
                        color = EncoreColors.TextSecondary
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (isNow) {
                Icon(
                    painter = painterResource(
                        if (isPlaying) {
                            R.drawable.encore_icon_pause_24
                        } else {
                            R.drawable.encore_icon_play_24
                        }
                    ),
                    contentDescription = stringResource(
                        if (isPlaying) R.string.pause else R.string.play
                    ),
                    tint = EncoreColors.Green,
                    modifier = Modifier.size(20.dp)
                )
            } else {
                Icon(
                    painter = painterResource(
                        if (entry.imported) {
                            R.drawable.encore_icon_device_mobile_24
                        } else {
                            R.drawable.encore_icon_downloaded_24
                        }
                    ),
                    contentDescription = stringResource(
                        if (entry.imported) R.string.file_source_imported else R.string.downloaded
                    ),
                    tint = if (entry.imported) EncoreColors.TextSecondary else EncoreColors.Green,
                    modifier = Modifier.size(20.dp)
                )
            }
            EncoreIconButton(
                iconRes = R.drawable.encore_icon_more_android_24,
                contentDescription = stringResource(R.string.more_options_for, entry.title),
                onClick = onMoreClick,
                size = 36.dp,
                iconSize = 20.dp
            )
        }
        if (isNow && playFraction != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .align(Alignment.BottomCenter),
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
                            .fillMaxWidth(playFraction)
                            .fillMaxHeight()
                            .background(EncoreColors.Green)
                    )
                }
            }
        } else {
            ThinDownloadBar(
                uri = entry.uri,
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
    }
}

@Composable
private fun LocalFlightRow(
    progress: TrackDownloads.LiveProgress,
    active: Boolean,
    onCancel: () -> Unit
) {
    Box(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(EncoreColors.TextSecondary.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center
            ) {
                if (progress.imageUrl != null) {
                    EncoreArtworkImage(
                        imageUrl = progress.imageUrl,
                        contentDescription = progress.title,
                        modifier = Modifier.fillMaxSize(),
                        cornerRadius = 4.dp
                    )
                } else {
                    Icon(
                        painter = painterResource(R.drawable.encore_icon_track_24),
                        contentDescription = null,
                        tint = EncoreColors.TextSecondary,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp)
            ) {
                Text(
                    text = progress.title,
                    style = EncoreTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        color = EncoreColors.TextPrimary
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = when {
                        !active -> stringResource(R.string.download_queued)
                        progress.total > 0 -> stringResource(
                            R.string.downloading_percent,
                            (progress.fraction * 100).roundToInt().coerceIn(0, 100)
                        )
                        else -> stringResource(R.string.downloading)
                    },
                    style = EncoreTheme.typography.bodySmall.copy(
                        color = if (active) EncoreColors.Green else EncoreColors.TextSecondary
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            EncoreIconButton(
                iconRes = R.drawable.encore_icon_x_24,
                contentDescription = stringResource(R.string.cancel_download),
                onClick = onCancel,
                size = 36.dp,
                iconSize = 20.dp,
                tint = EncoreColors.TextSecondary
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .align(Alignment.BottomCenter),
            verticalAlignment = Alignment.Bottom
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(2.dp)
                    .background(EncoreColors.TextSecondary.copy(alpha = 0.25f))
            ) {
                if (active) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(if (progress.total > 0) progress.fraction else 0.04f)
                            .fillMaxHeight()
                            .background(EncoreColors.Green)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LocalFileInfoSheet(
    entry: TrackDownloads.LocalFileEntry,
    onDismiss: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onDelete: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val landedAt = remember(entry.downloadedAt) {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
            .format(entry.downloadedAt)
    }
    EncoreModalBottomSheet(
        onDismissRequest = onDismiss,
        properties = DarkSystemBarsSheet,
        sheetState = sheetState,
        containerColor = EncoreColors.Card,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(vertical = 10.dp)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color.White.copy(alpha = 0.3f))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(EncoreColors.TextSecondary.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    EncoreArtworkImage(
                        imageUrl = entry.imageUrl,
                        contentDescription = entry.title,
                        modifier = Modifier.fillMaxSize(),
                        cornerRadius = 4.dp
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = entry.title,
                        style = EncoreTheme.typography.bodyMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            color = EncoreColors.TextPrimary
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = entry.artist.ifBlank { stringResource(R.string.imported_file) },
                        style = EncoreTheme.typography.bodySmall.copy(
                            color = EncoreColors.TextSecondary
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.height(20.dp))
            LocalFileDetailRow(
                label = stringResource(R.string.file_name),
                value = entry.fileName
            )
            LocalFileDetailRow(
                label = stringResource(R.string.file_source),
                value = stringResource(
                    if (entry.imported) R.string.file_source_imported else R.string.downloaded
                )
            )
            LocalFileDetailRow(
                label = stringResource(R.string.file_location),
                value = if (entry.imported) {
                    stringResource(R.string.imported_from_device)
                } else {
                    entry.filePath.substringBeforeLast('/')
                }
            )
            LocalFileDetailRow(
                label = stringResource(R.string.file_format),
                value = entry.fileName.substringAfterLast('.', "")
                    .uppercase()
            )
            if (entry.bytes > 0) {
                LocalFileDetailRow(
                    label = stringResource(R.string.file_size),
                    value = formatCacheSize(entry.bytes)
                )
            }
            LocalFileDetailRow(
                label = stringResource(
                    if (entry.imported) R.string.file_source_imported else R.string.downloaded
                ),
                value = landedAt
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onAddToPlaylist)
                    .padding(vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    painter = painterResource(R.drawable.encore_icon_add_to_playlist_24),
                    contentDescription = null,
                    tint = EncoreColors.TextPrimary,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(16.dp))
                Text(
                    text = stringResource(R.string.add_to_local_playlist),
                    style = EncoreTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.Medium,
                        fontSize = 16.sp,
                        color = EncoreColors.TextPrimary
                    )
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onDelete)
                    .padding(vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    painter = painterResource(R.drawable.encore_icon_trash_24),
                    contentDescription = null,
                    tint = EncoreColors.Error,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(16.dp))
                Text(
                    text = stringResource(
                        if (entry.imported) {
                            R.string.remove_from_local_files
                        } else {
                            R.string.delete_local_file
                        }
                    ),
                    style = EncoreTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.Medium,
                        fontSize = 16.sp,
                        color = EncoreColors.Error
                    )
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LocalPlaylistPickerSheet(
    entry: TrackDownloads.LocalFileEntry,
    playlists: List<LocalPlaylists.Playlist>,
    onDismiss: () -> Unit,
    onToggle: (String) -> Unit,
    onCreateNew: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    EncoreModalBottomSheet(
        onDismissRequest = onDismiss,
        properties = DarkSystemBarsSheet,
        sheetState = sheetState,
        containerColor = EncoreColors.Card,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(vertical = 10.dp)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color.White.copy(alpha = 0.3f))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Text(
                text = stringResource(R.string.add_to_local_playlist),
                style = EncoreTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                modifier = Modifier.padding(bottom = 12.dp)
            )
            Text(
                text = entry.title,
                style = EncoreTheme.typography.bodySmall.copy(
                    color = EncoreColors.TextSecondary
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(bottom = 16.dp)
            )
            if (playlists.isEmpty()) {
                Text(
                    text = stringResource(R.string.no_local_playlists_yet),
                    style = EncoreTheme.typography.bodyMedium.copy(
                        color = EncoreColors.TextSecondary
                    ),
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            }
            playlists.forEach { playlist ->
                val contains = LocalPlaylists.contains(playlist.id, entry.uri)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onToggle(playlist.id) }
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        painter = painterResource(R.drawable.encore_icon_playlist_24),
                        contentDescription = null,
                        tint = EncoreColors.TextSecondary,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = playlist.name,
                            style = EncoreTheme.typography.bodyMedium.copy(
                                fontWeight = FontWeight.Medium,
                                color = EncoreColors.TextPrimary
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(R.string.local_playlist_track_count, playlist.trackUris.size),
                            style = EncoreTheme.typography.bodySmall.copy(
                                color = EncoreColors.TextSecondary
                            )
                        )
                    }
                    if (contains) {
                        Icon(
                            painter = painterResource(R.drawable.encore_icon_check_24),
                            contentDescription = stringResource(R.string.added_to_local_playlist),
                            tint = EncoreColors.Green,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onCreateNew)
                    .padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    painter = painterResource(R.drawable.encore_icon_plus_24),
                    contentDescription = null,
                    tint = EncoreColors.Green,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(16.dp))
                Text(
                    text = stringResource(R.string.new_local_playlist),
                    style = EncoreTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.Medium,
                        color = EncoreColors.Green
                    )
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LocalPlaylistOptionsSheet(
    playlist: LocalPlaylists.Playlist,
    onDismiss: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    EncoreModalBottomSheet(
        onDismissRequest = onDismiss,
        properties = DarkSystemBarsSheet,
        sheetState = sheetState,
        containerColor = EncoreColors.Card,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(vertical = 10.dp)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color.White.copy(alpha = 0.3f))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Text(
                text = playlist.name,
                style = EncoreTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = stringResource(R.string.local_playlist_track_count, playlist.trackUris.size),
                style = EncoreTheme.typography.bodySmall.copy(
                    color = EncoreColors.TextSecondary
                ),
                modifier = Modifier.padding(top = 4.dp, bottom = 16.dp)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onRename)
                    .padding(vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    painter = painterResource(R.drawable.encore_icon_edit_24),
                    contentDescription = null,
                    tint = EncoreColors.TextPrimary,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(16.dp))
                Text(
                    text = stringResource(R.string.rename_local_playlist),
                    style = EncoreTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.Medium,
                        fontSize = 16.sp,
                        color = EncoreColors.TextPrimary
                    )
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onDelete)
                    .padding(vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    painter = painterResource(R.drawable.encore_icon_trash_24),
                    contentDescription = null,
                    tint = EncoreColors.Error,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(16.dp))
                Text(
                    text = stringResource(R.string.delete_local_playlist),
                    style = EncoreTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.Medium,
                        fontSize = 16.sp,
                        color = EncoreColors.Error
                    )
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LocalRestoreSheet(
    busy: Boolean,
    onDismiss: () -> Unit,
    onRestore: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    EncoreModalBottomSheet(
        onDismissRequest = onDismiss,
        properties = DarkSystemBarsSheet,
        sheetState = sheetState,
        containerColor = EncoreColors.Card,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(vertical = 10.dp)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color.White.copy(alpha = 0.3f))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Text(
                text = stringResource(R.string.local_files_restore),
                style = EncoreTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
            )
            Text(
                text = stringResource(R.string.local_files_restore_desc),
                style = EncoreTheme.typography.bodySmall.copy(color = EncoreColors.TextSecondary),
                modifier = Modifier.padding(top = 8.dp, bottom = 20.dp)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(EncoreColors.TextSecondary.copy(alpha = 0.14f))
                        .clickable(enabled = !busy, onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.cancel),
                        style = EncoreTheme.typography.bodyMedium.copy(
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            fontSize = 14.sp
                        )
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(EncoreColors.Green.copy(alpha = if (busy) 0.4f else 1f))
                        .clickable(enabled = !busy, onClick = onRestore),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(
                            if (busy) R.string.local_files_restoring
                            else R.string.local_files_restore_confirm
                        ),
                        style = EncoreTheme.typography.bodyMedium.copy(
                            fontWeight = FontWeight.Bold,
                            color = Color.Black,
                            fontSize = 14.sp
                        )
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

/** One line of the file's record: a quiet label over the value it names. */
@Composable
private fun LocalFileDetailRow(label: String, value: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
    ) {
        Text(
            text = label,
            style = EncoreTheme.typography.bodySmall.copy(
                color = EncoreColors.TextSecondary
            )
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = value,
            style = EncoreTheme.typography.bodyMedium.copy(
                color = EncoreColors.TextPrimary
            )
        )
    }
}
