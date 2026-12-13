package com.wannlabs.emma.ui

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.wannlabs.emma.accessibility.EmmaAccessibilityService
import com.wannlabs.emma.actions.ActionProtocol
import com.wannlabs.emma.api.ParsedPairingQr
import com.wannlabs.emma.api.RemoteChatEvent
import com.wannlabs.emma.api.StreamEvent
import com.wannlabs.emma.assistant.ScreenContextHolder
import com.wannlabs.emma.background.EmmaBackgroundService
import com.wannlabs.emma.comms.EmmaNotificationListenerService
import com.wannlabs.emma.core.AccountSnapshot
import com.wannlabs.emma.core.ActionExecutionBadge
import com.wannlabs.emma.core.ActionOrigin
import com.wannlabs.emma.core.AppContainer
import com.wannlabs.emma.core.AttachmentRef
import com.wannlabs.emma.core.AuthResult
import com.wannlabs.emma.core.AuthUser
import com.wannlabs.emma.core.CallScreeningMode
import com.wannlabs.emma.core.ChatMessage
import com.wannlabs.emma.core.ContactAutoReplyRule
import com.wannlabs.emma.core.ConversationSummary
import com.wannlabs.emma.core.EmmaApp
import com.wannlabs.emma.core.EmmaSearchMode
import com.wannlabs.emma.core.MessageRole
import com.wannlabs.emma.core.PendingAction
import com.wannlabs.emma.core.ScheduledBackgroundTask
import com.wannlabs.emma.core.ScreenContext
import com.wannlabs.emma.core.SecureBrowserPolicy
import com.wannlabs.emma.core.UiAgentState
import com.wannlabs.emma.core.VoiceEnginePreference
import com.wannlabs.emma.core.VoicePhase
import com.wannlabs.emma.core.WebSearchEngine
import com.wannlabs.emma.core.WritingHabitProfileLocal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class EmmaUiState(
    val signedIn: Boolean = false,
    val user: AuthUser? = null,
    val authLoading: Boolean = false,
    val authError: String? = null,
    val mfaFactorId: String? = null,
    val mfaTempToken: String? = null,
    val otpSentToEmail: String? = null,

    val account: AccountSnapshot = AccountSnapshot(),
    val conversations: List<ConversationSummary> = emptyList(),
    val activeConversationId: String? = null,
    val messages: List<ChatMessage> = emptyList(),
    val isSending: Boolean = false,
    val pendingAction: PendingAction? = null,
    val draftAttachments: List<AttachmentRef> = emptyList(),
    val uploadingAttachment: Boolean = false,
    val selectedModel: String = "wannlabs",

    val language: String = "en",
    val voiceEngine: VoiceEnginePreference = VoiceEnginePreference.WANNLABS_CLOUD,
    val autoRunSafeActions: Boolean = true,
    val speakOverlayReplies: Boolean = true,
    val backgroundModeEnabled: Boolean = true,
    val shareLocationEnabled: Boolean = true,
    val backgroundServiceRunning: Boolean = false,
    val notificationListenerConnected: Boolean = false,
    val scheduledTasks: List<ScheduledBackgroundTask> = emptyList(),
    val writingProfile: WritingHabitProfileLocal = WritingHabitProfileLocal(),
    val writingHabitSummary: String = "Learning your style automatically as you type",

    val liveVoiceActive: Boolean = false,
    val liveVoiceContinuous: Boolean = true,
    val liveCaption: String = "",
    val lastEmmaSpokenText: String = "",

    val screenContext: ScreenContext? = null,
    val includeScreenContext: Boolean = false,
    val accessibilityConnected: Boolean = false,
    val uiAgent: UiAgentState = UiAgentState(),
    val remoteModeEnabled: Boolean = false,
    val remotePaired: Boolean = false,
    val remoteDesktopUrl: String = "",
    val remoteDesktopName: String = "Olvie Desktop",
    val remoteConnecting: Boolean = false,
    val remoteScanning: Boolean = false,
    val discoveredDesktopName: String? = null,
    val discoveredDesktopUrl: String? = null,
    val remoteError: String? = null,
    val secureBrowserEnabled: Boolean = true,
    val secureBrowserAntiFingerprint: Boolean = true,
    val secureBrowserBlockTrackers: Boolean = true,
    val secureBrowserTrustedDomains: List<String> = emptyList(),
    val callScreeningMode: CallScreeningMode = CallScreeningMode.SPAM_ONLY,
    val defaultSearchMode: EmmaSearchMode = EmmaSearchMode.EMMA_AI,
    val webSearchEngine: WebSearchEngine = WebSearchEngine.DUCKDUCKGO,
    val toastMessage: String? = null
)

