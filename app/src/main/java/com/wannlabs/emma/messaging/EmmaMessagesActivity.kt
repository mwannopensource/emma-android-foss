package com.wannlabs.emma.messaging

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Telephony
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.MarkChatRead
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.wannlabs.emma.MainActivity
import com.wannlabs.emma.core.AdaptiveReplyOption
import com.wannlabs.emma.core.DefaultRoleHelper
import com.wannlabs.emma.core.EmmaApp
import com.wannlabs.emma.core.MessagesConfig
import com.wannlabs.emma.core.RestrictedCapability
import com.wannlabs.emma.core.RestrictedSettingsHelper
import com.wannlabs.emma.dialer.DialerContact
import com.wannlabs.emma.dialer.EmmaDialerActivity
import com.wannlabs.emma.ui.components.RestrictedSettingsDialog
import com.wannlabs.emma.ui.components.SecureBrowserDialog
import com.wannlabs.emma.ui.theme.EmmaColors
import com.wannlabs.emma.ui.theme.EmmaTheme
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class MessagesViewMode { INBOX, THREAD, THREAD_STORAGE, ALL_STORAGE, SETTINGS }
private enum class InboxFilter(val label: String) {
    ALL("All"),
    UNREAD("Unread"),
    GROUPS("Groups"),
    ARCHIVED("Archived")
}

/**
 * Full Default SMS & MMS Messenger App ("Olvie Messages") with persisted conversation & draft state,
 * live background SMS/MMS ContentObserver sync, dedicated Settings + RCS status screen,
 * inbox filters (All/Unread/Groups/Archived), Pin/Mute/Archive/Block thread actions,
 * multi-attachment Photo/Video/PDF/File/Location MMS, and Emma AI Smart Replies.
 */
class EmmaMessagesActivity : ComponentActivity() {

    private var openThreadId = mutableLongStateOf(-1L)
    private var openAddresses = mutableStateOf<List<String>>(emptyList())
    private var openDraftBody = mutableStateOf("")
    private var draftAttachments = mutableStateOf<List<DraftMmsAttachment>>(emptyList())
    private var pendingCameraUri: Uri? = null
    private var refreshNonce = mutableIntStateOf(0)
    private var showRestrictedSmsDialog = mutableStateOf(false)

