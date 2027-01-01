package com.chomu.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.chomu.app.ChomuApplication
import com.chomu.app.overlay.FloatingOrbService

/** Internal broadcast receiver for orb / notification actions. Not exported. */
class OrbActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? ChomuApplication ?: return
        when (intent.action) {
            ACTION_STOP_VOICE -> {
                VoiceCallService.stop(context)
                app.controller.stopLiveCall()
            }
            ACTION_STOP_ORB -> {
                context.stopService(Intent(context, FloatingOrbService::class.java))
            }
        }
    }

    companion object {
        const val ACTION_STOP_VOICE = "com.chomu.app.action.STOP_VOICE"
        const val ACTION_STOP_ORB = "com.chomu.app.action.STOP_ORB"
    }
}
