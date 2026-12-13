package com.wannlabs.emma.ui.screens

import android.content.Intent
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.automirrored.rounded.Message
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wannlabs.emma.ar.EmmaArActivity
import com.wannlabs.emma.camera.EmmaCameraActivity
import com.wannlabs.emma.core.VoicePhase
import com.wannlabs.emma.dialer.EmmaDialerActivity
import com.wannlabs.emma.files.EmmaFilesActivity
import com.wannlabs.emma.launcher.EmmaLauncherActivity
import com.wannlabs.emma.messaging.EmmaMessagesActivity
import com.wannlabs.emma.search.EmmaSearchActivity
import com.wannlabs.emma.ui.EmmaUiState
import com.wannlabs.emma.ui.components.ActionConfirmCard
import com.wannlabs.emma.ui.components.CodeRunnerDialog
import com.wannlabs.emma.ui.components.EmmaMiniWaveform
import com.wannlabs.emma.api.ParsedPairingQr
import com.wannlabs.emma.ui.components.EmmaSparkBadge
import com.wannlabs.emma.ui.components.ImagePreviewDialog
import com.wannlabs.emma.ui.components.MessageBlock
import com.wannlabs.emma.ui.components.MessageBubble
import com.wannlabs.emma.ui.components.RemoteModeDialog
import com.wannlabs.emma.ui.components.UiAgentBanner
import com.wannlabs.emma.ui.components.WannlabsAppWebDialog
import com.wannlabs.emma.ui.components.WannlabsAppsDialog
import com.wannlabs.emma.ui.theme.EmmaColors
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChatScreen(
    state: EmmaUiState,
    voicePhase: VoicePhase,
    authToken: String?,
    initialDraftText: String,
    onConsumeDraftText: () -> Unit,
    attachmentUrlBuilder: (String) -> String,
    onSend: (String) -> Unit,
    onStop: () -> Unit,
    onQuickMic: () -> Unit,
    onOpenLiveVoice: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSubscription: () -> Unit = {},
    onPickImage: () -> Unit,
    onPickFile: () -> Unit,
    onTakePhoto: () -> Unit,
    onRemoveAttachment: (String) -> Unit,
    onNewChat: () -> Unit,
    onSelectConversation: (String) -> Unit,
    onDeleteConversation: (String) -> Unit,
    onSelectModel: (String) -> Unit,
    onDecideAction: (Boolean) -> Unit,
    onStopUiAgent: () -> Unit,
    openRemoteDialogSignal: Int = 0,
    onConsumeRemoteDialogSignal: () -> Unit = {},
    onScanRemote: () -> Unit,
    onPairRemote: (String, String) -> Unit,
    onPairRemoteFromQr: (ParsedPairingQr) -> Unit,
    onToggleRemoteMode: (Boolean) -> Unit,
    onRunRemoteCommand: (String) -> Unit,
    onUnpairRemote: () -> Unit
) {
    val context = LocalContext.current
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    var input by remember { mutableStateOf("") }
    var attachMenuOpen by remember { mutableStateOf(false) }
    var modelMenuOpen by remember { mutableStateOf(false) }
    var appsHubOpen by remember { mutableStateOf(false) }
    var remoteDialogOpen by remember { mutableStateOf(false) }
    var activeCodeToRun by remember { mutableStateOf<MessageBlock.Code?>(null) }
    var activeAppWeb by remember { mutableStateOf<Pair<String, String>?>(null) }
    var activePreviewImage by remember { mutableStateOf<Pair<String, String>?>(null) }

    LaunchedEffect(initialDraftText) {
        if (initialDraftText.isNotBlank()) {
            input = initialDraftText
            onConsumeDraftText()
        }
    }

    LaunchedEffect(openRemoteDialogSignal) {
        if (openRemoteDialogSignal > 0) {
            remoteDialogOpen = true
            onConsumeRemoteDialogSignal()
        }
    }

    LaunchedEffect(state.messages.size, state.messages.lastOrNull()?.content?.length) {
        if (state.messages.isNotEmpty()) {
            listState.animateScrollToItem(state.messages.lastIndex)
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = EmmaColors.Surface,
                drawerContentColor = EmmaColors.TextPrimary,
                modifier = Modifier.width(300.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .statusBarsPadding()
                        .padding(16.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        EmmaSparkBadge(size = 34.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Olvie", fontWeight = FontWeight.ExtraBold, fontSize = 19.sp)
                            Text(
                                text = state.user?.email.orEmpty(),
                                color = EmmaColors.TextSecondary,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Spacer(Modifier.height(16.dp))
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = EmmaColors.Orange,
                        onClick = {
                            onNewChat()
                            scope.launch { drawerState.close() }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 12.dp, horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, tint = EmmaColors.OnAccent)
                            Spacer(Modifier.width(6.dp))
                            Text("New Chat", color = EmmaColors.OnAccent, fontWeight = FontWeight.Bold)
                        }
                    }

                    Spacer(Modifier.height(16.dp))
                    Text("Recent Conversations", color = EmmaColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))

                    LazyColumn(modifier = Modifier.weight(1f)) {
                        items(state.conversations, key = { it.id }) { conv ->
                            val selected = conv.id == state.activeConversationId
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) EmmaColors.Orange.copy(alpha = 0.16f) else Color.Transparent,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp)
                                    .clickable {
                                        onSelectConversation(conv.id)
                                        scope.launch { drawerState.close() }
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = conv.title,
                                        color = if (selected) EmmaColors.Amber else EmmaColors.TextPrimary,
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = { onDeleteConversation(conv.id) },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.DeleteOutline,
                                            contentDescription = "Delete chat",
                                            tint = EmmaColors.TextSecondary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = EmmaColors.BorderSubtle)
                    Spacer(Modifier.height(10.dp))
                    val quickApps = listOf(
                        Triple("Olvie AR", Icons.Rounded.ViewInAr) {
                            context.startActivity(Intent(context, EmmaArActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        },
                        Triple("Phone", Icons.Rounded.Call) {
                            context.startActivity(Intent(context, EmmaDialerActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        },
                        Triple("Texts", Icons.AutoMirrored.Rounded.Message) {
                            context.startActivity(Intent(context, EmmaMessagesActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        },
                        Triple("Search", Icons.Rounded.Search) {
                            context.startActivity(Intent(context, EmmaSearchActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        },
                        Triple("Camera", Icons.Rounded.CameraAlt) {
                            context.startActivity(Intent(context, EmmaCameraActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        },
                        Triple("Files", Icons.Rounded.Folder) {
                            context.startActivity(Intent(context, EmmaFilesActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        },
                        Triple("Home", Icons.Rounded.Home) {
                            context.startActivity(Intent(context, EmmaLauncherActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        quickApps.chunked(3).forEach { rowItems ->
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                rowItems.forEach { (label, icon, action) ->
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = EmmaColors.SurfaceElevated,
                                        border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
                                        onClick = {
                                            scope.launch { drawerState.close() }
                                            action()
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(vertical = 8.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Icon(icon, contentDescription = label, tint = EmmaColors.Amber, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.height(3.dp))
                                            Text(label, color = EmmaColors.TextPrimary, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = EmmaColors.SurfaceElevated,
                        onClick = {
                            scope.launch { drawerState.close() }
                            appsHubOpen = true
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Apps, contentDescription = null, tint = EmmaColors.Amber)
                            Spacer(Modifier.width(10.dp))
                            Text("All Wannlabs Apps", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = EmmaColors.Orange.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, EmmaColors.Orange.copy(alpha = 0.5f)),
                        onClick = {
                            scope.launch { drawerState.close() }
                            onOpenSubscription()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = EmmaColors.Amber, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Upgrade / Subscribe (Card & Crypto)",
                                color = EmmaColors.Amber,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = EmmaColors.SurfaceElevated,
                        onClick = {
                            scope.launch { drawerState.close() }
                            onOpenSettings()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Settings, contentDescription = null, tint = EmmaColors.Amber)
                            Spacer(Modifier.width(10.dp))
                            Text("Assistant Setup & Settings", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
        }
    ) {
        Scaffold(
            containerColor = EmmaColors.Background,
            topBar = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(EmmaColors.Background)
                        .statusBarsPadding()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { scope.launch { drawerState.open() } }) {
                        Icon(Icons.Rounded.Menu, contentDescription = "Menu", tint = EmmaColors.TextPrimary)
                    }

                    Box {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = EmmaColors.SurfaceElevated,
                            border = BorderStroke(1.dp, EmmaColors.Border),
                            onClick = { modelMenuOpen = true }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = EmmaColors.Amber,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                val activeModelLabel = state.account.models
                                    .firstOrNull { it.id == state.selectedModel }?.label ?: "Olvie"
                                Text(
                                    text = activeModelLabel,
                                    color = EmmaColors.TextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        DropdownMenu(
                            expanded = modelMenuOpen,
                            onDismissRequest = { modelMenuOpen = false },
                            containerColor = EmmaColors.SurfaceElevated
                        ) {
                            state.account.models.forEach { m ->
                                DropdownMenuItem(
                                    text = { Text(m.label, color = EmmaColors.TextPrimary) },
                                    onClick = {
                                        onSelectModel(m.id)
                                        modelMenuOpen = false
                                    }
                                )
                            }
                        }
                    }

                    Spacer(Modifier.weight(1f))

                    IconButton(onClick = {
                        context.startActivity(Intent(context, EmmaArActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }) {
                        Icon(
                            Icons.Rounded.ViewInAr,
                            contentDescription = "Olvie AR Glasses Mode",
                            tint = EmmaColors.Teal
                        )
                    }

                    IconButton(onClick = { remoteDialogOpen = true }) {
                        Icon(
                            Icons.Rounded.Computer,
                            contentDescription = "Remote Olvie Desktop",
                            tint = if (state.remoteModeEnabled) EmmaColors.Teal else EmmaColors.TextSecondary
                        )
                    }

                    IconButton(onClick = { appsHubOpen = true }) {
                        Icon(Icons.Rounded.Apps, contentDescription = "Wannlabs Apps", tint = EmmaColors.Amber)
                    }

                    IconButton(onClick = onOpenLiveVoice) {
                        if (voicePhase == VoicePhase.SPEAKING || voicePhase == VoicePhase.LISTENING) {
                            EmmaMiniWaveform(active = true, phase = voicePhase, size = 34.dp)
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(EmmaColors.EmberGradient),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Rounded.GraphicEq,
                                    contentDescription = "Live Voice",
                                    tint = EmmaColors.OnAccent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Rounded.Settings, contentDescription = "Settings", tint = EmmaColors.TextSecondary)
                    }
                }
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .imePadding()
                    .navigationBarsPadding()
            ) {
                UiAgentBanner(state = state.uiAgent, onStop = onStopUiAgent)

                if (state.messages.isEmpty()) {
                    EmptyHomeState(
                        userName = state.user?.name?.ifBlank { "there" } ?: "there",
                        accessibilityConnected = state.accessibilityConnected,
                        onPickPrompt = { onSend(it) },
                        onOpenSettings = onOpenSettings,
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        items(state.messages, key = { it.id }) { msg ->
                            val isLastAssistant = msg.id == state.messages.lastOrNull()?.id
                            MessageBubble(
                                message = msg,
                                authToken = authToken,
                                attachmentUrlBuilder = attachmentUrlBuilder,
                                isSpeaking = isLastAssistant && voicePhase == VoicePhase.SPEAKING,
                                onRunCode = { code -> activeCodeToRun = code },
                                onOpenAppUrl = { title, url -> activeAppWeb = title to url },
                                useSecureBrowserForExternal = state.secureBrowserEnabled,
                                onPreviewImage = { url, title -> activePreviewImage = url to title }
                            )
                        }
                    }
                }

                state.pendingAction?.let { pending ->
                    ActionConfirmCard(
                        action = pending,
                        onApprove = { onDecideAction(true) },
                        onDecline = { onDecideAction(false) },
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }

                if (state.draftAttachments.isNotEmpty()) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(state.draftAttachments, key = { it.ref }) { att ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = EmmaColors.SurfaceElevated,
                                border = BorderStroke(1.dp, EmmaColors.Border)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = att.name.take(22),
                                        color = EmmaColors.TextPrimary,
                                        fontSize = 12.sp
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = "Remove",
                                        tint = EmmaColors.TextSecondary,
                                        modifier = Modifier
                                            .size(16.dp)
                                            .clickable { onRemoveAttachment(att.ref) }
                                    )
                                }
                            }
                        }
                    }
                }

                // Bottom Composer
                Surface(
                    color = EmmaColors.Surface,
                    border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
                    shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box {
                            IconButton(onClick = { attachMenuOpen = true }) {
                                Icon(Icons.Rounded.AttachFile, contentDescription = "Attach", tint = EmmaColors.TextSecondary)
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
                                    leadingIcon = { Icon(Icons.Rounded.PhotoLibrary, null, tint = EmmaColors.Amber) },
                                    text = { Text("Photo from gallery", color = EmmaColors.TextPrimary) },
                                    onClick = { attachMenuOpen = false; onPickImage() }
                                )
                                DropdownMenuItem(
                                    leadingIcon = { Icon(Icons.Rounded.AttachFile, null, tint = EmmaColors.Amber) },
                                    text = { Text("PDF or document", color = EmmaColors.TextPrimary) },
                                    onClick = { attachMenuOpen = false; onPickFile() }
                                )
                            }
                        }

                        OutlinedTextField(
                            value = input,
                            onValueChange = { input = it },
                            placeholder = {
                                Text(
                                    if (voicePhase == VoicePhase.LISTENING) "Listening…" else "Ask Olvie or tell her what to do…",
                                    color = EmmaColors.TextSecondary,
                                    fontSize = 14.sp
                                )
                            },
                            maxLines = 4,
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

                        Spacer(Modifier.width(6.dp))

                        when {
                            state.isSending -> {
                                IconButton(
                                    onClick = onStop,
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(EmmaColors.Danger)
                                ) {
                                    Icon(Icons.Rounded.Stop, contentDescription = "Stop", tint = Color.White)
                                }
                            }
                            input.isNotBlank() || state.draftAttachments.isNotEmpty() -> {
                                IconButton(
                                    onClick = {
                                        val msg = input
                                        input = ""
                                        onSend(msg)
                                    },
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(EmmaColors.EmberGradient)
                                ) {
                                    Icon(Icons.Rounded.Send, contentDescription = "Send", tint = EmmaColors.OnAccent)
                                }
                            }
                            else -> {
                                IconButton(
                                    onClick = onQuickMic,
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (voicePhase == VoicePhase.LISTENING) EmmaColors.Orange
                                            else EmmaColors.SurfaceElevated
                                        )
                                ) {
                                    Icon(
                                        Icons.Rounded.Mic,
                                        contentDescription = "Voice input",
                                        tint = if (voicePhase == VoicePhase.LISTENING) EmmaColors.OnAccent else EmmaColors.Amber
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (appsHubOpen) {
        WannlabsAppsDialog(
            onOpenApp = { app ->
                appsHubOpen = false
                com.wannlabs.emma.launcher.WannlabsAppActivity.launch(context, app.key, app.name, app.url)
            },
            onOpenPrivateBrowser = {
                appsHubOpen = false
                activeAppWeb = "Private Browser" to "https://duckduckgo.com/"
            },
            onOpenCamera = {
                appsHubOpen = false
                context.startActivity(Intent(context, EmmaCameraActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            },
            onOpenFiles = {
                appsHubOpen = false
                context.startActivity(Intent(context, EmmaFilesActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            },
            onCreateWithEmma = { app ->
                appsHubOpen = false
                if (app.quickPrompt.startsWith("List ") || app.quickPrompt.startsWith("What's ")) {
                    onSend(app.quickPrompt)
                } else {
                    input = app.quickPrompt
                }
            },
            onDismiss = { appsHubOpen = false }
        )
    }

    if (remoteDialogOpen) {
        RemoteModeDialog(
            state = state,
            onScan = onScanRemote,
            onPair = onPairRemote,
            onPairFromQr = onPairRemoteFromQr,
            onToggleRemoteMode = onToggleRemoteMode,
            onRunCommand = onRunRemoteCommand,
            onUnpair = onUnpairRemote,
            onDismiss = { remoteDialogOpen = false }
        )
    }

    activeCodeToRun?.let { code ->
        CodeRunnerDialog(codeBlock = code, onDismiss = { activeCodeToRun = null })
    }
    activeAppWeb?.let { (title, url) ->
        WannlabsAppWebDialog(
            title = title,
            url = url,
            secureBrowserEnabled = state.secureBrowserEnabled,
            antiFingerprinting = state.secureBrowserAntiFingerprint,
            blockTrackers = state.secureBrowserBlockTrackers,
            trustedDomains = state.secureBrowserTrustedDomains,
            onDismiss = { activeAppWeb = null }
        )
    }
    activePreviewImage?.let { (url, title) ->
        ImagePreviewDialog(imageUrl = url, authToken = authToken, title = title, onDismiss = { activePreviewImage = null })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmptyHomeState(
    userName: String,
    accessibilityConnected: Boolean,
    onPickPrompt: (String) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val suggestions = listOf(
        "Build and run an interactive HTML calculator app",
        "Create a Wannlabs Doc project proposal",
        "Create a 5-slide Wannlabs presentation about AI in 2026",
        "Create a monthly budget spreadsheet in Wannlabs Sheets",
        "Generate a picture of a futuristic Calgary skyline",
        "Design an SVG logo in Wannlabs Vector"
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        EmmaMiniWaveform(active = true, phase = VoicePhase.SPEAKING, size = 68.dp)
        Spacer(Modifier.height(14.dp))
        Text(
            text = "Hi $userName, I'm Olvie",
            color = EmmaColors.TextPrimary,
            fontSize = 24.sp,
            fontWeight = FontWeight.ExtraBold
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Create & run live code, Docs, Slides, Sheets, Pictures & all Wannlabs apps.",
            color = EmmaColors.TextSecondary,
            fontSize = 14.sp
        )
        Spacer(Modifier.height(22.dp))

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            suggestions.forEach { prompt ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = EmmaColors.Surface,
                    border = BorderStroke(1.dp, EmmaColors.Border),
                    onClick = { onPickPrompt(prompt) }
                ) {
                    Text(
                        text = prompt,
                        color = EmmaColors.TextPrimary,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp)
                    )
                }
            }
        }

        if (!accessibilityConnected) {
            Spacer(Modifier.height(24.dp))
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = EmmaColors.SurfaceElevated,
                border = BorderStroke(1.dp, EmmaColors.Teal.copy(alpha = 0.35f)),
                onClick = onOpenSettings
            ) {
                Text(
                    text = "Set Olvie as Default Assistant & enable UI Agent ->",
                    color = EmmaColors.Teal,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }
        }
    }
}
