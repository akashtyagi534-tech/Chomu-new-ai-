package com.chomu.app.overlay

import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import com.chomu.app.ChomuApplication
import com.chomu.app.MainActivity
import com.chomu.app.core.VoiceState
import com.chomu.app.service.ChomuNotifications
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Floating draggable companion orb overlay (draws everything itself, zero copied assets). */
class FloatingOrbService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var orbView: OrbView
    private lateinit var params: WindowManager.LayoutParams
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onBind(intent: Intent?): IBinder? = null

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate() {
        super.onCreate()
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        startForeground(
            ChomuNotifications.NOTIF_ORB,
            ChomuNotifications.build(this, ChomuNotifications.CHANNEL_ORB, "CHOMU orb", "Tap the orb to open CHOMU")
        )
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val size = (76 * resources.displayMetrics.density).toInt()
        orbView = OrbView(this).apply {
            layoutParams = android.view.ViewGroup.LayoutParams(size, size)
        }
        params = WindowManager.LayoutParams(
            size, size,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (12 * resources.displayMetrics.density).toInt()
            y = (260 * resources.displayMetrics.density).toInt()
        }
        orbView.setOnTouchListener(object : android.view.View.OnTouchListener {
            private var initialX = 0
            private var initialY = 0
            private var touchX = 0f
            private var touchY = 0f
            private var moved = false
            override fun onTouch(v: android.view.View, event: MotionEvent): Boolean {
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        initialX = params.x; initialY = params.y
                        touchX = event.rawX; touchY = event.rawY
                        moved = false
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = event.rawX - touchX
                        val dy = event.rawY - touchY
                        if (kotlin.math.abs(dx) > 8 || kotlin.math.abs(dy) > 8) moved = true
                        params.x = initialX + dx.toInt()
                        params.y = initialY + dy.toInt()
                        runCatching { windowManager.updateViewLayout(orbView, params) }
                    }
                    MotionEvent.ACTION_UP -> if (!moved) {
                        val intent = Intent(this@FloatingOrbService, MainActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        startActivity(intent)
                    }
                }
                return true
            }
        })
        runCatching { windowManager.addView(orbView, params) }
            .onSuccess { running = true }
            .onFailure { stopSelf() }

        val controller = (application as ChomuApplication).controller
        scope.launch {
            controller.voiceState.collect { state ->
                orbView.state = state
                orbView.contentDescription = "CHOMU orb: ${state.name.lowercase()}"
            }
        }
    }

    override fun onDestroy() {
        running = false
        scope.cancel()
        if (::orbView.isInitialized) runCatching { windowManager.removeView(orbView) }
        super.onDestroy()
    }

    companion object {
        @Volatile
        var running = false
            private set

        fun start(context: Context) {
            if (!Settings.canDrawOverlays(context)) return
            runCatching { context.startForegroundService(Intent(context, FloatingOrbService::class.java)) }
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, FloatingOrbService::class.java)) }
        }
    }
}
