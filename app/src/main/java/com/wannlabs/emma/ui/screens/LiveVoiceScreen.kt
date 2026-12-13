package com.wannlabs.emma.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Loop
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.wannlabs.emma.core.MessageRole
import com.wannlabs.emma.core.VoicePhase
import com.wannlabs.emma.ui.EmmaUiState
import com.wannlabs.emma.ui.components.ActionConfirmCard
import com.wannlabs.emma.ui.components.ArtifactParser
import com.wannlabs.emma.ui.components.CodeRunnerDialog
import com.wannlabs.emma.ui.components.EmmaVoiceWaveform
import com.wannlabs.emma.ui.components.ImagePreviewDialog
import com.wannlabs.emma.ui.components.MessageBlock
import com.wannlabs.emma.ui.components.WannlabsAppLinkCard
import com.wannlabs.emma.ui.components.WannlabsAppWebDialog
import com.wannlabs.emma.ui.theme.EmmaColors

@Composable
fun LiveVoiceScreen(
    state: EmmaUiState,
    phase: VoicePhase,
    amplitude: Float,
    authToken: String?,
    attachmentUrlBuilder: (String) -> String,
    onTapOrb: () -> Unit,
    onToggleContinuous: (Boolean) -> Unit,
    onDecideAction: (Boolean) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    var activeCodeToRun by remember { mutableStateOf<MessageBlock.Code?>(null) }
    var activeAppWeb by remember { mutableStateOf<Pair<String, String>?>(null) }
    var activePreviewImage by remember { mutableStateOf<Pair<String, String>?>(null) }

    val latestAssistant = state.messages.lastOrNull { it.role == MessageRole.ASSISTANT && !it.isStreaming }
    val latestRunnableCode = remember(latestAssistant?.id, latestAssistant?.content) {
        latestAssistant?.content?.let { ArtifactParser.extractFirstRunnableCode(it) }
    }
    val latestAppCards = remember(latestAssistant?.id, latestAssistant?.content) {
        latestAssistant?.content?.let { ArtifactParser.extractAppCards(it) }.orEmpty()
    }
    val latestImage = remember(latestAssistant?.id, latestAssistant?.attachments) {
        latestAssistant?.attachments?.firstOrNull {
            it.name.endsWith(".png", true) ||
                it.name.endsWith(".jpg", true) ||
                it.name.endsWith(".jpeg", true) ||
                it.name.endsWith(".webp", true)
        }
    }

    val phaseLabel = when (phase) {
        VoicePhase.LISTENING -> "Listening…"
        VoicePhase.TRANSCRIBING -> "Understanding…"
        VoicePhase.THINKING -> "Olvie is thinking…"
        VoicePhase.ACTING -> "Running action…"
        VoicePhase.SPEAKING -> "Olvie is speaking (tap wave to interrupt)"
        VoicePhase.ERROR -> "Tap the wave to try again"
        VoicePhase.IDLE -> "Tap the wave to speak"
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(EmmaColors.BackgroundWarm, EmmaColors.Background, EmmaColors.Background)
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(24.dp)
    ) {
        // Top header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = EmmaColors.SurfaceElevated,
                border = BorderStroke(1.dp, EmmaColors.Border)
            ) {
                Text(
                    text = "Olvie Live",
                    color = EmmaColors.Amber,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }

            Surface(
                shape = RoundedCornerShape(999.dp),
                color = if (state.liveVoiceContinuous) EmmaColors.Teal.copy(alpha = 0.16f) else EmmaColors.SurfaceElevated,
                border = BorderStroke(1.dp, if (state.liveVoiceContinuous) EmmaColors.Teal else EmmaColors.BorderSubtle),
                onClick = { onToggleContinuous(!state.liveVoiceContinuous) }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Rounded.Loop,
                        contentDescription = null,
                        tint = if (state.liveVoiceContinuous) EmmaColors.Teal else EmmaColors.TextSecondary,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (state.liveVoiceContinuous) "Hands-free ON" else "Tap to talk",
                        color = if (state.liveVoiceContinuous) EmmaColors.Teal else EmmaColors.TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // Center Wavy Form + Visual Output Cards (never types out what the user said)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            EmmaVoiceWaveform(
                phase = phase,
                amplitude = amplitude,
                height = 200.dp,
                onClick = onTapOrb
            )
            Spacer(Modifier.height(14.dp))
            Text(
                text = phaseLabel,
                color = EmmaColors.Amber,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )

            // Show interactive output cards when Emma creates code, pictures, or Wannlabs documents/apps
            if (latestImage != null) {
                Spacer(Modifier.height(16.dp))
                val imgUrl = latestImage.localUri ?: attachmentUrlBuilder(latestImage.ref)
                val req = ImageRequest.Builder(context)
                    .data(imgUrl)
                    .crossfade(true)
                    .apply {
                        if (latestImage.localUri == null && !authToken.isNullOrBlank()) {
                            addHeader("Authorization", "Bearer $authToken")
                        }
                    }
                    .build()
                AsyncImage(
                    model = req,
                    contentDescription = latestImage.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { activePreviewImage = imgUrl to latestImage.name }
                )
            }

            if (latestRunnableCode != null) {
                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = { activeCodeToRun = latestRunnableCode },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = EmmaColors.Orange,
                        contentColor = EmmaColors.OnAccent
                    ),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Run & Show ${latestRunnableCode.language.uppercase()} Code", fontWeight = FontWeight.Bold)
                }
            }

            if (latestAppCards.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                latestAppCards.take(2).forEach { card ->
                    WannlabsAppLinkCard(
                        card = card,
                        onOpenInApp = { title, url -> activeAppWeb = title to url }
                    )
                }
            }

            state.pendingAction?.let { pending ->
                Spacer(Modifier.height(16.dp))
                ActionConfirmCard(
                    action = pending,
                    onApprove = { onDecideAction(true) },
                    onDecline = { onDecideAction(false) }
                )
            }
        }

        // Bottom controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onTapOrb,
                modifier = Modifier
                    .size(62.dp)
                    .clip(CircleShape)
                    .background(EmmaColors.EmberGradient)
            ) {
                Icon(Icons.Rounded.Mic, contentDescription = "Talk", tint = EmmaColors.OnAccent, modifier = Modifier.size(28.dp))
            }

            IconButton(
                onClick = onClose,
                modifier = Modifier
                    .size(62.dp)
                    .clip(CircleShape)
                    .background(EmmaColors.SurfaceElevated)
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "End live voice", tint = EmmaColors.TextPrimary, modifier = Modifier.size(26.dp))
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