class EmmaViewModel(
    private val appContext: Context,
    private val container: AppContainer
) : ViewModel() {

    private val auth = container.authRepository
    private val storage = container.storage
    private val chat = container.chatClient
    private val voice = container.voiceController
    private val remoteDesktop = container.remoteDesktopClient
    private val phoneExecutor = container.phoneActionExecutor
    private val locationProvider = container.locationProvider
    private val uiAgent = container.uiAgentController
    private val bgTasks = container.backgroundTaskManager
    private val writingLearner = container.writingHabitLearner
    private val writingClient = container.writingStyleClient
    private var remoteScanJob: Job? = null

    private val _state = MutableStateFlow(
        EmmaUiState(
            signedIn = auth.isSignedIn(),
            user = auth.currentUser(),
            activeConversationId = storage.getActiveConversationId(),
            selectedModel = storage.getSelectedModel() ?: "wannlabs",
            language = storage.getLanguage(),
            voiceEngine = storage.getVoiceEngine(),
            autoRunSafeActions = storage.isAutoRunSafeActions(),
            speakOverlayReplies = storage.isSpeakRepliesInOverlay(),
            backgroundModeEnabled = storage.isBackgroundModeEnabled(),
            shareLocationEnabled = storage.isShareLocationEnabled(),
            remoteModeEnabled = storage.isRemoteModeEnabled() && !storage.getRemoteDesktopToken().isNullOrBlank(),
            remotePaired = !storage.getRemoteDesktopToken().isNullOrBlank(),
            remoteDesktopUrl = storage.getRemoteDesktopUrl().orEmpty(),
            remoteDesktopName = storage.getRemoteDesktopName(),
            secureBrowserEnabled = storage.isSecureBrowserEnabled(),
            secureBrowserAntiFingerprint = storage.isSecureBrowserAntiFingerprint(),
            secureBrowserBlockTrackers = storage.isSecureBrowserBlockTrackers(),
            secureBrowserTrustedDomains = storage.getSecureBrowserTrustedDomains(),
            callScreeningMode = storage.getCallScreeningMode(),
            defaultSearchMode = storage.getDefaultSearchMode(),
            webSearchEngine = storage.getWebSearchEngine()
        )
    )
    val state: StateFlow<EmmaUiState> = _state.asStateFlow()

    val voicePhase: StateFlow<VoicePhase> = voice.phase
    val voiceAmplitude: StateFlow<Float> = voice.amplitude
    val partialTranscript: StateFlow<String> = voice.partialTranscript

    init {
        viewModelScope.launch {
            EmmaAccessibilityService.connected.collect { ok ->
                _state.update { it.copy(accessibilityConnected = ok) }
            }
        }
        viewModelScope.launch {
            EmmaNotificationListenerService.connected.collect { ok ->
                _state.update { it.copy(notificationListenerConnected = ok) }
            }
        }
        viewModelScope.launch {
            EmmaBackgroundService.running.collect { ok ->
                _state.update { it.copy(backgroundServiceRunning = ok) }
            }
        }
        viewModelScope.launch {
            bgTasks.tasks.collect { tasks ->
                _state.update { it.copy(scheduledTasks = tasks) }
            }
        }
        viewModelScope.launch {
            writingLearner.profile.collect { profile ->
                _state.update {
                    it.copy(
                        writingProfile = profile,
                        writingHabitSummary = writingLearner.describeHabits(profile)
                    )
                }
            }
        }
        viewModelScope.launch {
            ScreenContextHolder.screenContext.collect { ctx ->
                _state.update {
                    it.copy(
                        screenContext = ctx,
                        includeScreenContext = ctx?.hasContent() == true
                    )
                }
            }
        }
        viewModelScope.launch {
            uiAgent.state.collect { ag ->
                _state.update {
                    it.copy(
                        uiAgent = ag,
                        pendingAction = ag.awaitingConfirmation ?: it.pendingAction
                    )
                }
            }
        }
        if (_state.value.signedIn) {
            bootstrapSignedInSession()
        }
    }

    fun getAuthHeaderToken(): String? = storage.getAccessToken()
    fun rawAttachmentUrl(ref: String): String = chat.rawAttachmentUrl(ref)

    fun clearToast() = _state.update { it.copy(toastMessage = null) }
    private fun showToast(msg: String) = _state.update { it.copy(toastMessage = msg) }

    // --- Authentication ---

    fun signInWithPassword(email: String, password: String) {
        viewModelScope.launch {
            _state.update { it.copy(authLoading = true, authError = null) }
            when (val res = auth.signInWithPassword(email, password)) {
                is AuthResult.Success -> {
                    _state.update {
                        it.copy(
                            signedIn = true,
                            user = res.user,
                            authLoading = false,
                            mfaFactorId = null,
                            mfaTempToken = null
                        )
                    }
                    bootstrapSignedInSession()
                }
                is AuthResult.NeedsMfa -> {
                    _state.update {
                        it.copy(
                            authLoading = false,
                            mfaFactorId = res.factorId,
                            mfaTempToken = res.accessToken
                        )
                    }
                }
                is AuthResult.Failure -> {
                    _state.update { it.copy(authLoading = false, authError = res.message) }
                }
            }
        }
    }

    fun verifyMfa(code: String) {
        val factorId = _state.value.mfaFactorId ?: return
        val tempToken = _state.value.mfaTempToken
        viewModelScope.launch {
            _state.update { it.copy(authLoading = true, authError = null) }
            when (val res = auth.verifyMfaTotp(factorId, code, tempToken)) {
                is AuthResult.Success -> {
                    _state.update {
                        it.copy(
                            signedIn = true,
                            user = res.user,
                            authLoading = false,
                            mfaFactorId = null,
                            mfaTempToken = null
                        )
                    }
                    bootstrapSignedInSession()
                }
                is AuthResult.Failure -> {
                    _state.update { it.copy(authLoading = false, authError = res.message) }
                }
                is AuthResult.NeedsMfa -> {
                    _state.update { it.copy(authLoading = false, authError = "Please enter the 6-digit code.") }
                }
            }
        }
    }

    fun sendEmailOtp(email: String) {
        viewModelScope.launch {
            _state.update { it.copy(authLoading = true, authError = null) }
            auth.sendEmailOtp(email).fold(
                onSuccess = {
                    _state.update { it.copy(authLoading = false, otpSentToEmail = email.trim()) }
                    showToast("Login code sent to ${email.trim()}")
                },
                onFailure = { e ->
                    _state.update { it.copy(authLoading = false, authError = e.message) }
                }
            )
        }
    }

    fun verifyEmailOtp(email: String, code: String) {
        viewModelScope.launch {
            _state.update { it.copy(authLoading = true, authError = null) }
            when (val res = auth.verifyEmailOtp(email, code)) {
                is AuthResult.Success -> {
                    _state.update {
                        it.copy(
                            signedIn = true,
                            user = res.user,
                            authLoading = false,
                            otpSentToEmail = null
                        )
                    }
                    bootstrapSignedInSession()
                }
                is AuthResult.Failure -> {
                    _state.update { it.copy(authLoading = false, authError = res.message) }
                }
                is AuthResult.NeedsMfa -> {
                    _state.update { it.copy(authLoading = false, mfaFactorId = res.factorId, mfaTempToken = res.accessToken) }
                }
            }
        }
    }

    fun signUpWithPassword(email: String, password: String) {
        viewModelScope.launch {
            _state.update { it.copy(authLoading = true, authError = null) }
            when (val res = auth.signUpWithPassword(email, password)) {
                is AuthResult.Success -> {
                    _state.update {
                        it.copy(
                            signedIn = true,
                            user = res.user,
                            authLoading = false
                        )
                    }
                    bootstrapSignedInSession()
                }
                is AuthResult.Failure -> {
                    _state.update { it.copy(authLoading = false, authError = res.message) }
                }
                is AuthResult.NeedsMfa -> {
                    _state.update { it.copy(authLoading = false, mfaFactorId = res.factorId, mfaTempToken = res.accessToken) }
                }
            }
        }
    }

    fun completeOAuthCallback(uriString: String) {
        viewModelScope.launch {
            _state.update { it.copy(authLoading = true, authError = null) }
            when (val res = auth.completeOAuthCallback(uriString)) {
                is AuthResult.Success -> {
                    _state.update {
                        it.copy(
                            signedIn = true,
                            user = res.user,
                            authLoading = false,
                            mfaFactorId = null,
                            mfaTempToken = null,
                            otpSentToEmail = null
                        )
                    }
                    showToast("Signed in with Google as ${res.user.email}")
                    bootstrapSignedInSession()
                }
                is AuthResult.Failure -> {
                    _state.update { it.copy(authLoading = false, authError = res.message) }
                }
                is AuthResult.NeedsMfa -> {
                    _state.update { it.copy(authLoading = false, mfaFactorId = res.factorId, mfaTempToken = res.accessToken) }
                }
            }
        }
    }

    fun resetAuthStep() = _state.update {
        it.copy(mfaFactorId = null, mfaTempToken = null, otpSentToEmail = null, authError = null)
    }

    fun signOut() {
        viewModelScope.launch {
            stopStreaming()
            voice.stopListening()
            voice.stopSpeaking()
            uiAgent.stopTask()
            val keepLocalOsService = storage.getTaskbarConfig().enabled ||
                (storage.getControlCenterConfig().enabled && storage.getControlCenterConfig().edgeSwipeEnabled) ||
                storage.getLockScreenConfig().enabled
            if (keepLocalOsService) {
                EmmaBackgroundService.ensureRunning(appContext, "Offline phone mode · Olvie Keyboard & OS active")
            } else {
                EmmaBackgroundService.stop(appContext)
            }
            auth.signOut()
            _state.update {
                EmmaUiState(
                    signedIn = false,
                    language = it.language,
                    voiceEngine = it.voiceEngine,
                    autoRunSafeActions = it.autoRunSafeActions,
                    speakOverlayReplies = it.speakOverlayReplies,
                    backgroundModeEnabled = it.backgroundModeEnabled,
                    accessibilityConnected = it.accessibilityConnected,
                    notificationListenerConnected = it.notificationListenerConnected
                )
            }
        }
    }

    // --- Conversations & Account ---

    fun bootstrapSignedInSession() {
        if (storage.isBackgroundModeEnabled()) {
            EmmaBackgroundService.ensureRunning(appContext)
        }
        viewModelScope.launch {
            container.voiceClient.warmUp()
            chat.getAccountSnapshot().onSuccess { snap ->
                _state.update { it.copy(account = snap) }
            }
            refreshConversations()
            if (!_state.value.remotePaired) {
                scanForDesktopEmma()
            }
        }
    }

    fun refreshConversations() {
        viewModelScope.launch {
            chat.listConversations().onSuccess { list ->
                _state.update { it.copy(conversations = list) }
                val activeId = _state.value.activeConversationId
                if (activeId != null && list.any { it.id == activeId }) {
                    loadConversation(activeId)
                } else if (list.isNotEmpty() && _state.value.messages.isEmpty()) {
                    loadConversation(list.first().id)
                }
            }
        }
    }

    fun loadConversation(convId: String) {
        viewModelScope.launch {
            storage.setActiveConversationId(convId)
            _state.update { it.copy(activeConversationId = convId, pendingAction = null) }
            chat.getMessages(convId).onSuccess { msgs ->
                val cleaned = msgs.map { m ->
                    if (m.role == MessageRole.USER) {
                        m.copy(content = ActionProtocol.stripContextHeader(m.content))
                    } else {
                        m.copy(content = ActionProtocol.parseReply(m.content).visibleText)
                    }
                }
                _state.update { it.copy(messages = cleaned) }
            }
        }
    }

    fun startNewConversation() {
        stopStreaming()
        storage.setActiveConversationId(null)
        _state.update {
            it.copy(
                activeConversationId = null,
                messages = emptyList(),
                pendingAction = null,
                draftAttachments = emptyList()
            )
        }
    }

    fun deleteConversation(convId: String) {
        viewModelScope.launch {
            chat.deleteConversation(convId).onSuccess {
                val remaining = _state.value.conversations.filterNot { it.id == convId }
                _state.update { it.copy(conversations = remaining) }
                if (_state.value.activeConversationId == convId) {
                    startNewConversation()
                }
            }
        }
    }

    // --- Attachments & Share ---

    fun attachUri(uri: Uri, fallbackName: String = "photo.jpg") {
        container.appScope.launch(Dispatchers.IO) {
            _state.update { it.copy(uploadingAttachment = true) }
            val result = runCatching {
                val cr = appContext.contentResolver
                val mime = cr.getType(uri) ?: "image/jpeg"
                val name = resolveFileName(uri) ?: fallbackName
                val bytes = cr.openInputStream(uri)?.use { it.readBytes() }
                    ?: error("Couldn't read selected file.")
                chat.uploadAttachment(name, mime, bytes).getOrThrow().copy(localUri = uri.toString())
            }
            _state.update { cur ->
                result.fold(
                    onSuccess = { att ->
                        cur.copy(
                            uploadingAttachment = false,
                            draftAttachments = (cur.draftAttachments + att).takeLast(6)
                        )
                    },
                    onFailure = { e ->
                        cur.copy(
                            uploadingAttachment = false,
                            toastMessage = e.message ?: "Upload failed."
                        )
                    }
                )
            }
        }
    }

    fun removeDraftAttachment(ref: String) {
        _state.update { it.copy(draftAttachments = it.draftAttachments.filterNot { a -> a.ref == ref }) }
    }

    fun toggleIncludeScreenContext(enabled: Boolean) {
        _state.update { it.copy(includeScreenContext = enabled) }
    }

    fun consumePendingShare(): String? {
        val payload = ScreenContextHolder.consumeSharedPayload() ?: return null
        if (payload.uri != null) {
            attachUri(payload.uri, payload.fileName ?: "shared_file.jpg")
        }
        return payload.text
    }

    // --- Chat Sending, Background Execution & Auto Read-Tool Loop ---

    fun sendMessage(
        rawText: String,
        speakResult: Boolean = false,
        useScreenContext: Boolean = _state.value.includeScreenContext,
        fromVoice: Boolean = false
    ) {
        val trimmed = rawText.trim()
        val currentDrafts = _state.value.draftAttachments
        if ((trimmed.isBlank() && currentDrafts.isEmpty()) || _state.value.isSending) return
        if (!_state.value.signedIn) {
            showToast("Please sign in first.")
            return
        }

        // Launch on appScope (NOT viewModelScope) so long tasks keep running even if you switch apps!
        container.appScope.launch(Dispatchers.IO) {
            if (_state.value.backgroundModeEnabled) {
                EmmaBackgroundService.ensureRunning(appContext, "Working on your request…")
            }
            _state.update { it.copy(isSending = true, pendingAction = null, draftAttachments = emptyList()) }
            if (speakResult) voice.setPhase(VoicePhase.THINKING)

            val uploadedRefs = currentDrafts.map { it.ref }.toMutableList()
            val imageNames = currentDrafts
                .filter { isImageFileName(it.name) }
                .map { it.name }
                .toMutableList()
            val activeScreen = if (useScreenContext) _state.value.screenContext else null

            if (activeScreen?.screenshotPath != null) {
                val file = File(activeScreen.screenshotPath)
                if (file.exists()) {
                    runCatching {
                        val bytes = file.readBytes()
                        chat.uploadAttachment("screen.jpg", "image/jpeg", bytes).getOrNull()
                    }.getOrNull()?.let {
                        uploadedRefs.add(it.ref)
                        imageNames.add(it.name)
                    }
                }
            }

            val assistantId = UUID.randomUUID().toString()
            val placeholder = ChatMessage(
                id = assistantId,
                role = MessageRole.ASSISTANT,
                content = "",
                isStreaming = true,
                statusLine = "Thinking…"
            )
            // When spoken by voice, do not type out what the user said on screen.
            if (fromVoice) {
                _state.update { it.copy(messages = it.messages + placeholder) }
            } else {
                val userMsg = ChatMessage(
                    id = UUID.randomUUID().toString(),
                    role = MessageRole.USER,
                    content = trimmed.ifBlank { "Describe this image." },
                    attachments = currentDrafts
                )
                _state.update { it.copy(messages = it.messages + userMsg + placeholder) }
            }

            // If Remote Mode is active, route directly to Standalone Desktop Emma!
            if (_state.value.remoteModeEnabled && _state.value.remotePaired) {
                var finalRemoteText = ""
                remoteDesktop.streamRemoteChat(
                    prompt = trimmed,
                    wannlabsToken = storage.getAccessToken(),
                    model = _state.value.selectedModel
                ) { ev ->
                    when (ev) {
                        is RemoteChatEvent.Step -> updateAssistantBubble(assistantId) { it.copy(statusLine = ev.text) }
                        is RemoteChatEvent.Tool -> updateAssistantBubble(assistantId) {
                            it.copy(
                                executedActions = it.executedActions + ActionExecutionBadge(
                                    name = ev.tool,
                                    summary = "Desktop ${ev.tool}",
                                    success = !ev.result.startsWith("Tool error")
                                )
                            )
                        }
                        is RemoteChatEvent.Delta -> {
                            finalRemoteText += ev.text
                            updateAssistantBubble(assistantId) { it.copy(content = finalRemoteText, statusLine = null) }
                        }
                        is RemoteChatEvent.Reset -> {
                            finalRemoteText = ""
                            updateAssistantBubble(assistantId) { it.copy(content = "", statusLine = "Working…") }
                        }
                        is RemoteChatEvent.Done -> {
                            if (ev.text.isNotBlank()) finalRemoteText = ev.text
                            updateAssistantBubble(assistantId) {
                                it.copy(content = finalRemoteText, isStreaming = false, statusLine = null)
                            }
                        }
                        is RemoteChatEvent.Error -> failAssistantBubble(assistantId, ev.message)
                    }
                }
                _state.update { it.copy(isSending = false, lastEmmaSpokenText = finalRemoteText, liveCaption = finalRemoteText) }
                if (speakResult && finalRemoteText.isNotBlank()) {
                    voice.speak(finalRemoteText, _state.value.voiceEngine, _state.value.language) {
                        if (_state.value.liveVoiceActive && _state.value.liveVoiceContinuous) {
                            listenForVoiceTurn(autoSpeak = true)
                        }
                    }
                } else if (speakResult) {
                    voice.setPhase(VoicePhase.IDLE)
                }
                return@launch
            }

            val convId = _state.value.activeConversationId ?: run {
                val created = chat.createConversation().getOrElse { e ->
                    failAssistantBubble(assistantId, e.message ?: "Couldn't start chat.")
                    _state.update { it.copy(isSending = false) }
                    if (speakResult) voice.setPhase(VoicePhase.IDLE)
                    return@launch
                }
                storage.setActiveConversationId(created.id)
                _state.update {
                    it.copy(
                        activeConversationId = created.id,
                        conversations = listOf(created) + it.conversations
                    )
                }
                created.id
            }

            val locationLine = if (_state.value.shareLocationEnabled) {
                runCatching { locationProvider.getCurrentLocation(forceFresh = false)?.toPromptLine() }.getOrNull()
            } else null

            val wrappedPrompt = ActionProtocol.wrapWithAndroidContext(
                userText = trimmed.ifBlank { "Describe and explain what you see in the attached image." },
                screenContext = activeScreen,
                accessibilityEnabled = _state.value.accessibilityConnected,
                attachedImageNames = imageNames,
                locationLine = locationLine,
                lang = _state.value.language
            )

            val rawBuffer = StringBuilder()
            var receivedServerConfirm = false

            chat.streamMessage(
                convId = convId,
                text = wrappedPrompt,
                attachments = uploadedRefs,
                model = _state.value.selectedModel,
                lang = _state.value.language
            ) { ev ->
                handleStreamEvent(assistantId, rawBuffer, ev) { receivedServerConfirm = true }
            }

            val fullText = rawBuffer.toString()
            if (useScreenContext) {
                _state.update { it.copy(includeScreenContext = false) }
                ScreenContextHolder.clearScreenContext()
            }

            var finalSummaryForSpeechOrNotif = ""

            if (!receivedServerConfirm && fullText.isNotBlank()) {
                val parsed = ActionProtocol.parseReply(fullText)
                updateAssistantBubble(assistantId) {
                    it.copy(content = parsed.visibleText, isStreaming = false, statusLine = null)
                }

                var spokenSummary = parsed.visibleText
                val proposed = parsed.action
                if (proposed != null) {
                    if (proposed.origin == ActionOrigin.PHONE_ACTION &&
                        _state.value.autoRunSafeActions &&
                        ActionProtocol.isSafeAutoAction(proposed.name)
                    ) {
                        if (speakResult) voice.setPhase(VoicePhase.ACTING)
                        updateAssistantBubble(assistantId) { it.copy(isStreaming = true, statusLine = proposed.reason) }
                        val res = phoneExecutor.execute(proposed.name, proposed.args)
                        updateAssistantBubble(assistantId) {
                            it.copy(
                                isStreaming = false,
                                statusLine = null,
                                executedActions = it.executedActions + ActionExecutionBadge(
                                    name = proposed.name,
                                    summary = res.message,
                                    success = res.ok
                                )
                            )
                        }

                        if (res.ok && ActionProtocol.isReadFollowUpAction(proposed.name) && !res.followUpData.isNullOrBlank()) {
                            // Feed the live SMS / Notification / Call / Calendar data straight back to Emma so she reads & summarizes it naturally!
                            updateAssistantBubble(assistantId) { it.copy(isStreaming = true, statusLine = "Reading results…") }
                            val synthPrompt = buildString {
                                appendLine("User asked: \"${trimmed}\"")
                                appendLine("Live phone data from ${proposed.name}:")
                                appendLine(res.followUpData.take(5000))
                                appendLine("Summarize this clearly and answer the user's question directly. If they can reply to a message or take a next step, briefly offer it.")
                            }
                            val synthesized = chat.completeStateless(
                                systemPrompt = "You are Olvie, Wannlabs' Android AI assistant. Summarize live phone messages/notifications/calls clearly and concisely.",
                                userPrompt = synthPrompt,
                                model = _state.value.selectedModel
                            ).getOrNull()?.trim()

                            val answer = if (!synthesized.isNullOrBlank()) synthesized else res.followUpData
                            updateAssistantBubble(assistantId) {
                                it.copy(content = answer, isStreaming = false, statusLine = null)
                            }
                            spokenSummary = answer
                        } else if (!res.followUpData.isNullOrBlank()) {
                            updateAssistantBubble(assistantId) {
                                it.copy(content = "${it.content}\n\n${res.followUpData}".trim())
                            }
                            spokenSummary = "${parsed.visibleText}. ${res.message}"
                        } else if (!res.ok) {
                            spokenSummary = res.message
                        }
                    } else {
                        _state.update { it.copy(pendingAction = proposed) }
                    }
                }

                finalSummaryForSpeechOrNotif = spokenSummary
                _state.update { it.copy(lastEmmaSpokenText = spokenSummary, liveCaption = spokenSummary) }
                if (speakResult) {
                    voice.speak(spokenSummary, _state.value.voiceEngine, _state.value.language) {
                        if (_state.value.liveVoiceActive && _state.value.liveVoiceContinuous) {
                            listenForVoiceTurn(autoSpeak = true)
                        }
                    }
                }
            } else {
                updateAssistantBubble(assistantId) { it.copy(isStreaming = false, statusLine = null) }
                if (speakResult) voice.setPhase(VoicePhase.IDLE)
            }

            _state.update { it.copy(isSending = false) }
            if (_state.value.backgroundModeEnabled) {
                EmmaBackgroundService.ensureRunning(appContext, "Ready in background · Tap to ask")
            }
            // If user switched to another app while Emma was working, notify them with the answer!
            if (!EmmaApp.isAppInForeground && finalSummaryForSpeechOrNotif.isNotBlank()) {
                bgTasks.postResultNotification(
                    title = "Olvie finished your task",
                    body = finalSummaryForSpeechOrNotif
                )
            }
            chat.listConversations().onSuccess { list -> _state.update { it.copy(conversations = list) } }
        }
    }

    fun stopStreaming() {
        chat.abortActiveTurn()
        _state.update { cur ->
            cur.copy(
                isSending = false,
                messages = cur.messages.map { if (it.isStreaming) it.copy(isStreaming = false, statusLine = null) else it }
            )
        }
    }

    fun decidePendingAction(approved: Boolean) {
        val action = _state.value.pendingAction ?: return
        _state.update { it.copy(pendingAction = null) }

        when (action.origin) {
            ActionOrigin.SERVER_TOOL -> {
                val convId = _state.value.activeConversationId ?: return
                container.appScope.launch(Dispatchers.IO) {
                    _state.update { it.copy(isSending = true) }
                    val assistantId = UUID.randomUUID().toString()
                    _state.update {
                        it.copy(
                            messages = it.messages + ChatMessage(
                                id = assistantId,
                                role = MessageRole.ASSISTANT,
                                content = "",
                                isStreaming = true,
                                statusLine = if (approved) "Running ${action.name}…" else "Cancelled"
                            )
                        )
                    }
                    val buf = StringBuilder()
                    chat.confirmServerTool(convId, approved, _state.value.selectedModel, _state.value.language) { ev ->
                        handleStreamEvent(assistantId, buf, ev) {}
                    }
                    updateAssistantBubble(assistantId) { it.copy(isStreaming = false, statusLine = null) }
                    _state.update { it.copy(isSending = false) }
                }
            }
            ActionOrigin.PHONE_ACTION -> {
                if (!approved) {
                    appendSystemMessage("Cancelled: ${action.reason}")
                    return
                }
                container.appScope.launch(Dispatchers.IO) {
                    val res = phoneExecutor.execute(action.name, action.args)
                    val lastAssistantId = _state.value.messages.lastOrNull { it.role == MessageRole.ASSISTANT }?.id
                    if (lastAssistantId != null) {
                        updateAssistantBubble(lastAssistantId) {
                            it.copy(
                                executedActions = it.executedActions + ActionExecutionBadge(
                                    name = action.name,
                                    summary = res.message,
                                    success = res.ok
                                )
                            )
                        }
                    } else {
                        appendSystemMessage(res.message)
                    }
                }
            }
            ActionOrigin.UI_AGENT -> {
                if (_state.value.uiAgent.running) {
                    uiAgent.respondToConfirmation(approved)
                } else if (approved) {
                    val goal = action.args["goal"].orEmpty().ifBlank { action.reason }
                    val app = action.args["app"]?.ifBlank { null }
                    startUiAgentTask(goal, app)
                } else {
                    appendSystemMessage("Cancelled UI task.")
                }
            }
        }
    }

    fun startUiAgentTask(goal: String, startApp: String? = null) {
        uiAgent.startTask(goal, startApp, _state.value.selectedModel) { summary ->
            appendSystemMessage("Olvie UI Agent: $summary")
            if (!EmmaApp.isAppInForeground) {
                bgTasks.postResultNotification("Olvie UI Agent finished", summary)
            }
        }
    }

    fun stopUiAgentTask() = uiAgent.stopTask()

    // --- Background Mode & Scheduled Tasks ---

    fun setBackgroundModeEnabled(enabled: Boolean) {
        storage.setBackgroundModeEnabled(enabled)
        _state.update { it.copy(backgroundModeEnabled = enabled) }
        if (enabled) {
            EmmaBackgroundService.ensureRunning(appContext)
        } else {
            EmmaBackgroundService.stop(appContext)
        }
    }

    fun addDailyBriefingTask() {
        EmmaBackgroundService.ensureRunning(appContext)
        bgTasks.scheduleTask(
            label = "Morning Briefing (8:00 AM)",
            prompt = "Summarize my unread SMS texts, WhatsApp/app notifications, missed calls, and today's Wannlabs Calendar events.",
            timeHHMM = "08:00",
            repeatDaily = true
        )
        showToast("Daily 8:00 AM briefing scheduled.")
    }

    fun runBackgroundTaskNow(taskId: String) {
        bgTasks.runTaskNow(taskId)
        showToast("Running background task now…")
    }

    fun cancelBackgroundTask(taskId: String) {
        bgTasks.cancelTask(taskId)
        showToast("Removed background task.")
    }

    // --- Voice & Live Voice ---

    fun startLiveVoiceMode() {
        _state.update { it.copy(liveVoiceActive = true, liveCaption = "") }
        listenForVoiceTurn(autoSpeak = true)
    }

    fun stopLiveVoiceMode() {
        voice.stopListening()
        voice.stopSpeaking()
        _state.update { it.copy(liveVoiceActive = false, liveCaption = "") }
    }

    fun listenForVoiceTurn(autoSpeak: Boolean) {
        voice.startListening(
            engine = _state.value.voiceEngine,
            lang = _state.value.language,
            onTranscript = { text ->
                // Do not echo or type out what the user said on screen.
                _state.update { it.copy(liveCaption = "") }
                sendMessage(text, speakResult = autoSpeak, fromVoice = true)
            },
            onError = { err ->
                _state.update { it.copy(liveCaption = err) }
                if (!_state.value.liveVoiceActive) showToast(err)
            }
        )
    }

    fun tapVoiceOrb() {
        when (voice.phase.value) {
            VoicePhase.SPEAKING -> {
                voice.stopSpeaking()
                listenForVoiceTurn(autoSpeak = true)
            }
            VoicePhase.LISTENING -> voice.finishListening()
            VoicePhase.IDLE, VoicePhase.ERROR -> listenForVoiceTurn(autoSpeak = true)
            else -> {}
        }
    }

    fun toggleLiveContinuous(enabled: Boolean) = _state.update { it.copy(liveVoiceContinuous = enabled) }

    // --- Settings ---

    fun selectModel(modelId: String) {
        storage.setSelectedModel(modelId)
        _state.update { it.copy(selectedModel = modelId) }
    }

    fun setLanguage(lang: String) {
        storage.setLanguage(lang)
        _state.update { it.copy(language = lang) }
    }

    fun setVoiceEngine(engine: VoiceEnginePreference) {
        storage.setVoiceEngine(engine)
        _state.update { it.copy(voiceEngine = engine) }
    }

    fun setAutoRunSafeActions(enabled: Boolean) {
        storage.setAutoRunSafeActions(enabled)
        _state.update { it.copy(autoRunSafeActions = enabled) }
    }

    fun setSpeakOverlayReplies(enabled: Boolean) {
        storage.setSpeakRepliesInOverlay(enabled)
        _state.update { it.copy(speakOverlayReplies = enabled) }
    }

    fun setShareLocationEnabled(enabled: Boolean) {
        storage.setShareLocationEnabled(enabled)
        _state.update { it.copy(shareLocationEnabled = enabled) }
    }

    // --- Remote Mode (Standalone Desktop Emma) ---

    fun scanForDesktopEmma() {
        if (remoteScanJob?.isActive == true || _state.value.remotePaired) return
        remoteScanJob = viewModelScope.launch {
            _state.update { it.copy(remoteScanning = true, remoteError = null) }
            val wlToken = storage.getAccessToken()
            // 1. Check Wannlabs Cloud first (works over 5G, any Wi-Fi, and through any desktop firewall!)
            val cloudFound = if (!wlToken.isNullOrBlank()) remoteDesktop.discoverCloudDesktop(wlToken) else null
            val found = cloudFound ?: remoteDesktop.discoverLocalDesktop()
            if (found != null && found.autoPair && !wlToken.isNullOrBlank() && !_state.value.remotePaired) {
                val auto = remoteDesktop.autoPairWithAccount(found.url, wlToken)
                if (auto.isSuccess) {
                    val res = auto.getOrThrow()
                    _state.update {
                        it.copy(
                            remoteScanning = false,
                            remotePaired = true,
                            remoteModeEnabled = true,
                            remoteDesktopUrl = found.url,
                            remoteDesktopName = res.machineName.removeSuffix(".local"),
                            discoveredDesktopName = res.machineName.removeSuffix(".local"),
                            discoveredDesktopUrl = found.url,
                            remoteError = null
                        )
                    }
                    showToast("Connected to ${res.machineName.removeSuffix(".local")}!")
                    return@launch
                }
            }
            _state.update {
                it.copy(
                    remoteScanning = false,
                    discoveredDesktopName = found?.name?.removeSuffix(".local"),
                    discoveredDesktopUrl = found?.url
                )
            }
        }
    }

    fun pairRemoteDesktop(hostUrl: String, code: String) {
        val targetUrl = hostUrl.trim().ifBlank { _state.value.discoveredDesktopUrl.orEmpty() }
        pairRemoteWithCandidates(listOf(targetUrl), code)
    }

    fun pairFromQr(qr: ParsedPairingQr) {
        pairRemoteWithCandidates(qr.candidateUrls, qr.code, qr.machineName)
    }

    private fun pairRemoteWithCandidates(
        candidateUrls: List<String>,
        code: String,
        fallbackName: String? = null
    ) {
        remoteScanJob?.cancel()
        remoteScanJob = null
        viewModelScope.launch {
            _state.update { it.copy(remoteScanning = false, remoteConnecting = true, remoteError = null) }
            remoteDesktop.pairWithCandidates(candidateUrls, code).fold(
                onSuccess = { res ->
                    val cleanName = res.machineName.removeSuffix(".local").ifBlank { fallbackName ?: "Olvie Desktop" }
                    _state.update {
                        it.copy(
                            remoteConnecting = false,
                            remotePaired = true,
                            remoteModeEnabled = true,
                            remoteDesktopUrl = storage.getRemoteDesktopUrl().orEmpty(),
                            remoteDesktopName = cleanName,
                            discoveredDesktopName = cleanName,
                            discoveredDesktopUrl = storage.getRemoteDesktopUrl(),
                            remoteError = null
                        )
                    }
                    showToast("Connected to $cleanName! Remote Mode ON.")
                },
                onFailure = { e ->
                    val msg = e.message ?: "Pairing failed."
                    _state.update { it.copy(remoteConnecting = false, remoteError = msg) }
                }
            )
        }
    }

    fun toggleRemoteMode(enabled: Boolean) {
        storage.setRemoteModeEnabled(enabled)
        _state.update { it.copy(remoteModeEnabled = enabled) }
        showToast(if (enabled) "Remote Mode ON (${_state.value.remoteDesktopName})" else "Switched back to Phone Mode")
    }

    fun unpairRemoteDesktop() {
        remoteScanJob?.cancel()
        remoteScanJob = null
        val prevUrl = storage.getRemoteDesktopUrl()
        val prevToken = storage.getRemoteDesktopToken()
        storage.clearRemoteDesktop()
        _state.update {
            it.copy(
                remoteScanning = false,
                remotePaired = false,
                remoteModeEnabled = false,
                remoteDesktopUrl = "",
                remoteDesktopName = "Olvie Desktop",
                remoteError = null
            )
        }
        if (!prevUrl.isNullOrBlank() && !prevToken.isNullOrBlank()) {
            container.appScope.launch(Dispatchers.IO) {
                remoteDesktop.notifyUnpair(prevUrl, prevToken)
            }
        }
        showToast("Disconnected from Olvie Desktop.")
    }

    fun runRemoteDesktopCommand(command: String) {
        container.appScope.launch(Dispatchers.IO) {
            val assistantId = UUID.randomUUID().toString()
            _state.update {
                it.copy(
                    messages = it.messages + ChatMessage(
                        id = assistantId,
                        role = MessageRole.ASSISTANT,
                        content = "",
                        isStreaming = true,
                        statusLine = "Running on ${_state.value.remoteDesktopName}: $command"
                    )
                )
            }
            remoteDesktop.runCommand(command).fold(
                onSuccess = { out ->
                    updateAssistantBubble(assistantId) {
                        it.copy(
                            content = "```bash\n$ $command\n$out\n```",
                            isStreaming = false,
                            statusLine = null
                        )
                    }
                },
                onFailure = { e -> failAssistantBubble(assistantId, e.message ?: "Command failed") }
            )
        }
    }

    // --- Writing Habits & Keyboard Adaptive Replies ---

    fun setWritingLearningEnabled(enabled: Boolean) {
        writingLearner.setLearningEnabled(enabled)
        _state.update { it.copy(toastMessage = if (enabled) "Olvie writing-habit learning ON" else "Olvie writing-habit learning paused") }
    }

    fun setWritingDefaultRegister(register: String) {
        writingLearner.setDefaultRegister(register)
    }

    fun upsertContactAutoReplyRule(rule: ContactAutoReplyRule) {
        writingLearner.upsertContactRule(rule)
        container.appScope.launch(Dispatchers.IO) {
            writingClient.syncContactRule(rule)
        }
        _state.update { it.copy(toastMessage = "Saved reply rule for ${rule.displayName}") }
    }

    fun removeContactAutoReplyRule(contactKey: String) {
        writingLearner.removeContactRule(contactKey)
        _state.update { it.copy(toastMessage = "Removed contact reply rule") }
    }

    fun resetWritingHabits() {
        writingLearner.resetAllHabits()
        container.appScope.launch(Dispatchers.IO) {
            writingClient.deleteCloudProfile()
        }
        _state.update { it.copy(toastMessage = "Writing habits reset on device & cloud") }
    }

    // --- Stream helpers ---

    private fun handleStreamEvent(
        assistantId: String,
        rawBuffer: StringBuilder,
        ev: StreamEvent,
        onConfirm: () -> Unit
    ) {
        when (ev) {
            is StreamEvent.Thinking -> updateAssistantBubble(assistantId) { it.copy(statusLine = "Thinking…") }
            is StreamEvent.Waking -> updateAssistantBubble(assistantId) { it.copy(statusLine = ev.text) }
            is StreamEvent.Notice -> appendSystemMessage(ev.text)
            is StreamEvent.Step -> updateAssistantBubble(assistantId) { it.copy(statusLine = ev.text) }
            is StreamEvent.Reset -> {
                rawBuffer.setLength(0)
                updateAssistantBubble(assistantId) { it.copy(content = "", statusLine = "Working…") }
            }
            is StreamEvent.Delta -> {
                rawBuffer.append(ev.text)
                val shown = ActionProtocol.stripActionForStreaming(rawBuffer.toString())
                updateAssistantBubble(assistantId) { it.copy(content = shown, statusLine = null) }
            }
            is StreamEvent.Confirm -> {
                onConfirm()
                val argsObj = runCatching { JSONObject(ev.argsJson) }.getOrElse { JSONObject() }
                val argsMap = buildMap {
                    val keys = argsObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        put(k, argsObj.opt(k)?.toString().orEmpty())
                    }
                }
                _state.update {
                    it.copy(
                        pendingAction = PendingAction(
                            id = UUID.randomUUID().toString(),
                            origin = ActionOrigin.SERVER_TOOL,
                            name = ev.tool,
                            reason = ev.reason.ifBlank { "Run ${ev.tool.replace('_', ' ')}" },
                            args = argsMap,
                            rawArgsJson = ev.argsJson
                        )
                    )
                }
            }
            is StreamEvent.Done -> {
                val atts = ev.attachments.map { ref ->
                    AttachmentRef(ref = ref, name = ref.substringAfter("/", ref))
                }
                updateAssistantBubble(assistantId) {
                    it.copy(
                        attachments = if (atts.isNotEmpty()) atts else it.attachments,
                        modelLabel = ev.model ?: it.modelLabel
                    )
                }
            }
            is StreamEvent.Error -> failAssistantBubble(assistantId, ev.message)
        }
    }

    fun setSecureBrowserEnabled(enabled: Boolean) {
        storage.setSecureBrowserEnabled(enabled)
        _state.update { it.copy(secureBrowserEnabled = enabled) }
    }

    fun setSecureBrowserAntiFingerprint(enabled: Boolean) {
        storage.setSecureBrowserAntiFingerprint(enabled)
        _state.update { it.copy(secureBrowserAntiFingerprint = enabled) }
    }

    fun setSecureBrowserBlockTrackers(enabled: Boolean) {
        storage.setSecureBrowserBlockTrackers(enabled)
        _state.update { it.copy(secureBrowserBlockTrackers = enabled) }
    }

    fun addSecureBrowserTrustedDomain(raw: String) {
        val cleaned = SecureBrowserPolicy.sanitizeTrustedDomain(raw) ?: return
        val next = (_state.value.secureBrowserTrustedDomains + cleaned).distinct().take(40)
        storage.setSecureBrowserTrustedDomains(next)
        _state.update { it.copy(secureBrowserTrustedDomains = next) }
    }

    fun removeSecureBrowserTrustedDomain(domain: String) {
        val next = _state.value.secureBrowserTrustedDomains.filterNot { it.equals(domain, ignoreCase = true) }
        storage.setSecureBrowserTrustedDomains(next)
        _state.update { it.copy(secureBrowserTrustedDomains = next) }
    }

    fun setCallScreeningMode(mode: CallScreeningMode) {
        container.callScreeningStore.setMode(mode)
        _state.update { it.copy(callScreeningMode = mode) }
    }

    fun setDefaultSearchMode(mode: EmmaSearchMode) {
        storage.setDefaultSearchMode(mode)
        _state.update { it.copy(defaultSearchMode = mode) }
    }

    fun setWebSearchEngine(engine: WebSearchEngine) {
        storage.setWebSearchEngine(engine)
        _state.update { it.copy(webSearchEngine = engine) }
    }

    private fun updateAssistantBubble(id: String, transform: (ChatMessage) -> ChatMessage) {
        _state.update { cur ->
            cur.copy(messages = cur.messages.map { if (it.id == id) transform(it) else it })
        }
    }

    private fun failAssistantBubble(id: String, error: String) {
        updateAssistantBubble(id) {
            it.copy(
                content = if (it.content.isBlank()) error else "${it.content}\n\n($error)",
                isStreaming = false,
                statusLine = null
            )
        }
    }

    private fun appendSystemMessage(text: String) {
        if (text.isBlank()) return
        _state.update {
            it.copy(
                messages = it.messages + ChatMessage(
                    id = UUID.randomUUID().toString(),
                    role = MessageRole.SYSTEM,
                    content = text
                )
            )
        }
    }

    private fun resolveFileName(uri: Uri): String? = runCatching {
        appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    private fun isImageFileName(name: String): Boolean =
        name.endsWith(".png", true) ||
            name.endsWith(".jpg", true) ||
            name.endsWith(".jpeg", true) ||
            name.endsWith(".webp", true) ||
            name.endsWith(".gif", true)

    class Factory(
        private val appContext: Context,
        private val container: AppContainer
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            EmmaViewModel(appContext, container) as T
    }
}
