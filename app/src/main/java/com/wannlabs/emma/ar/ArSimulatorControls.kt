package com.wannlabs.emma.ar

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.RemoveRedEye
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wannlabs.emma.core.VoicePhase
import com.wannlabs.emma.ui.theme.EmmaColors

/**
 * Bottom Virtual Temple Gesture Bar & Glasses Simulator controls for testing on a phone
 * before (or alongside) real Android XR glasses.
 */
@Composable
fun ArSimulatorControlDeck(
    state: ArPlatformUiState,
    onPrevLens: () -> Unit,
    onNextLens: () -> Unit,
    onScanTap: () -> Unit,
    onVoiceTap: () -> Unit,
    onOpenLensHub: () -> Unit,
    onCycleOptics: () -> Unit,
    onToggleSimFrame: () -> Unit,
    onToggleSpeak: () -> Unit,
    onProjectToGlasses: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = if (state.optics == ArDisplayOptics.FULL_COLOR_OLED) {
        parseHexColorOrDefault(state.activeLens.accentHex)
    } else {
        state.optics.accentColor
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Optional one-tap Android XR Glasses Projection banner when real eyewear is connected
        if (state.hardwareStatus.glassesConnected && !state.hardwareStatus.runningOnProjectedDisplay) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = EmmaColors.Teal.copy(alpha = 0.22f),
                border = BorderStroke(1.dp, EmmaColors.Teal),
                onClick = onProjectToGlasses
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Tv, contentDescription = null, tint = EmmaColors.Teal, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Project to ${state.hardwareStatus.deviceName}",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        // Virtual Temple Bar: [Prev App] [Lenses] [SCAN / TEMPLE TAP] [VOICE MIC] [Next App]
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = Color(0xCC0D1017),
            border = BorderStroke(1.dp, Color(0x3DFFFFFF)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(onClick = onPrevLens, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "Previous AR App", tint = Color.White)
                }

                IconButton(onClick = onOpenLensHub, modifier = Modifier.size(42.dp)) {
                    Icon(Icons.Rounded.Apps, contentDescription = "AR Lens Store", tint = EmmaColors.Amber)
                }

                // Primary Temple Tap / Scan trigger
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = accent,
                    onClick = onScanTap
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (state.isScanning) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = Color(0xFF0A0D10)
                            )
                        } else {
                            Icon(
                                Icons.Rounded.CenterFocusStrong,
                                contentDescription = "Scan",
                                tint = Color(0xFF0A0D10),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (state.isScanning) "SCANNING" else "SCAN",
                            color = Color(0xFF0A0D10),
                            fontSize = 12.5.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Black
                        )
                    }
                }

                // Hands-free Emma Voice button
                IconButton(
                    onClick = onVoiceTap,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(
                            if (state.voicePhase == VoicePhase.LISTENING) EmmaColors.Orange
                            else Color(0x33FFFFFF)
                        )
                ) {
                    Icon(
                        Icons.Rounded.Mic,
                        contentDescription = "Ask Olvie by Voice",
                        tint = if (state.voicePhase == VoicePhase.LISTENING) EmmaColors.OnAccent else Color.White,
                        modifier = Modifier.size(21.dp)
                    )
                }

                IconButton(onClick = onNextLens, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "Next AR App", tint = Color.White)
                }
            }
        }

        // Compact Glasses Simulator toggles row
        Spacer(Modifier.height(7.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SimulatorChip(
                label = "Optics: ${state.optics.shortLabel}",
                active = state.optics != ArDisplayOptics.FULL_COLOR_OLED,
                accent = accent,
                onClick = onCycleOptics
            )
            SimulatorChip(
                label = if (state.glassesSimulatorMode) "FOV Frame: ON" else "FOV Frame: OFF",
                active = state.glassesSimulatorMode,
                accent = accent,
                onClick = onToggleSimFrame
            )
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = Color(0xB80E1218),
                border = BorderStroke(1.dp, if (state.speakReadouts) accent.copy(alpha = 0.6f) else Color(0x33FFFFFF)),
                onClick = onToggleSpeak
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        if (state.speakReadouts) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff,
                        contentDescription = "Toggle Speech",
                        tint = if (state.speakReadouts) accent else Color(0xFF9CA3AF),
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (state.speakReadouts) "Voice ON" else "Muted",
                        color = Color.White,
                        fontSize = 10.5.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun SimulatorChip(
    label: String,
    active: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (active) accent.copy(alpha = 0.22f) else Color(0xB80E1218),
        border = BorderStroke(1.dp, if (active) accent.copy(alpha = 0.7f) else Color(0x33FFFFFF)),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.RemoveRedEye, contentDescription = null, tint = if (active) accent else Color(0xFF9CA3AF), modifier = Modifier.size(13.dp))
            Spacer(Modifier.width(4.dp))
            Text(text = label, color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Medium)
        }
    }
}
