package com.wannlabs.emma.ar

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wannlabs.emma.core.VoicePhase
import com.wannlabs.emma.ui.components.EmmaMiniWaveform
import com.wannlabs.emma.ui.theme.EmmaColors
import kotlin.math.roundToInt

/**
 * Optical waveguide tint, Glasses Simulator FOV frame, and IMU gaze reticle.
 */
@Composable
fun ArOpticsFrameOverlay(
    optics: ArDisplayOptics,
    simulatorMode: Boolean,
    headPose: ArHeadPose,
    accentOverride: Color,
    isProjectedDisplay: Boolean
) {
    val activeAccent = if (optics == ArDisplayOptics.FULL_COLOR_OLED) accentOverride else optics.accentColor

    Box(modifier = Modifier.fillMaxSize()) {
        if (!isProjectedDisplay && optics.tintColor != Color.Transparent) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(optics.tintColor)
            )
        }

        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cx = w * 0.5f + headPose.yawOffset * 26f
            val cy = h * 0.46f + headPose.pitchOffset * 26f

            // Subtle IMU-driven center gaze reticle
            drawCircle(
                color = activeAccent.copy(alpha = 0.45f),
                radius = 10.dp.toPx(),
                center = Offset(cx, cy),
                style = Stroke(width = 1.4.dp.toPx())
            )
            drawCircle(
                color = activeAccent.copy(alpha = 0.9f),
                radius = 2.5.dp.toPx(),
                center = Offset(cx, cy)
            )

            // Glasses FOV frame when testing in Phone Simulator mode
            if (simulatorMode && !isProjectedDisplay) {
                val padX = w * 0.055f
                val padY = h * 0.12f
                val frameW = w - padX * 2f
                val frameH = h - padY * 2.15f
                drawRoundRect(
                    color = activeAccent.copy(alpha = 0.34f),
                    topLeft = Offset(padX, padY),
                    size = Size(frameW, frameH),
                    cornerRadius = CornerRadius(26.dp.toPx(), 26.dp.toPx()),
                    style = Stroke(width = 1.5.dp.toPx())
                )
                // Calibration corner ticks
                val tick = 14.dp.toPx()
                val corners = listOf(
                    Offset(padX, padY) to Pair(Offset(tick, 0f), Offset(0f, tick)),
                    Offset(padX + frameW, padY) to Pair(Offset(-tick, 0f), Offset(0f, tick)),
                    Offset(padX, padY + frameH) to Pair(Offset(tick, 0f), Offset(0f, -tick)),
                    Offset(padX + frameW, padY + frameH) to Pair(Offset(-tick, 0f), Offset(0f, -tick))
                )
                corners.forEach { (origin, dirs) ->
                    drawLine(activeAccent, origin, origin + dirs.first, strokeWidth = 2.5.dp.toPx())
                    drawLine(activeAccent, origin, origin + dirs.second, strokeWidth = 2.5.dp.toPx())
                }
            }
        }
    }
}

/**
 * Spatial AR callout pins anchored in normalized viewfinder coordinates with subtle IMU parallax.
 */
