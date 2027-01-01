package com.chomu.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.chomu.app.core.VoiceState

val ChomuBg = Color(0xFF0B1026)
val ChomuSurface = Color(0xFF141A3A)
val ChomuSurfaceHigh = Color(0xFF1E2752)
val ChomuAmber = Color(0xFFFFB547)
val ChomuViolet = Color(0xFF7C5CFF)
val ChomuGreen = Color(0xFF34D399)
val ChomuRed = Color(0xFFF87171)
val ChomuText = Color(0xFFF4F6FF)
val ChomuMuted = Color(0xFF9AA4C7)

private val ChomuColors = darkColorScheme(
    primary = ChomuAmber,
    onPrimary = Color(0xFF241500),
    primaryContainer = Color(0xFF4A3410),
    onPrimaryContainer = Color(0xFFFFE2B5),
    secondary = ChomuViolet,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF2C2468),
    onSecondaryContainer = Color(0xFFE4DEFF),
    tertiary = ChomuGreen,
    background = ChomuBg,
    onBackground = ChomuText,
    surface = ChomuSurface,
    onSurface = ChomuText,
    surfaceVariant = ChomuSurfaceHigh,
    onSurfaceVariant = ChomuMuted,
    error = ChomuRed,
    onError = Color(0xFF2B0000),
    outline = Color(0xFF3A4478)
)

@Composable
fun ChomuTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = ChomuColors, content = content)
}

fun stateColor(state: VoiceState): Color = when (state) {
    VoiceState.IDLE -> ChomuAmber
    VoiceState.LISTENING -> ChomuGreen
    VoiceState.THINKING -> Color(0xFFA78BFA)
    VoiceState.SPEAKING -> Color(0xFFFBBF24)
    VoiceState.ERROR -> ChomuRed
}

@Composable
fun ChomuOrb(state: VoiceState, size: Dp = 120.dp) {
    val transition = rememberInfiniteTransition(label = "orb")
    val pulse by transition.animateFloat(
        initialValue = 0.92f, targetValue = 1.08f,
        animationSpec = infiniteRepeatable(tween(1100), RepeatMode.Reverse), label = "pulse"
    )
    val accent = stateColor(state)
    Box(modifier = Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(size)) {
            val r = this.size.minDimension * 0.36f
            val c = Offset(this.size.width / 2f, this.size.height / 2f)
            drawCircle(color = accent.copy(alpha = 0.16f), radius = r * 1.38f * pulse, center = c)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF5B4BD6), Color(0xFF232A5C), Color(0xFF0E1230)),
                    center = Offset(c.x - r * 0.35f, c.y - r * 0.4f),
                    radius = r * 1.9f
                ),
                radius = r, center = c
            )
            drawCircle(color = accent, radius = r, center = c, style = Stroke(width = size.toPx() * 0.035f))
            val eye = size.toPx() * 0.055f
            drawCircle(ChomuText, radius = eye, center = Offset(c.x - r * 0.30f, c.y - r * 0.08f))
            drawCircle(ChomuText, radius = eye, center = Offset(c.x + r * 0.30f, c.y - r * 0.08f))
            if (state == VoiceState.LISTENING || state == VoiceState.SPEAKING) {
                drawLine(
                    ChomuText,
                    start = Offset(c.x - r * 0.30f, c.y + r * 0.32f),
                    end = Offset(c.x + r * 0.30f, c.y + r * 0.32f),
                    strokeWidth = size.toPx() * 0.035f
                )
            }
        }
    }
}

@Composable
fun SectionCard(title: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth().padding(vertical = 6.dp),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = ChomuSurface)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = ChomuAmber)
            content()
        }
    }
}

@Composable
fun StatusChip(text: String, active: Boolean) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (active) ChomuGreen.copy(alpha = 0.16f) else ChomuSurfaceHigh)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(if (active) ChomuGreen else ChomuMuted)
        )
        Text(
            "  $text",
            style = MaterialTheme.typography.labelMedium,
            color = if (active) ChomuGreen else ChomuMuted
        )
    }
}
