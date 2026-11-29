package com.quackify.compose.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.quackify.backend.connect.presence.LinkedAccount
import com.quackify.backend.connect.presence.PresenceApi
import com.quackify.backend.connect.presence.PresenceLinkStore
import com.quackify.backend.connect.presence.PresencePhase
import com.quackify.backend.connect.presence.RichPresenceLink
import com.quackify.compose.R
import com.quackify.compose.shell.ComposePlaybackState
import com.quackify.compose.shell.PlaybackProgress
import com.quackify.compose.theme.EncoreColors
import com.quackify.compose.theme.EncoreTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The "Listening activity" pane of settings: link a chat account — by
 * signing in, or by pasting a session credential when sign-in refuses to
 * cooperate — see who is linked, and drop the link.
 *
 * The link is per-install rather than per-streaming-account on purpose — see
 * [PresenceLinkStore] for the reasoning — so this pane never mentions which
 * streaming account is active, and the card keeps its target across account
 * switches.
 *
 * The pane also carries a live preview of the profile card: the same shape
 * the linked account's friends see while music plays, drawn from the same
 * fields the publisher sends, so what you see here is what shows up there.
 */
@Composable
internal fun PresenceSettingsPane(
    onLinkAccount: () -> Unit,
    playbackState: ComposePlaybackState? = null,
    progressState: PlaybackProgress? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Reactive on purpose: linking and unlinking move this state the moment
    // they land, so the pane swaps its two halves in place — no exit and
    // re-entry needed to see the account that was just linked or dropped.
    val linked by PresenceLinkStore.linkFlow(context).collectAsState()
    var account by remember { mutableStateOf<LinkedAccount?>(null) }
    // Which token the account row above was looked up for, so a re-link in
    // the same pane reuses the lookup the link itself already paid for.
    var accountForToken by remember { mutableStateOf<String?>(null) }
    val checking = linked != null && account == null
    // Whether the gateway session behind the link is up: the honest answer
    // to "did linking do anything" while a track plays.
    val phase by RichPresenceLink.phase.collectAsState()

    // Manual paste lane: the field, its lookup state, and what the lookup
    // found. Shown only while nothing is linked; once an account is in, the
    // lane is noise, and the linked view above is the feedback itself.
    var manualToken by remember { mutableStateOf("") }
    var manualBusy by remember { mutableStateOf(false) }
    var manualError by remember { mutableStateOf(false) }

    // Confirm the stored session is still alive: a revoked login should show
    // here as unlinked, not as a card that silently never updates.
    LaunchedEffect(linked?.token) {
        val token = linked?.token ?: return@LaunchedEffect
        if (accountForToken == token) return@LaunchedEffect
        account = null
        val who = withContext(Dispatchers.IO) { PresenceApi.account(token) }
        if (who == null) {
            RichPresenceLink.unlink(context)
        } else {
            account = who
            accountForToken = token
        }
    }

    /** Looks a pasted credential up and links it when it checks out. */
    fun linkWithToken(token: String) {
        if (token.isBlank() || manualBusy) return
        manualBusy = true
        manualError = false
        scope.launch {
            val who = withContext(Dispatchers.IO) { PresenceApi.account(token) }
            manualBusy = false
            if (who == null) {
                manualError = true
            } else {
                RichPresenceLink.retarget(context, token)
                PresenceLinkStore.save(context, token, who.displayName, who.avatarUrl)
                account = who
                accountForToken = token
                manualToken = ""
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
    ) {
        PaneHeader(text = stringResource(R.string.listening_activity))

        if (linked == null) {
            SettingsInfoText(text = stringResource(R.string.presence_explainer))
            Spacer(modifier = Modifier.height(8.dp))
            SettingsActionCard(
                title = stringResource(R.string.presence_link_account),
                subtitle = stringResource(R.string.presence_link_subtitle),
                onClick = onLinkAccount
            )

            // The paste lane only exists while nothing is linked: sign-in on
            // this device can refuse to finish (passkey flows in an embedded
            // view are the usual suspect), and a credential lifted from a
            // signed-in browser is a full recovery path that needs no page.
            Spacer(modifier = Modifier.height(12.dp))
            SettingsInfoText(text = stringResource(R.string.presence_manual_hint))
            Spacer(modifier = Modifier.height(6.dp))
            TokenPasteField(
                value = manualToken,
                onValueChange = { manualToken = it },
                placeholder = stringResource(R.string.presence_manual_placeholder),
                error = manualError,
            )
            if (manualError) {
                Spacer(modifier = Modifier.height(4.dp))
                SettingsInfoText(text = stringResource(R.string.presence_manual_invalid))
            }
            Spacer(modifier = Modifier.height(6.dp))
            SettingsActionCard(
                title = if (manualBusy) {
                    stringResource(R.string.presence_manual_checking)
                } else {
                    stringResource(R.string.presence_manual_link)
                },
                subtitle = stringResource(R.string.presence_manual_subtitle),
                onClick = { linkWithToken(manualToken.trim()) },
                enabled = manualToken.isNotBlank() && !manualBusy,
            )
        } else if (checking) {
            SettingsActionCard(
                title = stringResource(R.string.presence_checking),
                subtitle = "",
                onClick = {},
                enabled = false
            )
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(EncoreColors.Card)
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (account?.avatarUrl != null) {
                    AsyncImage(
                        model = account!!.avatarUrl,
                        contentDescription = null,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(EncoreColors.TextSecondary.copy(alpha = 0.3f)),
                        contentAlignment = Alignment.Center
                    ) {
                        BasicText(
                            text = account?.displayName?.firstOrNull()?.toString() ?: "?",
                            style = EncoreTheme.typography.titleMedium.copy(
                                color = Color.White
                            )
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    BasicText(
                        text = account?.displayName
                            ?: stringResource(R.string.presence_linked_account),
                        style = EncoreTheme.typography.bodyMedium.copy(
                            color = EncoreColors.TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    )
                    if (!account?.username.isNullOrBlank()) {
                        BasicText(
                            text = "@${account!!.username}",
                            style = EncoreTheme.typography.marginal.copy(
                                color = EncoreColors.TextSecondary
                            )
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // The live state of the gateway session, not a guess: the dot
            // turns green the moment the service accepts the link, so a
            // session that keeps rejecting its credential says so here.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(
                            if (phase == PresencePhase.Live) {
                                EncoreColors.GreenLight
                            } else {
                                EncoreColors.TextSecondary.copy(alpha = 0.5f)
                            }
                        )
                )
                Spacer(modifier = Modifier.width(6.dp))
                BasicText(
                    text = stringResource(
                        if (phase == PresencePhase.Live) {
                            R.string.presence_status_live
                        } else {
                            R.string.presence_status_connecting
                        }
                    ),
                    style = EncoreTheme.typography.marginal.copy(
                        color = EncoreColors.TextSecondary,
                        fontSize = 11.sp
                    )
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // A manual cure for a wedged session: the socket is dropped and
            // redialed on tap, keeping the resume bookkeeping so the card
            // survives the hop. Only a linked account can have a gateway to
            // reconnect, so the row exists only inside this branch.
            SettingsActionCard(
                title = stringResource(R.string.presence_reconnect),
                subtitle = stringResource(R.string.presence_reconnect_subtitle),
                onClick = { RichPresenceLink.reconnect() },
                enabled = phase != PresencePhase.Live
            )

            Spacer(modifier = Modifier.height(8.dp))

            // What the linked account's friends see while a track plays: the
            // same listening card the link publishes, drawn from the same
            // fields, in this app's own skin — and fed by the playback this
            // device is running right now, so play, pause, skip or stop and
            // the preview follows along instead of quoting a sample.
            val live = playbackState?.takeIf { it.title.isNotBlank() || it.artist.isNotBlank() }
            PresenceCardPreview(
                name = account?.displayName?.takeIf { it.isNotBlank() }
                    ?: stringResource(R.string.presence_preview_name),
                details = live?.title ?: stringResource(R.string.presence_preview_idle),
                state = live?.artist.orEmpty(),
                largeText = live?.albumName.orEmpty(),
                artworkUrl = live?.coverUrl?.takeIf { it.isNotBlank() },
                elapsed = live?.let { presenceClock(progressState) }.orEmpty(),
                buttonLabels = listOfNotNull(
                    live?.let { stringResource(R.string.presence_preview_button) },
                    stringResource(R.string.presence_preview_button_get),
                ),
                playing = live != null && live.isPlaying && !live.isBuffering,
            )

            Spacer(modifier = Modifier.height(8.dp))

            SettingsActionCard(
                title = stringResource(R.string.presence_unlink),
                subtitle = stringResource(R.string.presence_unlink_subtitle),
                onClick = { RichPresenceLink.unlink(context) },
                destructive = true
            )
        }
    }
}

/**
 * The listening card as the linked service draws it on a profile: banner,
 * artwork, two text lines, an elapsed marker, and the button row — with the
 * proportions and type scale of this app rather than the service's own.
 * Blank lines fold away, so an idle preview shows one honest sentence
 * instead of empty placeholders.
 */
@Composable
private fun PresenceCardPreview(
    name: String,
    details: String,
    state: String,
    largeText: String,
    artworkUrl: String?,
    elapsed: String,
    buttonLabels: List<String>,
    playing: Boolean,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(EncoreColors.Card)
            .padding(12.dp)
    ) {
        BasicText(
            text = stringResource(R.string.presence_preview_caption),
            style = EncoreTheme.typography.marginal.copy(
                color = EncoreColors.TextSecondary,
                fontSize = 11.sp
            )
        )
        Spacer(modifier = Modifier.height(8.dp))

        // The card body: a dark inner slab so it reads as "the card inside
        // the app", not as another settings row.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            EncoreColors.Card.copy(alpha = 0.9f),
                            Color(0xFF1a1523).copy(alpha = 0.95f),
                        )
                    )
                )
                .padding(12.dp)
        ) {
            BasicText(
                text = name,
                style = EncoreTheme.typography.bodyMedium.copy(
                    color = EncoreColors.TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (artworkUrl != null) {
                    AsyncImage(
                        model = artworkUrl,
                        contentDescription = null,
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(8.dp))
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(EncoreColors.GreenLight.copy(alpha = 0.35f)),
                        contentAlignment = Alignment.Center
                    ) {
                        BasicText(
                            text = "♫",
                            style = EncoreTheme.typography.titleMedium.copy(
                                color = Color.White
                            )
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    BasicText(
                        text = details,
                        style = EncoreTheme.typography.bodyMedium.copy(
                            color = EncoreColors.TextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp
                        ),
                        maxLines = 1,
                    )
                    if (state.isNotBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        BasicText(
                            text = state,
                            style = EncoreTheme.typography.marginal.copy(
                                color = EncoreColors.TextSecondary,
                                fontSize = 12.sp
                            ),
                            maxLines = 1,
                        )
                    }
                    if (largeText.isNotBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        BasicText(
                            text = largeText,
                            style = EncoreTheme.typography.marginal.copy(
                                color = EncoreColors.TextSecondary,
                                fontSize = 11.sp
                            ),
                            maxLines = 1,
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (elapsed.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(
                                if (playing) {
                                    EncoreColors.GreenLight
                                } else {
                                    EncoreColors.TextSecondary.copy(alpha = 0.5f)
                                }
                            )
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    BasicText(
                        text = elapsed,
                        style = EncoreTheme.typography.marginal.copy(
                            color = EncoreColors.TextSecondary,
                            fontSize = 11.sp
                        )
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                // The action row, drawn as the linked service draws it: every
                // button in its own pill, side by side with a hair of space.
                buttonLabels.forEachIndexed { index, label ->
                    if (index > 0) Spacer(modifier = Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(EncoreColors.Card)
                            .border(
                                width = 1.dp,
                                color = EncoreColors.TextSecondary.copy(alpha = 0.35f),
                                shape = RoundedCornerShape(4.dp),
                            )
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        BasicText(
                            text = label,
                            style = EncoreTheme.typography.marginal.copy(
                                color = EncoreColors.TextPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            )
                        )
                    }
                }
            }
        }
    }
}

/** Single-line credential field with a paste-friendly size and error tint. */
@Composable
private fun TokenPasteField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    error: Boolean,
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = TextStyle(
            color = EncoreColors.TextPrimary,
            fontSize = 13.sp,
        ),
        cursorBrush = Brush.verticalGradient(
            listOf(EncoreColors.GreenLight, EncoreColors.GreenLight)
        ),
        decorationBox = { inner ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(EncoreColors.Card)
                    .border(
                        width = 1.dp,
                        color = when {
                            error -> EncoreColors.Error
                            value.isNotBlank() -> EncoreColors.GreenLight.copy(alpha = 0.6f)
                            else -> EncoreColors.TextSecondary.copy(alpha = 0.2f)
                        },
                        shape = RoundedCornerShape(10.dp),
                    )
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                if (value.isBlank()) {
                    BasicText(
                        text = placeholder,
                        style = EncoreTheme.typography.bodyMedium.copy(
                            color = EncoreColors.TextSecondary.copy(alpha = 0.6f),
                            fontSize = 13.sp
                        )
                    )
                }
                inner()
            }
        }
    )
}

/** Position over duration, the same clock the card's countdown runs on. */
private fun presenceClock(progress: PlaybackProgress?): String {
    val position = progress?.positionMs ?: 0L
    val duration = progress?.durationMs ?: 0L
    if (duration <= 0L) return presenceTime(position)
    return "${presenceTime(position)} / ${presenceTime(duration)}"
}

private fun presenceTime(ms: Long): String {
    val totalSeconds = (ms / 1000L).toInt().coerceAtLeast(0)
    val seconds = totalSeconds % 60
    val minutes = totalSeconds / 60 % 60
    val hours = totalSeconds / 3600
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}

@Composable
private fun PaneHeader(text: String) {
    BasicText(
        text = text,
        style = EncoreTheme.typography.titleMedium.copy(
            fontWeight = FontWeight.Bold,
            color = Color.White
        ),
        modifier = Modifier.padding(top = 20.dp, bottom = 8.dp)
    )
}

/** A tappable card in this pane: title, subtitle, chevron-free. */
@Composable
private fun SettingsActionCard(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    destructive: Boolean = false,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(EncoreColors.Card)
            .clickable(enabled = enabled) { onClick() }
            .padding(16.dp)
    ) {
        BasicText(
            text = title,
            style = EncoreTheme.typography.bodyMedium.copy(
                color = if (destructive) EncoreColors.Error else EncoreColors.TextPrimary,
                fontWeight = FontWeight.SemiBold
            )
        )
        if (subtitle.isNotBlank()) {
            Spacer(modifier = Modifier.height(2.dp))
            BasicText(
                text = subtitle,
                style = EncoreTheme.typography.marginal.copy(
                    color = EncoreColors.TextSecondary,
                    fontSize = 12.sp
                )
            )
        }
    }
}

@Composable
private fun SettingsInfoText(text: String) {
    BasicText(
        text = text,
        style = EncoreTheme.typography.bodyMedium.copy(
            color = EncoreColors.TextSecondary,
            fontSize = 13.sp
        ),
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
    )
}