@Composable
fun ArSpatialCalloutLayer(
    callouts: List<ArSpatialCallout>,
    headPose: ArHeadPose,
    optics: ArDisplayOptics,
    modifier: Modifier = Modifier
) {
    if (callouts.isEmpty()) return
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val maxW = constraints.maxWidth.toFloat()
        val maxH = constraints.maxHeight.toFloat()
        callouts.forEach { pin ->
            val pinColor = if (optics == ArDisplayOptics.FULL_COLOR_OLED) {
                parseHexColorOrDefault(pin.accentHex)
            } else {
                optics.accentColor
            }
            val px = (pin.xNorm * maxW + headPose.yawOffset * 34f).coerceIn(24f, (maxW - 220f).coerceAtLeast(24f))
            val py = (pin.yNorm * maxH + headPose.pitchOffset * 34f).coerceIn(90f, (maxH - 220f).coerceAtLeast(90f))

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color(0xC80B0D12),
                border = BorderStroke(1.dp, pinColor.copy(alpha = 0.85f)),
                modifier = Modifier
                    .offset { IntOffset(px.roundToInt(), py.roundToInt()) }
                    .widthIn(max = 190.dp)
            ) {
                Column(modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .background(pinColor, CircleShape)
                        )
                        Spacer(Modifier.width(5.dp))
                        if (pin.badge.isNotBlank()) {
                            Text(
                                text = pin.badge,
                                color = pinColor,
                                fontSize = 9.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.width(4.dp))
                        }
                        Text(
                            text = pin.label,
                            color = Color.White,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (pin.subtitle.isNotBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = pin.subtitle,
                            color = Color(0xFFD0D5DD),
                            fontSize = 10.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/**
 * Glanceable top HUD bar: active AR app badge, Android XR hardware status, notification pill & controls.
 */
@Composable
fun ArTopTelemetryBar(
    state: ArPlatformUiState,
    onOpenLensHub: () -> Unit,
    onRecenterPose: () -> Unit,
    onDismissQr: () -> Unit,
    onAskQr: (String) -> Unit,
    onClose: () -> Unit
) {
    val accent = if (state.optics == ArDisplayOptics.FULL_COLOR_OLED) {
        parseHexColorOrDefault(state.activeLens.accentHex)
    } else {
        state.optics.accentColor
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = Color(0xC810131A),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.7f)),
                onClick = onOpenLensHub
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(state.activeLens.iconGlyph, fontSize = 14.sp)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = state.activeLens.name,
                        color = Color.White,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color(0xB810131A),
                    border = BorderStroke(
                        1.dp,
                        if (state.hardwareStatus.glassesConnected) EmmaColors.Teal else Color(0x44FFFFFF)
                    )
                ) {
                    val hwLabel = if (state.hardwareStatus.glassesConnected) {
                        val batt = state.hardwareStatus.batteryPercent?.let { " · $it%" }.orEmpty()
                        "XR$batt"
                    } else if (state.glassesSimulatorMode) {
                        "FOV SIM · ${state.optics.shortLabel}"
                    } else {
                        "AR · ${state.optics.shortLabel}"
                    }
                    Text(
                        text = hwLabel,
                        color = if (state.hardwareStatus.glassesConnected) EmmaColors.Teal else accent,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                    )
                }
                Spacer(Modifier.width(4.dp))
                IconButton(onClick = onRecenterPose, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Rounded.MyLocation, contentDescription = "Recenter HUD", tint = Color.White, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onClose, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "Exit Olvie AR", tint = Color.White, modifier = Modifier.size(20.dp))
                }
            }
        }

        // Glanceable live notification pill from NotificationInboxStore
        val notif = state.latestNotification
        if (notif != null) {
            Spacer(Modifier.height(6.dp))
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color(0xAA0C0F14),
                border = BorderStroke(1.dp, Color(0x33FFFFFF)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Rounded.NotificationsActive,
                        contentDescription = null,
                        tint = EmmaColors.Amber,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "${notif.appName} · ${notif.sender}: ${notif.text.replace("\n", " ")}",
                        color = Color(0xFFE5E7EB),
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Opportunistic QR hint chip
        val qr = state.detectedQrHint
        if (!qr.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color(0xD90E1B1A),
                border = BorderStroke(1.dp, EmmaColors.Teal.copy(alpha = 0.7f)),
                modifier = Modifier.clickable { onAskQr(qr) }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.QrCode2, contentDescription = null, tint = EmmaColors.Teal, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "QR: ${qr.take(44)} (Tap to ask Olvie)",
                        color = Color.White,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = "Dismiss QR",
                        tint = Color(0xAAFFFFFF),
                        modifier = Modifier
                            .size(16.dp)
                            .clickable(onClick = onDismissQr)
                    )
                }
            }
        }
    }
}

/**
 * Floating live voice waveform + real-time captions pill.
 */
@Composable
fun ArLiveCaptionsPill(
    voicePhase: VoicePhase,
    captions: String,
    scanStatus: String,
    onTapWave: () -> Unit,
    modifier: Modifier = Modifier
) {
    val active = voicePhase != VoicePhase.IDLE || scanStatus.isNotBlank()
    if (!active && captions.isBlank()) return

    Surface(
        shape = RoundedCornerShape(999.dp),
        color = Color(0xCC0C0E14),
        border = BorderStroke(1.dp, EmmaColors.Orange.copy(alpha = 0.65f)),
        onClick = onTapWave,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            EmmaMiniWaveform(active = active, phase = voicePhase, size = 24.dp)
            Spacer(Modifier.width(8.dp))
            val label = when {
                scanStatus.isNotBlank() -> scanStatus
                voicePhase == VoicePhase.LISTENING -> captions.ifBlank { "Listening…" }
                voicePhase == VoicePhase.TRANSCRIBING -> "Understanding…"
                voicePhase == VoicePhase.THINKING -> "Olvie is analyzing…"
                voicePhase == VoicePhase.SPEAKING -> "Olvie speaking (tap to interrupt)"
                else -> captions
            }
            Text(
                text = label,
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
