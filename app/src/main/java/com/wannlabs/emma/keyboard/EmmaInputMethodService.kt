package com.wannlabs.emma.keyboard

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import androidx.core.view.WindowInsetsControllerCompat
import com.wannlabs.emma.assistant.AssistantOverlayActivity
import com.wannlabs.emma.core.AdaptiveReplyOption
import com.wannlabs.emma.core.EmmaApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Full Gboard-grade Emma Android Keyboard (InputMethodService).
 * Features:
 * - Zero-latency Canvas KeyPadView with crisp vector icons & Android 15 edge-to-edge nav bar insets
 * - 36,000-word EN/FR dictionary + QWERTY-proximity autocorrect + 1-tap Backspace auto-correct undo
 * - Glide/swipe typing, spacebar cursor trackpad, backspace swipe-left word delete, long-press accents
 * - On-demand Emma AI adaptive reply bar matched to your writing habits + Privacy Shield
 */
class EmmaInputMethodService : InputMethodService(), EmmaKeyboardCallbacks {

    private val imeScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val controller = EmmaKeyboardController()
    private var keyboardView: EmmaKeyboardView? = null
    private var activeGenJob: Job? = null
    private var enterLabel: String = "↵"
    private var enterAction: EnterAction = EnterAction.ENTER

    private var lastInsertedPrompt: String = ""
    private var lastInsertedReply: String = ""
    private var lastInsertedChannel: String = "keyboard"
    private var clipboardManager: ClipboardManager? = null
    private var lastSyncedClipSignature: String = ""
    private var lastKnownWidthDp: Int = 0

    private fun currentAvailableWidthDp(): Int {
        if (lastKnownWidthDp > 0) return lastKnownWidthDp
        val dm = resources.displayMetrics
        return if (dm.density > 0f) (dm.widthPixels / dm.density).toInt() else resources.configuration.screenWidthDp
    }

    private fun syncLayoutPreferences(widthDp: Int = currentAvailableWidthDp()) {
        val prefs = runCatching { EmmaApp.containerOf(applicationContext).storage.getKeyboardPreferences() }
            .getOrDefault(com.wannlabs.emma.core.KeyboardPreferences())
        controller.applyDisplayAndPreferences(
            availableWidthDp = widthDp,
            layoutModePref = prefs.layoutMode,
            keyPopupEnabled = prefs.keyPopupEnabled,
            showNumberRowInCompact = prefs.showNumberRowInCompact,
            hapticsEnabled = prefs.hapticFeedbackEnabled,
            keyHeightScale = prefs.keyHeightScale
        )
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        lastKnownWidthDp = newConfig.screenWidthDp.takeIf { it > 0 } ?: currentAvailableWidthDp()
        syncLayoutPreferences(lastKnownWidthDp)
        renderNow()
    }

    private val primaryClipListener = ClipboardManager.OnPrimaryClipChangedListener {
        syncSystemClipboard(fromListener = true)
        renderNow()
    }

    private fun wordEngine(): WordEngine = EmmaApp.containerOf(applicationContext).wordEngine
    private fun clipboardEngine(): ClipboardHistoryEngine = EmmaApp.containerOf(applicationContext).clipboardHistory

    override fun onCreate() {
        super.onCreate()
        clipboardManager = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        runCatching { clipboardManager?.addPrimaryClipChangedListener(primaryClipListener) }
        syncSystemClipboard(fromListener = false)
        imeScope.launch(Dispatchers.IO) { wordEngine().ensureLoaded(applicationContext) }
    }

    override fun onCreateInputView(): View {
        styleImeWindow()
        val view = EmmaKeyboardView(this, this)
        keyboardView = view
        renderNow()
        return view
    }

    override fun onWindowShown() {
        super.onWindowShown()
        com.wannlabs.emma.launcher.EmmaTaskbarController.setKeyboardVisible(true)
        styleImeWindow()
        syncLayoutPreferences()
        syncSystemClipboard(fromListener = false)
        renderNow()
    }

    override fun onWindowHidden() {
        com.wannlabs.emma.launcher.EmmaTaskbarController.setKeyboardVisible(false)
        super.onWindowHidden()
    }

