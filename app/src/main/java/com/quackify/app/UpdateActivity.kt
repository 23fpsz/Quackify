package com.quackify.app

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.quackify.compose.R
import com.quackify.compose.components.EncoreIconButton
import com.quackify.compose.components.MarkdownText
import com.quackify.compose.screens.AppUpdate
import com.quackify.compose.screens.TestUpdateAction
import com.quackify.compose.theme.EncoreAnimation
import com.quackify.compose.theme.EncoreAppTheme
import com.quackify.compose.theme.EncoreColors
import com.quackify.compose.theme.EncoreTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.random.Random

/**
 * The update announcement as a full-screen page.
 *
 * A found release used to arrive as a small popup dialog over whatever
 * the user was doing; it now takes the stage: a quiet cinematic backdrop
 * — a slow green aurora over near-black — one glowing disc, the version
 * step, the release notes, and a single green action.
 *
 * The real page is driven by the process-wide [UpdateController]; the
 * preview page (opened from Settings > Debug through [TestUpdateAction])
 * renders sample data and plays a simulated download and install, so the
 * whole flow can be designed without a release to ship it.
 */
class UpdateActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val preview = intent?.action == TestUpdateAction
        val currentVersion = UpdateChecker.currentVersion(this).orEmpty()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        setContent {
            EncoreAppTheme {
                if (preview) {
                    PreviewUpdateHost(
                        currentVersion = currentVersion,
                        onClose = { finish() },
                    )
                } else {
                    val controller = UpdateController.shared
                    val update = controller?.prompt
                    if (controller == null || update == null) {
                        // Nothing is waiting: the page was reached after the
                        // prompt was answered elsewhere.
                        LaunchedEffect(Unit) { finish() }
                    } else {
                        UpdateScreen(
                            currentVersion = currentVersion,
                            update = update,
                            preview = false,
                            phase = controller.phase,
                            downloadedMb = controller.downloadedMb,
                            totalMb = controller.totalMb,
                            speedMbps = controller.speedMbps,
                            onInstall = {
                                lifecycleScope.launch {
                                    controller.install(this@UpdateActivity)
                                }
                            },
                            onLater = {
                                controller.snooze(this)
                                finish()
                            },
                            onDismiss = {
                                controller.prompt = null
                                finish()
                            },
                        )
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        UpdateController.pageInForeground = true
    }

    override fun onPause() {
        super.onPause()
        UpdateController.pageInForeground = false
    }

    companion object {
        fun launchIntent(context: Context): Intent =
            Intent(context, UpdateActivity::class.java)
    }
}

/** The preview host: the same page fed by a simulated install, so every
 *  state of the design can be walked through from the debug door. */
@Composable
private fun PreviewUpdateHost(
    currentVersion: String,
    onClose: () -> Unit,
) {
    var phase by remember { mutableStateOf(UpdateInstallPhase.Idle) }
    var installTick by remember { mutableStateOf(0) }
    var downloadedMb by remember { mutableStateOf(0f) }
    val totalMb = 38.4f
    var speedMbps by remember { mutableStateOf(0f) }
    var previewFinished by remember { mutableStateOf(false) }
    LaunchedEffect(installTick) {
        if (installTick == 0) return@LaunchedEffect
        phase = UpdateInstallPhase.Downloading
        var done = 0f
        while (done < totalMb) {
            val step = Random.nextFloat() * 1.4f + 0.3f
            done = (done + step).coerceAtMost(totalMb)
            speedMbps = step * 4f
            downloadedMb = done
            delay(140)
        }
        phase = UpdateInstallPhase.Installing
        delay(2000)
        phase = UpdateInstallPhase.Idle
        downloadedMb = 0f
        speedMbps = 0f
        // The last beat of the preview: the page returns to its resting
        // state and says the walkthrough is over.
        previewFinished = true
    }
    UpdateScreen(
        currentVersion = currentVersion,
        update = AppUpdate(
            version = "v9.9.9.9.9",
            url = "",
            notes = PREVIEW_NOTES,
        ),
        preview = true,
        phase = phase,
        downloadedMb = downloadedMb,
        totalMb = totalMb,
        speedMbps = speedMbps,
        previewFinished = previewFinished,
        onInstall = { installTick++ },
        onLater = onClose,
        onDismiss = onClose,
    )
}

private val PREVIEW_NOTES = """
## What's new

- A full-screen update page with a cinematic aurora backdrop
- The in-app prompt stays silent while the page is open
- Faster, quieter installs

## Fixes

- Smoother transitions across the player
- The library keeps its scroll across syncs
""".trim()

@Composable
private fun UpdateScreen(
    currentVersion: String,
    update: AppUpdate,
    preview: Boolean,
    phase: UpdateInstallPhase,
    downloadedMb: Float,
    totalMb: Float,
    speedMbps: Float,
    onInstall: () -> Unit,
    onLater: () -> Unit,
    onDismiss: () -> Unit,
    previewFinished: Boolean = false,
) {
    BackHandler { onDismiss() }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0C0C0C))
    ) {
        UpdateAurora(modifier = Modifier.fillMaxSize())
        // The bottom of the stage dims so the action always reads, whatever
        // the aurora is doing behind it.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF0C0C0C).copy(alpha = 0.25f),
                            Color.Transparent,
                            Color(0xFF0C0C0C).copy(alpha = 0.75f),
                        ),
                        startY = 0f,
                        endY = Float.MAX_VALUE,
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                EncoreIconButton(
                    iconRes = R.drawable.encore_icon_x_24,
                    contentDescription = stringResource(R.string.close),
                    onClick = onDismiss,
                    tint = EncoreColors.TextPrimary,
                    size = 36.dp,
                    iconSize = 20.dp
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.TopCenter,
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 440.dp)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Spacer(modifier = Modifier.height(12.dp))

                    StaggeredIn(index = 0) { UpdateDisc() }

                    Spacer(modifier = Modifier.height(32.dp))

                    StaggeredIn(index = 1) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = stringResource(R.string.update_available),
                                style = EncoreTheme.typography.titleLarge.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 26.sp,
                                    color = Color.White,
                                ),
                                textAlign = TextAlign.Center,
                            )
                            if (preview) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = stringResource(R.string.update_preview_badge),
                                    style = EncoreTheme.typography.tagLabel.copy(
                                        color = EncoreColors.PureBlack
                                    ),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(EncoreColors.Beta)
                                        .padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    StaggeredIn(index = 2) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = currentVersion,
                                style = EncoreTheme.typography.bodyMedium.copy(
                                    color = EncoreColors.TextSecondary
                                ),
                            )
                            Icon(
                                painter = painterResource(R.drawable.encore_icon_arrow_right_24),
                                contentDescription = null,
                                modifier = Modifier
                                    .padding(horizontal = 10.dp)
                                    .size(16.dp),
                                tint = EncoreColors.TextSecondary
                            )
                            Text(
                                text = update.version,
                                style = EncoreTheme.typography.bodyMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = EncoreColors.Green
                                ),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(EncoreColors.Green.copy(alpha = 0.16f))
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(24.dp))

                    StaggeredIn(index = 3) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color(0xFF181818))
                                .border(
                                    width = 1.dp,
                                    color = EncoreColors.Divider.copy(alpha = 0.5f),
                                    shape = RoundedCornerShape(16.dp),
                                )
                                .padding(16.dp),
                        ) {
                            Column(
                                modifier = Modifier
                                    .heightIn(max = 280.dp)
                                    .verticalScroll(rememberScrollState())
                            ) {
                                if (update.notes.isBlank()) {
                                    Text(
                                        text = stringResource(R.string.no_release_notes),
                                        style = EncoreTheme.typography.bodySmall.copy(
                                            color = EncoreColors.TextSecondary
                                        ),
                                    )
                                } else {
                                    MarkdownText(markdown = update.notes, compact = true)
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(30.dp))

                    StaggeredIn(index = 4) {
                        when (phase) {
                            UpdateInstallPhase.Downloading -> {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    LinearProgressIndicator(
                                        progress = {
                                            if (totalMb > 0f) (downloadedMb / totalMb).coerceIn(0f, 1f) else 0f
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                        color = EncoreColors.Green,
                                        trackColor = Color.White.copy(alpha = 0.14f)
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = if (totalMb > 0f) {
                                            "%.1f / %.1f MB \u00B7 %.1f MB/s".format(downloadedMb, totalMb, speedMbps)
                                        } else {
                                            "%.1f MB \u00B7 %.1f MB/s".format(downloadedMb, speedMbps)
                                        },
                                        style = EncoreTheme.typography.bodySmall.copy(
                                            color = EncoreColors.TextSecondary
                                        ),
                                        textAlign = TextAlign.Center,
                                    )
                                }
                            }
                            UpdateInstallPhase.Installing -> {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = EncoreColors.Green
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = stringResource(R.string.installing),
                                        style = EncoreTheme.typography.bodyMedium.copy(
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White
                                        ),
                                    )
                                }
                            }
                            UpdateInstallPhase.Idle -> {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Button(
                                        onClick = onInstall,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = EncoreColors.Green,
                                            contentColor = Color.Black,
                                        ),
                                        shape = RoundedCornerShape(28.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(52.dp),
                                    ) {
                                        Text(
                                            text = stringResource(R.string.update_download_install),
                                            style = EncoreTheme.typography.bodyMediumBold.copy(
                                                fontSize = 16.sp
                                            ),
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Text(
                                        text = stringResource(R.string.later),
                                        style = EncoreTheme.typography.bodyMediumBold.copy(
                                            color = EncoreColors.TextSecondary
                                        ),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable { onLater() }
                                            .padding(horizontal = 16.dp, vertical = 10.dp),
                                    )
                                    if (previewFinished) {
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = stringResource(R.string.update_preview_finished),
                                            style = EncoreTheme.typography.bodySmall.copy(
                                                color = EncoreColors.Green
                                            ),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(36.dp))
                }
            }
        }
    }
}

