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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.wannlabs.emma.ui.theme.EmmaColors
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Full searchable Media, Files, Links & Messages Storage screen for a conversation
 * (or across ALL Emma Messages conversations when opened from the Inbox).
 */
@Composable
fun ConversationStorageScreen(
    title: String,
    messages: List<SmsMmsMessage>,
    linkPreviewEngine: LinkPreviewEngine,
    onOpenUrl: (String) -> Unit,
    onOpenAttachment: (MmsAttachmentPart) -> Unit,
    onShareAttachment: (MmsAttachmentPart) -> Unit,
    onSaveAttachment: (MmsAttachmentPart) -> Unit,
    onJumpToThread: ((Long) -> Unit)? = null,
    onBack: () -> Unit
) {
    val index = remember(messages) { ConversationStorageEngine.buildIndex(messages) }
    var search by remember { mutableStateOf("") }
    var activeTab by remember { mutableIntStateOf(0) } // 0=Media, 1=Files, 2=Links, 3=Messages
    var fullscreenMedia by remember { mutableStateOf<StoredMediaEntry?>(null) }
    val timeFmt = remember { SimpleDateFormat("MMM d, h:mm a", Locale.US) }

    val filteredMedia = remember(index.media, search) { ConversationStorageEngine.filterMedia(index.media, search) }
    val filteredFiles = remember(index.files, search) { ConversationStorageEngine.filterMedia(index.files, search) }
    val filteredLinks = remember(index.links, search) { ConversationStorageEngine.filterLinks(index.links, search) }
    val filteredMsgs = remember(messages, search) {
        if (search.isBlank()) messages.sortedByDescending { it.timestampMs }.take(80)
        else ConversationStorageEngine.filterMessages(messages, search)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(EmmaColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Header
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
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = EmmaColors.TextPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${index.media.size} media · ${index.files.size} files · ${index.links.size} links · ${ConversationStorageEngine.formatByteSize(index.totalBytes)}",
                    color = EmmaColors.Teal,
                    fontSize = 11.5.sp
                )
            }
        }

        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            // Search across Media, Files, Links & Messages
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = {
                    Text(
                        "Search photos, filenames, PDFs, links, or text…",
                        color = EmmaColors.TextSecondary,
                        fontSize = 13.5.sp
                    )
                },
                leadingIcon = { Icon(Icons.Rounded.Search, null, tint = EmmaColors.Amber) },
                trailingIcon = {
                    if (search.isNotEmpty()) {
                        IconButton(onClick = { search = "" }) {
                            Icon(Icons.Rounded.Close, "Clear", tint = EmmaColors.TextSecondary)
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = EmmaColors.Orange,
                    unfocusedBorderColor = EmmaColors.BorderSubtle,
                    focusedContainerColor = EmmaColors.Surface,
                    unfocusedContainerColor = EmmaColors.Surface,
                    focusedTextColor = EmmaColors.TextPrimary,
                    unfocusedTextColor = EmmaColors.TextPrimary
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(10.dp))

            // 4 Tabs
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                listOf(
                    Triple(0, "Media (${filteredMedia.size})", Icons.Rounded.PhotoLibrary),
                    Triple(1, "Files (${filteredFiles.size})", Icons.Rounded.Folder),
                    Triple(2, "Links (${filteredLinks.size})", Icons.Rounded.Link),
                    Triple(3, "Text", Icons.Rounded.Search)
                ).forEach { (idx, label, icon) ->
                    val sel = activeTab == idx
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (sel) EmmaColors.Orange.copy(alpha = 0.2f) else EmmaColors.SurfaceElevated,
                        border = BorderStroke(1.dp, if (sel) EmmaColors.Orange else EmmaColors.BorderSubtle),
                        onClick = { activeTab = idx },
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(icon, null, tint = if (sel) EmmaColors.Amber else EmmaColors.TextSecondary, modifier = Modifier.size(13.dp))
                            Spacer(Modifier.width(3.dp))
                            Text(
                                text = label,
                                color = if (sel) EmmaColors.Amber else EmmaColors.TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // Tab Body
        when (activeTab) {
            0 -> {
                if (filteredMedia.isEmpty()) {
                    EmptyVaultHint("No photos or videos match your search in this storage.")
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        items(filteredMedia, key = { "${it.messageId}_${it.part.partId}" }) { item ->
                            Box(
                                modifier = Modifier
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(EmmaColors.SurfaceElevated)
                                    .clickable {
                                        if (item.part.isImage) fullscreenMedia = item
                                        else onOpenAttachment(item.part)
                                    }
                            ) {
                                AsyncImage(
                                    model = item.part.uri,
                                    contentDescription = item.part.fileName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                if (item.part.isVideo) {
                                    Icon(
                                        Icons.Rounded.PlayCircle,
                                        contentDescription = "Video",
                                        tint = Color.White,
                                        modifier = Modifier.align(Alignment.Center).size(34.dp)
                                    )
                                }
                                Surface(
                                    color = Color.Black.copy(alpha = 0.55f),
                                    modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth()
                                ) {
                                    Text(
                                        text = item.senderName,
                                        color = Color.White,
                                        fontSize = 10.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            1 -> {
                if (filteredFiles.isEmpty()) {
                    EmptyVaultHint("No documents, PDFs, audio clips, or files found.")
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        items(filteredFiles, key = { "${it.messageId}_${it.part.partId}" }) { item ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = EmmaColors.Surface,
                                border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
                                onClick = { onOpenAttachment(item.part) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    val icon = when {
                                        item.part.contentType.contains("pdf", true) -> Icons.Rounded.PictureAsPdf
                                        item.part.isAudio -> Icons.Rounded.AudioFile
                                        else -> Icons.AutoMirrored.Rounded.InsertDriveFile
                                    }
                                    Icon(icon, null, tint = EmmaColors.Amber, modifier = Modifier.size(26.dp))
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.part.fileName,
                                            color = EmmaColors.TextPrimary,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${item.senderName} · ${ConversationStorageEngine.formatByteSize(item.part.sizeBytes)} · ${timeFmt.format(Date(item.timestampMs))}",
                                            color = EmmaColors.TextSecondary,
                                            fontSize = 11.sp
                                        )
                                    }
                                    IconButton(onClick = { onSaveAttachment(item.part) }, modifier = Modifier.size(34.dp)) {
                                        Icon(Icons.Rounded.Download, "Save", tint = EmmaColors.Teal, modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(onClick = { onShareAttachment(item.part) }, modifier = Modifier.size(34.dp)) {
                                        Icon(Icons.Rounded.Share, "Share", tint = EmmaColors.TextSecondary, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            2 -> {
                if (filteredLinks.isEmpty()) {
                    EmptyVaultHint("No shared links found in this conversation.")
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        items(filteredLinks, key = { "${it.messageId}_${it.url}" }) { item ->
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "${item.senderName} · ${timeFmt.format(Date(item.timestampMs))}",
                                    color = EmmaColors.TextSecondary,
                                    fontSize = 11.sp
                                )
                                RichLinkPreviewCard(
                                    url = item.url,
                                    linkPreviewEngine = linkPreviewEngine,
                                    isSuspicious = SmsMmsRepository.isLikelySmishing(item.messageSnippet),
                                    onOpenUrl = onOpenUrl
                                )
                            }
                        }
                    }
                }
            }

            else -> {
                if (filteredMsgs.isEmpty()) {
                    EmptyVaultHint("No messages match \"$search\".")
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        items(filteredMsgs, key = { "${if (it.isMms) "m" else "s"}_${it.id}" }) { msg ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = EmmaColors.Surface,
                                border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
                                onClick = { onJumpToThread?.invoke(msg.threadId) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(msg.senderName, color = EmmaColors.Amber, fontWeight = FontWeight.Bold, fontSize = 12.5.sp, modifier = Modifier.weight(1f))
                                        Text(timeFmt.format(Date(msg.timestampMs)), color = EmmaColors.TextSecondary, fontSize = 11.sp)
                                    }
                                    Spacer(Modifier.height(3.dp))
                                    Text(
                                        text = msg.body.ifBlank { "📎 ${msg.attachments.joinToString { it.fileName }}" },
                                        color = EmmaColors.TextPrimary,
                                        fontSize = 13.5.sp,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Fullscreen image viewer with Save & Share buttons
    fullscreenMedia?.let { media ->
        Dialog(
            onDismissRequest = { fullscreenMedia = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.96f))
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                AsyncImage(
                    model = media.part.uri,
                    contentDescription = media.part.fileName,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(16.dp)
                )
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(onClick = { onSaveAttachment(media.part) }) {
                        Icon(Icons.Rounded.Download, "Save to Downloads", tint = EmmaColors.Teal)
                    }
                    IconButton(onClick = { onShareAttachment(media.part) }) {
                        Icon(Icons.Rounded.Share, "Share", tint = EmmaColors.Amber)
                    }
                    IconButton(onClick = { fullscreenMedia = null }) {
                        Icon(Icons.Rounded.Close, "Close", tint = Color.White)
                    }
                }
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.65f))
                        .padding(14.dp)
                ) {
                    Text(
                        text = "${media.senderName} · ${timeFmt.format(Date(media.timestampMs))}",
                        color = EmmaColors.Amber,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    if (media.caption.isNotBlank()) {
                        Text(media.caption, color = Color.White, fontSize = 13.sp, maxLines = 3)
                    }
                }
            }
        }
    }
}

/**
 * Rich Link Preview Card with hero OpenGraph/picture preview, 1-tap Reload Preview button,
 * and safe click-through into Emma's Anti-Fingerprinting Secure Browser.
 */
@Composable
fun RichLinkPreviewCard(
    url: String,
    linkPreviewEngine: LinkPreviewEngine,
    isSuspicious: Boolean = false,
    onOpenUrl: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var preview by remember(url) { mutableStateOf(linkPreviewEngine.peekCached(url)) }
    var loading by remember(url) { mutableStateOf(false) }
    var reloadNonce by remember(url) { mutableIntStateOf(0) }
    var allowSuspiciousLoad by remember(url) { mutableStateOf(false) }

    LaunchedEffect(url, reloadNonce, allowSuspiciousLoad) {
        if (isSuspicious && !allowSuspiciousLoad) return@LaunchedEffect
        if (preview != null && reloadNonce == 0) return@LaunchedEffect
        loading = true
        preview = linkPreviewEngine.fetchPreview(url, forceReload = reloadNonce > 0)
        loading = false
    }

    val domain = remember(url) { LinkPreviewEngine.extractDomain(url) }
    val data = preview

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = EmmaColors.Background.copy(alpha = 0.72f),
        border = BorderStroke(
            1.dp,
            if (isSuspicious) EmmaColors.Danger.copy(alpha = 0.55f) else EmmaColors.Teal.copy(alpha = 0.35f)
        ),
        onClick = { onOpenUrl(url) },
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            if (!data?.imageUrl.isNullOrBlank()) {
                AsyncImage(
                    model = data?.imageUrl,
                    contentDescription = data?.title ?: domain,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(148.dp)
                )
            }
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.Link,
                            contentDescription = null,
                            tint = if (isSuspicious) EmmaColors.Danger else EmmaColors.Teal,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = data?.siteName?.ifBlank { domain } ?: domain,
                            color = if (isSuspicious) EmmaColors.Danger else EmmaColors.Teal,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = when {
                            isSuspicious && !allowSuspiciousLoad -> "Preview paused for safety · Tap reload to inspect"
                            loading -> "Loading link & picture preview…"
                            !data?.title.isNullOrBlank() -> data!!.title
                            else -> url
                        },
                        color = EmmaColors.TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!data?.description.isNullOrBlank()) {
                        Text(
                            text = data!!.description,
                            color = EmmaColors.TextSecondary,
                            fontSize = 11.5.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(
                    onClick = {
                        allowSuspiciousLoad = true
                        reloadNonce += 1
                        scope.launch {
                            loading = true
                            preview = linkPreviewEngine.fetchPreview(url, forceReload = true)
                            loading = false
                        }
                    },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        Icons.Rounded.Refresh,
                        contentDescription = "Reload preview",
                        tint = EmmaColors.Amber,
                        modifier = Modifier.size(17.dp)
                    )
                }
                Icon(
                    Icons.Rounded.OpenInNew,
                    contentDescription = "Open link",
                    tint = EmmaColors.TextSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun EmptyVaultHint(text: String) {
    Box(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text = text, color = EmmaColors.TextSecondary, fontSize = 13.5.sp)
    }
}
