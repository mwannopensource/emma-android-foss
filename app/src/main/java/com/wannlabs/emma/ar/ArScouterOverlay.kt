package com.wannlabs.emma.ar

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Anime-inspired Power Scouter HUD overlay.
 * Features rotating target lock brackets, live jittering power-level digits,
 * Over-9000 overload crack lines & alarm badge, and Olvie Vision fighter telemetry.
 */
@Composable
fun ArScouterOverlay(
    state: ArPlatformUiState,
    modifier: Modifier = Modifier
) {
    val reading = state.scouterReading
    val isOver9000 = reading?.isOver9000 == true || state.liveScouterEnergy > 9000L
    val baseAccent = when {
        state.optics != ArDisplayOptics.FULL_COLOR_OLED -> state.optics.accentColor
        isOver9000 -> Color(0xFFFACC15)
        else -> Color(0xFF39FF88)
    }

    val infinite = rememberInfiniteTransition(label = "scouter_anim")
    val spinDeg by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(7200, easing = LinearEasing), RepeatMode.Restart),
        label = "scouter_spin"
    )
    val pulse by infinite.animateFloat(
        initialValue = 0.55f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(460, easing = LinearEasing), RepeatMode.Reverse),
        label = "scouter_pulse"
    )

    val displayedPower = reading?.powerLevel ?: state.liveScouterEnergy
    val formattedPower = NumberFormat.getIntegerInstance(Locale.US).format(displayedPower)

    Box(modifier = modifier.fillMaxSize()) {
        // Rotating Scouter targeting reticle + Over-9000 visor cracks
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width * 0.5f + state.headPose.yawOffset * 28f
            val cy = size.height * 0.43f + state.headPose.pitchOffset * 28f
            val r = minOf(size.width, size.height) * 0.21f

            // Outer dashed lock ring
            rotate(degrees = spinDeg, pivot = Offset(cx, cy)) {
                val segCount = 6
                for (i in 0 until segCount) {
                    val startAngle = i * 60f + 8f
                    drawArc(
                        color = baseAccent.copy(alpha = if (state.isScanning) pulse else 0.78f),
                        startAngle = startAngle,
                        sweepAngle = 36f,
                        useCenter = false,
                        topLeft = Offset(cx - r, cy - r),
                        size = androidx.compose.ui.geometry.Size(r * 2f, r * 2f),
                        style = Stroke(width = 2.4.dp.toPx())
                    )
                }
            }

            // Inner triangular targeting prism
            val triR = r * 0.52f
            val tri = Path().apply {
                moveTo(cx, cy - triR)
                lineTo(cx + triR * 0.866f, cy + triR * 0.5f)
                lineTo(cx - triR * 0.866f, cy + triR * 0.5f)
                close()
            }
            drawPath(
                path = tri,
                color = baseAccent.copy(alpha = 0.65f),
                style = Stroke(width = 1.6.dp.toPx())
            )

            // Side telemetry waveform ticks
            val barLeft = cx + r + 14.dp.toPx()
            for (i in 0..7) {
                val wave = ((sin((spinDeg * 0.08f) + i * 0.9f) + 1f) * 0.5f)
                val barLen = (8f + wave * 28f).dp.toPx()
                val by = cy - 42.dp.toPx() + i * 12.dp.toPx()
                drawLine(
                    color = baseAccent.copy(alpha = 0.72f),
                    start = Offset(barLeft, by),
                    end = Offset(barLeft + barLen, by),
                    strokeWidth = 2.5.dp.toPx()
                )
            }

            // Classic Scouter glass crack lines when power is OVER 9,000!
            if (isOver9000) {
                val crackColor = Color(0xFFFF4D5A).copy(alpha = pulse)
                val origin = Offset(size.width * 0.82f, size.height * 0.22f)
                drawLine(crackColor, origin, origin + Offset(-48.dp.toPx(), 32.dp.toPx()), 2.dp.toPx())
                drawLine(crackColor, origin + Offset(-48.dp.toPx(), 32.dp.toPx()), origin + Offset(-76.dp.toPx(), 78.dp.toPx()), 1.5.dp.toPx())
                drawLine(crackColor, origin, origin + Offset(-22.dp.toPx(), 64.dp.toPx()), 1.5.dp.toPx())
                drawLine(crackColor, origin, origin + Offset(36.dp.toPx(), 44.dp.toPx()), 1.8.dp.toPx())
            }
        }

        // Spatial pins if Emma Vision returned callouts
        if (reading != null && reading.callouts.isNotEmpty()) {
            ArSpatialCalloutLayer(
                callouts = reading.callouts,
                headPose = state.headPose,
                optics = state.optics
            )
        }

        // Glanceable Scouter Readout Panel anchored cleanly above the temple controls
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 16.dp)
                .padding(bottom = 148.dp)
                .offset {
                    IntOffset(
                        (state.headPose.yawOffset * 14f).roundToInt(),
                        (state.headPose.pitchOffset * 10f).roundToInt()
                    )
                },
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (isOver9000) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0xDD991B1B),
                    border = BorderStroke(1.2.dp, Color(0xFFFACC15))
                ) {
                    Text(
                        text = "⚠ OVERLOAD: IT'S OVER 9,000!!",
                        color = Color(0xFFFDE047),
                        fontSize = 11.5.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                    )
                }
                Spacer(Modifier.height(6.dp))
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color(0xCC090D0B),
                border = BorderStroke(1.2.dp, baseAccent.copy(alpha = 0.8f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = (reading?.targetName ?: "LIVE KI TRACKING").uppercase(Locale.US),
                                color = baseAccent,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = formattedPower,
                                color = if (isOver9000) Color(0xFFFDE047) else Color.White,
                                fontSize = 30.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Black
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = reading?.battleClass ?: ArVisionParsers.classifyPowerTier(displayedPower),
                                color = baseAccent,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "AURA: ${reading?.auraColor ?: "Scanning…"}",
                                color = Color(0xFFD1D5DB),
                                fontSize = 10.5.sp,
                                fontFamily = FontFamily.Monospace
                            )
                            Text(
                                text = "DIST: ${"%.1f".format(Locale.US, reading?.distanceMeters ?: 2.0f)}m · ${reading?.threatLevel ?: "LIVE"}",
                                color = Color(0xFF9CA3AF),
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }

                    Spacer(Modifier.height(5.dp))
                    Text(
                        text = reading?.scouterQuip ?: "Aim at a person, pet, or object and tap SCAN to lock power level with Olvie Vision.",
                        color = Color(0xFFE5E7EB),
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