/** The glowing disc at the top of the stage: a deep green coin with a
 *  download mark, haloed by layered translucent rings. */
@Composable
private fun UpdateDisc() {
    Box(contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .size(168.dp)
                .clip(CircleShape)
                .background(EncoreColors.Green.copy(alpha = 0.05f))
        )
        Box(
            modifier = Modifier
                .size(136.dp)
                .clip(CircleShape)
                .background(EncoreColors.Green.copy(alpha = 0.10f))
        )
        Box(
            modifier = Modifier
                .size(108.dp)
                .clip(CircleShape)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color(0xFF23A455), Color(0xFF0F4D27))
                    )
                )
                .border(1.dp, EncoreColors.Green.copy(alpha = 0.55f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.encore_icon_download_24),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(42.dp),
            )
        }
    }
}

/** The cinematic backdrop: two soft green glows drifting slowly over
 *  near-black, one high and left, one low and right. Nothing else moves
 *  on the page, so the drift reads as light, not as animation. */
@Composable
private fun UpdateAurora(modifier: Modifier = Modifier) {
    val clock = rememberInfiniteTransition(label = "updateAurora")
    val driftA by clock.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 18_000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "auroraA",
    )
    val driftB by clock.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 26_000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "auroraB",
    )
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val centerA = Offset(
            x = w * (0.24f + 0.14f * driftA),
            y = h * (0.14f + 0.03f * (1f - driftA)),
        )
        val radiusA = w * 0.85f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    EncoreColors.Green.copy(alpha = 0.20f),
                    EncoreColors.Green.copy(alpha = 0.06f),
                    Color.Transparent,
                ),
                center = centerA,
                radius = radiusA,
            ),
            radius = radiusA,
            center = centerA,
        )
        val centerB = Offset(
            x = w * (0.78f - 0.16f * driftB),
            y = h * (0.88f + 0.04f * driftB),
        )
        val radiusB = w * 0.7f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    EncoreColors.Green.copy(alpha = 0.10f),
                    Color.Transparent,
                ),
                center = centerB,
                radius = radiusB,
            ),
            radius = radiusB,
            center = centerB,
        )
    }
}

/** One staggered entrance beat: the section rises a short distance and
 *  settles in, each a beat after the one before it. */
@Composable
private fun StaggeredIn(index: Int, content: @Composable () -> Unit) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val delayMillis = 90 * index
    AnimatedVisibility(
        visible = shown,
        enter = fadeIn(
            animationSpec = tween(
                durationMillis = EncoreAnimation.ScreenEnterDuration + 240,
                delayMillis = delayMillis,
            )
        ) + slideInVertically(
            animationSpec = tween(
                durationMillis = EncoreAnimation.ScreenEnterDuration + 240,
                delayMillis = delayMillis,
                easing = EncoreAnimation.BoxInterpolator,
            )
        ) { it / 8 },
    ) {
        content()
    }
}