    private fun styleImeWindow() {
        val w = window?.window ?: return
        @Suppress("DEPRECATION")
        w.navigationBarColor = KeyboardTheme.BG_KEYBOARD
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            w.isNavigationBarContrastEnforced = false
        }
        WindowInsetsControllerCompat(w, w.decorView).isAppearanceLightNavigationBars = false
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        styleImeWindow()
        val container = EmmaApp.containerOf(applicationContext)
        imeScope.launch(Dispatchers.IO) { container.wordEngine.ensureLoaded(applicationContext) }

        val imeOpts = info?.imeOptions ?: 0
        enterLabel = EmmaKeyboardController.resolveEnterLabel(imeOpts)
        enterAction = KeyboardLayouts.resolveEnterAction(imeOpts)
        val before = readBeforeCursor(200)
        val sensitive = EmmaKeyboardController.isSensitiveInputType(info?.inputType ?: 0, imeOpts)
        val pred = if (sensitive) {
            WordPrediction(emptyList(), "")
        } else {
            container.wordEngine.predict(
                textBeforeCursor = before,
                autoCorrectEnabled = !EmmaKeyboardController.isNoAutoCorrectField(info?.inputType ?: 0),
                preferFrench = controller.state.frenchMode
            )
        }
        controller.onStartInput(
            packageName = info?.packageName,
            inputType = info?.inputType ?: 0,
            recentNotifications = container.notificationInbox.items.value,
            currentTextBeforeCursor = before,
            imeOptions = imeOpts,
            prediction = pred
        )
        syncLayoutPreferences()
        syncSystemClipboard(fromListener = false)
        renderNow()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        activeGenJob?.cancel()
        com.wannlabs.emma.launcher.EmmaTaskbarController.setKeyboardVisible(false)
        captureCompletedMessageForLearning()
        super.onFinishInputView(finishingInput)
    }

    override fun onDestroy() {
        com.wannlabs.emma.launcher.EmmaTaskbarController.setKeyboardVisible(false)
        runCatching { clipboardManager?.removePrimaryClipChangedListener(primaryClipListener) }
        imeScope.cancel()
        super.onDestroy()
    }

    override fun onKeyPressed(spec: KeySpec) {
        val ic = currentInputConnection ?: return
        when (spec.special) {
            SpecialKey.SHIFT -> {
                controller.toggleShift()
                renderNow()
            }
            SpecialKey.BACKSPACE -> handleBackspace(ic)
            SpecialKey.MODE_SYMBOLS -> {
                controller.setPage(KeyboardPage.SYMBOLS_1)
                renderNow()
            }
            SpecialKey.MODE_SYMBOLS_2 -> {
                controller.setPage(KeyboardPage.SYMBOLS_2)
                renderNow()
            }
            SpecialKey.MODE_ALPHA -> {
                controller.setPage(KeyboardPage.ALPHA)
                renderNow()
            }
            SpecialKey.EMOJI -> {
                val target = if (controller.state.page == KeyboardPage.EMOJI) KeyboardPage.ALPHA else KeyboardPage.EMOJI
                controller.setPage(target)
                renderNow()
            }
            SpecialKey.GLOBE -> switchToNextKeyboard()
            SpecialKey.SPACE -> handleSpace(ic)
            SpecialKey.ENTER -> handleEnter(ic)
            null -> {
                ic.commitText(spec.output, 1)
                controller.onCharacterTyped(spec.output)
                refreshPredictions()
            }
        }
    }

    override fun onAltCharSelected(text: String) {
        val ic = currentInputConnection ?: return
        ic.commitText(text, 1)
        controller.onCharacterTyped(text)
        refreshPredictions()
    }

    override fun onSpaceLongPress() {
        controller.toggleFrenchMode()
        refreshPredictions()
    }

    override fun onCursorMove(delta: Int) {
        val ic = currentInputConnection ?: return
        val keyCode = if (delta < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
        sendDownUpKeyEvents(keyCode)
        controller.clearAutoCorrectRevert()
        refreshPredictions()
    }

    override fun onDeleteWordSwipe() {
        val ic = currentInputConnection ?: return
        val fullBefore = readFullInputText()
        if (fullBefore.isEmpty()) return
        if (!controller.state.canUndoInsert) {
            controller.recordBeforeInsert(fullBefore)
        }
        val before = readBeforeCursor(64)
        if (before.isEmpty()) return
        var i = before.length - 1
        while (i >= 0 && before[i].isWhitespace()) i--
        while (i >= 0 && !before[i].isWhitespace()) i--
        val deleteCount = before.length - (i + 1)
        if (deleteCount > 0) {
            ic.deleteSurroundingText(deleteCount, 0)
            refreshPredictions()
        }
    }

    override fun onGlideCompleted(pathChars: List<Char>) {
        val ic = currentInputConnection ?: return
        if (controller.state.sensitiveField) return
        val before = readBeforeCursor(120)
        val prevWord = WordEngine.tokenize(before).lastOrNull()
        val matches = wordEngine().matchGlide(pathChars, controller.state.frenchMode, prevWord)
        val top = matches.firstOrNull() ?: return

        val cased = when (controller.state.shift) {
            ShiftState.CAPS_LOCK -> top.uppercase()
            ShiftState.ONCE -> top.replaceFirstChar { it.uppercase() }
            ShiftState.OFF -> top
        }
        val needsLeadingSpace = before.isNotEmpty() && !before.last().isWhitespace() && before.last() !in "([{\"'"
        val insert = if (needsLeadingSpace) " $cased" else cased

        controller.recordBeforeInsert(readFullInputText())
        ic.commitText(insert, 1)
        wordEngine().recordAcceptedWord(cased)
        controller.onCharacterTyped(cased)

        val updatedBefore = readBeforeCursor(200)
        val nextPred = WordPrediction(
            suggestions = matches.map {
                if (controller.state.shift == ShiftState.ONCE) it.replaceFirstChar { c -> c.uppercase() } else it
            },
            activePrefix = cased,
            autoCommitCandidate = null
        )
        controller.onTextCursorUpdated(updatedBefore, nextPred)
        renderNow()
    }

    override fun onPredictionSelected(word: String) {
        val ic = currentInputConnection ?: return
        val before = readBeforeCursor(200)
        val prefix = controller.state.prediction.activePrefix

        ic.beginBatchEdit()
        if (prefix.isNotEmpty() && before.endsWith(prefix)) {
            ic.deleteSurroundingText(prefix.length, 0)
            ic.commitText("$word ", 1)
        } else {
            val needsLeadingSpace = before.isNotEmpty() && !before.last().isWhitespace() && before.last() !in "([{\"'"
            ic.commitText(if (needsLeadingSpace) " $word " else "$word ", 1)
        }
        ic.endBatchEdit()

        if (!controller.state.sensitiveField) {
            wordEngine().recordAcceptedWord(word)
        }
        controller.clearAutoCorrectRevert()
        refreshPredictions()
    }

    override fun onToggleAiBar() {
        controller.toggleAiBar()
        renderNow()
    }

    override fun onStyleChipClicked(chip: KeyboardStyleChip) {
        if (controller.state.sensitiveField) return
        val requestedType = if (chip.id == "match_me") null else chip.id
        val register = if (chip.id == "match_me") controller.state.registerFilter else chip.register
        requestEmmaSuggestions(
            register = register,
            responseTypeId = requestedType,
            instruction = chip.instruction
        )
    }

    override fun onCycleRegister() {
        controller.cycleRegisterFilter()
        renderNow()
    }

    override fun onEmmaMagicClicked() {
        if (controller.state.sensitiveField) return
        requestEmmaSuggestions(
            register = controller.state.registerFilter,
            responseTypeId = null,
            instruction = ""
        )
    }

    override fun onEmojiClicked() {
        val target = if (controller.state.page == KeyboardPage.EMOJI) KeyboardPage.ALPHA else KeyboardPage.EMOJI
        controller.setPage(target)
        renderNow()
    }

    override fun onVoiceMicClicked() {
        runCatching {
            val intent = Intent(this, AssistantOverlayActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        }
    }

    override fun onSuggestionSelected(option: AdaptiveReplyOption) {
        val ic = currentInputConnection ?: return
        val existing = readFullInputText()
        val snap = controller.state
        controller.recordBeforeInsert(existing)

        ic.beginBatchEdit()
        if (existing.isNotEmpty()) {
            ic.setSelection(0, existing.length)
        }
        ic.commitText(option.reply, 1)
        ic.endBatchEdit()

        controller.clearSuggestions()
        refreshPredictions()

        if (!snap.sensitiveField) {
            val promptCtx = (snap.latestIncoming?.text?.takeIf { it.isNotBlank() }
                ?: existing.ifBlank { "Keyboard reply (${option.label})" })
            lastInsertedPrompt = promptCtx
            lastInsertedReply = option.reply
            lastInsertedChannel = snap.channelContext.channel
            val container = EmmaApp.containerOf(applicationContext)
            imeScope.launch {
                container.writingStyleClient.reportOutcome(
                    source = "emma_android_keyboard",
                    outcome = "positive",
                    reason = "suggestion_inserted",
                    prompt = promptCtx,
                    output = option.reply,
                    metadata = mapOf("channel" to lastInsertedChannel, "typeId" to option.typeId)
                )
            }
        }
    }

    override fun onDismissSuggestions() {
        controller.clearSuggestions()
        renderNow()
    }

    override fun onUndoInsert() {
        val ic = currentInputConnection ?: return
        val prev = controller.consumeUndoDraft() ?: return
        val current = readFullInputText()
        ic.beginBatchEdit()
        ic.setSelection(0, current.length)
        ic.commitText(prev, 1)
        ic.endBatchEdit()
        refreshPredictions()

        if (!controller.state.sensitiveField && lastInsertedReply.isNotBlank()) {
            val p = lastInsertedPrompt
            val r = lastInsertedReply
            val ch = lastInsertedChannel
            lastInsertedReply = ""
            val container = EmmaApp.containerOf(applicationContext)
            imeScope.launch {
                container.writingStyleClient.reportOutcome(
                    source = "emma_android_keyboard",
                    outcome = "negative",
                    reason = "suggestion_undone",
                    prompt = p,
                    output = r,
                    metadata = mapOf("channel" to ch)
                )
            }
        }
    }

    override fun onToggleClipboardPanel() {
        syncSystemClipboard(fromListener = false)
        controller.toggleClipboardPage()
        renderNow()
    }

    override fun onPasteClipClicked(item: ClipboardItem) {
        val ic = currentInputConnection ?: return
        if (!controller.state.sensitiveField) {
            controller.recordBeforeInsert(readFullInputText())
        }
        controller.clearAutoCorrectRevert()
        ic.commitText(item.text, 1)
        controller.dismissQuickPaste(item.id)
        refreshClipboardUiState()
        refreshPredictions()
    }

    override fun onPasteCurrentClipboard() {
        val ic = currentInputConnection ?: return
        syncSystemClipboard(fromListener = false)
        val liveText = readPrimaryClipText()?.first
        if (!liveText.isNullOrEmpty()) {
            if (!controller.state.sensitiveField) {
                controller.recordBeforeInsert(readFullInputText())
            }
            controller.clearAutoCorrectRevert()
            ic.commitText(liveText, 1)
            controller.dismissQuickPaste()
            refreshClipboardUiState()
            refreshPredictions()
            return
        }
        ic.performContextMenuAction(android.R.id.paste)
        controller.dismissQuickPaste()
        refreshPredictions()
    }

    override fun onDismissQuickPaste() {
        controller.dismissQuickPaste()
        renderNow()
    }

    override fun onTogglePinClip(id: String) {
        if (clipboardEngine().togglePin(id)) {
            persistClipboardAsync()
            refreshClipboardUiState()
            renderNow()
        }
    }

    override fun onDeleteClip(id: String) {
        if (clipboardEngine().deleteItem(id)) {
            persistClipboardAsync()
            refreshClipboardUiState()
            renderNow()
        }
    }

    override fun onClearRecentClips() {
        if (clipboardEngine().clearUnpinned() > 0) {
            persistClipboardAsync()
        }
        refreshClipboardUiState()
        renderNow()
    }

    private fun persistClipboardAsync() {
        val snap = clipboardEngine().persistableSnapshot()
        val storage = EmmaApp.containerOf(applicationContext).storage
        imeScope.launch(Dispatchers.IO) { storage.setClipboardHistory(snap) }
    }

    private fun readPrimaryClipText(): Triple<String, Long, Boolean>? {
        val cm = clipboardManager ?: return null
        val clip = runCatching { cm.primaryClip }.getOrNull() ?: return null
        if (clip.itemCount <= 0) return null
        val text = runCatching { clip.getItemAt(0)?.coerceToText(this)?.toString() }.getOrNull().orEmpty()
        if (text.isBlank()) return null
        val desc = clip.description
        val ts = runCatching { desc?.timestamp ?: 0L }.getOrDefault(0L)
        val isSensitive = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            desc?.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false) == true
        } else {
            desc?.extras?.getBoolean("android.content.extra.IS_SENSITIVE", false) == true
        }
        return Triple(text, ts, isSensitive)
    }

    override fun onToggleSplitMode() {
        val storage = EmmaApp.containerOf(applicationContext).storage
        val current = storage.getKeyboardPreferences()
        val nextMode = if (controller.state.splitMode) "full" else "split"
        storage.setKeyboardPreferences(current.copy(layoutMode = nextMode))
        syncLayoutPreferences()
        renderNow()
    }

    override fun onAvailableWidthChanged(widthDp: Int) {
        if (widthDp <= 0) return
        lastKnownWidthDp = widthDp
        syncLayoutPreferences(widthDp)
        renderNow()
    }

    private fun syncSystemClipboard(fromListener: Boolean) {
        val now = System.currentTimeMillis()
        val live = readPrimaryClipText()
        if (live != null) {
            val (text, clipTs, isSensitive) = live
            val sig = "$clipTs|${text.hashCode()}|${text.length}|$isSensitive"
            val effectiveTs = if (clipTs > 0L) clipTs else now
            if (fromListener || sig != lastSyncedClipSignature) {
                lastSyncedClipSignature = sig
                if (fromListener) controller.clearDismissedQuickPaste()
                val recorded = clipboardEngine().recordClip(text, effectiveTs, isSensitive)
                if (recorded != null && !isSensitive) {
                    persistClipboardAsync()
                }
            }
        }
        refreshClipboardUiState(now, live)
    }

    private fun refreshClipboardUiState(
        nowMs: Long = System.currentTimeMillis(),
        liveClip: Triple<String, Long, Boolean>? = readPrimaryClipText()
    ) {
        val items = clipboardEngine().items(nowMs)
        val quickPaste = clipboardEngine().quickPasteItem(nowMs, controller.dismissedQuickPasteId)
        controller.updateClipboardState(
            items = items,
            quickPaste = quickPaste,
            hasContent = liveClip != null || items.isNotEmpty()
        )
    }

    private fun handleBackspace(ic: InputConnection) {
        // 1. Instant Gboard-style 1-tap Backspace revert if the user just got auto-corrected
        val revert = controller.consumeAutoCorrectRevert()
        if (revert != null) {
            val before = readBeforeCursor(revert.committedWithSpace.length + 2)
            if (before.endsWith(revert.committedWithSpace)) {
                ic.beginBatchEdit()
                ic.deleteSurroundingText(revert.committedWithSpace.length, 0)
                ic.commitText(revert.originalTyped, 1)
                ic.endBatchEdit()
                wordEngine().recordRejectedAutoCorrect(revert.originalTyped)
                refreshPredictions()
                return
            }
        }

        val selected = ic.getSelectedText(0)
        if (!selected.isNullOrEmpty()) {
            ic.commitText("", 1)
        } else {
            ic.deleteSurroundingText(1, 0)
        }
        refreshPredictions()
    }

    private fun handleSpace(ic: InputConnection) {
        val before = readBeforeCursor(200)

        // 1. Double-space converts trailing space to ". "
        if (controller.shouldConvertDoubleSpace(before)) {
            ic.beginBatchEdit()
            ic.deleteSurroundingText(1, 0)
            ic.commitText(". ", 1)
            ic.endBatchEdit()
            controller.clearAutoCorrectRevert()
            refreshPredictions()
            return
        }

        // 2. Smart QWERTY autocorrect on Space (reversible with 1 tap of Backspace!)
        val snap = controller.state
        val autoWord = snap.prediction.autoCommitCandidate
        val prefix = snap.prediction.activePrefix
        if (!snap.sensitiveField && !snap.noAutoCorrectField && autoWord != null &&
            prefix.isNotEmpty() && before.endsWith(prefix)
        ) {
            val committed = "$autoWord "
            ic.beginBatchEdit()
            ic.deleteSurroundingText(prefix.length, 0)
            ic.commitText(committed, 1)
            ic.endBatchEdit()
            controller.recordAutoCorrect(prefix, committed)
            wordEngine().recordAcceptedWord(autoWord)
            refreshPredictions()
            return
        }

        controller.clearAutoCorrectRevert()
        ic.commitText(" ", 1)
        refreshPredictions()
    }

    private fun handleEnter(ic: InputConnection) {
        captureCompletedMessageForLearning()
        controller.clearAutoCorrectRevert()
        val action = currentInputEditorInfo?.imeOptions?.and(EditorInfo.IME_MASK_ACTION) ?: EditorInfo.IME_ACTION_NONE
        val handled = if (action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
            ic.performEditorAction(action)
        } else {
            false
        }
        if (!handled) {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        }
        refreshPredictions()
    }

    private fun refreshPredictions() {
        val before = readBeforeCursor(200)
        val snap = controller.state
        val pred = if (snap.sensitiveField) {
            WordPrediction(emptyList(), "")
        } else {
            wordEngine().predict(
                textBeforeCursor = before,
                autoCorrectEnabled = !snap.noAutoCorrectField,
                preferFrench = snap.frenchMode
            )
        }
        controller.onTextCursorUpdated(before, pred)
        renderNow()
    }

    private fun renderNow() {
        keyboardView?.render(controller.state, enterLabel, enterAction)
    }

    private fun requestEmmaSuggestions(register: String, responseTypeId: String?, instruction: String) {
        val container = EmmaApp.containerOf(applicationContext)
        val snap = controller.state
        val currentDraft = readFullInputText()
        val incoming = snap.latestIncoming?.text.orEmpty()
        val sender = snap.latestIncoming?.sender.orEmpty()
        val lang = container.storage.getLanguage()

        activeGenJob?.cancel()
        controller.setLoading(true, "Olvie drafting…")
        renderNow()

        activeGenJob = imeScope.launch {
            val bundle = container.writingStyleClient.generateResponses(
                channel = snap.channelContext.channel,
                incomingMessage = incoming,
                currentDraft = currentDraft,
                instruction = instruction,
                senderName = sender,
                contactKey = sender,
                register = register,
                responseTypeId = responseTypeId,
                optionCount = 4,
                language = lang
            )
            val summary = if (!container.authRepository.isSignedIn() && !bundle.fromCloud) {
                "Offline replies (sign in to Olvie for cloud AI)"
            } else {
                bundle.habitSummary
            }
            controller.setSuggestions(bundle.options, summary)
            renderNow()
        }
    }

    private fun captureCompletedMessageForLearning() {
        val snap = controller.state
        if (snap.sensitiveField) return
        val fullText = readFullInputText().trim()
        if (fullText.length < 3) return

        val container = EmmaApp.containerOf(applicationContext)
        container.wordEngine.learnSentence(fullText)

        if (fullText.length >= 10 && container.writingHabitLearner.recordOutgoingSample(fullText)) {
            if (!container.authRepository.isSignedIn()) return
            val sender = snap.latestIncoming?.sender
            imeScope.launch {
                container.writingStyleClient.syncLearnedSample(
                    text = fullText,
                    channel = snap.channelContext.channel,
                    contactKey = sender,
                    contactName = sender
                )
            }
        }
    }

    private fun readBeforeCursor(chars: Int): String =
        currentInputConnection?.getTextBeforeCursor(chars, 0)?.toString().orEmpty()

    private fun readFullInputText(): String {
        val ic = currentInputConnection ?: return ""
        val extracted = ic.getExtractedText(ExtractedTextRequest(), 0)
        if (extracted?.text != null) return extracted.text.toString()
        val before = ic.getTextBeforeCursor(2000, 0)?.toString().orEmpty()
        val after = ic.getTextAfterCursor(2000, 0)?.toString().orEmpty()
        return before + after
    }

    private fun switchToNextKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager ?: return
        val switched = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { switchToNextInputMethod(false) }.getOrDefault(false)
        } else {
            false
        }
        if (!switched) {
            imm.showInputMethodPicker()
        }
    }
}
