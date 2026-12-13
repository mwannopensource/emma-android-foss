package com.wannlabs.emma.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.ClickableText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.wannlabs.emma.core.ChatMessage
import com.wannlabs.emma.core.MessageRole
import com.wannlabs.emma.core.PendingAction
import com.wannlabs.emma.core.UiAgentState
import com.wannlabs.emma.core.VoicePhase
import com.wannlabs.emma.ui.theme.EmmaColors

@Composable
fun EmmaSparkBadge(size: Dp = 36.dp) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(EmmaColors.EmberGradient),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.AutoAwesome,
            contentDescription = "Olvie",
            tint = EmmaColors.OnAccent,
            modifier = Modifier.size(size * 0.56f)
        )
    }
}

@Composable
fun EmmaVoiceOrb(
    phase: VoicePhase,
    amplitude: Float,
    modifier: Modifier = Modifier,
    size: Dp = 200.dp,
    onClick: () -> Unit
) {
    EmmaVoiceWaveform(
        phase = phase,
        amplitude = amplitude,
        modifier = modifier,
        height = size,
        onClick = onClick
    )
}

@Composable
fun ActionConfirmCard(
    action: PendingAction,
    onApprove: () -> Unit,
    onDecline: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = EmmaColors.SurfaceElevated,
        border = BorderStroke(1.dp, EmmaColors.Orange.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Bolt,
                    contentDescription = null,
                    tint = EmmaColors.Amber,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Confirm action",
                    color = EmmaColors.Amber,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = action.reason,
                color = EmmaColors.TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )
            if (action.args.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                action.args.entries.take(5).forEach { (k, v) ->
                    if (v.isNotBlank()) {
                        Text(
                            text = "$k: ${v.take(120)}",
                            color = EmmaColors.TextSecondary,
                            fontSize = 13.sp
                        )
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onApprove,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = EmmaColors.Orange,
                        contentColor = EmmaColors.OnAccent
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Allow & Run", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onDecline,
                    modifier = Modifier.weight(1f),
                    border = BorderStroke(1.dp, EmmaColors.Border),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Cancel", color = EmmaColors.TextPrimary)
                }
            }
        }
    }
}

