package com.wannlabs.emma.messaging

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.wannlabs.emma.core.AdaptiveReplyOption
import com.wannlabs.emma.ui.theme.EmmaColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun MessagesThreadScreen(
    title: String,
    addresses: List<String>,
    messages: List<SmsMmsMessage>,
    draftText: String,
    draftAttachments: List<DraftMmsAttachment>,
    smartReplies: List<AdaptiveReplyOption>,
    loadingReplies: Boolean,
    sending: Boolean,
    linkPreviewEngine: LinkPreviewEngine,
    onDraftChange: (String) -> Unit,
    onTakePhoto: () -> Unit,
    onPickPhotosOrVideos: () -> Unit,
    onPickFiles: () -> Unit,
    onShareLocation: () -> Unit,
    onRemoveAttachment: (String) -> Unit,
    onAskEmmaReplies: () -> Unit,
    onSend: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenAttachment: (MmsAttachmentPart) -> Unit,
    onShareAttachment: (MmsAttachmentPart) -> Unit,
    onSaveAttachment: (MmsAttachmentPart) -> Unit,
    onOpenStorage: () -> Unit,
    onCallPrimary: () -> Unit,
    onDeleteThread: () -> Unit,
    onBack: () -> Unit
) {
    val listState = rememberLazyListState()
    val timeFmt = remember { SimpleDateFormat("MMM d, h:mm a", Locale.US) }
    var previewPart by remember { mutableStateOf<MmsAttachmentPart?>(null) }
    var attachMenuOpen by remember { mutableStateOf(false) }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(EmmaColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        // Header with Conversation Media/Files/Links Storage button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(EmmaColors.Surface)
                .padding(horizontal = 6.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = EmmaColors.TextPrimary)
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClick = onOpenStorage)
            ) {
                Text(
                    text = title,
                    color = EmmaColors.TextPrimary,
                    fontSize = 16.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val sub = if (addresses.size > 1) {
                    "Group MMS · ${addresses.size} people · Tap for media & files"
                } else {
                    addresses.firstOrNull().orEmpty().ifBlank { "Tap for media & files" }
                }
                Text(sub, color = EmmaColors.TextSecondary, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = onOpenStorage) {
                Icon(Icons.Rounded.Folder, "Conversation Storage & Media", tint = EmmaColors.Amber)
            }
            if (addresses.size == 1) {
                IconButton(onClick = onCallPrimary) {
                    Icon(Icons.Rounded.Call, "Call", tint = Color(0xFF16A34A))
                }
            }
            IconButton(onClick = onDeleteThread) {
                Icon(Icons.Rounded.DeleteOutline, "Delete conversation", tint = EmmaColors.TextSecondary)
            }
        }

        // Message List
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f)
        ) {
            if (messages.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(top = 60.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Start your SMS or MMS conversation below",
                            color = EmmaColors.TextSecondary,
                            fontSize = 13.sp
                        )
                    }
                }
            } else {
                items(messages, key = { "${if (it.isMms) "m" else "s"}_${it.id}" }) { msg ->
                    val urls = remember(msg.body) { LinkPreviewEngine.extractUrls(msg.body) }
                    val isSuspicious = remember(msg.body) { SmsMmsRepository.isLikelySmishing(msg.body) }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = if (msg.isIncoming) Arrangement.Start else Arrangement.End
                    ) {
                        Surface(
                            shape = RoundedCornerShape(
                                topStart = 18.dp,
                                topEnd = 18.dp,
                                bottomStart = if (msg.isIncoming) 4.dp else 18.dp,
                                bottomEnd = if (msg.isIncoming) 18.dp else 4.dp
                            ),
                            color = if (msg.isIncoming) EmmaColors.SurfaceElevated else EmmaColors.Orange.copy(alpha = 0.24f),
                            border = BorderStroke(
                                1.dp,
                                if (msg.isIncoming) EmmaColors.BorderSubtle else EmmaColors.Orange.copy(alpha = 0.55f)
                            ),
                            modifier = Modifier.fillMaxWidth(0.84f)
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (msg.isIncoming && addresses.size > 1 && msg.senderName.isNotBlank()) {
                                    Text(
                                        text = msg.senderName,
                                        color = EmmaColors.Teal,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                if (msg.subject.isNotBlank()) {
                                    Text(
                                        text = msg.subject,
                                        color = EmmaColors.Amber,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }

                                // Render all MMS attachments (Images, Videos, PDFs, Audio, Files)
                                msg.attachments.forEach { part ->
                                    when {
                                        part.isImage -> {
                                            AsyncImage(
                                                model = part.uri,
                                                contentDescription = part.fileName,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 120.dp, max = 240.dp)
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .clickable { previewPart = part }
                                            )
                                        }
                                        part.isVideo -> {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(160.dp)
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .background(Color.Black.copy(alpha = 0.65f))
                                                    .clickable { onOpenAttachment(part) },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                AsyncImage(
                                                    model = part.uri,
                                                    contentDescription = part.fileName,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                                Icon(
                                                    Icons.Rounded.PlayCircle,
                                                    contentDescription = "Play video",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(46.dp)
                                                )
                                            }
                                        }
                                        else -> {
                                            // PDF / Document / Audio / vCard attachment card
                                            Surface(
                                                shape = RoundedCornerShape(12.dp),
                                                color = EmmaColors.Background.copy(alpha = 0.7f),
                                                border = BorderStroke(1.dp, EmmaColors.Border),
                                                onClick = { onOpenAttachment(part) },
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(10.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    val icon = when {
                                                        part.contentType.contains("pdf", true) -> Icons.Rounded.PictureAsPdf
                                                        part.isAudio -> Icons.Rounded.AudioFile
                                                        else -> Icons.AutoMirrored.Rounded.InsertDriveFile
                                                    }
                                                    Icon(icon, null, tint = EmmaColors.Amber, modifier = Modifier.size(22.dp))
                                                    Spacer(Modifier.width(8.dp))
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = part.fileName,
                                                            color = EmmaColors.TextPrimary,
                                                            fontWeight = FontWeight.SemiBold,
                                                            fontSize = 13.sp,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                        Text(
                                                            text = "${part.contentType.substringAfter('/').uppercase()} · ${ConversationStorageEngine.formatByteSize(part.sizeBytes)}",
                                                            color = EmmaColors.TextSecondary,
                                                            fontSize = 10.5.sp
                                                        )
                                                    }
                                                    IconButton(onClick = { onSaveAttachment(part) }, modifier = Modifier.size(30.dp)) {
                                                        Icon(Icons.Rounded.Download, "Save", tint = EmmaColors.Teal, modifier = Modifier.size(16.dp))
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                if (msg.body.isNotBlank()) {
                                    Text(
                                        text = msg.body,
                                        color = EmmaColors.TextPrimary,
                                        fontSize = 14.5.sp,
                                        lineHeight = 20.sp
                                    )
                                }

                                // Rich Link Previews (with picture thumbnails & 1-tap reload button!)
                                urls.take(2).forEach { linkUrl ->
                                    RichLinkPreviewCard(
                                        url = linkUrl,
                                        linkPreviewEngine = linkPreviewEngine,
                                        isSuspicious = isSuspicious,
                                        onOpenUrl = onOpenUrl
                                    )
                                }

                                Text(
                                    text = buildString {
                                        if (msg.isMms) append("MMS · ")
                                        append(timeFmt.format(Date(msg.timestampMs)))
                                    },
                                    color = EmmaColors.TextSecondary,
                                    fontSize = 10.sp
                                )
                            }
                        }
                    }
                }
            }
        }

        // Emma AI Smart Replies Strip
        if (smartReplies.isNotEmpty() || loadingReplies) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (loadingReplies) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = EmmaColors.SurfaceElevated,
                            border = BorderStroke(1.dp, EmmaColors.Border)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    color = EmmaColors.Amber,
                                    strokeWidth = 2.dp
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Olvie drafting in your style…", color = EmmaColors.Amber, fontSize = 12.sp)
                            }
                        }
                    }
                }
                items(smartReplies, key = { it.typeId + it.reply }) { opt ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = EmmaColors.SurfaceElevated,
                        border = BorderStroke(1.dp, EmmaColors.Amber.copy(alpha = 0.45f)),
                        onClick = { onDraftChange(opt.reply) }
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp)) {
                            Text(opt.label, color = EmmaColors.Amber, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            Text(
                                text = opt.reply.take(54) + if (opt.reply.length > 54) "…" else "",
                                color = EmmaColors.TextPrimary,
                                fontSize = 12.5.sp
                            )
                        }
                    }
                }
            }
        }

        // Multi-Attachment Draft Tray (Photos, Videos, PDFs, Files)
        if (draftAttachments.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .background(EmmaColors.Surface)
            ) {
                items(draftAttachments, key = { it.id }) { att ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = EmmaColors.SurfaceElevated,
                        border = BorderStroke(1.dp, EmmaColors.Teal.copy(alpha = 0.45f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (att.isImage) {
                                AsyncImage(
                                    model = att.uri,
                                    contentDescription = att.fileName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(40.dp).clip(RoundedCornerShape(8.dp))
                                )
                            } else {
                                Icon(Icons.AutoMirrored.Rounded.InsertDriveFile, null, tint = EmmaColors.Amber, modifier = Modifier.size(26.dp))
                            }
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.width(105.dp)) {
                                Text(att.fileName, color = EmmaColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    text = ConversationStorageEngine.formatByteSize(att.sizeBytes),
                                    color = EmmaColors.Teal,
                                    fontSize = 10.5.sp
                                )
                            }
                            IconButton(onClick = { onRemoveAttachment(att.id) }, modifier = Modifier.size(24.dp)) {
                                Icon(Icons.Rounded.Close, "Remove", tint = EmmaColors.TextSecondary, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }

        // Bottom Composer with full Attachment Menu (+ Camera, Photos/Videos, Files/PDFs, Location)
        Surface(
            color = EmmaColors.Surface,
            border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box {
                    IconButton(onClick = { attachMenuOpen = true }) {
                        Icon(Icons.Rounded.Add, "Attach photo, video, file, or location", tint = EmmaColors.Teal)
                    }
                    DropdownMenu(
                        expanded = attachMenuOpen,
                        onDismissRequest = { attachMenuOpen = false },
                        containerColor = EmmaColors.SurfaceElevated
                    ) {
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Rounded.CameraAlt, null, tint = EmmaColors.Amber) },
                            text = { Text("Take photo", color = EmmaColors.TextPrimary) },
                            onClick = { attachMenuOpen = false; onTakePhoto() }
                        )
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Rounded.PhotoLibrary, null, tint = EmmaColors.Teal) },
                            text = { Text("Photos & videos (multi-select)", color = EmmaColors.TextPrimary) },
                            onClick = { attachMenuOpen = false; onPickPhotosOrVideos() }
                        )
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Rounded.AttachFile, null, tint = EmmaColors.Amber) },
                            text = { Text("Files, PDFs & audio", color = EmmaColors.TextPrimary) },
                            onClick = { attachMenuOpen = false; onPickFiles() }
                        )
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Rounded.LocationOn, null, tint = Color(0xFF34D399)) },
                            text = { Text("Share current GPS location", color = EmmaColors.TextPrimary) },
                            onClick = { attachMenuOpen = false; onShareLocation() }
                        )
                    }
                }
                IconButton(onClick = onAskEmmaReplies) {
                    Icon(Icons.Rounded.AutoAwesome, "Olvie Smart Replies", tint = EmmaColors.Amber)
                }
                OutlinedTextField(
                    value = draftText,
                    onValueChange = onDraftChange,
                    placeholder = {
                        Text(
                            if (draftAttachments.isNotEmpty() || addresses.size > 1) "MMS message…" else "Text message…",
                            color = EmmaColors.TextSecondary,
                            fontSize = 14.sp
                        )
                    },
                    maxLines = 4,
                    shape = RoundedCornerShape(20.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = EmmaColors.Orange,
                        unfocusedBorderColor = EmmaColors.BorderSubtle,
                        focusedContainerColor = EmmaColors.SurfaceElevated,
                        unfocusedContainerColor = EmmaColors.SurfaceElevated,
                        focusedTextColor = EmmaColors.TextPrimary,
                        unfocusedTextColor = EmmaColors.TextPrimary
                    ),
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(6.dp))
                val canSend = draftText.isNotBlank() || draftAttachments.isNotEmpty()
                IconButton(
                    onClick = onSend,
                    enabled = !sending && canSend,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(if (canSend) EmmaColors.Orange else EmmaColors.SurfaceElevated)
                ) {
                    if (sending) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = EmmaColors.OnAccent, strokeWidth = 2.dp)
                    } else {
                        Icon(
                            Icons.AutoMirrored.Rounded.Send,
                            contentDescription = "Send",
                            tint = if (canSend) EmmaColors.OnAccent else EmmaColors.TextSecondary
                        )
                    }
                }
            }
        }
    }

    // Fullscreen image viewer with Save & Share actions
    previewPart?.let { part ->
        Dialog(
            onDismissRequest = { previewPart = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.95f))
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                AsyncImage(
                    model = part.uri,
                    contentDescription = part.fileName,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(16.dp)
                )
                Row(
                    modifier = Modifier.align(Alignment.TopEnd).padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(onClick = { onSaveAttachment(part) }) {
                        Icon(Icons.Rounded.Download, "Save", tint = EmmaColors.Teal)
                    }
                    IconButton(onClick = { onShareAttachment(part) }) {
                        Icon(Icons.Rounded.Share, "Share", tint = EmmaColors.Amber)
                    }
                    IconButton(onClick = { previewPart = null }) {
                        Icon(Icons.Rounded.Close, "Close", tint = Color.White)
                    }
                }
            }
        }
    }
}
