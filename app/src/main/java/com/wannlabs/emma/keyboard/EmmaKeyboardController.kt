package com.wannlabs.emma.keyboard

import android.text.InputType
import android.view.inputmethod.EditorInfo
import com.wannlabs.emma.comms.AppChannelContext
import com.wannlabs.emma.comms.WritingHabitLearner
import com.wannlabs.emma.core.AdaptiveReplyOption
import com.wannlabs.emma.core.IncomingNotificationItem

data class AutoCorrectRecord(
    val originalTyped: String,
    val committedWithSpace: String
)

data class KeyboardUiSnapshot(
    val page: KeyboardPage = KeyboardPage.ALPHA,
    val shift: ShiftState = ShiftState.ONCE,
    val frenchMode: Boolean = false,
    val registerFilter: String = "auto",
    val sensitiveField: Boolean = false,
    val noAutoCapField: Boolean = false,
    val noAutoCorrectField: Boolean = false,
    val aiBarOpen: Boolean = false,
    val channelContext: AppChannelContext = AppChannelContext("keyboard", "auto", "Olvie Keyboard"),
    val latestIncoming: IncomingNotificationItem? = null,
    val suggestions: List<AdaptiveReplyOption> = emptyList(),
    val prediction: WordPrediction = WordPrediction(emptyList(), ""),
    val isLoadingSuggestions: Boolean = false,
    val statusText: String = "",
    val canUndoInsert: Boolean = false,
    val quickPasteClip: ClipboardItem? = null,
    val clipboardItems: List<ClipboardItem> = emptyList(),
    val hasClipboardContent: Boolean = false,
    val splitMode: Boolean = false,
    val layoutModePref: String = "auto",
    val keyPopupEnabled: Boolean = true,
    val showNumberRowInCompact: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val keyHeightScale: Float = 1.0f
)

/**
 * Pure state & decision controller for Emma Keyboard (IME).
 * Manages sensitive-field Privacy Shield, InputType-aware auto-caps/autocorrect,
 * shift/caps-lock, double-space period, 1-tap Backspace auto-correct revert,
 * AI toolbar disclosure, and incoming notification matching.
 */
class EmmaKeyboardController {
    var state: KeyboardUiSnapshot = KeyboardUiSnapshot()
        private set

    private var lastShiftTapMs: Long = 0L
    private var lastSpaceTapMs: Long = 0L
    private var previousDraftBeforeInsert: String? = null
    private var pendingAutoCorrectRevert: AutoCorrectRecord? = null
    var dismissedQuickPasteId: String? = null
        private set

    fun onStartInput(
        packageName: String?,
        inputType: Int,
        recentNotifications: List<IncomingNotificationItem>,
        currentTextBeforeCursor: String,
        imeOptions: Int = 0,
        prediction: WordPrediction = WordPrediction(emptyList(), "")
    ): KeyboardUiSnapshot {
        val sensitive = isSensitiveInputType(inputType, imeOptions)
        val noCap = isNoAutoCapField(inputType)
        val noAutoCorrect = isNoAutoCorrectField(inputType)
        val ctx = WritingHabitLearner.resolveAppChannel(packageName)
        val matchedIncoming = if (sensitive) null else findMatchingNotification(packageName, recentNotifications)
        val initialShift = if (!sensitive && !noCap && (currentTextBeforeCursor.isBlank() || endsSentence(currentTextBeforeCursor))) {
            ShiftState.ONCE
        } else {
            ShiftState.OFF
        }
        previousDraftBeforeInsert = null
        pendingAutoCorrectRevert = null
        lastSpaceTapMs = 0L
        state = state.copy(
            page = KeyboardPage.ALPHA,
            shift = initialShift,
            registerFilter = ctx.defaultRegister,
            sensitiveField = sensitive,
            noAutoCapField = noCap,
            noAutoCorrectField = noAutoCorrect,
            aiBarOpen = false,
            channelContext = ctx,
            latestIncoming = matchedIncoming,
            suggestions = emptyList(),
            prediction = if (sensitive) WordPrediction(emptyList(), "") else prediction,
            isLoadingSuggestions = false,
            statusText = when {
                sensitive -> "Private field · Learning & AI paused"
                matchedIncoming != null -> "Replying to ${matchedIncoming.sender}"
                else -> ctx.appLabel
            },
            canUndoInsert = false
        )
        return state
    }

