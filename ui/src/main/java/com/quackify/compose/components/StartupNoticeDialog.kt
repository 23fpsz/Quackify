package com.quackify.compose.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.quackify.compose.R
import com.quackify.compose.theme.EncoreColors
import com.quackify.compose.theme.EncoreTheme

/** One preview row of the startup notice popup. */
data class StartupNoticeItem(
    val title: String,
    val subtitle: String,
    val imageUrl: String = "",
)

/**
 * The startup notice popup: what landed while the user was away — new
 * releases from the What's New feed and unread activity notifications —
 * drawn in this app's own dialog skin. Tapping a section (or View) opens
 * the screen that holds the full list; Later simply closes it.
 */
@Composable
fun StartupNoticeDialog(
    releases: List<StartupNoticeItem>,
    activityItems: List<StartupNoticeItem>,
    onViewWhatsNew: () -> Unit,
    onViewActivity: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 360.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(EncoreColors.CardElevated)
                    .padding(18.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(EncoreColors.Green.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.encore_icon_notification_new_24),
                            contentDescription = null,
                            tint = EncoreColors.Green,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.padding(start = 12.dp))
                    Text(
                        text = stringResource(R.string.startup_notice_title),
                        style = EncoreTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            color = EncoreColors.TextPrimary
                        )
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                // Sections keep their own collapse state: releases open
                // (they are the headline), notifications folded (they are
                // the footnote). Collapsed shows up to three rows plus a
                // "N more" tap target; expanded lists everything in a
                // scroll, so a busy week never grows the dialog past the
                // screen.
                var releasesExpanded by remember { mutableStateOf(true) }
                var activityExpanded by remember { mutableStateOf(false) }
                Column(
                    modifier = Modifier
                        .heightIn(max = 330.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    if (releases.isNotEmpty()) {
                        StartupNoticeSection(
                            title = stringResource(R.string.startup_notice_new_releases, releases.size),
                            items = releases,
                            expanded = releasesExpanded,
                            onToggle = { releasesExpanded = !releasesExpanded },
                            onRowClick = onViewWhatsNew
                        )
                    }
                    if (activityItems.isNotEmpty()) {
                        if (releases.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(10.dp))
                        }
                        StartupNoticeSection(
                            title = stringResource(R.string.startup_notice_new_activity, activityItems.size),
                            items = activityItems,
                            expanded = activityExpanded,
                            onToggle = { activityExpanded = !activityExpanded },
                            onRowClick = onViewActivity
                        )
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.later),
                        style = EncoreTheme.typography.bodySmall.copy(
                            fontWeight = FontWeight.Bold,
                            color = EncoreColors.TextSecondary
                        ),
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onDismiss() }
                            .padding(horizontal = 14.dp, vertical = 9.dp)
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    Text(
                        text = stringResource(R.string.startup_notice_view),
                        style = EncoreTheme.typography.bodySmall.copy(
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        ),
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(EncoreColors.Green)
                            .clickable { if (releases.isNotEmpty()) onViewWhatsNew() else onViewActivity() }
                            .padding(horizontal = 20.dp, vertical = 9.dp)
                    )
                }
            }
        }
    }
}

/** A collapsible section of the startup notice: header row with a chevron,
 *  up to [PREVIEW_ROWS] rows when folded, the full list scrolling when open. */
@Composable
private fun StartupNoticeSection(
    title: String,
    items: List<StartupNoticeItem>,
    expanded: Boolean,
    onToggle: () -> Unit,
    onRowClick: () -> Unit,
) {
    Column {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onToggle)
                .padding(vertical = 4.dp)
        ) {
            Text(
                text = title,
                style = EncoreTheme.typography.bodySmallBold.copy(color = EncoreColors.TextSecondary),
                modifier = Modifier.weight(1f)
            )
            val chevronSpin by animateFloatAsState(
                targetValue = if (expanded) 180f else 0f,
                label = "noticeChevronSpin"
            )
            Icon(
                painter = painterResource(R.drawable.encore_icon_chevron_down_24),
                contentDescription = null,
                tint = EncoreColors.TextSecondary,
                modifier = Modifier
                    .size(18.dp)
                    .rotate(chevronSpin)
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        val shown = if (expanded) items else items.take(PREVIEW_ROWS)
        shown.forEach { item ->
            StartupNoticeRow(item = item, onClick = onRowClick)
        }
        if (!expanded && items.size > PREVIEW_ROWS) {
            Text(
                text = stringResource(R.string.startup_notice_more, items.size - PREVIEW_ROWS),
                style = EncoreTheme.typography.bodySmallBold.copy(color = EncoreColors.Green),
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 6.dp, vertical = 6.dp)
            )
        }
    }
}

private const val PREVIEW_ROWS = 3

@Composable
private fun StartupNoticeRow(
    item: StartupNoticeItem,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (item.imageUrl.isNotBlank()) {
            AsyncImage(
                model = item.imageUrl,
                contentDescription = null,
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(8.dp))
            )
        } else {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(EncoreColors.Green.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(R.drawable.encore_icon_notification_new_24),
                    contentDescription = null,
                    tint = EncoreColors.Green,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Spacer(modifier = Modifier.padding(start = 12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = EncoreTheme.typography.bodyMedium.copy(
                    fontWeight = FontWeight.Bold,
                    color = EncoreColors.TextPrimary
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (item.subtitle.isNotBlank()) {
                Text(
                    text = item.subtitle,
                    style = EncoreTheme.typography.marginal.copy(color = EncoreColors.TextSecondary),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
