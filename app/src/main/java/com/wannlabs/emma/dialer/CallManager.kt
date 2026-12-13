package com.wannlabs.emma.dialer

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.Connection
import android.telecom.InCallService
import android.telecom.VideoProfile
import com.wannlabs.emma.core.CallScreeningVerdict
import com.wannlabs.emma.core.EmmaApp
import com.wannlabs.emma.core.ScreenedCallRecord
import com.wannlabs.emma.core.ScreenedCallTranscriptEntry
import com.wannlabs.emma.core.VoiceEnginePreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID

enum class EmmaCallStage {
    NONE,
    RINGING,
    DIALING,
    CONNECTING,
    ACTIVE,
    HOLDING,
    DISCONNECTING,
    DISCONNECTED
}

data class ActiveCallUiState(
    val hasCall: Boolean = false,
    val callId: String = "",
    val number: String = "",
    val displayName: String = "",
    val isKnownContact: Boolean = false,
    val stage: EmmaCallStage = EmmaCallStage.NONE,
    val connectedAtMs: Long = 0L,
    val isMuted: Boolean = false,
    val audioRoute: Int = CallAudioState.ROUTE_EARPIECE,
    val supportedRoutes: Int = CallAudioState.ROUTE_EARPIECE or CallAudioState.ROUTE_SPEAKER,
    val stirVerification: String = "unverified",
    val preRiskScore: Int = 0,
    val preReason: String = "",
    // Emma Live AI Call Screening state
    val screeningActive: Boolean = false,
    val screeningStatus: String = "",
    val screeningVerdict: CallScreeningVerdict = CallScreeningVerdict.UNKNOWN,
    val screeningSummary: String = "",
    val screeningTranscript: List<ScreenedCallTranscriptEntry> = emptyList(),
    val screeningReplies: List<String> = emptyList(),
    val emmaSpeaking: Boolean = false,
    val emmaListening: Boolean = false
)

/**
 * Central Telecom call coordinator + Emma Live AI Call Screener.
 * Shared across EmmaInCallService, EmmaCallScreeningService, InCallActivity, and notification actions.
 */
object CallManager {

    private val mainHandler = Handler(Looper.getMainLooper())

    private val _state = MutableStateFlow(ActiveCallUiState())
    val state: StateFlow<ActiveCallUiState> = _state.asStateFlow()

    @Volatile
    private var inCallService: InCallService? = null

    @Volatile
    private var activeCall: Call? = null

    @Volatile
    private var pendingAutoScreenNumber: String? = null

    @Volatile
    private var pendingAutoScreenAtMs: Long = 0L

    @Volatile
    private var pendingScreeningDecision: Pair<String, CallScreeningDecision>? = null

    private var autoScreenTimerJob: Job? = null
    private var screeningSessionJob: Job? = null
    private var screeningPlayer: MediaPlayer? = null
    private var screeningTts: TextToSpeech? = null
    private var screeningTtsReady: Boolean = false
    private var activeAppContext: Context? = null

    private val callCallback = object : Call.Callback() {
        override fun onStateChanged(call: Call, newState: Int) {
            if (call !== activeCall) return
            syncCallState(call, newState)
        }

        override fun onDetailsChanged(call: Call, details: Call.Details) {
            if (call !== activeCall) return
            syncCallDetails(call, details)
        }
    }

    fun attachService(service: InCallService) {
        inCallService = service
        activeAppContext = service.applicationContext
        ensureScreeningTts(service.applicationContext)
    }

    fun detachService(service: InCallService) {
        if (inCallService === service) {
            inCallService = null
        }
    }

    fun registerPreScreeningResult(number: String, decision: CallScreeningDecision) {
        pendingScreeningDecision = number to decision
        if (decision.shouldAutoAnswerScreen) {
            pendingAutoScreenNumber = number
            pendingAutoScreenAtMs = System.currentTimeMillis()
        }
    }

