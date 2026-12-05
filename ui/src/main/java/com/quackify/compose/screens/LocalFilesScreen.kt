package com.quackify.compose.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.quackify.compose.downloads.ThinDownloadBar
import com.quackify.compose.downloads.TrackDownloads
import com.quackify.compose.sheets.DarkSystemBarsSheet
import com.quackify.compose.sheets.DeleteConfirmDialog
import com.quackify.compose.sheets.EncoreModalBottomSheet
import com.quackify.compose.theme.EncoreColors
import com.quackify.compose.theme.EncoreTheme
import com.quackify.compose.theme.rememberBottomPadding
import java.text.DateFormat

/**
 * The Local Files page, reached from the Downloaded chip in Your Library.
 * It lists the landed downloads where they live — Download/Quackify/Local
 * Files — with each row's thin bar showing a flight in progress, and the
 * Check button asking whether any landed file has gone missing from the
 * folder. The answer rides a toast either way: the count of the missing,
 * or the reassurance that all is well. A row's more button opens the
 * file's own sheet — everything the landing recorded about it, and the
 * door to take it back off the device.
 */
@Composable
fun LocalFilesScreen(onBackClick: () -> Unit) {
    val context = LocalContext.current
    val toast = rememberQuackifyToastState()
    val entries = TrackDownloads.rememberRegistry(context)
    val bottomPadding = rememberBottomPadding()
    var openEntry by remember { mutableStateOf<TrackDownloads.LocalFileEntry?>(null) }
    var confirmDelete by remember { mutableStateOf<TrackDownloads.LocalFileEntry?>(null) }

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
            }

            if (entries.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 96.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.encore_icon_downloaded_24),
                        contentDescription = null,
                        tint = EncoreColors.TextSecondary,
                        modifier = Modifier.size(40.dp)
                    )
                    Text(
                        text = stringResource(R.string.local_files_empty),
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
                    items(entries, key = { it.uri }) { entry ->
                        LocalFileRow(
                            entry = entry,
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
            onDelete = {
                openEntry = null
                confirmDelete = entry
            }
        )
    }

    confirmDelete?.let { entry ->
        DeleteConfirmDialog(
            title = stringResource(R.string.delete_local_file_title),
            message = stringResource(R.string.delete_local_file_message, entry.title),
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
}

/**
 * One landed download: the artwork it landed with, the title and artist,
 * and the green downloaded mark — with the thin bar under the row whenever
 * the same track flies again, and the more button opening the file's own
 * sheet.
 */
@Composable
private fun LocalFileRow(entry: TrackDownloads.LocalFileEntry, onMoreClick: () -> Unit) {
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
                        color = EncoreColors.TextPrimary
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = entry.artist,
                    style = EncoreTheme.typography.bodySmall.copy(
                        color = EncoreColors.TextSecondary
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                painter = painterResource(R.drawable.encore_icon_downloaded_24),
                contentDescription = stringResource(R.string.downloaded),
                tint = EncoreColors.Green,
                modifier = Modifier.size(20.dp)
            )
            EncoreIconButton(
                iconRes = R.drawable.encore_icon_more_android_24,
                contentDescription = stringResource(R.string.more_options_for, entry.title),
                onClick = onMoreClick,
                size = 36.dp,
                iconSize = 20.dp
            )
        }
        ThinDownloadBar(
            uri = entry.uri,
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }
}

/**
 * The file's own sheet: the landing's whole record — the cover it landed
 * with over the title and artist, then the file's name, where it lives,
 * its format and size, and the day it landed — with the delete door at
 * the bottom, wearing the destructive red the app's own sheets speak.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LocalFileInfoSheet(
    entry: TrackDownloads.LocalFileEntry,
    onDismiss: () -> Unit,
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
                        text = entry.artist,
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
                label = stringResource(R.string.file_location),
                value = entry.filePath.substringBeforeLast('/')
            )
            LocalFileDetailRow(
                label = stringResource(R.string.file_format),
                value = entry.fileName.substringAfterLast('.', "")
                    .uppercase()
            )
            LocalFileDetailRow(
                label = stringResource(R.string.file_size),
                value = formatCacheSize(entry.bytes)
            )
            LocalFileDetailRow(
                label = stringResource(R.string.downloaded),
                value = landedAt
            )
            Spacer(modifier = Modifier.height(8.dp))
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
                    text = stringResource(R.string.delete_local_file),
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
