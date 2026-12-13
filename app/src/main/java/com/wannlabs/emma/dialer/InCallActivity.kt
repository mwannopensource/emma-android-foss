package com.wannlabs.emma.dialer

import android.os.Build
import android.os.Bundle
import android.telecom.CallAudioState
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Message
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wannlabs.emma.core.CallScreeningVerdict
import com.wannlabs.emma.core.VoicePhase
import com.wannlabs.emma.ui.components.EmmaMiniWaveform
import com.wannlabs.emma.ui.theme.EmmaColors
import com.wannlabs.emma.ui.theme.EmmaTheme
import kotlinx.coroutines.delay

/**
 * Full-screen lock-screen-compatible Call & Live Emma AI Call Screening UI.
 */
class InCallActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            )
        }

        setContent {
            EmmaTheme {
                val state by CallManager.state.collectAsState()
                LaunchedEffect(state.hasCall, state.stage) {
                    if (!state.hasCall && state.stage == EmmaCallStage.NONE) {
                        finish()
                    } else if (state.stage == EmmaCallStage.DISCONNECTED) {
                        delay(900L)
                        finish()
                    }
                }
                InCallScreen(state = state)
            }
        }
    }
}

@Composable
private fun InCallScreen(state: ActiveCallUiState) {
    val context = LocalContext.current
    var showKeypad by remember { mutableStateOf(false) }
    var showQuickSms by remember { mutableStateOf(false) }
    var elapsedSec by remember { mutableLongStateOf(0L) }

    LaunchedEffect(state.stage, state.connectedAtMs) {
        if (state.stage == EmmaCallStage.ACTIVE && state.connectedAtMs > 0L) {
            while (true) {
                elapsedSec = ((System.currentTimeMillis() - state.connectedAtMs) / 1000L).coerceAtLeast(0L)
                delay(1000L)
            }
        } else {
            elapsedSec = 0L
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF1F140E), EmmaColors.Background, Color(0xFF0A0B0E))
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        if (state.screeningActive) {
            LiveCallScreeningPane(
                state = state,
                onSpeakReply = { phrase -> CallManager.speakScreeningFollowUp(context, phrase) },
                onPickUp = { CallManager.takeOverScreenedCall() },
                onDeclineAndBlock = { CallManager.rejectOrDisconnect(context, blockCaller = true) },
                onHangUp = { CallManager.rejectOrDisconnect(context, blockCaller = false) }
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(Modifier.height(24.dp))

                // Caller Avatar
                Box(
                    modifier = Modifier
                        .size(88.dp)
                        .clip(CircleShape)
                        .background(EmmaColors.EmberGradient),
                    contentAlignment = Alignment.Center
                ) {
                    val initials = state.displayName
                        .split(" ")
                        .filter { it.isNotBlank() }
                        .take(2)
                        .joinToString("") { it.first().uppercase() }
                        .ifBlank { "?" }
                    Text(
                        text = initials,
                        color = EmmaColors.OnAccent,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }

                Spacer(Modifier.height(16.dp))
                Text(
                    text = state.displayName.ifBlank { "Incoming Call" },
                    color = EmmaColors.TextPrimary,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center
                )
                if (state.number.isNotBlank() && state.number != state.displayName) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = state.number,
                        color = EmmaColors.TextSecondary,
                        fontSize = 15.sp
                    )
                }

                Spacer(Modifier.height(10.dp))
                val statusLabel = when (state.stage) {
                    EmmaCallStage.RINGING -> "Incoming call…"
                    EmmaCallStage.DIALING -> "Dialing…"
                    EmmaCallStage.CONNECTING -> "Connecting…"
                    EmmaCallStage.HOLDING -> "On Hold"
                    EmmaCallStage.DISCONNECTING, EmmaCallStage.DISCONNECTED -> "Call Ended"
                    EmmaCallStage.ACTIVE -> formatDuration(elapsedSec)
                    EmmaCallStage.NONE -> ""
                }
                Text(
                    text = statusLabel,
                    color = if (state.stage == EmmaCallStage.ACTIVE) EmmaColors.Teal else EmmaColors.Amber,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )

                // Caller Verification / Spam Risk Badge
                Spacer(Modifier.height(12.dp))
                CallerTrustBadge(
                    stirVerification = state.stirVerification,
                    riskScore = state.preRiskScore,
                    reason = state.preReason
                )

                Spacer(Modifier.weight(1f))

                if (showKeypad && state.stage == EmmaCallStage.ACTIVE) {
                    InCallDtmfPad(
                        onDigit = { CallManager.playDtmf(it) },
                        onClose = { showKeypad = false }
                    )
                    Spacer(Modifier.height(16.dp))
                } else if (showQuickSms && state.stage == EmmaCallStage.RINGING) {
                    QuickDeclineSmsSheet(
                        onSend = { msg ->
                            showQuickSms = false
                            CallManager.rejectWithSms(context, msg)
                        },
                        onClose = { showQuickSms = false }
                    )
                    Spacer(Modifier.height(16.dp))
                }

                if (state.stage == EmmaCallStage.RINGING) {
                    // Prominent "Screen with Olvie" Hero Button
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = EmmaColors.Orange.copy(alpha = 0.22f),
                        border = BorderStroke(1.5.dp, EmmaColors.Orange),
                        onClick = { CallManager.startEmmaCallScreening(context) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = EmmaColors.Amber,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = "Screen Call with Olvie AI",
                                color = EmmaColors.TextPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = EmmaColors.SurfaceElevated,
                        border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
                        onClick = { showQuickSms = !showQuickSms }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Message, null, tint = EmmaColors.TextSecondary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Decline with Text", color = EmmaColors.TextSecondary, fontSize = 13.sp)
                        }
                    }

                    Spacer(Modifier.height(28.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RoundCallButton(
                            icon = Icons.Rounded.CallEnd,
                            label = "Decline",
                            bg = EmmaColors.Danger,
                            tint = Color.White,
                            sizeDp = 70
                        ) { CallManager.rejectOrDisconnect(context, blockCaller = false) }

                        RoundCallButton(
                            icon = Icons.Rounded.Call,
                            label = "Answer",
                            bg = Color(0xFF16A34A),
                            tint = Color.White,
                            sizeDp = 70
                        ) { CallManager.answerCall() }
                    }
                } else {
                    // Active / Dialing controls
                    val hasBluetooth = (state.supportedRoutes and CallAudioState.ROUTE_BLUETOOTH) != 0
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        InCallToggleAction(
                            icon = Icons.Rounded.MicOff,
                            label = "Mute",
                            active = state.isMuted,
                            onClick = { CallManager.toggleMute() }
                        )
                        InCallToggleAction(
                            icon = Icons.Rounded.Dialpad,
                            label = "Keypad",
                            active = showKeypad,
                            onClick = { showKeypad = !showKeypad }
                        )
                        InCallToggleAction(
                            icon = if (hasBluetooth && state.audioRoute == CallAudioState.ROUTE_BLUETOOTH) {
                                Icons.Rounded.BluetoothAudio
                            } else {
                                Icons.AutoMirrored.Rounded.VolumeUp
                            },
                            label = when (state.audioRoute) {
                                CallAudioState.ROUTE_SPEAKER -> "Speaker"
                                CallAudioState.ROUTE_BLUETOOTH -> "Bluetooth"
                                else -> "Speaker"
                            },
                            active = state.audioRoute == CallAudioState.ROUTE_SPEAKER ||
                                state.audioRoute == CallAudioState.ROUTE_BLUETOOTH,
                            onClick = {
                                if (hasBluetooth && state.audioRoute == CallAudioState.ROUTE_SPEAKER) {
                                    CallManager.setAudioRoute(CallAudioState.ROUTE_BLUETOOTH)
                                } else {
                                    CallManager.toggleSpeaker()
                                }
                            }
                        )
                        InCallToggleAction(
                            icon = Icons.Rounded.Pause,
                            label = if (state.stage == EmmaCallStage.HOLDING) "Resume" else "Hold",
                            active = state.stage == EmmaCallStage.HOLDING,
                            onClick = { CallManager.toggleHold() }
                        )
                    }

                    Spacer(Modifier.height(28.dp))
                    RoundCallButton(
                        icon = Icons.Rounded.CallEnd,
                        label = "End Call",
                        bg = EmmaColors.Danger,
                        tint = Color.White,
                        sizeDp = 72
                    ) { CallManager.rejectOrDisconnect(context, blockCaller = false) }
                }

                Spacer(Modifier.height(20.dp))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LiveCallScreeningPane(
    state: ActiveCallUiState,
    onSpeakReply: (String) -> Unit,
    onPickUp: () -> Unit,
    onDeclineAndBlock: () -> Unit,
    onHangUp: () -> Unit
) {
    val listState = rememberLazyListState()
    var customReply by remember { mutableStateOf("") }

    LaunchedEffect(state.screeningTranscript.size) {
        if (state.screeningTranscript.isNotEmpty()) {
            listState.animateScrollToItem(state.screeningTranscript.lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        // Header with Emma Waveform & Caller
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = EmmaColors.Surface,
            border = BorderStroke(1.dp, EmmaColors.Border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                EmmaMiniWaveform(
                    active = state.emmaSpeaking || state.emmaListening,
                    phase = when {
                        state.emmaSpeaking -> VoicePhase.SPEAKING
                        state.emmaListening -> VoicePhase.LISTENING
                        else -> VoicePhase.THINKING
                    },
                    size = 46.dp
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Olvie Screening · ${state.displayName}",
                        color = EmmaColors.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = state.screeningStatus.ifBlank { "Live AI Call Screening active" },
                        color = EmmaColors.Teal,
                        fontSize = 12.sp
                    )
                }
                VerdictPill(state.screeningVerdict)
            }
        }

        if (state.screeningSummary.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = EmmaColors.SurfaceElevated,
                border = BorderStroke(1.dp, EmmaColors.Amber.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Olvie Summary: ${state.screeningSummary}",
                    color = EmmaColors.Peach,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        // Live Transcript Feed
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f)
        ) {
            items(state.screeningTranscript) { entry ->
                val isEmma = entry.speaker.equals("Olvie", ignoreCase = true)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (isEmma) Arrangement.End else Arrangement.Start
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (isEmma) EmmaColors.Orange.copy(alpha = 0.22f) else EmmaColors.SurfaceElevated,
                        border = BorderStroke(
                            1.dp,
                            if (isEmma) EmmaColors.Orange.copy(alpha = 0.5f) else EmmaColors.BorderSubtle
                        ),
                        modifier = Modifier.fillMaxWidth(0.86f)
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                            Text(
                                text = entry.speaker,
                                color = if (isEmma) EmmaColors.Amber else EmmaColors.Teal,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = entry.text,
                                color = EmmaColors.TextPrimary,
                                fontSize = 14.sp,
                                lineHeight = 19.sp
                            )
                        }
                    }
                }
            }
        }

        // 1-Tap Emma Spoken Follow-Ups
        Text(
            text = "TAP FOR EMMA TO SAY ALOUD:",
            color = EmmaColors.TextSecondary,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.6.sp
        )
        Spacer(Modifier.height(6.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            CallScreeningEngine.QUICK_SCREEN_PROMPTS.forEach { (label, phrase) ->
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = EmmaColors.SurfaceElevated,
                    border = BorderStroke(1.dp, EmmaColors.Border),
                    onClick = { onSpeakReply(phrase) }
                ) {
                    Text(
                        text = label,
                        color = EmmaColors.Amber,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            }
            state.screeningReplies.take(2).forEach { aiReply ->
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = EmmaColors.Teal.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, EmmaColors.Teal.copy(alpha = 0.45f)),
                    onClick = { onSpeakReply(aiReply) }
                ) {
                    Text(
                        text = aiReply.take(42) + if (aiReply.length > 42) "…" else "",
                        color = EmmaColors.Teal,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = customReply,
                onValueChange = { customReply = it },
                placeholder = { Text("Type for Olvie to speak…", fontSize = 13.sp, color = EmmaColors.TextSecondary) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = EmmaColors.Orange,
                    unfocusedBorderColor = EmmaColors.BorderSubtle,
                    focusedContainerColor = EmmaColors.Surface,
                    unfocusedContainerColor = EmmaColors.Surface,
                    focusedTextColor = EmmaColors.TextPrimary,
                    unfocusedTextColor = EmmaColors.TextPrimary
                ),
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(6.dp))
            IconButton(
                onClick = {
                    if (customReply.isNotBlank()) {
                        val phrase = customReply.trim()
                        customReply = ""
                        onSpeakReply(phrase)
                    }
                },
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(EmmaColors.Orange)
            ) {
                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Speak", tint = EmmaColors.OnAccent)
            }
        }

        Spacer(Modifier.height(12.dp))

        // Primary Decisions: Pick Up / Hang Up / Block
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onPickUp,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16A34A), contentColor = Color.White),
                modifier = Modifier.weight(1.2f)
            ) {
                Icon(Icons.Rounded.Call, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Pick Up", fontWeight = FontWeight.Bold)
            }
            Button(
                onClick = onDeclineAndBlock,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Danger, contentColor = Color.White),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.Block, null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(4.dp))
                Text("Block", fontWeight = FontWeight.Bold)
            }
            Button(
                onClick = onHangUp,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.SurfaceElevated, contentColor = EmmaColors.TextPrimary),
                modifier = Modifier.weight(0.9f)
            ) {
                Text("End", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun CallerTrustBadge(stirVerification: String, riskScore: Int, reason: String) {
    val (bg, fg, icon, text) = when {
        riskScore >= 65 -> Quad(
            EmmaColors.Danger.copy(alpha = 0.18f),
            EmmaColors.Danger,
            Icons.Rounded.Warning,
            "High Spam Risk ($riskScore%) · $reason"
        )
        stirVerification == "passed" -> Quad(
            EmmaColors.Teal.copy(alpha = 0.16f),
            EmmaColors.Teal,
            Icons.Rounded.VerifiedUser,
            "Verified Caller ID"
        )
        else -> Quad(
            EmmaColors.SurfaceElevated,
            EmmaColors.TextSecondary,
            Icons.Rounded.Shield,
            reason.ifBlank { "Olvie Call Guard ready" }
        )
    }

    Surface(
        shape = RoundedCornerShape(999.dp),
        color = bg,
        border = BorderStroke(1.dp, fg.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(6.dp))
            Text(text = text.take(56), color = fg, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }
    }
}

private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

@Composable
private fun VerdictPill(verdict: CallScreeningVerdict) {
    val (label, color) = when (verdict) {
        CallScreeningVerdict.URGENT -> "URGENT" to EmmaColors.Amber
        CallScreeningVerdict.LEGITIMATE -> "SAFE" to EmmaColors.Teal
        CallScreeningVerdict.DELIVERY_OR_APPOINTMENT -> "DELIVERY" to EmmaColors.Teal
        CallScreeningVerdict.SALES_OR_TELEMARKETER -> "SALES" to EmmaColors.Orange
        CallScreeningVerdict.LIKELY_SPAM, CallScreeningVerdict.BLOCKED -> "SPAM" to EmmaColors.Danger
        CallScreeningVerdict.UNKNOWN -> "SCREENING" to EmmaColors.TextSecondary
    }
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = color.copy(alpha = 0.18f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.5f))
    ) {
        Text(
            text = label,
            color = color,
            fontSize = 10.sp,
            fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun RoundCallButton(
    icon: ImageVector,
    label: String,
    bg: Color,
    tint: Color,
    sizeDp: Int,
    onClick: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(sizeDp.dp)
                .clip(CircleShape)
                .background(bg)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(30.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(label, color = EmmaColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun InCallToggleAction(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            shape = CircleShape,
            color = if (active) EmmaColors.Orange else EmmaColors.SurfaceElevated,
            border = BorderStroke(1.dp, if (active) EmmaColors.Amber else EmmaColors.BorderSubtle),
            onClick = onClick,
            modifier = Modifier.size(56.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    icon,
                    contentDescription = label,
                    tint = if (active) EmmaColors.OnAccent else EmmaColors.TextPrimary,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = label,
            color = if (active) EmmaColors.Amber else EmmaColors.TextSecondary,
            fontSize = 11.5.sp
        )
    }
}

@Composable
private fun InCallDtmfPad(onDigit: (Char) -> Unit, onClose: () -> Unit) {
    val rows = listOf(
        listOf('1', '2', '3'),
        listOf('4', '5', '6'),
        listOf('7', '8', '9'),
        listOf('*', '0', '#')
    )
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = EmmaColors.Surface,
        border = BorderStroke(1.dp, EmmaColors.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            rows.forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    row.forEach { ch ->
                        Surface(
                            shape = CircleShape,
                            color = EmmaColors.SurfaceElevated,
                            onClick = { onDigit(ch) },
                            modifier = Modifier
                                .padding(4.dp)
                                .size(54.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(ch.toString(), color = EmmaColors.TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Hide keypad",
                color = EmmaColors.Amber,
                fontSize = 12.sp,
                modifier = Modifier
                    .clickable(onClick = onClose)
                    .padding(6.dp)
            )
        }
    }
}

@Composable
private fun QuickDeclineSmsSheet(onSend: (String) -> Unit, onClose: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = EmmaColors.Surface,
        border = BorderStroke(1.dp, EmmaColors.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Decline & Send SMS", color = EmmaColors.Amber, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            CallScreeningEngine.QUICK_DECLINE_SMS_PRESETS.forEach { msg ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = EmmaColors.SurfaceElevated,
                    onClick = { onSend(msg) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(msg, color = EmmaColors.TextPrimary, fontSize = 13.sp, modifier = Modifier.padding(12.dp))
                }
            }
            Text(
                text = "Cancel",
                color = EmmaColors.TextSecondary,
                fontSize = 12.sp,
                modifier = Modifier
                    .align(Alignment.End)
                    .clickable(onClick = onClose)
                    .padding(4.dp)
            )
        }
    }
}

private fun formatDuration(sec: Long): String {
    val m = sec / 60
    val s = sec % 60
    return "%02d:%02d".format(m, s)
}