    fun onCallAdded(context: Context, call: Call) {
        activeAppContext = context.applicationContext
        ensureScreeningTts(context.applicationContext)

        activeCall?.unregisterCallback(callCallback)
        activeCall = call
        call.registerCallback(callCallback)

        val number = call.details?.handle?.schemeSpecificPart.orEmpty()
        val container = EmmaApp.containerOf(context)
        val resolvedName = container.commsReader.resolveContactName(number)
        val isKnown = resolvedName.isNotBlank() && !CallScreeningEngine.numbersMatch(resolvedName, number)
        val stir = extractStirStatus(call.details)

        val cachedDecision = pendingScreeningDecision?.takeIf {
            CallScreeningEngine.numbersMatch(it.first, number) || (it.first.isBlank() && number.isBlank())
        }?.second ?: CallScreeningEngine.evaluateIncomingCall(
            rawNumber = number,
            isKnownContact = isKnown,
            stirVerification = stir,
            mode = container.callScreeningStore.mode.value,
            blockedNumbers = container.callScreeningStore.blockedNumbers.value,
            vipNumbers = container.callScreeningStore.vipNumbers.value
        )

        val stage = mapTelecomState(getCallStateCompat(call))
        _state.value = ActiveCallUiState(
            hasCall = true,
            callId = UUID.randomUUID().toString(),
            number = number,
            displayName = resolvedName.ifBlank { number.ifBlank { "Private Number" } },
            isKnownContact = isKnown,
            stage = stage,
            connectedAtMs = if (stage == EmmaCallStage.ACTIVE) System.currentTimeMillis() else 0L,
            stirVerification = stir,
            preRiskScore = cachedDecision.riskScore,
            preReason = cachedDecision.reason,
            screeningVerdict = cachedDecision.verdict
        )

        // Check if Emma Auto-Screening was triggered for this ringing call
        val shouldAuto = stage == EmmaCallStage.RINGING && (
            (pendingAutoScreenNumber != null &&
                System.currentTimeMillis() - pendingAutoScreenAtMs < 15_000L &&
                (CallScreeningEngine.numbersMatch(pendingAutoScreenNumber, number) || number.isBlank())) ||
                cachedDecision.shouldAutoAnswerScreen
            )

        if (shouldAuto) {
            pendingAutoScreenNumber = null
            autoScreenTimerJob?.cancel()
            autoScreenTimerJob = container.appScope.launch {
                // Brief 2-second grace window so the user can manually answer/decline first
                delay(2000L)
                val cur = _state.value
                if (cur.hasCall && cur.stage == EmmaCallStage.RINGING && !cur.screeningActive) {
                    startEmmaCallScreening(context.applicationContext)
                }
            }
        }
    }

    fun onCallRemoved(context: Context, call: Call) {
        if (call !== activeCall) return
        call.unregisterCallback(callCallback)
        val snapshot = _state.value
        if (snapshot.screeningActive || snapshot.screeningTranscript.isNotEmpty()) {
            persistScreeningRecord(context.applicationContext, snapshot, actionTaken = "screened")
        }
        stopScreeningAudio(context.applicationContext)
        autoScreenTimerJob?.cancel()
        activeCall = null
        _state.value = ActiveCallUiState(hasCall = false, stage = EmmaCallStage.DISCONNECTED)
        // Reset shortly after UI dismisses
        mainHandler.postDelayed({
            if (activeCall == null) {
                _state.value = ActiveCallUiState()
            }
        }, 1200L)
    }

    fun onAudioStateChanged(audioState: CallAudioState) {
        _state.update {
            it.copy(
                isMuted = audioState.isMuted,
                audioRoute = audioState.route,
                supportedRoutes = audioState.supportedRouteMask
            )
        }
    }

    fun answerCall() {
        autoScreenTimerJob?.cancel()
        val call = activeCall ?: return
        if (_state.value.screeningActive) {
            takeOverScreenedCall()
            return
        }
        runCatching { call.answer(VideoProfile.STATE_AUDIO_ONLY) }
    }