    fun toggleShift(nowMs: Long = System.currentTimeMillis()): KeyboardUiSnapshot {
        val next = when (state.shift) {
            ShiftState.OFF -> ShiftState.ONCE
            ShiftState.ONCE -> if (nowMs - lastShiftTapMs < 420L) ShiftState.CAPS_LOCK else ShiftState.OFF
            ShiftState.CAPS_LOCK -> ShiftState.OFF
        }
        lastShiftTapMs = nowMs
        state = state.copy(shift = next)
        return state
    }

    fun toggleFrenchMode(): KeyboardUiSnapshot {
        state = state.copy(frenchMode = !state.frenchMode)
        return state
    }

    fun applyDisplayAndPreferences(
        availableWidthDp: Int,
        layoutModePref: String,
        keyPopupEnabled: Boolean,
        showNumberRowInCompact: Boolean,
        hapticsEnabled: Boolean,
        keyHeightScale: Float
    ): KeyboardUiSnapshot {
        val split = SplitKeyboardPolicy.shouldUseSplitLayout(layoutModePref, availableWidthDp)
        state = state.copy(
            splitMode = split,
            layoutModePref = layoutModePref,
            keyPopupEnabled = keyPopupEnabled,
            showNumberRowInCompact = showNumberRowInCompact,
            hapticsEnabled = hapticsEnabled,
            keyHeightScale = keyHeightScale.coerceIn(0.9f, 1.2f)
        )
        return state
    }

    fun toggleAiBar(): KeyboardUiSnapshot {
        if (state.sensitiveField) return state
        val opening = !state.aiBarOpen
        state = state.copy(
            aiBarOpen = opening,
            suggestions = if (opening) state.suggestions else emptyList(),
            isLoadingSuggestions = if (opening) state.isLoadingSuggestions else false
        )
        return state
    }

    fun toggleClipboardPage(): KeyboardUiSnapshot {
        val next = if (state.page == KeyboardPage.CLIPBOARD) KeyboardPage.ALPHA else KeyboardPage.CLIPBOARD
        state = state.copy(
            page = next,
            aiBarOpen = if (next == KeyboardPage.CLIPBOARD) false else state.aiBarOpen
        )
        return state
    }

    fun updateClipboardState(
        items: List<ClipboardItem>,
        quickPaste: ClipboardItem?,
        hasContent: Boolean
    ): KeyboardUiSnapshot {
        state = state.copy(
            clipboardItems = items,
            quickPasteClip = quickPaste,
            hasClipboardContent = hasContent
        )
        return state
    }

    fun dismissQuickPaste(clipId: String? = state.quickPasteClip?.id): KeyboardUiSnapshot {
        if (clipId != null) dismissedQuickPasteId = clipId
        state = state.copy(quickPasteClip = null)
        return state
    }

    fun clearDismissedQuickPaste() {
        dismissedQuickPasteId = null
    }

    fun onCharacterTyped(ch: String): KeyboardUiSnapshot {
        pendingAutoCorrectRevert = null
        val nextShift = when (state.shift) {
            ShiftState.CAPS_LOCK -> ShiftState.CAPS_LOCK
            else -> ShiftState.OFF
        }
        state = state.copy(shift = nextShift)
        return state
    }

    fun onTextCursorUpdated(
        textBeforeCursor: String,
        prediction: WordPrediction? = null
    ): KeyboardUiSnapshot {
        val nextShift = if (state.shift == ShiftState.CAPS_LOCK) {
            ShiftState.CAPS_LOCK
        } else {
            val shouldAutoCap = !state.sensitiveField && !state.noAutoCapField &&
                (textBeforeCursor.isBlank() || endsSentence(textBeforeCursor))
            if (shouldAutoCap) ShiftState.ONCE else ShiftState.OFF
        }
        val nextPred = when {
            state.sensitiveField -> WordPrediction(emptyList(), "")
            prediction != null -> prediction
            else -> state.prediction
        }
        state = state.copy(shift = nextShift, prediction = nextPred)
        return state
    }

    fun shouldConvertDoubleSpace(
        textBeforeCursor: String,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        val isDouble = !state.noAutoCorrectField &&
            (nowMs - lastSpaceTapMs) in 1L..340L &&
            textBeforeCursor.length >= 2 &&
            textBeforeCursor.endsWith(" ") &&
            textBeforeCursor[textBeforeCursor.length - 2].isLetterOrDigit()
        lastSpaceTapMs = if (isDouble) 0L else nowMs
        return isDouble
    }

    fun recordAutoCorrect(originalTyped: String, committedWithSpace: String) {
        pendingAutoCorrectRevert = AutoCorrectRecord(originalTyped, committedWithSpace)
    }

    fun consumeAutoCorrectRevert(): AutoCorrectRecord? {
        val rec = pendingAutoCorrectRevert ?: return null
        pendingAutoCorrectRevert = null
        return rec
    }

