package com.chomu.app.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import com.chomu.app.ChomuApplication
import com.chomu.app.mcp.ChomuMcpTools
import com.chomu.app.mcp.LocalMcpServer
import com.chomu.app.mcp.McpProtocolHandler

/** Foreground service that keeps the loopback MCP bridge alive while the user enables it. */
class McpService : Service() {

    private var server: LocalMcpServer? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopServer()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        startForeground(
            ChomuNotifications.NOTIF_MCP,
            ChomuNotifications.build(this, ChomuNotifications.CHANNEL_MCP, "CHOMU MCP bridge", "Starting…")
        )
        if (server == null) {
            val app = application as ChomuApplication
            val state = app.prefs.state.value
            val handler = McpProtocolHandler(ChomuMcpTools(app.toolExecutor, app.skills))
            val s = LocalMcpServer(state.mcpPort, state.mcpToken, handler)
            val port = s.start()
            if (port == null || port < 0) {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            server = s
            running = true
            boundPort = port
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
            nm.notify(
                ChomuNotifications.NOTIF_MCP,
                ChomuNotifications.build(this, ChomuNotifications.CHANNEL_MCP, "CHOMU MCP bridge", "Listening on 127.0.0.1:$port/mcp")
            )
        }
        return START_NOT_STICKY
    }

    private fun stopServer() {
        server?.stop()
        server = null
        running = false
        boundPort = -1
    }

    override fun onDestroy() {
        stopServer()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.chomu.app.action.MCP_START"
        const val ACTION_STOP = "com.chomu.app.action.MCP_STOP"

        @Volatile
        var running = false
            private set

        @Volatile
        var boundPort = -1
            private set

        fun start(context: Context) {
            val intent = Intent(context, McpService::class.java).setAction(ACTION_START)
            runCatching { context.startForegroundService(intent) }
        }

        fun stop(context: Context) {
            val intent = Intent(context, McpService::class.java).setAction(ACTION_STOP)
            runCatching { context.startService(intent) }
        }
    }
}