    fun rejectOrDisconnect(context: Context? = null, blockCaller: Boolean = false) {
        autoScreenTimerJob?.cancel()
        val ctx = context ?: activeAppContext
        val snap = _state.value
        if (blockCaller && ctx != null && snap.number.isNotBlank()) {
            EmmaApp.containerOf(ctx).callScreeningStore.blockNumber(snap.number)
        }
        if (ctx != null && (snap.screeningActive || snap.screeningTranscript.isNotEmpty())) {
            persistScreeningRecord(
                ctx,
                snap,
                actionTaken = if (blockCaller) "blocked" else "declined"
            )
        }
        if (ctx != null) stopScreeningAudio(ctx)

        val call = activeCall ?: return
        val curState = getCallStateCompat(call)
        runCatching {
            if (curState == Call.STATE_RINGING) {
                call.reject(false, null)
            } else {
                call.disconnect()
            }
        }
    }

    fun rejectWithSms(context: Context, message: String) {
        val number = _state.value.number
        if (number.isNotBlank() && message.isNotBlank()) {
            EmmaApp.containerOf(context).smsMmsRepository.sendSmsImmediate(number, message)
        }
        val call = activeCall ?: return
        runCatching { call.reject(true, message) }
    }

    fun toggleMute() {
        val service = inCallService ?: return
        val next = !_state.value.isMuted
        runCatching { service.setMuted(next) }
        _state.update { it.copy(isMuted = next) }
    }

    fun toggleHold() {
        val call = activeCall ?: return
        runCatching {
            if (_state.value.stage == EmmaCallStage.HOLDING) {
                call.unhold()
            } else {
                call.hold()
            }
        }
    }

    @Suppress("DEPRECATION")
    fun setAudioRoute(route: Int) {
        val service = inCallService ?: return
        runCatching { service.setAudioRoute(route) }
        _state.update { it.copy(audioRoute = route) }
    }

    fun toggleSpeaker() {
        val next = if (_state.value.audioRoute == CallAudioState.ROUTE_SPEAKER) {
            CallAudioState.ROUTE_EARPIECE
        } else {
            CallAudioState.ROUTE_SPEAKER
        }
        setAudioRoute(next)
    }

    fun playDtmf(digit: Char) {
        val call = activeCall ?: return
        runCatching {
            call.playDtmfTone(digit)
            mainHandler.postDelayed({ runCatching { call.stopDtmfTone() } }, 180L)
        }
    }

    // --- Emma Live AI Call Screening ---

    /**
     * Answers the ringing call and has Emma greet the caller, transcribe their reply live,
     * classify intent/spam with Emma AI, and show 1-tap follow-up options & Pick Up / Block controls.
     */
    @Suppress("DEPRECATION")
    fun startEmmaCallScreening(context: Context) {
        val call = activeCall ?: return
        val appCtx = context.applicationContext
        activeAppContext = appCtx
        autoScreenTimerJob?.cancel()

        val container = EmmaApp.containerOf(appCtx)
        val greeting = container.callScreeningStore.greeting.value

        _state.update {
            it.copy(
                screeningActive = true,
                screeningStatus = "Olvie is answering & greeting caller…",
                screeningTranscript = emptyList(),
                screeningReplies = CallScreeningEngine.QUICK_SCREEN_PROMPTS.map { p -> p.second },
                emmaSpeaking = true,
                emmaListening = false
            )
        }

        // Answer the call if still ringing
        if (getCallStateCompat(call) == Call.STATE_RINGING) {
            runCatching { call.answer(VideoProfile.STATE_AUDIO_ONLY) }
        }

        screeningSessionJob?.cancel()
        screeningSessionJob = container.appScope.launch(Dispatchers.IO) {
            // Wait briefly for Telecom audio session to connect
            delay(750L)
            if (!_state.value.screeningActive || activeCall == null) return@launch

            // Route to speakerphone & ensure mic is open so caller hears Emma clearly on standard Android hardware
            withContext(Dispatchers.Main) {
                runCatching { inCallService?.setAudioRoute(CallAudioState.ROUTE_SPEAKER) }
                runCatching { inCallService?.setMuted(false) }
            }

            speakDuringScreening(appCtx, greeting) {
                if (_state.value.screeningActive && activeCall != null) {
                    listenToCallerTurn(appCtx)
                }
            }
        }
    }

