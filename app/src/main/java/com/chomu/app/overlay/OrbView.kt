package com.chomu.app.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.view.View
import com.chomu.app.core.VoiceState
import kotlin.math.sin

/** Original canvas-drawn companion orb: gradient core, breathing halo and state ring. */
class OrbView(context: Context) : View(context) {

    var state: VoiceState = VoiceState.IDLE
        set(value) {
            field = value
            invalidate()
        }

    private val density = resources.displayMetrics.density
    private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val eyePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FFF4D6") }
    private var phase = 0f

    private fun accent(state: VoiceState): Int = when (state) {
        VoiceState.IDLE -> Color.parseColor("#FFB547")
        VoiceState.LISTENING -> Color.parseColor("#34D399")
        VoiceState.THINKING -> Color.parseColor("#A78BFA")
        VoiceState.SPEAKING -> Color.parseColor("#FBBF24")
        VoiceState.ERROR -> Color.parseColor("#F87171")
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val radius = minOf(width, height) * 0.34f
        val accent = accent(state)
        phase += 0.045f
        val pulse = (sin(phase.toDouble()).toFloat() + 1f) / 2f

        // breathing halo
        haloPaint.color = Color.argb((40 + 60 * pulse).toInt(), Color.red(accent), Color.green(accent), Color.blue(accent))
        haloPaint.strokeWidth = 2.5f * density
        canvas.drawCircle(cx, cy, radius + (4f + 5f * pulse) * density, haloPaint)

        // core orb gradient
        corePaint.shader = RadialGradient(
            cx - radius * 0.35f, cy - radius * 0.4f, radius * 1.8f,
            intArrayOf(Color.parseColor("#5B4BD6"), Color.parseColor("#232A5C"), Color.parseColor("#0E1230")),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, radius, corePaint)

        // state ring
        ringPaint.color = accent
        ringPaint.strokeWidth = 3f * density
        canvas.drawCircle(cx, cy, radius - 2f * density, ringPaint)

        // two animated eyes
        val eyeOffset = radius * 0.30f
        val eyeY = cy - radius * 0.08f
        val eyeRadius = radius * (if (state == VoiceState.SPEAKING) 0.11f + 0.025f * pulse else 0.11f)
        canvas.drawCircle(cx - eyeOffset, eyeY, eyeRadius, eyePaint)
        canvas.drawCircle(cx + eyeOffset, eyeY, eyeRadius, eyePaint)

        // mouth line reflects listening/speaking
        if (state == VoiceState.LISTENING || state == VoiceState.SPEAKING) {
            val mouthW = radius * (0.28f + 0.12f * pulse)
            canvas.drawLine(cx - mouthW, cy + radius * 0.32f, cx + mouthW, cy + radius * 0.32f, eyePaint)
        }

        if (isAttachedToWindow) postInvalidateOnAnimation()
    }
}
