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
import androidx.compose.foundation.clickable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.BasicText
import coil.compose.AsyncImage
import com.quackify.backend.connect.presence.LinkedAccount
import com.quackify.backend.connect.presence.PresenceApi
import com.quackify.backend.connect.presence.PresenceLinkStore
import com.quackify.backend.connect.presence.RichPresenceLink
import com.quackify.compose.R
import com.quackify.compose.theme.EncoreColors
import com.quackify.compose.theme.EncoreTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The "Listening activity" pane of settings: link a chat account, see who is
 * linked, and drop the link.
 *
 * The link is per-install rather than per-streaming-account on purpose — see
 * [PresenceLinkStore] for the reasoning — so this pane never mentions which
 * streaming account is active, and the card keeps its target across account
 * switches.
 */
@Composable
internal fun PresenceSettingsPane(
    onLinkAccount: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val linked = remember { PresenceLinkStore.linked(context) }
    var account by remember { mutableStateOf<LinkedAccount?>(null) }
    var checking by remember { mutableStateOf(linked != null) }

    // Confirm the stored session is still alive: a revoked login should show
    // here as unlinked, not as a card that silently never updates.
    LaunchedEffect(linked?.token) {
        val token = linked?.token ?: return@LaunchedEffect
        account = withContext(Dispatchers.IO) { PresenceApi.account(token) }
        checking = false
        if (account == null) {
            RichPresenceLink.unlink(context)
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

            SettingsActionCard(
                title = stringResource(R.string.presence_unlink),
                subtitle = stringResource(R.string.presence_unlink_subtitle),
                onClick = {
                    scope.launch {
                        RichPresenceLink.unlink(context)
                    }
                },
                destructive = true
            )
        }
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
