package com.quackify.app

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quackify.backend.core.auth.EncoreAuth
import com.quackify.compose.format.parseHexColor
import com.quackify.compose.theme.EncoreAppTheme
import com.quackify.compose.theme.EncoreColors
import com.quackify.compose.theme.EncoreTheme

class SpDcInvalidActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        setContent {
            EncoreAppTheme {
                val context = LocalContext.current
                val destinations = remember { EncoreAuth.customSpDcDestinations(context) }
                SpDcInvalidPage(
                    destinations = destinations,
                    onSwitch = { account ->
                        if (!EncoreAuth.removeCustomSpDcTo(context, account.id)) {
                            EncoreAuth.logout(context)
                        }
                        relaunch(context)
                    },
                    onLogin = {
                        EncoreAuth.removeCustomSpDc(context)
                        relaunch(context)
                    },
                )
            }
        }
    }

    /** Same restart the debug door uses: the launch intent is registered with
     *  the system before the process dies, so the app comes back on whatever
     *  session the tapped button left behind. */
    private fun relaunch(context: Context) {
        Handler(Looper.getMainLooper()).postDelayed({
            val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
            if (intent == null) {
                finish()
                return@postDelayed
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            Runtime.getRuntime().exit(0)
        }, RELAUNCH_DELAY_MS)
    }

    private companion object {
        const val RELAUNCH_DELAY_MS = 400L
    }
}

@Composable
private fun DuckLogo() {
    Box(
        modifier = Modifier
            .size(72.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(R.drawable.ic_launcher_background),
            contentDescription = null,
            modifier = Modifier.size(48.dp),
        )
        Image(
            painter = painterResource(R.mipmap.ic_launcher_foreground),
            contentDescription = null,
            modifier = Modifier.size(48.dp),
        )
    }
}

@Composable
internal fun SpDcStartupGate() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF5A5A5A), Color(0xFF242424), Color(0xFF121212))
                )
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            DuckLogo()
            Spacer(Modifier.height(28.dp))
            CircularProgressIndicator(
                color = EncoreColors.Green,
                strokeWidth = 3.dp,
                modifier = Modifier.size(28.dp),
            )
            Spacer(Modifier.height(20.dp))
            Text(
                text = stringResource(R.string.sp_dc_startup_checking),
                style = EncoreTheme.typography.bodySmall.copy(
                    color = Color.White.copy(alpha = 0.6f)
                ),
            )
        }
    }
}

@Composable
private fun SpDcInvalidPage(
    destinations: List<EncoreAuth.Account>,
    onSwitch: (EncoreAuth.Account) -> Unit,
    onLogin: () -> Unit,
) {
    var actionTaken by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF5A5A5A), Color(0xFF242424), Color(0xFF121212))
                )
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 32.dp, vertical = 48.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            DuckLogo()
            Spacer(Modifier.height(24.dp))
            Text(
                text = stringResource(R.string.sp_dc_invalid_title),
                style = EncoreTheme.typography.titleLarge.copy(
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                ),
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.sp_dc_invalid_body),
                style = EncoreTheme.typography.bodyMedium.copy(
                    color = Color.White.copy(alpha = 0.75f),
                    textAlign = TextAlign.Center,
                    lineHeight = 22.sp,
                ),
            )
            Spacer(Modifier.height(40.dp))
            if (destinations.isEmpty()) {
                PrimaryPill(
                    label = stringResource(R.string.sp_dc_invalid_login),
                    enabled = !actionTaken,
                    onClick = {
                        actionTaken = true
                        onLogin()
                    },
                )
            } else {
                destinations.forEach { account ->
                    AccountPill(
                        account = account,
                        enabled = !actionTaken,
                        onClick = {
                            actionTaken = true
                            onSwitch(account)
                        },
                    )
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
    }
}

@Composable
private fun PrimaryPill(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(24.dp))
            .background(if (enabled) EncoreColors.Green else EncoreColors.Green.copy(alpha = 0.5f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 32.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = EncoreTheme.typography.bodyMedium.copy(
                fontWeight = FontWeight.Bold,
                color = Color.Black,
                fontSize = 14.sp
            ),
        )
    }
}

@Composable
private fun AccountPill(
    account: EncoreAuth.Account,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Color.White.copy(alpha = if (enabled) 0.1f else 0.05f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(
                    parseHexColor(account.colorHex) ?: EncoreColors.Green
                ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = account.name.trim()
                    .take(1)
                    .uppercase()
                    .ifBlank { "?" },
                style = EncoreTheme.typography.bodyMedium.copy(
                    fontWeight = FontWeight.Bold,
                    color = Color.Black,
                    fontSize = 14.sp
                ),
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = account.name,
            style = EncoreTheme.typography.bodyMedium.copy(
                fontWeight = FontWeight.Bold,
                color = Color.White,
                fontSize = 15.sp
            ),
        )
    }
}