@Composable
fun UiAgentBanner(state: UiAgentState, onStop: () -> Unit) {
    if (!state.running) return
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp),
        shape = RoundedCornerShape(14.dp),
        color = EmmaColors.SurfaceElevated,
        border = BorderStroke(1.dp, EmmaColors.Teal.copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = EmmaColors.Teal
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Olvie UI Agent · Step ${state.stepNumber}/${state.maxSteps}",
                    color = EmmaColors.Teal,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
                Text(
                    text = state.statusText.ifBlank { state.goal },
                    color = EmmaColors.TextPrimary,
                    fontSize = 13.sp,
                    maxLines = 1
                )
            }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = EmmaColors.Danger,
                modifier = Modifier.clickable(onClick = onStop)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Stop, contentDescription = "Stop", tint = Color.White, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Stop", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MessageBubble(
    message: ChatMessage,
    authToken: String?,
    attachmentUrlBuilder: (String) -> String,
    isSpeaking: Boolean = false,
    onRunCode: ((MessageBlock.Code) -> Unit)? = null,
    onOpenAppUrl: ((title: String, url: String) -> Unit)? = null,
    useSecureBrowserForExternal: Boolean = true,
    onPreviewImage: ((url: String, title: String) -> Unit)? = null
) {
    val context = LocalContext.current

    if (message.role == MessageRole.SYSTEM) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = EmmaColors.SurfaceElevated,
                border = BorderStroke(1.dp, EmmaColors.BorderSubtle)
            ) {
                Text(
                    text = message.content,
                    color = EmmaColors.TextSecondary,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }
        return
    }

    val isUser = message.role == MessageRole.USER
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Top
    ) {
        if (!isUser) {
            if (isSpeaking || message.isStreaming) {
                EmmaMiniWaveform(
                    active = true,
                    phase = if (isSpeaking) VoicePhase.SPEAKING else VoicePhase.THINKING,
                    size = 30.dp
                )
            } else {
                EmmaSparkBadge(size = 28.dp)
            }
            Spacer(Modifier.width(8.dp))
        }

        Column(
            modifier = Modifier.widthIn(max = 420.dp),
            horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
        ) {
            Surface(
                shape = RoundedCornerShape(
                    topStart = 18.dp,
                    topEnd = 18.dp,
                    bottomStart = if (isUser) 18.dp else 6.dp,
                    bottomEnd = if (isUser) 6.dp else 18.dp
                ),
                color = if (isUser) EmmaColors.Orange.copy(alpha = 0.22f) else EmmaColors.Surface,
                border = BorderStroke(
                    1.dp,
                    if (isUser) EmmaColors.Orange.copy(alpha = 0.45f) else EmmaColors.BorderSubtle
                )
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    if (!message.statusLine.isNullOrBlank()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(13.dp),
                                strokeWidth = 2.dp,
                                color = EmmaColors.Amber
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = message.statusLine,
                                color = EmmaColors.Amber,
                                fontSize = 13.sp
                            )
                        }
                        if (message.content.isNotBlank()) Spacer(Modifier.height(6.dp))
                    }

                    if (message.content.isNotBlank()) {
                        val blocks = if (isUser) {
                            listOf(MessageBlock.Text(message.content))
                        } else {
                            ArtifactParser.parse(message.content)
                        }

                        blocks.forEach { block ->
                            when (block) {
                                is MessageBlock.Text -> {
                                    val annotated = formatSimpleMarkdown(block.text)
                                    @Suppress("DEPRECATION")
                                    ClickableText(
                                        text = annotated,
                                        style = TextStyle(
                                            color = EmmaColors.TextPrimary,
                                            fontSize = 15.sp,
                                            lineHeight = 21.sp
                                        ),
                                        onClick = { offset ->
                                            annotated.getStringAnnotations(tag = "URL", start = offset, end = offset)
                                                .firstOrNull()?.let { ann ->
                                                    val wlApp = WannlabsAppsCatalog.findByUrl(ann.item)
                                                    if (wlApp != null && onOpenAppUrl != null) {
                                                        onOpenAppUrl(wlApp.name, ann.item)
                                                    } else if (useSecureBrowserForExternal && onOpenAppUrl != null &&
                                                        (ann.item.startsWith("https://", true) || ann.item.startsWith("http://", true))
                                                    ) {
                                                        onOpenAppUrl("Private Browser", ann.item)
                                                    } else {
                                                        runCatching {
                                                            context.startActivity(
                                                                Intent(Intent.ACTION_VIEW, Uri.parse(ann.item))
                                                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                            )
                                                        }
                                                    }
                                                }
                                        }
                                    )
                                }
                                is MessageBlock.Code -> {
                                    CodeBlockCard(
                                        codeBlock = block,
                                        onRunCode = { code -> onRunCode?.invoke(code) }
                                    )
                                }
                                is MessageBlock.Image -> {
                                    Spacer(Modifier.height(6.dp))
                                    val reqBuilder = ImageRequest.Builder(context)
                                        .data(block.url)
                                        .crossfade(true)
                                    if (!authToken.isNullOrBlank() && block.url.contains("wannlabs.com")) {
                                        reqBuilder.addHeader("Authorization", "Bearer $authToken")
                                    }
                                    AsyncImage(
                                        model = reqBuilder.build(),
                                        contentDescription = block.alt,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(200.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable { onPreviewImage?.invoke(block.url, block.alt) }
                                    )
                                    Spacer(Modifier.height(4.dp))
                                }
                                is MessageBlock.AppCard -> {
                                    WannlabsAppLinkCard(
                                        card = block,
                                        onOpenInApp = { title, url ->
                                            if (onOpenAppUrl != null) {
                                                onOpenAppUrl(title, url)
                                            } else {
                                                runCatching {
                                                    context.startActivity(
                                                        Intent(Intent.ACTION_VIEW, Uri.parse(url))
                                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                    )
                                                }
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }

                    // Render image attachments or generated Emma images
                    val imageAtts = message.attachments.filter {
                        it.name.endsWith(".png", true) ||
                            it.name.endsWith(".jpg", true) ||
                            it.name.endsWith(".jpeg", true) ||
                            it.name.endsWith(".webp", true) ||
                            it.name.endsWith(".gif", true)
                    }
                    if (imageAtts.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        imageAtts.forEach { att ->
                            val resolvedUrl = att.localUri ?: attachmentUrlBuilder(att.ref)
                            val reqBuilder = ImageRequest.Builder(context)
                                .data(resolvedUrl)
                                .crossfade(true)
                            if (att.localUri == null && !authToken.isNullOrBlank()) {
                                reqBuilder.addHeader("Authorization", "Bearer $authToken")
                            }
                            AsyncImage(
                                model = reqBuilder.build(),
                                contentDescription = att.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(200.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onPreviewImage?.invoke(resolvedUrl, att.name) }
                            )
                            Spacer(Modifier.height(4.dp))
                        }
                    }
                }
            }

            if (message.executedActions.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    message.executedActions.forEach { badge ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (badge.success) EmmaColors.Teal.copy(alpha = 0.14f) else EmmaColors.Danger.copy(alpha = 0.14f),
                            border = BorderStroke(
                                1.dp,
                                if (badge.success) EmmaColors.Teal.copy(alpha = 0.35f) else EmmaColors.Danger.copy(alpha = 0.35f)
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (badge.success) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                                    contentDescription = null,
                                    tint = if (badge.success) EmmaColors.Teal else EmmaColors.Danger,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = badge.summary,
                                    color = EmmaColors.TextPrimary,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private val LINK_MD_REGEX = Regex("""\[([^\]]+)]\((https?://[^)\s]+)\)""")
private val BOLD_MD_REGEX = Regex("""\*\*([^*]+)\*\*""")
private val INLINE_CODE_REGEX = Regex("""`([^`]+)`""")

private fun formatSimpleMarkdown(raw: String): AnnotatedString = buildAnnotatedString {
    var cursor = 0
    val matches = LINK_MD_REGEX.findAll(raw).toList()
    if (matches.isEmpty()) {
        appendStyledChunk(raw)
        return@buildAnnotatedString
    }
    for (m in matches) {
        if (m.range.first > cursor) {
            appendStyledChunk(raw.substring(cursor, m.range.first))
        }
        val label = m.groupValues[1]
        val url = m.groupValues[2]
        val start = length
        pushStyle(SpanStyle(color = EmmaColors.Amber, textDecoration = TextDecoration.Underline, fontWeight = FontWeight.Medium))
        append(label)
        pop()
        addStringAnnotation(tag = "URL", annotation = url, start = start, end = length)
        cursor = m.range.last + 1
    }
    if (cursor < raw.length) {
        appendStyledChunk(raw.substring(cursor))
    }
}

private fun AnnotatedString.Builder.appendStyledChunk(text: String) {
    // Handle **bold** and `code` cleanly
    val combined = Regex("""(\*\*[^*]+\*\*|`[^`]+`)""")
    var idx = 0
    for (m in combined.findAll(text)) {
        if (m.range.first > idx) append(text.substring(idx, m.range.first))
        val token = m.value
        when {
            token.startsWith("**") -> {
                pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                append(token.removeSurrounding("**"))
                pop()
            }
            token.startsWith("`") -> {
                pushStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        background = Color(0x33FFFFFF),
                        color = EmmaColors.Peach
                    )
                )
                append(token.removeSurrounding("`"))
                pop()
            }
        }
        idx = m.range.last + 1
    }
    if (idx < text.length) append(text.substring(idx))
}
