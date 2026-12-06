package com.quackify.compose.downloads

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.quackify.compose.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import com.quackify.backend.core.util.runSuspendCatching

/**
 * The download flights' foreground home. The engine still runs the
 * flights; the service only stands in the foreground so the system
 * treats an in-flight download as work worth keeping the process for —
 * a download no longer dies with the app's last visible window.
 *
 * The service owns exactly one thing: the foreground notification, the
 * live progress of the active flight. The engine's settled notices ride
 * their own id, so the service's exit never wipes them.
 */
class TrackDownloadService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** Only one collector ever stands: onStartCommand can arrive again. */
    private var observing = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // The notification's own buttons land here: Cancel empties the whole
        // queue, Skip drops only the flight the gate is on. The rebuild below
        // then shows the queue as it stands — or the collector sends the
        // service home once no flight is left.
        when (intent?.action) {
            ACTION_CANCEL_ALL -> TrackDownloads.cancelAll()
            ACTION_SKIP -> TrackDownloads.skipCurrent()
        }
        val active = TrackDownloads.flights.value.entries.firstOrNull()
        val notification = TrackDownloads.progressNotification(
            this,
            title = active?.value?.title.orEmpty().ifBlank {
                getString(R.string.downloads_channel_name)
            },
            received = active?.value?.received ?: 0L,
            total = active?.value?.total ?: 0L,
        )
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(
                TrackDownloads.FOREGROUND_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            startForeground(TrackDownloads.FOREGROUND_NOTIFICATION_ID, notification)
        }
        if (!observing) {
            observing = true
            observeFlights()
        }
        return START_NOT_STICKY
    }

    /**
     * The flights' mirror: the notification tracks the active flight,
     * and the service goes home the moment no flight is left in the
     * air — the foreground hold lasts exactly as long as the flights.
     */
    private fun observeFlights() {
        scope.launch {
            TrackDownloads.flights.collect { flights ->
                val active = flights.entries.firstOrNull()
                if (active == null) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    return@collect
                }
                val notification = TrackDownloads.progressNotification(
                    this@TrackDownloadService,
                    title = active.value.title,
                    received = active.value.received,
                    total = active.value.total,
                )
                runSuspendCatching {
                    NotificationManagerCompat.from(this@TrackDownloadService)
                        .notify(TrackDownloads.FOREGROUND_NOTIFICATION_ID, notification)
                }
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {

        /** Notification action: drop every flight, active and queued. */
        const val ACTION_CANCEL_ALL =
            "com.quackify.compose.downloads.TrackDownloadService.action.CANCEL_ALL"

        /** Notification action: drop the flight the gate is on. */
        const val ACTION_SKIP =
            "com.quackify.compose.downloads.TrackDownloadService.action.SKIP"

        /** Starts the service, or re-holds it if it already stands. */
        fun start(context: Context) {
            runSuspendCatching {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, TrackDownloadService::class.java),
                )
            }
        }
    }
}
