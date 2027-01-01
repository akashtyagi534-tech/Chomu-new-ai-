package com.chomu.app.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.IBinder
import androidx.core.content.ContextCompat
import com.chomu.app.ChomuApplication

/** Keeps a Gemini Live call alive with a microphone foreground notification. */
class VoiceCallService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as ChomuApplication
        val controller = app.controller
        if (intent?.action == ACTION_STOP) {
            controller.stopLiveCall()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        if (app.prefs.geminiKey().isNullOrBlank()) {
            controller.startLiveCall() // surfaces the missing-key message in the UI
            controller.stopLiveCall()
            stopSelf()
            return START_NOT_STICKY
        }
        startForeground(
            ChomuNotifications.NOTIF_VOICE,
            ChomuNotifications.build(this, ChomuNotifications.CHANNEL_VOICE, "CHOMU live call", "Listening… tap to open")
        )
        running = true
        val granted = ContextCompat.checkSelfPermission(this, android.Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) {
            controller.stopLiveCall()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        controller.startLiveCall()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        if (running) {
            runCatching { (application as ChomuApplication).controller.stopLiveCall() }
        }
        running = false
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.chomu.app.action.VOICE_START"
        const val ACTION_STOP = "com.chomu.app.action.VOICE_STOP"

        @Volatile
        var running = false
            private set

        fun start(context: Context) {
            val intent = Intent(context, VoiceCallService::class.java).setAction(ACTION_START)
            runCatching { context.startForegroundService(intent) }
        }

        fun stop(context: Context) {
            val intent = Intent(context, VoiceCallService::class.java).setAction(ACTION_STOP)
            runCatching { context.startService(intent) }
        }
    }
}