    /**
     * Has Emma speak a follow-up phrase to the caller during an active screening session,
     * then resumes listening for their answer.
     */
    fun speakScreeningFollowUp(context: Context, phrase: String, hangUpAfter: Boolean = false) {
        val clean = phrase.trim()
        if (clean.isBlank() || !_state.value.screeningActive) return
        val appCtx = context.applicationContext
        val container = EmmaApp.containerOf(appCtx)

        container.voiceController.stopListening()
        screeningSessionJob?.cancel()
        screeningSessionJob = container.appScope.launch(Dispatchers.IO) {
            speakDuringScreening(appCtx, clean) {
                if (hangUpAfter) {
                    rejectOrDisconnect(appCtx, blockCaller = false)
                } else if (_state.value.screeningActive && activeCall != null) {
                    listenToCallerTurn(appCtx)
                }
            }
        }
    }

    /**
     * Hands the call immediately over to the user (stops Emma TTS/STT, switches to earpiece, preserves transcript).
     */
    @Suppress("DEPRECATION")
    fun takeOverScreenedCall() {
        val ctx = activeAppContext
        val snap = _state.value
        if (ctx != null && snap.screeningTranscript.isNotEmpty()) {
            persistScreeningRecord(ctx, snap, actionTaken = "picked_up")
        }
        if (ctx != null) stopScreeningAudio(ctx)
        runCatching { inCallService?.setMuted(false) }
        runCatching { inCallService?.setAudioRoute(CallAudioState.ROUTE_EARPIECE) }
        _state.update {
            it.copy(
                screeningActive = false,
                screeningStatus = "You took over the call",
                emmaSpeaking = false,
                emmaListening = false
            )
        }
    }

    private fun listenToCallerTurn(context: Context) {
        val container = EmmaApp.containerOf(context)
        if (!container.voiceController.hasAudioPermission()) {
            _state.update {
                it.copy(
                    emmaSpeaking = false,
                    emmaListening = false,
                    screeningStatus = "Grant Microphone permission for live caller transcription"
                )
            }
            return
        }

        _state.update {
            it.copy(
                emmaSpeaking = false,
                emmaListening = true,
                screeningStatus = "Listening to caller…"
            )
        }

        val engine = container.storage.getVoiceEngine()
        val lang = container.storage.getLanguage()
        container.voiceController.startListening(
            engine = engine,
            lang = lang,
            onTranscript = { callerText ->
                if (!_state.value.screeningActive) return@startListening
                val entry = ScreenedCallTranscriptEntry(speaker = "Caller", text = callerText)
                _state.update {
                    it.copy(
                        emmaListening = false,
                        screeningTranscript = it.screeningTranscript + entry,
                        screeningStatus = "Analyzing caller response…"
                    )
                }
                analyzeCallerTranscript(context, callerText)
            },
            onError = { _ ->
                if (!_state.value.screeningActive || activeCall == null) return@startListening
                _state.update {
                    it.copy(
                        emmaListening = false,
                        screeningStatus = "Waiting for caller — tap a reply or Pick Up"
                    )
                }
            }
        )
    }

