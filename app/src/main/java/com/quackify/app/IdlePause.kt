package com.quackify.app

import android.app.Activity
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import com.quackify.backend.core.log.Logs
import com.quackify.compose.downloads.TrackDownloads

/**
 * The Idle Time. Ten seconds after the app leaves the foreground — the Home
 * button, the power button, the screen going dark — the phone's own playback
 * pauses and the download flights stop transferring, so nothing of ours
 * keeps running in the background behind the user's back. A visible app on
 * a lit screen cancels the countdown; playback stays paused until the
 * listener asks for it again.
 */
object IdlePause {

    private const val IDLE_AFTER_MS = 10_000L

    private val log = Logs.of(Logs.Module.HOST)

    private val handler = Handler(Looper.getMainLooper())
    private val fire = Runnable { onIdle() }

    private var armed = false
    private var screenOn = true
    private var startedActivities = 0

    fun arm(context: Context) {
        val app = context.applicationContext
        synchronized(this) {
            if (armed) return
            armed = true
            screenOn = isScreenOn(app)
        }
        runCatching {
            app.registerReceiver(screenReceiver, IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
            })
        }.onFailure { log.w("screen watch could not register: ${it.message}") }
        (app as? Application)?.registerActivityLifecycleCallbacks(lifecycle)
            ?: log.w("no Application to watch, the activity count stays on the receiver alone")
        log.i("idle pause armed, screen on=$screenOn")
        reschedule()
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            screenOn = intent.action == Intent.ACTION_SCREEN_ON
            reschedule()
        }
    }

    private val lifecycle = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityStarted(activity: Activity) {
            startedActivities++
            reschedule()
        }

        override fun onActivityStopped(activity: Activity) {
            startedActivities--
            reschedule()
        }

        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
        override fun onActivityResumed(activity: Activity) {}
        override fun onActivityPaused(activity: Activity) {}
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
        override fun onActivityDestroyed(activity: Activity) {}
    }

    private fun isScreenOn(context: Context): Boolean =
        (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.isInteractive ?: true

    private fun idle(): Boolean = startedActivities <= 0 || !screenOn

    private fun reschedule() {
        handler.removeCallbacks(fire)
        if (idle()) {
            handler.postDelayed(fire, IDLE_AFTER_MS)
        } else {
            TrackDownloads.releaseFlights()
        }
    }

    private fun onIdle() {
        if (!idle()) return
        log.i("idle for ${IDLE_AFTER_MS / 1000}s, pausing what runs in the background")
        TrackDownloads.holdFlights()
        val bridge = PlaybackHost.bridge ?: return
        if (bridge.playsLocally) bridge.listener.onPlayPause()
    }
}
