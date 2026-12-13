package com.wannlabs.emma.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.ScreenshotMonitor
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wannlabs.emma.core.VoicePhase
import com.wannlabs.emma.ui.EmmaUiState
import com.wannlabs.emma.ui.components.ActionConfirmCard
import com.wannlabs.emma.ui.components.CodeRunnerDialog
import com.wannlabs.emma.ui.components.EmmaMiniWaveform
import com.wannlabs.emma.ui.components.EmmaSparkBadge
import com.wannlabs.emma.ui.components.ImagePreviewDialog
import com.wannlabs.emma.ui.components.MessageBlock
import com.wannlabs.emma.ui.components.MessageBubble
import com.wannlabs.emma.ui.components.WannlabsAppWebDialog
import com.wannlabs.emma.ui.theme.EmmaColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OverlaySheetContent(
    state: EmmaUiState,
    voicePhase: VoicePhase,
    authToken: String?,
    attachmentUrlBuilder: (String) -> String,
    onSend: (String, Boolean) -> Unit,
    onMic: () -> Unit,
    onToggleScreenContext: (Boolean) -> Unit,
    onDecideAction: (Boolean) -> Unit,
    onOpenFullApp: () -> Unit,
    onOpenLiveVoice: () -> Unit,
    onDismiss: () -> Unit
) {
    var input by remember { mutableStateOf("") }
    var activeCodeToRun by remember { mutableStateOf<MessageBlock.Code?>(null) }
    var activeAppWeb by remember { mutableStateOf<Pair<String, String>?>(null) }
    var activePreviewImage by remember { mutableStateOf<Pair<String, String>?>(null) }
    val latestMessages = state.messages.takeLast(4)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            ),
        contentAlignment = Alignment.BottomCenter
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                ),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            color = EmmaColors.Surface,
            border = BorderStroke(1.dp, EmmaColors.Orange.copy(alpha = 0.45f)),
            shadowElevation = 24.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                // Drag handle
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .width(42.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(99.dp))
                        .background(EmmaColors.Border)
                )
                Spacer(Modifier.height(12.dp))

                // Header
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (voicePhase == VoicePhase.SPEAKING || voicePhase == VoicePhase.LISTENING || state.isSending) {
                        EmmaMiniWaveform(active = true, phase = voicePhase, size = 34.dp)
                    } else {
                        EmmaSparkBadge(size = 32.dp)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Olvie", color = EmmaColors.TextPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                        val sub = when {
                            voicePhase == VoicePhase.SPEAKING -> "Speaking…"
                            voicePhase == VoicePhase.LISTENING -> "Listening…"
                            state.isSending -> "Working on it…"
                            state.screenContext?.hasContent() == true ->
                                "Seeing ${state.screenContext.appLabel.ifBlank { "current screen" }}"
                            else -> "Wannlabs AI Assistant"
                        }
                        Text(sub, color = EmmaColors.Amber, fontSize = 12.sp)
                    }

                    IconButton(onClick = onOpenLiveVoice) {
                        Icon(Icons.Rounded.GraphicEq, contentDescription = "Live Voice", tint = EmmaColors.Amber)
                    }
                    IconButton(onClick = onOpenFullApp) {
                        Icon(Icons.Rounded.OpenInFull, contentDescription = "Open full app", tint = EmmaColors.TextSecondary)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = EmmaColors.TextSecondary)
                    }
                }

                // "Ask about this screen" pill when screen context exists
                if (state.screenContext?.hasContent() == true) {
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (state.includeScreenContext) EmmaColors.Teal.copy(alpha = 0.18f) else EmmaColors.SurfaceElevated,
                            border = BorderStroke(
                                1.dp,
                                if (state.includeScreenContext) EmmaColors.Teal else EmmaColors.BorderSubtle
                            ),
                            onClick = { onToggleScreenContext(!state.includeScreenContext) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Rounded.ScreenshotMonitor,
                                    contentDescription = null,
                                    tint = if (state.includeScreenContext) EmmaColors.Teal else EmmaColors.TextSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (state.includeScreenContext) "Screen attached" else "Attach screen",
                                    color = if (state.includeScreenContext) EmmaColors.Teal else EmmaColors.TextSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = EmmaColors.Orange.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, EmmaColors.Orange.copy(alpha = 0.4f)),
                            onClick = { onSend("Summarize what's on my screen right now and tell me any action items.", true) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.AutoAwesome, null, tint = EmmaColors.Amber, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Summarize screen", color = EmmaColors.Amber, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }

                // Inline conversation preview or quick chips
                if (!state.signedIn) {
                    Spacer(Modifier.height(14.dp))
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = EmmaColors.Orange,
                        onClick = onOpenFullApp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Sign in to your Wannlabs account to use Olvie ->",
                            color = EmmaColors.OnAccent,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                } else if (latestMessages.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 280.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        latestMessages.forEach { msg ->
                            MessageBubble(
                                message = msg,
                                authToken = authToken,
                                attachmentUrlBuilder = attachmentUrlBuilder,
                                isSpeaking = msg.id == latestMessages.lastOrNull()?.id && voicePhase == VoicePhase.SPEAKING,
                                onRunCode = { code -> activeCodeToRun = code },
                                onOpenAppUrl = { title, url -> activeAppWeb = title to url },
                                onPreviewImage = { url, title -> activePreviewImage = url to title }
                            )
                        }
                    }
                } else {
                    Spacer(Modifier.height(12.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("Set 5m timer", "My calendar today", "Flashlight on", "Open Wannlabs Mail").forEach { chip ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = EmmaColors.SurfaceElevated,
                                border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
                                onClick = { onSend(chip, false) }
                            ) {
                                Text(
                                    text = chip,
                                    color = EmmaColors.TextPrimary,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }
                }

                state.pendingAction?.let { pending ->
                    Spacer(Modifier.height(10.dp))
                    ActionConfirmCard(
                        action = pending,
                        onApprove = { onDecideAction(true) },
                        onDecline = { onDecideAction(false) }
                    )
                }

                // Bottom quick bar
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        placeholder = { Text("Ask Olvie…", color = EmmaColors.TextSecondary, fontSize = 14.sp) },
                        singleLine = true,
                        shape = RoundedCornerShape(22.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = EmmaColors.Orange,
                            unfocusedBorderColor = EmmaColors.BorderSubtle,
                            focusedContainerColor = EmmaColors.SurfaceElevated,
                            unfocusedContainerColor = EmmaColors.SurfaceElevated,
                            focusedTextColor = EmmaColors.TextPrimary,
                            unfocusedTextColor = EmmaColors.TextPrimary,
                            cursorColor = EmmaColors.Amber
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    if (input.isNotBlank()) {
                        IconButton(
                            onClick = {
                                val text = input
                                input = ""
                                onSend(text, state.includeScreenContext)
                            },
                            modifier = Modifier
                                .size(46.dp)
                                .clip(CircleShape)
                                .background(EmmaColors.EmberGradient)
                        ) {
                            Icon(Icons.Rounded.Send, contentDescription = "Send", tint = EmmaColors.OnAccent)
                        }
                    } else {
                        IconButton(
                            onClick = onMic,
                            modifier = Modifier
                                .size(46.dp)
                                .clip(CircleShape)
                                .then(
                                    if (voicePhase == VoicePhase.LISTENING) {
                                        Modifier.background(EmmaColors.Orange)
                                    } else {
                                        Modifier.background(EmmaColors.EmberGradient)
                                    }
                                )
                        ) {
                            Icon(Icons.Rounded.Mic, contentDescription = "Speak", tint = EmmaColors.OnAccent)
                        }
                    }
                }
            }
        }
    }

    activeCodeToRun?.let { code ->
        CodeRunnerDialog(codeBlock = code, onDismiss = { activeCodeToRun = null })
    }
    activeAppWeb?.let { (title, url) ->
        WannlabsAppWebDialog(title = title, url = url, onDismiss = { activeAppWeb = null })
    }
    activePreviewImage?.let { (url, title) ->
        ImagePreviewDialog(imageUrl = url, authToken = authToken, title = title, onDismiss = { activePreviewImage = null })
    }
}
