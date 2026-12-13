package com.wannlabs.emma.ar

import com.wannlabs.emma.api.StreamEvent
import com.wannlabs.emma.core.AppContainer
import com.wannlabs.emma.core.VoicePhase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Stateful orchestrator for the Emma AR Mini-App Platform.
 * Bridges live camera frames, Emma Cloud Vision (/wlchat/ws), VoiceController,
 * NotificationInboxStore, and the declarative Custom Lens SDK.
 */
class ArPlatformController(
    private val container: AppContainer,
    private val scope: CoroutineScope
) {
    private val storage = container.storage
    private val chat = container.chatClient
    private val voice = container.voiceController

    private val _state = MutableStateFlow(
        ArPlatformUiState(
            activeLensId = storage.getArActiveLensId(),
            installedLenses = ArLensRegistry.loadInstalledLenses(storage),
            optics = runCatching { ArDisplayOptics.valueOf(storage.getArOpticsMode()) }
                .getOrDefault(ArDisplayOptics.FULL_COLOR_OLED),
            glassesSimulatorMode = storage.isArGlassesSimEnabled(),
            caughtPokedex = ArLensRegistry.loadCaughtPokedex(storage),
            isSignedIn = container.authRepository.isSignedIn()
        )
    )
    val state: StateFlow<ArPlatformUiState> = _state.asStateFlow()

    private var scanJob: Job? = null
    private var latestFrameProvider: (() -> ByteArray?)? = null

    init {
        observeSharedStreams()
    }

    fun attachFrameProvider(provider: (() -> ByteArray?)?) {
        latestFrameProvider = provider
    }

    fun updateHardwareStatus(status: ArHardwareStatus) {
        _state.update { it.copy(hardwareStatus = status) }
    }

    fun updateHeadPose(pose: ArHeadPose) {
        _state.update { it.copy(headPose = pose) }
    }

    fun onLocalScouterEnergy(power: Long) {
        _state.update { it.copy(liveScouterEnergy = power) }
    }

    fun onQrHint(qr: String) {
        _state.update { it.copy(detectedQrHint = qr) }
    }

    fun dismissQrHint() {
        _state.update { it.copy(detectedQrHint = null) }
    }

    fun selectLens(lensId: String) {
        val installed = _state.value.installedLenses
        val target = installed.firstOrNull { it.id == lensId } ?: return
        storage.setArActiveLensId(target.id)
        _state.update { it.copy(activeLensId = target.id, statusToast = "${target.iconGlyph} ${target.name}") }
    }

    fun cycleLens(step: Int) {
        val list = _state.value.installedLenses
        if (list.isEmpty()) return
        val idx = list.indexOfFirst { it.id == _state.value.activeLensId }.coerceAtLeast(0)
        val nextIdx = (idx + step).mod(list.size)
        selectLens(list[nextIdx].id)
    }

    fun cycleOptics() {
        val next = _state.value.optics.next()
        storage.setArOpticsMode(next.name)
        _state.update { it.copy(optics = next, statusToast = "Optics: ${next.label}") }
    }

    fun toggleGlassesSimulator() {
        val next = !_state.value.glassesSimulatorMode
        storage.setArGlassesSimEnabled(next)
        _state.update { it.copy(glassesSimulatorMode = next) }
    }

    fun toggleSpeakReadouts() {
        _state.update { cur ->
            val next = !cur.speakReadouts
            if (!next) voice.stopSpeaking()
            cur.copy(speakReadouts = next)
        }
    }

    fun toggleContinuousHandsFree() {
        _state.update { it.copy(continuousHandsFree = !it.continuousHandsFree) }
    }

    fun setOcrTargetLanguage(lang: String) {
        _state.update { it.copy(ocrTargetLang = lang) }
    }

    fun clearToast() {
        _state.update { it.copy(statusToast = null) }
    }

    fun installStarterOrCustomLens(lens: CustomLensManifest) {
        val updated = ArLensRegistry.saveCustomLens(storage, lens)
        storage.setArActiveLensId(lens.id)
        _state.update {
            it.copy(
                installedLenses = updated,
                activeLensId = lens.id,
                statusToast = "Installed ${lens.name}"
            )
        }
    }

    fun removeCustomLens(lensId: String) {
        val updated = ArLensRegistry.removeCustomLens(storage, lensId)
        val nextActive = if (_state.value.activeLensId == lensId) ArLensRegistry.LENS_SCOUTER else _state.value.activeLensId
        storage.setArActiveLensId(nextActive)
        _state.update { it.copy(installedLenses = updated, activeLensId = nextActive, statusToast = "Removed lens") }
    }

    fun importLensJson(rawJson: String) {
        ArLensRegistry.importLensManifestJson(rawJson).fold(
            onSuccess = { installStarterOrCustomLens(it) },
            onFailure = { e -> _state.update { it.copy(statusToast = e.message ?: "Invalid Lens JSON") } }
        )
    }

    fun catchCurrentPokemon() {
        val entry = _state.value.pokedexEntry ?: return
        val updated = ArLensRegistry.saveCaughtPokedexEntry(storage, entry)
        _state.update {
            it.copy(
                caughtPokedex = updated,
                lastCaughtFlashMs = System.currentTimeMillis(),
                statusToast = "Gotcha! ${entry.name} registered to MonsterDex (#${entry.dexNumber})!"
            )
        }
        if (_state.value.speakReadouts) {
            speakLine("Gotcha! ${entry.name} was registered to your MonsterDex.")
        }
    }

    /**
     * Generates a brand-new declarative AR Lens from a user idea via Olvie AI and activates it live!
     */
    fun generateCustomLensWithEmma(idea: String) {
        val trimmed = idea.trim()
        if (trimmed.isBlank()) return
        if (!container.authRepository.isSignedIn()) {
            val offlineLens = ArVisionParsers.parseGeneratedLensManifest("", trimmed)
            installStarterOrCustomLens(offlineLens)
            return
        }
        scope.launch(Dispatchers.IO) {
            _state.update { it.copy(isGeneratingLens = true, scanStatusText = "Olvie is building your AR Lens…") }
            val result = chat.completeStateless(
                systemPrompt = "You output ONLY valid JSON for the Olvie AR Lens Platform SDK.",
                userPrompt = ArVisionParsers.buildLensGeneratorPrompt(trimmed),
                model = storage.getSelectedModel()
            )
            result.fold(
                onSuccess = { raw ->
                    val manifest = ArVisionParsers.parseGeneratedLensManifest(raw, trimmed)
                    val updated = ArLensRegistry.saveCustomLens(storage, manifest)
                    storage.setArActiveLensId(manifest.id)
                    _state.update {
                        it.copy(
                            installedLenses = updated,
                            activeLensId = manifest.id,
                            isGeneratingLens = false,
                            scanStatusText = "",
                            statusToast = "Built & launched ${manifest.iconGlyph} ${manifest.name}!"
                        )
                    }
                },
                onFailure = { e ->
                    _state.update {
                        it.copy(
                            isGeneratingLens = false,
                            scanStatusText = "",
                            statusToast = e.message ?: "Could not generate lens."
                        )
                    }
                }
            )
        }
    }

    /**
     * Triggers an immediate scan on the active AR Mini-App using the live camera frame.
     */
    fun triggerActiveLensScan(voiceQuery: String = "") {
        val activeLens = _state.value.activeLens
        val frameBytes = latestFrameProvider?.invoke()
        if (!container.authRepository.isSignedIn()) {
            handleOfflinePreviewScan(activeLens)
            return
        }
        if (frameBytes == null && activeLens.id != ArLensRegistry.LENS_EMMA_VISION) {
            _state.update { it.copy(statusToast = "Camera warming up — try again in a second.") }
            return
        }
        scanJob?.cancel()
        scanJob = scope.launch(Dispatchers.IO) {
            runMultimodalLensTurn(activeLens, frameBytes, voiceQuery)
        }
    }

    /**
     * Starts or interrupts hands-free Emma Voice tied directly to the current live camera view.
     */
    fun triggerVoiceTurn() {
        when (voice.phase.value) {
            VoicePhase.SPEAKING -> {
                voice.stopSpeaking()
                startListeningForAr()
            }
            VoicePhase.LISTENING -> voice.finishListening()
            VoicePhase.TRANSCRIBING, VoicePhase.THINKING -> {
                scanJob?.cancel()
                chat.abortActiveTurn()
                voice.setPhase(VoicePhase.IDLE)
                _state.update { it.copy(isScanning = false, scanStatusText = "") }
            }
            else -> startListeningForAr()
        }
    }

    fun release() {
        scanJob?.cancel()
        voice.stopListening()
        voice.stopSpeaking()
        latestFrameProvider = null
    }

    private fun startListeningForAr() {
        voice.startListening(
            engine = storage.getVoiceEngine(),
            lang = storage.getLanguage(),
            onTranscript = { transcript ->
                _state.update { it.copy(liveCaptions = transcript, visionPrompt = transcript) }
                triggerActiveLensScan(voiceQuery = transcript)
            },
            onError = { err ->
                _state.update { it.copy(statusToast = err) }
            }
        )
    }

    private suspend fun runMultimodalLensTurn(
        lens: CustomLensManifest,
        frameBytes: ByteArray?,
        voiceQuery: String
    ) {
        _state.update {
            it.copy(
                isScanning = true,
                scanStatusText = "Scanning with ${lens.name}…",
                visionPrompt = voiceQuery.ifBlank { it.visionPrompt }
            )
        }
        voice.setPhase(VoicePhase.THINKING)

        val uploadedRef = if (frameBytes != null) {
            chat.uploadAttachment("olvie_ar_${lens.id}.jpg", "image/jpeg", frameBytes).getOrNull()?.ref
        } else null

        val convId = ensureArConversationId()
        if (convId == null) {
            _state.update { it.copy(isScanning = false, scanStatusText = "", statusToast = "Couldn't connect to Olvie.") }
            voice.setPhase(VoicePhase.IDLE)
            return
        }

        val prompt = when (lens.id) {
            ArLensRegistry.LENS_SCOUTER -> ArVisionParsers.buildScouterPrompt(voiceQuery)
            ArLensRegistry.LENS_POKEDEX -> ArVisionParsers.buildPokedexPrompt(voiceQuery)
            ArLensRegistry.LENS_OCR_TRANSLATE -> ArVisionParsers.buildOcrPrompt(_state.value.ocrTargetLang, voiceQuery)
            ArLensRegistry.LENS_EMMA_VISION -> ArVisionParsers.buildVisionPrompt(voiceQuery)
            else -> ArVisionParsers.buildCustomLensPrompt(lens, voiceQuery)
        }

        val buf = StringBuilder()
        var turnError: String? = null
        chat.streamMessage(
            convId = convId,
            text = prompt,
            attachments = listOfNotNull(uploadedRef),
            model = storage.getSelectedModel(),
            lang = storage.getLanguage()
        ) { ev ->
            when (ev) {
                is StreamEvent.Delta -> {
                    buf.append(ev.text)
                    if (lens.id == ArLensRegistry.LENS_EMMA_VISION) {
                        _state.update { it.copy(visionAnswer = buf.toString()) }
                    }
                }
                is StreamEvent.Reset -> buf.setLength(0)
                is StreamEvent.Error -> turnError = ev.message
                else -> Unit
            }
        }

        val raw = buf.toString().trim()
        if (turnError != null && raw.isBlank()) {
            _state.update { it.copy(isScanning = false, scanStatusText = "", statusToast = turnError) }
            voice.setPhase(VoicePhase.IDLE)
            return
        }

        val spoken = applyLensOutput(lens, raw)
        _state.update { it.copy(isScanning = false, scanStatusText = "") }
        if (_state.value.speakReadouts && spoken.isNotBlank()) {
            speakLine(spoken) {
                if (_state.value.continuousHandsFree) {
                    startListeningForAr()
                }
            }
        } else {
            voice.setPhase(VoicePhase.IDLE)
        }
    }

    private fun applyLensOutput(lens: CustomLensManifest, raw: String): String {
        return when (lens.id) {
            ArLensRegistry.LENS_SCOUTER -> {
                val reading = ArVisionParsers.parseScouterReading(raw, _state.value.liveScouterEnergy)
                _state.update { it.copy(scouterReading = reading) }
                val prefix = if (reading.isOver9000) "It's over nine thousand! Power level ${reading.powerLevel}! " else "Power level ${reading.powerLevel}. "
                "$prefix${reading.scouterQuip}"
            }
            ArLensRegistry.LENS_POKEDEX -> {
                val entry = ArVisionParsers.parsePokedexEntry(raw)
                _state.update { it.copy(pokedexEntry = entry) }
                "${entry.name}, the ${entry.species}. ${entry.types.joinToString(" and ")} type. ${entry.entryText}"
            }
            ArLensRegistry.LENS_OCR_TRANSLATE -> {
                val ocr = ArVisionParsers.parseOcrOverlay(raw, _state.value.ocrTargetLang)
                _state.update { it.copy(ocrResult = ocr) }
                ocr.summary
            }
            ArLensRegistry.LENS_EMMA_VISION -> {
                _state.update { it.copy(visionAnswer = raw) }
                raw
            }
            else -> {
                val res = ArVisionParsers.parseCustomLensResult(raw, lens)
                _state.update { it.copy(customLensResult = res) }
                res.spokenLine.ifBlank { res.subtitle }
            }
        }
    }

    private fun handleOfflinePreviewScan(lens: CustomLensManifest) {
        when (lens.id) {
            ArLensRegistry.LENS_SCOUTER -> {
                val local = ArVisionParsers.buildOfflineScouterReading(_state.value.liveScouterEnergy)
                _state.update { it.copy(scouterReading = local, statusToast = "Local Scouter Lock (Sign in for AI Vision)") }
                if (_state.value.speakReadouts) speakLine(local.scouterQuip)
            }
            else -> {
                _state.update {
                    it.copy(statusToast = "Sign in to Olvie to power ${lens.name} with live Vision AI.")
                }
            }
        }
    }

    private suspend fun ensureArConversationId(): String? {
        storage.getArConversationId()?.takeIf { it.isNotBlank() }?.let { return it }
        val created = chat.createConversation().getOrNull()?.id ?: return null
        storage.setArConversationId(created)
        return created
    }

    private fun speakLine(text: String, onFinished: () -> Unit = {}) {
        voice.speak(
            text = text,
            engine = storage.getVoiceEngine(),
            lang = storage.getLanguage(),
            onFinished = onFinished
        )
    }

    private fun observeSharedStreams() {
        scope.launch {
            voice.phase.collect { p -> _state.update { it.copy(voicePhase = p) } }
        }
        scope.launch {
            voice.amplitude.collect { amp -> _state.update { it.copy(voiceAmplitude = amp) } }
        }
        scope.launch {
            voice.partialTranscript.collect { part ->
                if (part.isNotBlank()) _state.update { it.copy(liveCaptions = part) }
            }
        }
        scope.launch {
            container.notificationInbox.items.collect { items ->
                _state.update { it.copy(latestNotification = items.lastOrNull()) }
            }
        }
    }
}
