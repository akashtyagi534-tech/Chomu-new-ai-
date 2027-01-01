package com.chomu.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.chomu.app.MainActivity
import com.chomu.app.R

object ChomuNotifications {
    const val CHANNEL_VOICE = "chomu_voice"
    const val CHANNEL_ORB = "chomu_orb"
    const val CHANNEL_MCP = "chomu_mcp"
    const val NOTIF_VOICE = 101
    const val NOTIF_ORB = 102
    const val NOTIF_MCP = 103

    fun createChannels(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CHANNEL_VOICE, "Voice call", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(CHANNEL_ORB, "Floating orb", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(CHANNEL_MCP, "MCP bridge", NotificationManager.IMPORTANCE_LOW))
    }

    fun build(context: Context, channel: String, title: String, text: String, ongoing: Boolean = true): Notification {
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_chomu)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(ongoing)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }
}