    fun clearAutoCorrectRevert() {
        pendingAutoCorrectRevert = null
    }

    fun setPage(page: KeyboardPage): KeyboardUiSnapshot {
        state = state.copy(page = page)
        return state
    }

    fun cycleRegisterFilter(): KeyboardUiSnapshot {
        val next = when (state.registerFilter) {
            "auto" -> "professional"
            "professional" -> "non_professional"
            else -> "auto"
        }
        state = state.copy(registerFilter = next)
        return state
    }

    fun setLoading(loading: Boolean, status: String = ""): KeyboardUiSnapshot {
        state = state.copy(
            aiBarOpen = true,
            isLoadingSuggestions = loading,
            statusText = status.ifBlank { state.statusText }
        )
        return state
    }

    fun setSuggestions(options: List<AdaptiveReplyOption>, status: String = ""): KeyboardUiSnapshot {
        state = state.copy(
            suggestions = options,
            isLoadingSuggestions = false,
            statusText = status.ifBlank { "${options.size} styles ready — tap to insert" }
        )
        return state
    }

    fun clearSuggestions(): KeyboardUiSnapshot {
        state = state.copy(suggestions = emptyList(), isLoadingSuggestions = false, aiBarOpen = false)
        return state
    }

    fun recordBeforeInsert(previousDraft: String) {
        previousDraftBeforeInsert = previousDraft
        state = state.copy(canUndoInsert = true)
    }

    fun consumeUndoDraft(): String? {
        val prev = previousDraftBeforeInsert
        previousDraftBeforeInsert = null
        state = state.copy(canUndoInsert = false)
        return prev
    }

    companion object {
        fun isSensitiveInputType(inputType: Int, imeOptions: Int = 0): Boolean {
            if ((imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0) return true
            val cls = inputType and InputType.TYPE_MASK_CLASS
            val variation = inputType and InputType.TYPE_MASK_VARIATION
            if (cls == InputType.TYPE_CLASS_TEXT) {
                if (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
                ) {
                    return true
                }
            }
            if (cls == InputType.TYPE_CLASS_NUMBER && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD) {
                return true
            }
            return false
        }

        fun isNoAutoCapField(inputType: Int): Boolean {
            val cls = inputType and InputType.TYPE_MASK_CLASS
            if (cls != InputType.TYPE_CLASS_TEXT) return true
            val variation = inputType and InputType.TYPE_MASK_VARIATION
            return variation == InputType.TYPE_TEXT_VARIATION_URI ||
                variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS ||
                variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_FILTER
        }

        fun isNoAutoCorrectField(inputType: Int): Boolean {
            val cls = inputType and InputType.TYPE_MASK_CLASS
            if (cls != InputType.TYPE_CLASS_TEXT) return true
            val variation = inputType and InputType.TYPE_MASK_VARIATION
            return variation == InputType.TYPE_TEXT_VARIATION_URI ||
                variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS ||
                variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
        }

        fun resolveEnterLabel(imeOptions: Int): String {
            return when (imeOptions and EditorInfo.IME_MASK_ACTION) {
                EditorInfo.IME_ACTION_SEND -> "Send"
                EditorInfo.IME_ACTION_SEARCH -> "Search"
                EditorInfo.IME_ACTION_GO -> "Go"
                EditorInfo.IME_ACTION_NEXT -> "Next"
                EditorInfo.IME_ACTION_DONE -> "Done"
                else -> "↵"
            }
        }

        fun endsSentence(text: String): Boolean {
            val trimmed = text.trimEnd()
            if (trimmed.isEmpty()) return true
            val last = trimmed.last()
            return (last == '.' || last == '!' || last == '?' || last == '\n') && text.last().isWhitespace()
        }

        fun findMatchingNotification(
            packageName: String?,
            notifications: List<IncomingNotificationItem>
        ): IncomingNotificationItem? {
            if (notifications.isEmpty()) return null
            val pkg = packageName.orEmpty().lowercase()
            val tenMinAgo = System.currentTimeMillis() - 10 * 60_000L
            val exact = notifications
                .asReversed()
                .firstOrNull { n ->
                    n.timestampMs >= tenMinAgo &&
                        (n.packageName.equals(pkg, ignoreCase = true) ||
                            (pkg.contains("messaging") && n.packageName == "sms") ||
                            (pkg.contains("mms") && n.packageName == "sms"))
                }
            if (exact != null) return exact
            val threeMinAgo = System.currentTimeMillis() - 3 * 60_000L
            return notifications.asReversed().firstOrNull { it.timestampMs >= threeMinAgo }
        }
    }
}
