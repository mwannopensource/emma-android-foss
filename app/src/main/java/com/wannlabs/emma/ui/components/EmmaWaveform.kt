package com.wannlabs.emma.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wannlabs.emma.core.VoicePhase
import com.wannlabs.emma.ui.theme.EmmaColors
import kotlin.math.PI
import kotlin.math.sin

/**
 * Fluid, organic multi-ribbon wavy voice waveform that replaces static icons whenever
 * Emma is talking, listening, thinking, or idle in Live Voice mode.
 */
@Composable
fun EmmaVoiceWaveform(
    phase: VoicePhase,
    amplitude: Float,
    modifier: Modifier = Modifier,
    height: Dp = 180.dp,
    onClick: () -> Unit
) {
    val infinite = rememberInfiniteTransition(label = "emma_wave")
    val phaseShift by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave_shift"
    )
    val cadence by infinite.animateFloat(
        initialValue = 0.45f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 620, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "speech_cadence"
    )
    val secondaryCadence by infinite.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 410, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "speech_cadence_2"
    )

    val targetEnergy = when (phase) {
        VoicePhase.SPEAKING -> (0.58f + cadence * 0.28f + secondaryCadence * 0.14f).coerceIn(0.45f, 1.0f)
        VoicePhase.LISTENING -> (0.28f + amplitude.coerceIn(0f, 1f) * 0.72f).coerceIn(0.25f, 1.0f)
        VoicePhase.THINKING, VoicePhase.TRANSCRIBING, VoicePhase.ACTING -> 0.36f + cadence * 0.16f
        VoicePhase.ERROR -> 0.20f
        VoicePhase.IDLE -> 0.14f
    }
    val smoothEnergy by animateFloatAsState(targetValue = targetEnergy, label = "wave_energy")

    val waveColors = when (phase) {
        VoicePhase.SPEAKING -> listOf(EmmaColors.Teal, EmmaColors.Amber, EmmaColors.Orange, EmmaColors.Peach)
        VoicePhase.LISTENING -> listOf(EmmaColors.Orange, EmmaColors.Amber, EmmaColors.Coral, EmmaColors.Peach)
        VoicePhase.THINKING, VoicePhase.TRANSCRIBING, VoicePhase.ACTING ->
            listOf(EmmaColors.Amber, EmmaColors.Orange, EmmaColors.Teal, EmmaColors.Peach)
        VoicePhase.ERROR -> listOf(EmmaColors.Danger, EmmaColors.Coral, EmmaColors.Orange, EmmaColors.Danger)
        VoicePhase.IDLE -> listOf(EmmaColors.Orange.copy(alpha = 0.85f), EmmaColors.Amber.copy(alpha = 0.75f), EmmaColors.Coral.copy(alpha = 0.55f), EmmaColors.Teal.copy(alpha = 0.45f))
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val centerY = h / 2f
            val maxAmp = h * 0.36f * smoothEnergy

            // Soft ambient glow behind the wave
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        waveColors[0].copy(alpha = 0.24f * smoothEnergy + 0.06f),
                        waveColors[1].copy(alpha = 0.10f * smoothEnergy),
                        Color.Transparent
                    ),
                    center = Offset(w / 2f, centerY),
                    radius = w * 0.45f
                ),
                radius = w * 0.45f,
                center = Offset(w / 2f, centerY)
            )

            data class WaveLayer(
                val freq: Float,
                val speed: Float,
                val ampScale: Float,
                val strokeDp: Float,
                val alpha: Float,
                val colorA: Color,
                val colorB: Color,
                val phaseOffset: Float
            )

            val layers = listOf(
                WaveLayer(1.6f, 1.0f, 0.75f, 2.5f, 0.42f, waveColors[3], waveColors[1], 0.4f),
                WaveLayer(2.2f, -1.35f, 0.92f, 3.5f, 0.65f, waveColors[2], waveColors[0], 1.5f),
                WaveLayer(2.8f, 1.85f, 1.00f, 4.5f, 0.95f, waveColors[0], waveColors[1], 0.0f),
                WaveLayer(3.5f, -2.1f, 0.62f, 2.2f, 0.55f, waveColors[1], waveColors[3], 2.7f)
            )

            val steps = 72
            for (layer in layers) {
                val path = Path()
                for (i in 0..steps) {
                    val t = i.toFloat() / steps.toFloat()
                    val x = t * w
                    // Bell-shaped envelope so wave tapers smoothly to zero at left & right edges
                    val envelope = sin(t * PI).toFloat().let { it * it }
                    val angle = (t * layer.freq * 2f * PI.toFloat()) + (phaseShift * layer.speed) + layer.phaseOffset
                    val harmonic = sin(angle * 1.7f - phaseShift) * 0.28f
                    val y = centerY + (sin(angle) + harmonic) * maxAmp * layer.ampScale * envelope
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(
                    path = path,
                    brush = Brush.horizontalGradient(
                        listOf(
                            Color.Transparent,
                            layer.colorA.copy(alpha = layer.alpha),
                            layer.colorB.copy(alpha = layer.alpha),
                            Color.Transparent
                        )
                    ),
                    style = Stroke(width = layer.strokeDp.dp.toPx(), cap = StrokeCap.Round)
                )
            }
        }
    }
}

/**
 * Compact wavy waveform badge that replaces static Emma sparkle/mic icons
 * in chat headers, overlay headers, and assistant bubbles when Emma is talking or working.
 */
@Composable
fun EmmaMiniWaveform(
    active: Boolean,
    phase: VoicePhase = VoicePhase.SPEAKING,
    size: Dp = 32.dp,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "mini_wave")
    val shift by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "mini_shift"
    )
    val colorA = if (phase == VoicePhase.SPEAKING) EmmaColors.Teal else EmmaColors.Orange
    val colorB = EmmaColors.Amber

    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val cy = h / 2f
        val amp = if (active) h * 0.28f else h * 0.12f

        // Subtle circular glow
        drawCircle(
            brush = Brush.radialGradient(
                listOf(colorA.copy(alpha = if (active) 0.28f else 0.18f), Color.Transparent)
            ),
            radius = w * 0.5f,
            center = Offset(w / 2f, cy)
        )

        val steps = 28
        for (layer in 0..1) {
            val path = Path()
            val freq = if (layer == 0) 2.2f else 3.1f
            val dir = if (layer == 0) 1f else -1.3f
            for (i in 0..steps) {
                val t = i.toFloat() / steps.toFloat()
                val x = w * 0.12f + t * w * 0.76f
                val env = sin(t * PI).toFloat()
                val y = cy + sin(t * freq * 2f * PI.toFloat() + shift * dir + layer) * amp * env
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(
                path = path,
                brush = Brush.horizontalGradient(listOf(colorA, colorB)),
                style = Stroke(
                    width = (if (layer == 0) 2.2f else 1.5f).dp.toPx(),
                    cap = StrokeCap.Round
                ),
                alpha = if (layer == 0) 0.95f else 0.6f
            )
        }
    }
}