    private val roleLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        refreshNonce.intValue += 1
        val provenance = RestrictedSettingsHelper.inspectProvenance(this)
        if (RestrictedSettingsHelper.shouldShowUnlockDialogAfterDenial(
                apiLevel = provenance.apiLevel,
                capability = RestrictedCapability.DEFAULT_SMS,
                isGrantedNow = DefaultRoleHelper.isDefaultSmsApp(this),
                installerPackage = provenance.installerPackage,
                packageSource = provenance.packageSource,
                isGrapheneOs = provenance.isGrapheneOrHardenedOs
            )
        ) {
            showRestrictedSmsDialog.value = true
        }
    }

    private val permLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        refreshNonce.intValue += 1
    }

    private val multiMediaPicker = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            val repo = EmmaApp.containerOf(this).smsMmsRepository
            val added = uris.map { repo.resolveDraftAttachment(it, "media") }
            draftAttachments.value = (draftAttachments.value + added).take(6)
        }
    }

    private val cameraLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { ok ->
        val uri = pendingCameraUri
        if (ok && uri != null) {
            val repo = EmmaApp.containerOf(this).smsMmsRepository
            val item = repo.resolveDraftAttachment(uri, "photo_${System.currentTimeMillis()}.jpg")
            draftAttachments.value = (draftAttachments.value + item).take(6)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        consumeIntent(intent)

        val container = EmmaApp.containerOf(this)
        val repo = container.smsMmsRepository
        val storage = container.storage

        if (!repo.hasReadSmsPermission() || !repo.hasSendSmsPermission()) {
            val perms = buildList {
                add(Manifest.permission.READ_SMS)
                add(Manifest.permission.SEND_SMS)
                add(Manifest.permission.RECEIVE_SMS)
                add(Manifest.permission.RECEIVE_MMS)
                add(Manifest.permission.READ_CONTACTS)
                add(Manifest.permission.READ_PHONE_STATE)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    add(Manifest.permission.POST_NOTIFICATIONS)
                }
            }.toTypedArray()
            permLauncher.launch(perms)
        }

        val initialSavedThreadId = if (openThreadId.longValue > 0L) {
            openThreadId.longValue
        } else if (openAddresses.value.isEmpty()) {
            storage.getLastActiveMessagesThreadId()
        } else {
            -1L
        }

        setContent {
            EmmaTheme {
                val scope = rememberCoroutineScope()
                var msgConfig by remember { mutableStateOf(storage.getMessagesConfig()) }
                var viewModeName by rememberSaveable {
                    mutableStateOf(
                        if (initialSavedThreadId > 0L || openAddresses.value.isNotEmpty()) {
                            MessagesViewMode.THREAD.name
                        } else {
                            MessagesViewMode.INBOX.name
                        }
                    )
                }
                val viewMode = runCatching { MessagesViewMode.valueOf(viewModeName) }.getOrDefault(MessagesViewMode.INBOX)
                fun setViewMode(mode: MessagesViewMode) {
                    viewModeName = mode.name
                    if (mode == MessagesViewMode.INBOX) {
                        storage.setLastActiveMessagesThreadId(-1L)
                    }
                }

                var inboxFilterName by rememberSaveable { mutableStateOf(InboxFilter.ALL.name) }
                val inboxFilter = runCatching { InboxFilter.valueOf(inboxFilterName) }.getOrDefault(InboxFilter.ALL)

                var threads by remember { mutableStateOf<List<SmsThreadSummary>>(emptyList()) }
                var contacts by remember { mutableStateOf<List<DialerContact>>(emptyList()) }
                var activeThreadId by rememberSaveable { mutableLongStateOf(initialSavedThreadId) }
                var activeThreadIds by remember { mutableStateOf(listOfNotNull(initialSavedThreadId.takeIf { it > 0L })) }
                var activeAddressesCsv by rememberSaveable { mutableStateOf(openAddresses.value.joinToString("\u001F")) }
                val activeAddresses = remember(activeAddressesCsv) {
                    if (activeAddressesCsv.isBlank()) emptyList() else activeAddressesCsv.split("\u001F").filter { it.isNotBlank() }
                }
                fun setActiveAddresses(list: List<String>) {
                    activeAddressesCsv = list.filter { it.isNotBlank() }.joinToString("\u001F")
                }

                var activeTitle by rememberSaveable { mutableStateOf("") }
                var threadMessages by remember { mutableStateOf<List<SmsMmsMessage>>(emptyList()) }
                var allStorageMessages by remember { mutableStateOf<List<SmsMmsMessage>>(emptyList()) }
                var draftText by rememberSaveable { mutableStateOf(openDraftBody.value) }
                var smartReplies by remember { mutableStateOf<List<AdaptiveReplyOption>>(emptyList()) }
                var loadingReplies by remember { mutableStateOf(false) }
                var sending by remember { mutableStateOf(false) }
                var searchQuery by rememberSaveable { mutableStateOf("") }
                var showNewComposeDialog by remember { mutableStateOf(false) }
                var aiInboxSummary by remember { mutableStateOf<String?>(null) }
                var summarizingInbox by remember { mutableStateOf(false) }
                var openBrowserUrl by remember { mutableStateOf<String?>(null) }
                var actionSheetThread by remember { mutableStateOf<SmsThreadSummary?>(null) }

                fun updateMsgConfig(next: MessagesConfig) {
                    msgConfig = next
                    storage.setMessagesConfig(next)
                }

                val activeDraftKey = remember(activeThreadId, activeAddresses) {
                    MessagesStateHelper.threadDraftKey(activeThreadId, activeAddresses)
                }

                fun updateDraftText(next: String) {
                    draftText = next
                    if (activeDraftKey.isNotBlank()) {
                        storage.setMessageDraft(activeDraftKey, next)
                        msgConfig = storage.getMessagesConfig()
                    }
                }

                val nonce = refreshNonce.intValue
                val isDefaultSms = remember(nonce) { DefaultRoleHelper.isDefaultSmsApp(this@EmmaMessagesActivity) }

                // Live Telephony ContentObserver while Emma Messages is open so incoming SMS/MMS refresh immediately
                DisposableEffect(repo.hasReadSmsPermission()) {
                    var observer: ContentObserver? = null
                    if (repo.hasReadSmsPermission()) {
                        val obs = object : ContentObserver(Handler(Looper.getMainLooper())) {
                            private var lastTick = 0L
                            override fun onChange(selfChange: Boolean, uri: Uri?) {
                                val now = System.currentTimeMillis()
                                if (now - lastTick < 350L) return
                                lastTick = now
                                refreshNonce.intValue += 1
                            }
                        }
                        if (runCatching {
                                contentResolver.registerContentObserver(Telephony.MmsSms.CONTENT_URI, true, obs)
                                true
                            }.getOrDefault(false)
                        ) {
                            observer = obs
                        }
                    }
                    onDispose {
                        observer?.let { runCatching { contentResolver.unregisterContentObserver(it) } }
                    }
                }

                // Proper Back handling so Android Back returns to Inbox instead of closing Emma Messages!
                BackHandler(enabled = viewMode != MessagesViewMode.INBOX) {
                    when (viewMode) {
                        MessagesViewMode.THREAD_STORAGE -> setViewMode(MessagesViewMode.THREAD)
                        MessagesViewMode.ALL_STORAGE,
                        MessagesViewMode.SETTINGS -> setViewMode(MessagesViewMode.INBOX)
                        MessagesViewMode.THREAD -> {
                            activeThreadId = -1L
                            activeThreadIds = emptyList()
                            setActiveAddresses(emptyList())
                            activeTitle = ""
                            smartReplies = emptyList()
                            draftAttachments.value = emptyList()
                            openThreadId.longValue = -1L
                            openAddresses.value = emptyList()
                            setViewMode(MessagesViewMode.INBOX)
                        }
                        MessagesViewMode.INBOX -> Unit
                    }
                }

                LaunchedEffect(Unit) {
                    repo.changes.collect { refreshNonce.intValue += 1 }
                }

                LaunchedEffect(openThreadId.longValue, openAddresses.value, openDraftBody.value) {
                    if (openThreadId.longValue > 0L) {
                        activeThreadId = openThreadId.longValue
                        activeThreadIds = listOf(openThreadId.longValue)
                        storage.setLastActiveMessagesThreadId(openThreadId.longValue)
                        setViewMode(MessagesViewMode.THREAD)
                        openThreadId.longValue = -1L
                    }
                    if (openAddresses.value.isNotEmpty()) {
                        val incomingAddrs = openAddresses.value
                        setActiveAddresses(incomingAddrs)
                        if (activeThreadId <= 0L) {
                            val tid = repo.getOrCreateThreadId(incomingAddrs)
                            activeThreadId = tid
                            activeThreadIds = listOf(tid)
                            storage.setLastActiveMessagesThreadId(tid)
                        }
                        activeTitle = incomingAddrs.joinToString(", ") {
                            container.commsReader.resolveContactName(it)
                        }
                        setViewMode(MessagesViewMode.THREAD)
                        openAddresses.value = emptyList()
                    }
                    if (openDraftBody.value.isNotBlank()) {
                        updateDraftText(openDraftBody.value)
                        openDraftBody.value = ""
                    }
                }

                // Restore persisted draft whenever active thread changes
                LaunchedEffect(activeDraftKey, viewMode) {
                    if (viewMode == MessagesViewMode.THREAD && activeDraftKey.isNotBlank() && draftText.isBlank()) {
                        val saved = storage.getMessageDraft(activeDraftKey)
                        if (saved.isNotBlank()) draftText = saved
                    }
                }

                LaunchedEffect(nonce) {
                    threads = repo.loadThreads()
                    contacts = container.dialerRepository.loadContacts()
                    msgConfig = storage.getMessagesConfig()
                }

                LaunchedEffect(activeThreadId, activeThreadIds, nonce, viewMode, threads) {
                    if (viewMode == MessagesViewMode.THREAD || viewMode == MessagesViewMode.THREAD_STORAGE) {
                        val ids = activeThreadIds.ifEmpty { listOfNotNull(activeThreadId.takeIf { it > 0L }) }
                        if (ids.isNotEmpty()) {
                            threadMessages = repo.loadMessagesForThreads(ids)
                            ids.forEach { repo.markThreadRead(it) }
                            val match = threads.firstOrNull { t -> t.threadId == activeThreadId || t.relatedThreadIds.any { it in ids } }
                            if (match != null) {
                                if (activeThreadIds.size <= 1 && match.relatedThreadIds.size > 1) {
                                    activeThreadIds = match.relatedThreadIds
                                }
                                if (activeAddresses.isEmpty()) setActiveAddresses(match.addresses)
                                if (activeTitle.isBlank()) activeTitle = match.displayTitle
                            }
                        }
                    } else if (viewMode == MessagesViewMode.ALL_STORAGE) {
                        allStorageMessages = repo.loadMessagesForStorage(null)
                    }
                }

                fun openPartExternally(part: MmsAttachmentPart) {
                    scope.launch {
                        val shareUri = repo.exportPartToShareUri(part)
                        if (shareUri == null) {
                            Toast.makeText(this@EmmaMessagesActivity, "Couldn't open attachment.", Toast.LENGTH_SHORT).show()
                            return@launch
                        }
                        val intent = Intent(Intent.ACTION_VIEW).apply {
                            setDataAndType(shareUri, part.contentType)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        runCatching { startActivity(intent) }.onFailure {
                            val share = Intent(Intent.ACTION_SEND).apply {
                                type = part.contentType
                                putExtra(Intent.EXTRA_STREAM, shareUri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            runCatching { startActivity(Intent.createChooser(share, "Open ${part.fileName}")) }
                        }
                    }
                }

                fun sharePart(part: MmsAttachmentPart) {
                    scope.launch {
                        val shareUri = repo.exportPartToShareUri(part) ?: return@launch
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = part.contentType
                            putExtra(Intent.EXTRA_STREAM, shareUri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        runCatching { startActivity(Intent.createChooser(intent, "Share ${part.fileName}")) }
                    }
                }

                fun savePart(part: MmsAttachmentPart) {
                    scope.launch {
                        val msg = repo.saveAttachmentToDownloads(part).fold(
                            onSuccess = { it },
                            onFailure = { it.message ?: "Save failed." }
                        )
                        Toast.makeText(this@EmmaMessagesActivity, msg, Toast.LENGTH_SHORT).show()
                    }
                }

                when (viewMode) {
                    MessagesViewMode.SETTINGS -> {
                        MessagesSettingsScreen(
                            config = msgConfig,
                            isDefaultSms = isDefaultSms,
                            onUpdateConfig = ::updateMsgConfig,
                            onRequestDefaultSms = {
                                roleLauncher.launch(DefaultRoleHelper.createRequestSmsIntent(this@EmmaMessagesActivity))
                            },
                            onOpenRestrictedHelp = {
                                showRestrictedSmsDialog.value = true
                            },
                            onMarkAllRead = {
                                scope.launch {
                                    threads.filter { it.unreadCount > 0 }.forEach { t ->
                                        t.relatedThreadIds.forEach { repo.markThreadRead(it) }
                                    }
                                    refreshNonce.intValue += 1
                                    Toast.makeText(this@EmmaMessagesActivity, "All conversations marked read.", Toast.LENGTH_SHORT).show()
                                }
                            },
                            onBack = { setViewMode(MessagesViewMode.INBOX) }
                        )
                    }

                    MessagesViewMode.THREAD_STORAGE -> {
                        ConversationStorageScreen(
                            title = "${activeTitle.ifBlank { "Conversation" }} · Storage",
                            messages = threadMessages,
                            linkPreviewEngine = container.linkPreviewEngine,
                            onOpenUrl = { openBrowserUrl = it },
                            onOpenAttachment = ::openPartExternally,
                            onShareAttachment = ::sharePart,
                            onSaveAttachment = ::savePart,
                            onJumpToThread = { setViewMode(MessagesViewMode.THREAD) },
                            onBack = { setViewMode(MessagesViewMode.THREAD) }
                        )
                    }

                    MessagesViewMode.ALL_STORAGE -> {
                        ConversationStorageScreen(
                            title = "All Messages Media & Files",
                            messages = allStorageMessages,
                            linkPreviewEngine = container.linkPreviewEngine,
                            onOpenUrl = { openBrowserUrl = it },
                            onOpenAttachment = ::openPartExternally,
                            onShareAttachment = ::sharePart,
                            onSaveAttachment = ::savePart,
                            onJumpToThread = { tid ->
                                val match = threads.firstOrNull { t -> t.threadId == tid || tid in t.relatedThreadIds }
                                activeThreadId = match?.threadId ?: tid
                                activeThreadIds = match?.relatedThreadIds ?: listOf(tid)
                                setActiveAddresses(match?.addresses.orEmpty())
                                activeTitle = match?.displayTitle.orEmpty()
                                storage.setLastActiveMessagesThreadId(activeThreadId)
                                draftText = storage.getMessageDraft(MessagesStateHelper.threadDraftKey(activeThreadId, activeAddresses))
                                setViewMode(MessagesViewMode.THREAD)
                            },
                            onBack = { setViewMode(MessagesViewMode.INBOX) }
                        )
                    }

                    MessagesViewMode.THREAD -> {
                        MessagesThreadScreen(
                            title = activeTitle.ifBlank {
                                activeAddresses.joinToString(", ") { container.commsReader.resolveContactName(it) }
                                    .ifBlank { "Conversation" }
                            },
                            addresses = activeAddresses,
                            messages = threadMessages,
                            draftText = draftText,
                            draftAttachments = draftAttachments.value,
                            smartReplies = if (msgConfig.smartRepliesEnabled) smartReplies else emptyList(),
                            loadingReplies = loadingReplies,
                            sending = sending,
                            linkPreviewEngine = container.linkPreviewEngine,
                            onDraftChange = ::updateDraftText,
                            onTakePhoto = ::launchCameraCapture,
                            onPickPhotosOrVideos = { multiMediaPicker.launch(arrayOf("image/*", "video/*")) },
                            onPickFiles = { multiMediaPicker.launch(arrayOf("*/*")) },
                            onShareLocation = {
                                scope.launch {
                                    val loc = container.locationProvider.getCurrentLocation(forceFresh = true)
                                    if (loc == null) {
                                        Toast.makeText(
                                            this@EmmaMessagesActivity,
                                            "Enable GPS location permission in Settings to share your pin.",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    } else {
                                        val mapUrl = "https://maps.google.com/?q=${loc.latitude},${loc.longitude}"
                                        updateDraftText(if (draftText.isBlank()) mapUrl else "$draftText\n$mapUrl")
                                    }
                                }
                            },
                            onRemoveAttachment = { id ->
                                draftAttachments.value = draftAttachments.value.filterNot { it.id == id }
                            },
                            onAskEmmaReplies = {
                                if (loadingReplies) return@MessagesThreadScreen
                                loadingReplies = true
                                val lastIncoming = threadMessages.lastOrNull { it.isIncoming }?.body.orEmpty()
                                val senderName = activeTitle
                                val contactKey = activeAddresses.firstOrNull().orEmpty()
                                scope.launch {
                                    val bundle = container.writingStyleClient.generateResponses(
                                        channel = "sms",
                                        incomingMessage = lastIncoming,
                                        currentDraft = draftText,
                                        senderName = senderName,
                                        contactKey = contactKey,
                                        optionCount = 3,
                                        language = storage.getLanguage()
                                    )
                                    smartReplies = bundle.options
                                    loadingReplies = false
                                }
                            },
                            onSend = {
                                val recipients = activeAddresses
                                val body = draftText.trim()
                                val atts = draftAttachments.value
                                if (recipients.isEmpty() || (body.isBlank() && atts.isEmpty())) return@MessagesThreadScreen
                                sending = true
                                scope.launch {
                                    val sendAsGroupMms = recipients.size > 1 && msgConfig.groupMmsEnabled
                                    val res = if (atts.isNotEmpty() || sendAsGroupMms) {
                                        repo.sendMmsWithAttachments(recipients, body.ifBlank { null }, atts)
                                    } else {
                                        repo.sendSmsImmediate(recipients.first(), body)
                                    }
                                    sending = false
                                    res.fold(
                                        onSuccess = { tid ->
                                            if (body.isNotBlank()) {
                                                container.writingHabitLearner.recordOutgoingSample(body)
                                            }
                                            updateDraftText("")
                                            draftAttachments.value = emptyList()
                                            smartReplies = emptyList()
                                            if (tid > 0L) {
                                                activeThreadId = tid
                                                activeThreadIds = (activeThreadIds + tid).distinct()
                                                storage.setLastActiveMessagesThreadId(tid)
                                            }
                                            refreshNonce.intValue += 1
                                        },
                                        onFailure = { e ->
                                            Toast.makeText(
                                                this@EmmaMessagesActivity,
                                                e.message ?: "Failed to send message.",
                                                Toast.LENGTH_LONG
                                            ).show()
                                        }
                                    )
                                }
                            },
                            onOpenUrl = { openBrowserUrl = it },
                            onOpenAttachment = ::openPartExternally,
                            onShareAttachment = ::sharePart,
                            onSaveAttachment = ::savePart,
                            onOpenStorage = { setViewMode(MessagesViewMode.THREAD_STORAGE) },
                            onCallPrimary = {
                                activeAddresses.firstOrNull()?.let { num ->
                                    container.dialerRepository.placeCall(num)
                                }
                            },
                            onDeleteThread = {
                                val ids = activeThreadIds.ifEmpty { listOfNotNull(activeThreadId.takeIf { it > 0L }) }
                                scope.launch {
                                    ids.forEach { repo.deleteThread(it) }
                                    updateDraftText("")
                                    activeThreadId = -1L
                                    activeThreadIds = emptyList()
                                    setActiveAddresses(emptyList())
                                    activeTitle = ""
                                    openThreadId.longValue = -1L
                                    openAddresses.value = emptyList()
                                    setViewMode(MessagesViewMode.INBOX)
                                    refreshNonce.intValue += 1
                                }
                            },
                            onBack = {
                                activeThreadId = -1L
                                activeThreadIds = emptyList()
                                setActiveAddresses(emptyList())
                                activeTitle = ""
                                smartReplies = emptyList()
                                draftAttachments.value = emptyList()
                                openThreadId.longValue = -1L
                                openAddresses.value = emptyList()
                                setViewMode(MessagesViewMode.INBOX)
                            }
                        )
                    }

                    MessagesViewMode.INBOX -> {
                        MessagesInboxScreen(
                            threads = threads,
                            config = msgConfig,
                            activeFilter = inboxFilter,
                            searchQuery = searchQuery,
                            isDefaultSms = isDefaultSms,
                            aiSummary = aiInboxSummary,
                            summarizing = summarizingInbox,
                            onSelectFilter = { inboxFilterName = it.name },
                            onSearchChange = { searchQuery = it },
                            onRequestDefaultSms = {
                                roleLauncher.launch(DefaultRoleHelper.createRequestSmsIntent(this@EmmaMessagesActivity))
                            },
                            onOpenThread = { t ->
                                activeThreadId = t.threadId
                                activeThreadIds = t.relatedThreadIds
                                setActiveAddresses(t.addresses)
                                activeTitle = t.displayTitle
                                storage.setLastActiveMessagesThreadId(t.threadId)
                                draftText = storage.getMessageDraft(MessagesStateHelper.threadDraftKey(t.threadId, t.addresses))
                                smartReplies = emptyList()
                                draftAttachments.value = emptyList()
                                setViewMode(MessagesViewMode.THREAD)
                            },
                            onLongPressThread = { t -> actionSheetThread = t },
                            onOpenSettings = { setViewMode(MessagesViewMode.SETTINGS) },
                            onOpenAllStorage = { setViewMode(MessagesViewMode.ALL_STORAGE) },
                            onNewMessage = { showNewComposeDialog = true },
                            onSummarizeUnread = {
                                if (summarizingInbox) return@MessagesInboxScreen
                                summarizingInbox = true
                                scope.launch {
                                    val unreadOrRecent = threads.filter { it.unreadCount > 0 }.ifEmpty { threads.take(8) }
                                    val digest = unreadOrRecent.joinToString("\n") {
                                        "- ${it.displayTitle} (${it.unreadCount} unread): ${it.snippet}"
                                    }
                                    val summary = container.chatClient.completeStateless(
                                        systemPrompt = "You are Olvie, Wannlabs' SMS assistant. Summarize these recent/unread texts concisely in 2-4 bullet points.",
                                        userPrompt = digest.ifBlank { "No recent texts." },
                                        model = storage.getSelectedModel()
                                    ).getOrElse { "Unable to summarize right now: ${it.message}" }
                                    aiInboxSummary = summary
                                    summarizingInbox = false
                                }
                            },
                            onDismissSummary = { aiInboxSummary = null },
                            onOpenPhone = {
                                runCatching { startActivity(Intent(this@EmmaMessagesActivity, EmmaDialerActivity::class.java)) }
                            },
                            onOpenEmma = {
                                runCatching { startActivity(Intent(this@EmmaMessagesActivity, MainActivity::class.java)) }
                            }
                        )

                        actionSheetThread?.let { target ->
                            val isPinned = target.threadId in msgConfig.pinnedThreadIds
                            val isMuted = target.threadId in msgConfig.mutedThreadIds
                            val isArchived = target.threadId in msgConfig.archivedThreadIds
                            ThreadActionDialog(
                                thread = target,
                                isPinned = isPinned,
                                isMuted = isMuted,
                                isArchived = isArchived,
                                onTogglePin = {
                                    val next = if (isPinned) msgConfig.pinnedThreadIds - target.threadId else (msgConfig.pinnedThreadIds + target.threadId).distinct()
                                    updateMsgConfig(msgConfig.copy(pinnedThreadIds = next))
                                    actionSheetThread = null
                                },
                                onToggleMute = {
                                    val next = if (isMuted) msgConfig.mutedThreadIds - target.threadId else (msgConfig.mutedThreadIds + target.threadId).distinct()
                                    updateMsgConfig(msgConfig.copy(mutedThreadIds = next))
                                    actionSheetThread = null
                                },
                                onToggleArchive = {
                                    val next = if (isArchived) msgConfig.archivedThreadIds - target.threadId else (msgConfig.archivedThreadIds + target.threadId).distinct()
                                    updateMsgConfig(msgConfig.copy(archivedThreadIds = next))
                                    actionSheetThread = null
                                },
                                onMarkRead = {
                                    scope.launch {
                                        target.relatedThreadIds.forEach { repo.markThreadRead(it) }
                                        refreshNonce.intValue += 1
                                    }
                                    actionSheetThread = null
                                },
                                onBlock = {
                                    val addr = target.addresses.firstOrNull().orEmpty()
                                    if (addr.isNotBlank()) {
                                        updateMsgConfig(
                                            msgConfig.copy(
                                                blockedAddresses = (msgConfig.blockedAddresses + addr).distinct(),
                                                archivedThreadIds = (msgConfig.archivedThreadIds + target.threadId).distinct()
                                            )
                                        )
                                        Toast.makeText(this@EmmaMessagesActivity, "Blocked $addr", Toast.LENGTH_SHORT).show()
                                    }
                                    actionSheetThread = null
                                },
                                onDelete = {
                                    scope.launch {
                                        target.relatedThreadIds.forEach { repo.deleteThread(it) }
                                        refreshNonce.intValue += 1
                                    }
                                    actionSheetThread = null
                                },
                                onDismiss = { actionSheetThread = null }
                            )
                        }

                        if (showNewComposeDialog) {
                            NewMessageRecipientDialog(
                                contacts = contacts,
                                onStartConversation = { recipients ->
                                    showNewComposeDialog = false
                                    setActiveAddresses(recipients)
                                    val tid = repo.getOrCreateThreadId(recipients)
                                    activeThreadId = tid
                                    activeThreadIds = listOf(tid)
                                    storage.setLastActiveMessagesThreadId(tid)
                                    activeTitle = recipients.joinToString(", ") {
                                        container.commsReader.resolveContactName(it)
                                    }
                                    draftText = storage.getMessageDraft(MessagesStateHelper.threadDraftKey(tid, recipients))
                                    setViewMode(MessagesViewMode.THREAD)
                                },
                                onDismiss = { showNewComposeDialog = false }
                            )
                        }
                    }
                }

                openBrowserUrl?.let { targetUrl ->
                    SecureBrowserDialog(
                        title = LinkPreviewEngine.extractDomain(targetUrl),
                        initialUrl = targetUrl,
                        secureBrowserEnabled = storage.isSecureBrowserEnabled(),
                        antiFingerprinting = storage.isSecureBrowserAntiFingerprint(),
                        blockTrackers = storage.isSecureBrowserBlockTrackers(),
                        trustedDomains = storage.getSecureBrowserTrustedDomains(),
                        onDismiss = { openBrowserUrl = null }
                    )
                }

                if (showRestrictedSmsDialog.value && !isDefaultSms) {
                    val provenance = remember { RestrictedSettingsHelper.inspectProvenance(this@EmmaMessagesActivity) }
                    RestrictedSettingsDialog(
                        capability = RestrictedCapability.DEFAULT_SMS,
                        isGrapheneOs = provenance.isGrapheneOrHardenedOs,
                        onOpenAppInfo = { RestrictedSettingsHelper.openAppInfo(this@EmmaMessagesActivity) },
                        onOpenDefaultApps = { RestrictedSettingsHelper.openDefaultAppsSettings(this@EmmaMessagesActivity) },
                        onRetry = {
                            showRestrictedSmsDialog.value = false
                            roleLauncher.launch(DefaultRoleHelper.createRequestSmsIntent(this@EmmaMessagesActivity))
                        },
                        onDismiss = { showRestrictedSmsDialog.value = false }
                    )
                }
            }
        }
    }

    private fun launchCameraCapture() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            permLauncher.launch(arrayOf(Manifest.permission.CAMERA))
            return
        }
        val dir = File(cacheDir, "camera").apply { mkdirs() }
        val photo = File(dir, "mms_cam_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", photo)
        pendingCameraUri = uri
        cameraLauncher.launch(uri)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        consumeIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        EmmaApp.isAppInForeground = true
        EmmaApp.startBackgroundServiceIfNeeded(this)
        refreshNonce.intValue += 1
    }

    override fun onPause() {
        EmmaApp.isAppInForeground = false
        super.onPause()
    }

    private fun consumeIntent(intent: Intent?) {
        if (intent == null) return
        val extraTid = intent.getLongExtra(EXTRA_THREAD_ID, -1L)
        if (extraTid > 0L) openThreadId.longValue = extraTid

        val extraAddr = intent.getStringExtra(EXTRA_ADDRESS)
        if (!extraAddr.isNullOrBlank()) {
            openAddresses.value = listOf(extraAddr.trim())
        }

        val uriRecipients = MmsPduCodec.extractRecipientsFromUri(intent.data?.toString())
        if (uriRecipients.isNotEmpty()) {
            openAddresses.value = uriRecipients
        }

        val body = intent.getStringExtra("sms_body")
            ?: intent.getStringExtra(Intent.EXTRA_TEXT)
        if (!body.isNullOrBlank()) {
            openDraftBody.value = body
        }
    }

    companion object {
        const val EXTRA_THREAD_ID = "extra_thread_id"
        const val EXTRA_ADDRESS = "extra_address"
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessagesInboxScreen(
    threads: List<SmsThreadSummary>,
    config: MessagesConfig,
    activeFilter: InboxFilter,
    searchQuery: String,
    isDefaultSms: Boolean,
    aiSummary: String?,
    summarizing: Boolean,
    onSelectFilter: (InboxFilter) -> Unit,
    onSearchChange: (String) -> Unit,
    onRequestDefaultSms: () -> Unit,
    onOpenThread: (SmsThreadSummary) -> Unit,
    onLongPressThread: (SmsThreadSummary) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAllStorage: () -> Unit,
    onNewMessage: () -> Unit,
    onSummarizeUnread: () -> Unit,
    onDismissSummary: () -> Unit,
    onOpenPhone: () -> Unit,
    onOpenEmma: () -> Unit
) {
    val timeFmt = remember { SimpleDateFormat("MMM d", Locale.US) }
    val filtered = remember(threads, searchQuery, activeFilter, config.pinnedThreadIds, config.archivedThreadIds, config.blockedAddresses) {
        val visible = threads.filter { t ->
            val archived = t.threadId in config.archivedThreadIds
            val blocked = t.addresses.isNotEmpty() && t.addresses.all { MessagesStateHelper.isAddressBlocked(it, config.blockedAddresses) }
            when (activeFilter) {
                InboxFilter.ARCHIVED -> archived
                InboxFilter.UNREAD -> !archived && !blocked && t.unreadCount > 0
                InboxFilter.GROUPS -> !archived && !blocked && t.isGroup
                InboxFilter.ALL -> !archived && !blocked
            }
        }
        val searched = if (searchQuery.isBlank()) visible else visible.filter {
            it.displayTitle.contains(searchQuery, ignoreCase = true) ||
                it.snippet.contains(searchQuery, ignoreCase = true) ||
                it.addresses.any { a -> a.contains(searchQuery, ignoreCase = true) }
        }
        searched.sortedWith(
            compareByDescending<SmsThreadSummary> { it.threadId in config.pinnedThreadIds }
                .thenByDescending { it.timestampMs }
        )
    }

    Scaffold(
        containerColor = EmmaColors.Background,
        floatingActionButton = {
            FloatingActionButton(
                onClick = onNewMessage,
                containerColor = EmmaColors.Orange,
                contentColor = EmmaColors.OnAccent,
                modifier = Modifier.navigationBarsPadding()
            ) {
                Icon(Icons.Rounded.Edit, "New Message")
            }
        }
    ) { inner ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner)
                .padding(horizontal = 14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Olvie Messages",
                        color = EmmaColors.TextPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1
                    )
                    Text(
                        text = if (isDefaultSms) "SMS & Rich MMS · Active" else "Tap banner below to set default SMS",
                        color = if (isDefaultSms) EmmaColors.Teal else EmmaColors.TextSecondary,
                        fontSize = 11.sp,
                        maxLines = 1
                    )
                }
                IconButton(onClick = onOpenAllStorage) {
                    Icon(Icons.Rounded.Folder, "Media & Files", tint = EmmaColors.Amber)
                }
                IconButton(onClick = onSummarizeUnread) {
                    Icon(Icons.Rounded.AutoAwesome, "Summarize Unread", tint = EmmaColors.Amber)
                }
                IconButton(onClick = onOpenPhone) {
                    Icon(Icons.Rounded.Call, "Olvie Phone", tint = EmmaColors.Teal)
                }
                IconButton(onClick = onOpenSettings) {
                    Icon(Icons.Rounded.Settings, "Messages Settings", tint = EmmaColors.TextPrimary)
                }
            }

            if (!isDefaultSms) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = EmmaColors.Orange.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, EmmaColors.Orange.copy(alpha = 0.5f)),
                    onClick = onRequestDefaultSms,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                ) {
                    Text(
                        text = "Tap to set Olvie Messages as Default SMS/MMS for background delivery →",
                        color = EmmaColors.Amber,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                    )
                }
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text("Search messages & people…", color = EmmaColors.TextSecondary, fontSize = 14.sp) },
                leadingIcon = { Icon(Icons.Rounded.Search, null, tint = EmmaColors.TextSecondary) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchChange("") }) {
                            Icon(Icons.Rounded.Close, "Clear", tint = EmmaColors.TextSecondary)
                        }
                    }
                },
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
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(10.dp))

            // Centered Filter Pills (All / Unread / Groups / Archived)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                InboxFilter.entries.forEach { f ->
                    val selected = activeFilter == f
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (selected) EmmaColors.Orange.copy(alpha = 0.22f) else EmmaColors.Surface,
                        border = BorderStroke(1.dp, if (selected) EmmaColors.Orange else EmmaColors.BorderSubtle),
                        onClick = { onSelectFilter(f) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp, horizontal = 4.dp)
                        ) {
                            Text(
                                text = f.label,
                                color = if (selected) EmmaColors.Amber else EmmaColors.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            if (summarizing || !aiSummary.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = EmmaColors.SurfaceElevated,
                    border = BorderStroke(1.dp, EmmaColors.Amber.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.AutoAwesome, null, tint = EmmaColors.Amber, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Olvie Inbox Summary", color = EmmaColors.Amber, fontWeight = FontWeight.Bold, fontSize = 12.5.sp, modifier = Modifier.weight(1f))
                            if (!summarizing) {
                                IconButton(onClick = onDismissSummary, modifier = Modifier.size(24.dp)) {
                                    Icon(Icons.Rounded.Close, "Close", tint = EmmaColors.TextSecondary, modifier = Modifier.size(15.dp))
                                }
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = if (summarizing) "Reading your latest texts…" else aiSummary.orEmpty(),
                            color = EmmaColors.TextPrimary,
                            fontSize = 12.5.sp,
                            lineHeight = 18.sp
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            LazyColumn(
                contentPadding = PaddingValues(bottom = 84.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                if (filtered.isEmpty()) {
                    item {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp, horizontal = 16.dp)
                        ) {
                            Text(
                                text = when (activeFilter) {
                                    InboxFilter.UNREAD -> "All caught up — no unread messages."
                                    InboxFilter.GROUPS -> "No group MMS threads yet."
                                    InboxFilter.ARCHIVED -> "No archived conversations."
                                    InboxFilter.ALL -> "No SMS/MMS threads found yet. Tap the compose button to start a new message."
                                },
                                color = EmmaColors.TextSecondary,
                                fontSize = 13.5.sp,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                } else {
                    items(filtered, key = { it.threadId }) { t ->
                        val isPinned = t.threadId in config.pinnedThreadIds
                        val isMuted = t.threadId in config.mutedThreadIds
                        val savedDraft = config.draftsByThreadKey[MessagesStateHelper.threadDraftKey(t.threadId, t.addresses)].orEmpty()

                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (t.unreadCount > 0) EmmaColors.SurfaceElevated else EmmaColors.Surface,
                            border = BorderStroke(
                                1.dp,
                                when {
                                    t.unreadCount > 0 -> EmmaColors.Orange.copy(alpha = 0.45f)
                                    isPinned -> EmmaColors.Teal.copy(alpha = 0.35f)
                                    else -> EmmaColors.BorderSubtle
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .combinedClickable(
                                    onClick = { onOpenThread(t) },
                                    onLongClick = { onLongPressThread(t) }
                                )
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(if (t.isGroup) EmmaColors.Teal.copy(alpha = 0.2f) else EmmaColors.Orange.copy(alpha = 0.2f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (t.isGroup) {
                                        Icon(Icons.Rounded.Group, null, tint = EmmaColors.Teal, modifier = Modifier.size(22.dp))
                                    } else {
                                        Text(
                                            text = t.displayTitle.firstOrNull()?.uppercase() ?: "?",
                                            color = EmmaColors.Amber,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 16.sp
                                        )
                                    }
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (isPinned) {
                                            Icon(Icons.Rounded.PushPin, null, tint = EmmaColors.Teal, modifier = Modifier.size(13.dp))
                                            Spacer(Modifier.width(4.dp))
                                        }
                                        Text(
                                            text = t.displayTitle,
                                            color = EmmaColors.TextPrimary,
                                            fontWeight = if (t.unreadCount > 0) FontWeight.ExtraBold else FontWeight.SemiBold,
                                            fontSize = 15.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (isMuted) {
                                            Icon(Icons.Rounded.NotificationsOff, null, tint = EmmaColors.TextSecondary, modifier = Modifier.size(13.dp))
                                            Spacer(Modifier.width(4.dp))
                                        }
                                        Text(
                                            text = timeFmt.format(Date(t.timestampMs)),
                                            color = EmmaColors.TextSecondary,
                                            fontSize = 11.sp
                                        )
                                    }
                                    Spacer(Modifier.height(2.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = if (savedDraft.isNotBlank()) "Draft: $savedDraft" else t.snippet,
                                            color = when {
                                                savedDraft.isNotBlank() -> EmmaColors.Amber
                                                t.unreadCount > 0 -> EmmaColors.TextPrimary
                                                else -> EmmaColors.TextSecondary
                                            },
                                            fontSize = 13.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (t.unreadCount > 0) {
                                            Spacer(Modifier.width(6.dp))
                                            Box(
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .background(EmmaColors.Orange)
                                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                                            ) {
                                                Text(
                                                    text = t.unreadCount.toString(),
                                                    color = EmmaColors.OnAccent,
                                                    fontSize = 10.5.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                    if (config.spamFilterEnabled && t.suspiciousWarning) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.padding(top = 3.dp)
                                        ) {
                                            Icon(Icons.Rounded.Warning, null, tint = EmmaColors.Danger, modifier = Modifier.size(13.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Possible phishing / scam link", color = EmmaColors.Danger, fontSize = 11.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ThreadActionDialog(
    thread: SmsThreadSummary,
    isPinned: Boolean,
    isMuted: Boolean,
    isArchived: Boolean,
    onTogglePin: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleArchive: () -> Unit,
    onMarkRead: () -> Unit,
    onBlock: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = EmmaColors.Surface,
        title = { Text(thread.displayTitle, color = EmmaColors.TextPrimary, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ThreadActionRow(Icons.Rounded.PushPin, if (isPinned) "Unpin conversation" else "Pin to top", onTogglePin)
                ThreadActionRow(Icons.Rounded.NotificationsOff, if (isMuted) "Unmute notifications" else "Mute notifications", onToggleMute)
                ThreadActionRow(Icons.Rounded.Archive, if (isArchived) "Unarchive" else "Archive conversation", onToggleArchive)
                ThreadActionRow(Icons.Rounded.MarkChatRead, "Mark as read", onMarkRead)
                ThreadActionRow(Icons.Rounded.Block, "Block sender", onBlock, danger = true)
                ThreadActionRow(Icons.Rounded.DeleteOutline, "Delete conversation", onDelete, danger = true)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = EmmaColors.TextSecondary)
            }
        }
    )
}

@Composable
private fun ThreadActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    danger: Boolean = false
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = EmmaColors.SurfaceElevated,
        onClick = onClick,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp)
        ) {
            Icon(icon, null, tint = if (danger) EmmaColors.Danger else EmmaColors.Amber, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Text(label, color = if (danger) EmmaColors.Danger else EmmaColors.TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NewMessageRecipientDialog(
    contacts: List<DialerContact>,
    onStartConversation: (List<String>) -> Unit,
    onDismiss: () -> Unit
) {
    var input by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<List<String>>(emptyList()) }

    val matching = remember(input, contacts) {
        if (input.isBlank()) contacts.take(6)
        else contacts.filter {
            it.displayName.contains(input, ignoreCase = true) ||
                it.phoneNumber.contains(input, ignoreCase = true)
        }.take(6)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = EmmaColors.Surface,
        title = { Text("New SMS / Group MMS", color = EmmaColors.TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (selected.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        selected.forEach { num ->
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = EmmaColors.Orange.copy(alpha = 0.2f),
                                onClick = { selected = selected - num }
                            ) {
                                Text("$num ✕", color = EmmaColors.Amber, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp))
                            }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        placeholder = { Text("Name or phone number…", fontSize = 13.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = {
                        val trimmed = input.trim()
                        if (trimmed.any { it.isDigit() }) {
                            selected = (selected + trimmed).distinct()
                            input = ""
                        }
                    }) {
                        Icon(Icons.Rounded.Add, "Add number", tint = EmmaColors.Amber)
                    }
                }
                matching.forEach { c ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = EmmaColors.SurfaceElevated,
                        onClick = {
                            selected = (selected + c.phoneNumber).distinct()
                            input = ""
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
                            Text(c.displayName, color = EmmaColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text(c.phoneNumber, color = EmmaColors.TextSecondary, fontSize = 11.5.sp)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val finalList = (selected + listOfNotNull(input.trim().takeIf { it.any(Char::isDigit) })).distinct()
                    if (finalList.isNotEmpty()) onStartConversation(finalList)
                },
                colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Orange, contentColor = EmmaColors.OnAccent)
            ) {
                Text(if (selected.size > 1) "Start Group MMS" else "Start Chat", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = EmmaColors.TextSecondary)
            }
        }
    )
}