    private fun analyzeCallerTranscript(context: Context, latestSpeech: String) {
        val container = EmmaApp.containerOf(context)
        val snap = _state.value

        // Immediate local classification first for zero-latency feedback
        val local = CallScreeningEngine.classifyCallerSpeechLocal(latestSpeech, snap.isKnownContact)
        _state.update {
            it.copy(
                screeningVerdict = local.verdict,
                screeningSummary = local.summary,
                screeningReplies = local.suggestedReplies,
                screeningStatus = "Olvie analyzed caller · Pick up, reply, or block"
            )
        }

        // Enrich with Wannlabs Emma cloud LLM if signed in
        if (container.authRepository.isSignedIn()) {
            container.appScope.launch(Dispatchers.IO) {
                val prompt = CallScreeningEngine.buildCloudScreeningPrompt(
                    callerNumber = snap.number,
                    callerName = snap.displayName,
                    transcript = _state.value.screeningTranscript
                )
                val cloudRaw = container.chatClient.completeStateless(
                    systemPrompt = "You are Olvie, an Android AI call screener. Classify incoming callers accurately and concisely in JSON only.",
                    userPrompt = prompt,
                    model = container.storage.getSelectedModel()
                ).getOrNull()
                if (!cloudRaw.isNullOrBlank() && _state.value.screeningActive) {
                    val refined = CallScreeningEngine.parseCloudScreeningResponse(cloudRaw, latestSpeech)
                    _state.update {
                        it.copy(
                            screeningVerdict = refined.verdict,
                            screeningSummary = refined.summary,
                            screeningReplies = refined.suggestedReplies,
                            screeningStatus = "Olvie screened call · Ready for your decision"
                        )
                    }
                }
            }
        }
    }

    private suspend fun speakDuringScreening(
        context: Context,
        text: String,
        onDone: () -> Unit
    ) {
        val container = EmmaApp.containerOf(context)
        val entry = ScreenedCallTranscriptEntry(speaker = "Olvie", text = text)
        _state.update {
            it.copy(
                emmaSpeaking = true,
                emmaListening = false,
                screeningStatus = "Olvie is speaking to caller…",
                screeningTranscript = it.screeningTranscript + entry
            )
        }

        val engine = container.storage.getVoiceEngine()
        val lang = container.storage.getLanguage()
        if (engine == VoiceEnginePreference.WANNLABS_CLOUD && container.authRepository.isSignedIn()) {
            val mp3 = container.voiceClient.synthesizeSpeech(text, lang).getOrNull()
            if (mp3 != null) {
                playScreeningMp3(context, mp3, onDone)
                return
            }
        }

        withContext(Dispatchers.Main) {
            speakScreeningAndroidTts(text, lang, onDone)
        }
    }

    private fun playScreeningMp3(context: Context, bytes: ByteArray, onDone: () -> Unit) {
        val dir = File(context.cacheDir, "audio").apply { mkdirs() }
        val file = File(dir, "emma_screen_${System.currentTimeMillis()}.mp3")
        FileOutputStream(file).use { it.write(bytes) }

        mainHandler.post {
            runCatching {
                screeningPlayer?.release()
                val audio = context.getSystemService(AudioManager::class.java)
                val mp = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    setDataSource(file.absolutePath)
                    setOnCompletionListener { player ->
                        runCatching { player.release() }
                        if (screeningPlayer === player) screeningPlayer = null
                        file.delete()
                        _state.update { it.copy(emmaSpeaking = false) }
                        onDone()
                    }
                    setOnErrorListener { player, _, _ ->
                        runCatching { player.release() }
                        if (screeningPlayer === player) screeningPlayer = null
                        file.delete()
                        _state.update { it.copy(emmaSpeaking = false) }
                        onDone()
                        true
                    }
                    // Ensure reasonable speaker volume during call screening
                    audio?.let { am ->
                        val max = am.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL)
                        val cur = am.getStreamVolume(AudioManager.STREAM_VOICE_CALL)
                        if (cur < (max * 0.65f).toInt()) {
                            runCatching {
                                am.setStreamVolume(AudioManager.STREAM_VOICE_CALL, (max * 0.8f).toInt().coerceAtLeast(1), 0)
                            }
                        }
                    }
                    prepare()
                    start()
                }
                screeningPlayer = mp
            }.onFailure {
                file.delete()
                _state.update { it.copy(emmaSpeaking = false) }
                onDone()
            }
        }
    }

    private fun speakScreeningAndroidTts(text: String, lang: String, onDone: () -> Unit) {
        val tts = screeningTts
        if (tts == null || !screeningTtsReady) {
            _state.update { it.copy(emmaSpeaking = false) }
            onDone()
            return
        }
        tts.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        )
        tts.language = if (lang == "fr") Locale.CANADA_FRENCH else Locale.US
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) {
                _state.update { it.copy(emmaSpeaking = false) }
                mainHandler.post(onDone)
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                _state.update { it.copy(emmaSpeaking = false) }
                mainHandler.post(onDone)
            }
        })
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "emma_screen_${System.currentTimeMillis()}")
    }

    private fun ensureScreeningTts(context: Context) {
        if (screeningTts != null) return
        screeningTts = TextToSpeech(context.applicationContext) { status ->
            screeningTtsReady = status == TextToSpeech.SUCCESS
        }
    }

    private fun stopScreeningAudio(context: Context) {
        screeningSessionJob?.cancel()
        screeningSessionJob = null
        runCatching {
            screeningPlayer?.stop()
            screeningPlayer?.release()
        }
        screeningPlayer = null
        runCatching { screeningTts?.stop() }
        runCatching { EmmaApp.containerOf(context).voiceController.stopListening() }
    }

    private fun persistScreeningRecord(context: Context, snap: ActiveCallUiState, actionTaken: String) {
        if (snap.callId.isBlank()) return
        val record = ScreenedCallRecord(
            id = snap.callId,
            number = snap.number.ifBlank { "Private Number" },
            contactName = snap.displayName.ifBlank { snap.number.ifBlank { "Private Number" } },
            timestampMs = System.currentTimeMillis(),
            verdict = snap.screeningVerdict,
            summary = snap.screeningSummary.ifBlank { snap.preReason },
            transcript = snap.screeningTranscript,
            actionTaken = actionTaken,
            stirVerification = snap.stirVerification,
            riskScore = snap.preRiskScore
        )
        EmmaApp.containerOf(context).callScreeningStore.recordScreenedCall(record)
    }

    private fun syncCallState(call: Call, newState: Int) {
        val stage = mapTelecomState(newState)
        _state.update { cur ->
            val connectedAt = if (stage == EmmaCallStage.ACTIVE && cur.connectedAtMs == 0L) {
                System.currentTimeMillis()
            } else {
                cur.connectedAtMs
            }
            cur.copy(stage = stage, connectedAtMs = connectedAt)
        }
    }

    private fun syncCallDetails(call: Call, details: Call.Details) {
        val number = details.handle?.schemeSpecificPart.orEmpty()
        val stir = extractStirStatus(details)
        _state.update { cur ->
            cur.copy(
                number = number.ifBlank { cur.number },
                stirVerification = stir
            )
        }
    }

    @SuppressLint("NewApi")
    private fun extractStirStatus(details: Call.Details?): String {
        if (details == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return "unverified"
        return when (details.callerNumberVerificationStatus) {
            Connection.VERIFICATION_STATUS_PASSED -> "passed"
            Connection.VERIFICATION_STATUS_FAILED -> "failed"
            else -> "unverified"
        }
    }

    @Suppress("DEPRECATION")
    private fun getCallStateCompat(call: Call): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            call.details.state
        } else {
            call.state
        }

    private fun mapTelecomState(state: Int): EmmaCallStage = when (state) {
        Call.STATE_RINGING -> EmmaCallStage.RINGING
        Call.STATE_DIALING, Call.STATE_SELECT_PHONE_ACCOUNT -> EmmaCallStage.DIALING
        Call.STATE_CONNECTING -> EmmaCallStage.CONNECTING
        Call.STATE_ACTIVE -> EmmaCallStage.ACTIVE
        Call.STATE_HOLDING -> EmmaCallStage.HOLDING
        Call.STATE_DISCONNECTING -> EmmaCallStage.DISCONNECTING
        Call.STATE_DISCONNECTED -> EmmaCallStage.DISCONNECTED
        else -> EmmaCallStage.NONE
    }
}
