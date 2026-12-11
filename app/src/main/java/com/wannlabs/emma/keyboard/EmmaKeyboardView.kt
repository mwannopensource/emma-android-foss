package com.wannlabs.emma.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.DrawableCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.wannlabs.emma.R
import com.wannlabs.emma.core.AdaptiveReplyOption
import kotlin.math.roundToInt

interface EmmaKeyboardCallbacks {
    fun onKeyPressed(spec: KeySpec)
    fun onAltCharSelected(text: String)
    fun onSpaceLongPress()
    fun onCursorMove(delta: Int)
    fun onDeleteWordSwipe()
    fun onGlideCompleted(pathChars: List<Char>)
    fun onPredictionSelected(word: String)
    fun onToggleAiBar()
    fun onStyleChipClicked(chip: KeyboardStyleChip)
    fun onCycleRegister()
    fun onEmmaMagicClicked()
    fun onEmojiClicked()
    fun onVoiceMicClicked()
    fun onSuggestionSelected(option: AdaptiveReplyOption)
    fun onDismissSuggestions()
    fun onUndoInsert()
    fun onToggleClipboardPanel()
    fun onPasteClipClicked(item: ClipboardItem)
    fun onPasteCurrentClipboard()
    fun onDismissQuickPaste()
    fun onTogglePinClip(id: String)
    fun onDeleteClip(id: String)
    fun onClearRecentClips()
    fun onToggleSplitMode()
    fun onAvailableWidthChanged(widthDp: Int)
}

/**
 * Gboard-grade Emma Keyboard root container:
 * - Android 15 edge-to-edge WindowInsets handling (keys never overlap system gesture bar / chevron / switcher)
 * - Zero-churn pre-allocated top suggestion strip with live autocorrect & on-demand fading-edge Emma AI bar
 * - Crisp monochrome vector icons throughout (zero emoji chrome)
 * - Hardware-accelerated Canvas KeyPadView + categorized EmojiPickerView
 */
@SuppressLint("ViewConstructor")
class EmmaKeyboardView(
    context: Context,
    private val callbacks: EmmaKeyboardCallbacks
) : LinearLayout(context) {

    private val topStrip = LinearLayout(context)
    private val privacyBanner = LinearLayout(context)
    private val privacyPasteChip = LinearLayout(context)
    private val privacyPasteText = TextView(context)
    private val privacyClipboardBtn = ImageView(context)
    private val normalStripRow = LinearLayout(context)
    private val aiBtn = ImageView(context)
    private val undoChip = LinearLayout(context)
    private val quickPasteBar = LinearLayout(context)
    private val quickPasteChip = LinearLayout(context)
    private val quickPasteText = TextView(context)
    private val predictionsRow = LinearLayout(context)
    private val predictionSlots = ArrayList<TextView>(3)
    private val predictionDividers = ArrayList<View>(2)
    private val replyPromptChip = TextView(context)
    private val aiScroll = HorizontalScrollView(context)
    private val aiChipsRow = LinearLayout(context)
    private val clipboardBtn = ImageView(context)
    private val splitBtn = ImageView(context)
    private val micBtn = ImageView(context)

    private val suggestionStripScroll = HorizontalScrollView(context)
    private val suggestionStripRow = LinearLayout(context)

    private val keyPadView: KeyPadView
    private val emojiPickerView: EmojiPickerView
    private val clipboardPanelView: ClipboardPanelView

    private var activeQuickPasteItem: ClipboardItem? = null

    private var lastLayoutSig: String = ""
    private var lastAiRegisterSig: String = ""
    private var lastSuggestionsRef: List<AdaptiveReplyOption>? = null
    private var navBottomInsetPx: Int = 0
    private var navLeftInsetPx: Int = 0
    private var navRightInsetPx: Int = 0

    init {
        orientation = VERTICAL
        clipChildren = false
        clipToPadding = false
        setBackgroundColor(KeyboardTheme.BG_KEYBOARD)
        applyKeyboardPadding()

        // Android 15+ edge-to-edge IME WindowInsets: keep keys cleanly above gesture bar & system buttons
        ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.navigationBars() or WindowInsetsCompat.Type.displayCutout()
            )
            if (bars.bottom != navBottomInsetPx || bars.left != navLeftInsetPx || bars.right != navRightInsetPx) {
                navBottomInsetPx = bars.bottom
                navLeftInsetPx = bars.left
                navRightInsetPx = bars.right
                applyKeyboardPadding()
            }
            insets
        }

        buildTopStrip()
        addView(topStrip)

        // Subtle separator between strip and keypad
        addView(View(context).apply {
            setBackgroundColor(KeyboardTheme.DIVIDER)
            alpha = 0.55f
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 1)
        })

        // AI reply cards tray (hidden unless Emma AI generated replies)
        suggestionStripRow.apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), dp(6), dp(6), dp(6))
        }
        suggestionStripScroll.apply {
            isHorizontalScrollBarEnabled = false
            isHorizontalFadingEdgeEnabled = true
            setFadingEdgeLength(dp(24))
            overScrollMode = OVER_SCROLL_NEVER
            visibility = GONE
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
            addView(suggestionStripRow)
        }
        addView(suggestionStripScroll)

        // Hardware-accelerated Canvas KeyPadView
        keyPadView = KeyPadView(
            context = context,
            listener = object : KeyPadListener {
                override fun onKeyTap(spec: KeySpec) = callbacks.onKeyPressed(spec)
                override fun onAltCharSelected(text: String) = callbacks.onAltCharSelected(text)
                override fun onSpaceLongPress() = callbacks.onSpaceLongPress()
                override fun onCursorMove(delta: Int) = callbacks.onCursorMove(delta)
                override fun onDeleteWordSwipe() = callbacks.onDeleteWordSwipe()
                override fun onGlideCompleted(pathChars: List<Char>) = callbacks.onGlideCompleted(pathChars)
            }
        ).apply {
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        }
        addView(keyPadView)

        emojiPickerView = EmojiPickerView(
            context = context,
            onEmojiSelected = { emoji -> callbacks.onAltCharSelected(emoji) },
            onCloseEmoji = { callbacks.onEmojiClicked() },
            onBackspace = {
                callbacks.onKeyPressed(KeySpec("", "", special = SpecialKey.BACKSPACE))
            }
        ).apply {
            visibility = GONE
        }
        addView(emojiPickerView)

        clipboardPanelView = ClipboardPanelView(
            context = context,
            onPasteItem = { item -> callbacks.onPasteClipClicked(item) },
            onPasteCurrent = { callbacks.onPasteCurrentClipboard() },
            onTogglePin = { id -> callbacks.onTogglePinClip(id) },
            onDeleteItem = { id -> callbacks.onDeleteClip(id) },
            onClearRecent = { callbacks.onClearRecentClips() },
            onCloseClipboard = { callbacks.onKeyPressed(KeySpec("", "", special = SpecialKey.MODE_ALPHA)) },
            onBackspace = { callbacks.onKeyPressed(KeySpec("", "", special = SpecialKey.BACKSPACE)) }
        ).apply {
            visibility = GONE
        }
        addView(clipboardPanelView)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        ViewCompat.requestApplyInsets(this)
    }

    private var lastReportedWidthDp: Int = -1

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0) {
            val widthDp = (w / resources.displayMetrics.density).roundToInt()
            if (widthDp != lastReportedWidthDp) {
                lastReportedWidthDp = widthDp
                post { callbacks.onAvailableWidthChanged(widthDp) }
            }
        }
    }

    private fun applyKeyboardPadding() {
        setPadding(
            navLeftInsetPx,
            dp(2),
            navRightInsetPx,
            navBottomInsetPx + dp(4)
        )
    }

    private fun buildTopStrip() {
        topStrip.apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(KeyboardTheme.SURFACE_STRIP)
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dp(44))
            setPadding(dp(6), 0, dp(6), 0)
        }

        // Privacy Shield banner (shown in password / PIN / incognito fields — still allows 1-tap Paste)
        privacyBanner.apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = GONE
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
            addView(ImageView(context).apply {
                setTintedIcon(R.drawable.ic_kb_lock, KeyboardTheme.INK_MUTED)
                layoutParams = LayoutParams(dp(15), dp(15)).apply { marginEnd = dp(6) }
            })
            addView(TextView(context).apply {
                text = "Private field"
                setTextColor(KeyboardTheme.INK_MUTED)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
            })
            privacyPasteChip.apply {
                orientation = HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                visibility = GONE
                background = pressablePill(
                    KeyboardTheme.ACCENT_EMBER_TINT,
                    KeyboardTheme.KEY_PRESSED,
                    dp(15),
                    KeyboardTheme.ACCENT_EMBER_BORDER
                )
                setPadding(dp(8), 0, dp(10), 0)
                layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, dp(30)).apply { marginEnd = dp(6) }
                addView(ImageView(context).apply {
                    setTintedIcon(R.drawable.ic_kb_paste, KeyboardTheme.ACCENT_EMBER_HI)
                    layoutParams = LayoutParams(dp(14), dp(14)).apply { marginEnd = dp(5) }
                })
                privacyPasteText.apply {
                    setTextColor(KeyboardTheme.ACCENT_EMBER_HI)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    maxWidth = dp(130)
                }
                addView(privacyPasteText)
                setOnClickListener {
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    val clip = activeQuickPasteItem
                    if (clip != null) callbacks.onPasteClipClicked(clip) else callbacks.onPasteCurrentClipboard()
                }
            }
            addView(privacyPasteChip)
            privacyClipboardBtn.apply {
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                setPadding(dp(7), dp(7), dp(7), dp(7))
                background = pressablePill(KeyboardTheme.SURFACE_PILL, KeyboardTheme.KEY_PRESSED, dp(17))
                layoutParams = LayoutParams(dp(34), dp(34))
                setOnClickListener {
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    callbacks.onToggleClipboardPanel()
                }
            }
            addView(privacyClipboardBtn)
        }
        topStrip.addView(privacyBanner)

        normalStripRow.apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        }

        // Left: sleek circular Emma Sparkle button
        aiBtn.apply {
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(7), dp(7), dp(7), dp(7))
            background = pressablePill(KeyboardTheme.SURFACE_PILL, KeyboardTheme.KEY_PRESSED, dp(17))
            layoutParams = LayoutParams(dp(34), dp(34)).apply { marginEnd = dp(6) }
            setOnClickListener {
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                callbacks.onToggleAiBar()
            }
        }
        normalStripRow.addView(aiBtn)

        // Compact Undo pill (shown right after AI insert or swipe delete)
        undoChip.apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = GONE
            background = pressablePill(KeyboardTheme.ACCENT_EMBER_TINT, KeyboardTheme.KEY_PRESSED, dp(15), KeyboardTheme.ACCENT_EMBER_BORDER)
            setPadding(dp(8), 0, dp(10), 0)
            layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, dp(30)).apply { marginEnd = dp(6) }
            addView(ImageView(context).apply {
                setTintedIcon(R.drawable.ic_kb_undo, KeyboardTheme.ACCENT_EMBER_HI)
                layoutParams = LayoutParams(dp(14), dp(14)).apply { marginEnd = dp(4) }
            })
            addView(TextView(context).apply {
                text = "Undo"
                setTextColor(KeyboardTheme.ACCENT_EMBER_HI)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            })
            setOnClickListener {
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                callbacks.onUndoInsert()
            }
        }
        normalStripRow.addView(undoChip)

        // 1-tap Quick-Paste pill (Gboard-style)
        quickPasteBar.apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = GONE
            layoutParams = LayoutParams(0, LayoutParams.MATCH_PARENT, 1f)
        }
        quickPasteChip.apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = pressablePill(
                KeyboardTheme.MINT_TINT,
                KeyboardTheme.KEY_PRESSED,
                dp(15),
                KeyboardTheme.MINT_BORDER
            )
            setPadding(dp(9), 0, dp(11), 0)
            layoutParams = LayoutParams(0, dp(32), 1f).apply { marginEnd = dp(4) }
            addView(ImageView(context).apply {
                setTintedIcon(R.drawable.ic_kb_paste, KeyboardTheme.MINT)
                layoutParams = LayoutParams(dp(15), dp(15)).apply { marginEnd = dp(6) }
            })
            quickPasteText.apply {
                setTextColor(KeyboardTheme.INK_PRIMARY)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
            }
            addView(quickPasteText)
            setOnClickListener {
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                val clip = activeQuickPasteItem
                if (clip != null) callbacks.onPasteClipClicked(clip) else callbacks.onPasteCurrentClipboard()
            }
        }
        quickPasteBar.addView(quickPasteChip)
        quickPasteBar.addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setTintedIcon(R.drawable.ic_kb_close, KeyboardTheme.INK_MUTED)
            setPadding(dp(6), dp(6), dp(6), dp(6))
            background = pressablePill(Color.TRANSPARENT, KeyboardTheme.SURFACE_PILL, dp(14))
            layoutParams = LayoutParams(dp(28), dp(28)).apply { marginEnd = dp(2) }
            setOnClickListener {
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                callbacks.onDismissQuickPaste()
            }
        })
        normalStripRow.addView(quickPasteBar)

        // Default center: 3 clean Gboard-style prediction columns
        predictionsRow.apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LayoutParams(0, LayoutParams.MATCH_PARENT, 1f)
        }
        for (i in 0 until 3) {
            val slot = TextView(context).apply {
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
                setTextColor(KeyboardTheme.INK_PRIMARY)
                setPadding(dp(6), 0, dp(6), 0)
                layoutParams = LayoutParams(0, dp(34), 1f)
                setOnClickListener {
                    val word = tag as? String ?: return@setOnClickListener
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    callbacks.onPredictionSelected(word)
                }
            }
            predictionSlots.add(slot)
            predictionsRow.addView(slot)
            if (i < 2) {
                val div = View(context).apply {
                    setBackgroundColor(KeyboardTheme.DIVIDER)
                    layoutParams = LayoutParams(1, dp(18))
                }
                predictionDividers.add(div)
                predictionsRow.addView(div)
            }
        }
        normalStripRow.addView(predictionsRow)

        // Contextual quick-reply pill when an incoming notification matches and field is empty
        replyPromptChip.apply {
            visibility = GONE
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER_VERTICAL
            setTextColor(KeyboardTheme.INK_SECONDARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setPadding(dp(10), 0, dp(10), 0)
            background = pressablePill(KeyboardTheme.SURFACE_PILL, KeyboardTheme.KEY_PRESSED, dp(16), KeyboardTheme.BORDER_HAIRLINE)
            layoutParams = LayoutParams(0, dp(32), 1f).apply { marginEnd = dp(4) }
            setOnClickListener {
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                callbacks.onEmmaMagicClicked()
            }
        }
        normalStripRow.addView(replyPromptChip)

        // On-demand Emma AI strip (with smooth right fading edge — never harshly clips!)
        aiChipsRow.apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, dp(16), 0)
        }
        aiScroll.apply {
            visibility = GONE
            isHorizontalScrollBarEnabled = false
            isHorizontalFadingEdgeEnabled = true
            setFadingEdgeLength(dp(28))
            overScrollMode = OVER_SCROLL_NEVER
            layoutParams = LayoutParams(0, LayoutParams.MATCH_PARENT, 1f)
            addView(aiChipsRow)
        }
        normalStripRow.addView(aiScroll)

        // Clipboard / Pasteboard button
        clipboardBtn.apply {
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(7), dp(7), dp(7), dp(7))
            background = pressablePill(Color.TRANSPARENT, KeyboardTheme.SURFACE_PILL, dp(17))
            layoutParams = LayoutParams(dp(34), dp(34)).apply { marginStart = dp(4) }
            setOnClickListener {
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                callbacks.onToggleClipboardPanel()
            }
        }
        normalStripRow.addView(clipboardBtn)

        // Split / Full foldable keyboard toggle button
        splitBtn.apply {
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(7), dp(7), dp(7), dp(7))
            background = pressablePill(Color.TRANSPARENT, KeyboardTheme.SURFACE_PILL, dp(17))
            contentDescription = "Toggle split foldable keyboard"
            layoutParams = LayoutParams(dp(34), dp(34)).apply { marginStart = dp(2) }
            setOnClickListener {
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                callbacks.onToggleSplitMode()
            }
        }
        normalStripRow.addView(splitBtn)

        // Right: sleek monochrome Mic icon button
        micBtn.apply {
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setTintedIcon(R.drawable.ic_kb_mic, KeyboardTheme.INK_SECONDARY)
            setPadding(dp(7), dp(7), dp(7), dp(7))
            background = pressablePill(Color.TRANSPARENT, KeyboardTheme.SURFACE_PILL, dp(17))
            layoutParams = LayoutParams(dp(34), dp(34)).apply { marginStart = dp(2) }
            setOnClickListener {
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                callbacks.onVoiceMicClicked()
            }
        }
        normalStripRow.addView(micBtn)

        topStrip.addView(normalStripRow)
    }

    fun render(snapshot: KeyboardUiSnapshot, enterKeyLabel: String, enterAction: EnterAction = EnterAction.ENTER) {
        renderTopStrip(snapshot)
        renderSuggestions(snapshot)

        val isEmoji = snapshot.page == KeyboardPage.EMOJI
        val isClipboard = snapshot.page == KeyboardPage.CLIPBOARD
        emojiPickerView.visibility = if (isEmoji) VISIBLE else GONE
        clipboardPanelView.visibility = if (isClipboard) VISIBLE else GONE
        keyPadView.visibility = if (isEmoji || isClipboard) GONE else VISIBLE

        if (isClipboard) {
            clipboardPanelView.render(snapshot.clipboardItems)
        } else if (!isEmoji) {
            keyPadView.keyPopupEnabled = snapshot.keyPopupEnabled
            keyPadView.hapticsEnabled = snapshot.hapticsEnabled
            keyPadView.keyHeightScale = snapshot.keyHeightScale
            val sig = "${snapshot.page}|${snapshot.shift}|${snapshot.frenchMode}|${snapshot.splitMode}|${snapshot.showNumberRowInCompact}|${snapshot.keyHeightScale}|$enterAction|$enterKeyLabel"
            if (sig != lastLayoutSig) {
                lastLayoutSig = sig
                val rows = when (snapshot.page) {
                    KeyboardPage.ALPHA -> KeyboardLayouts.alphaRows(
                        shifted = snapshot.shift == ShiftState.ONCE,
                        capsLock = snapshot.shift == ShiftState.CAPS_LOCK,
                        enterLabel = enterKeyLabel,
                        enterAction = enterAction,
                        frenchMode = snapshot.frenchMode,
                        includeNumberRow = snapshot.showNumberRowInCompact,
                        splitMode = snapshot.splitMode
                    )
                    KeyboardPage.SYMBOLS_1 -> KeyboardLayouts.symbols1Rows(enterKeyLabel, enterAction, splitMode = snapshot.splitMode)
                    KeyboardPage.SYMBOLS_2 -> KeyboardLayouts.symbols2Rows(enterKeyLabel, enterAction, splitMode = snapshot.splitMode)
                    KeyboardPage.EMOJI, KeyboardPage.CLIPBOARD -> emptyList()
                }
                keyPadView.setLayout(
                    newRows = rows,
                    newShift = snapshot.shift,
                    allowGlide = snapshot.page == KeyboardPage.ALPHA && !snapshot.splitMode,
                    splitMode = snapshot.splitMode
                )
            }
        }
    }

    private fun styleClipboardButton(btn: ImageView, snapshot: KeyboardUiSnapshot) {
        val isOpen = snapshot.page == KeyboardPage.CLIPBOARD
        when {
            isOpen -> {
                btn.setTintedIcon(R.drawable.ic_kb_clipboard, KeyboardTheme.ACCENT_EMBER_HI)
                btn.background = pressablePill(
                    KeyboardTheme.ACCENT_EMBER_TINT,
                    KeyboardTheme.KEY_PRESSED,
                    dp(17),
                    KeyboardTheme.ACCENT_EMBER_BORDER
                )
            }
            snapshot.quickPasteClip != null -> {
                btn.setTintedIcon(R.drawable.ic_kb_clipboard, KeyboardTheme.MINT)
                btn.background = pressablePill(
                    KeyboardTheme.MINT_TINT,
                    KeyboardTheme.KEY_PRESSED,
                    dp(17),
                    KeyboardTheme.MINT_BORDER
                )
            }
            else -> {
                btn.setTintedIcon(
                    R.drawable.ic_kb_clipboard,
                    if (snapshot.hasClipboardContent) KeyboardTheme.INK_PRIMARY else KeyboardTheme.INK_SECONDARY
                )
                btn.background = pressablePill(Color.TRANSPARENT, KeyboardTheme.SURFACE_PILL, dp(17))
            }
        }
    }

    private fun renderTopStrip(snapshot: KeyboardUiSnapshot) {
        activeQuickPasteItem = snapshot.quickPasteClip
        if (snapshot.sensitiveField) {
            privacyBanner.visibility = VISIBLE
            normalStripRow.visibility = GONE
            styleClipboardButton(privacyClipboardBtn, snapshot)
            val clip = snapshot.quickPasteClip
            if (clip != null || snapshot.hasClipboardContent) {
                privacyPasteChip.visibility = VISIBLE
                privacyPasteText.text = if (clip != null) {
                    if (clip.sensitive) "Paste ••••••" else "Paste: ${ClipboardHistoryEngine.formatPreview(clip, 18)}"
                } else {
                    "Paste"
                }
            } else {
                privacyPasteChip.visibility = GONE
            }
            return
        }
        privacyBanner.visibility = GONE
        normalStripRow.visibility = VISIBLE
        styleClipboardButton(clipboardBtn, snapshot)
        if (snapshot.splitMode) {
            splitBtn.setTintedIcon(R.drawable.ic_kb_split, KeyboardTheme.ACCENT_EMBER_HI)
            splitBtn.background = pressablePill(
                KeyboardTheme.ACCENT_EMBER_TINT,
                KeyboardTheme.KEY_PRESSED,
                dp(17),
                KeyboardTheme.ACCENT_EMBER_BORDER
            )
        } else {
            splitBtn.setTintedIcon(R.drawable.ic_kb_split, KeyboardTheme.INK_SECONDARY)
            splitBtn.background = pressablePill(Color.TRANSPARENT, KeyboardTheme.SURFACE_PILL, dp(17))
        }

        // Sparkle / Close toggle button
        if (snapshot.aiBarOpen) {
            aiBtn.setTintedIcon(R.drawable.ic_kb_close, KeyboardTheme.INK_PRIMARY)
            aiBtn.background = pressablePill(KeyboardTheme.KEY_PRESSED, KeyboardTheme.SURFACE_PILL, dp(17))
        } else {
            val highlightAi = snapshot.latestIncoming != null || snapshot.isLoadingSuggestions
            aiBtn.setTintedIcon(
                R.drawable.ic_kb_sparkle,
                if (highlightAi) KeyboardTheme.ACCENT_EMBER_HI else KeyboardTheme.ACCENT_EMBER
            )
            aiBtn.background = pressablePill(
                if (highlightAi) KeyboardTheme.ACCENT_EMBER_TINT else KeyboardTheme.SURFACE_PILL,
                KeyboardTheme.KEY_PRESSED,
                dp(17),
                if (highlightAi) KeyboardTheme.ACCENT_EMBER_BORDER else Color.TRANSPARENT
            )
        }

        undoChip.visibility = if (snapshot.canUndoInsert && !snapshot.aiBarOpen) VISIBLE else GONE

        val showQuickPaste = !snapshot.aiBarOpen &&
            snapshot.page != KeyboardPage.CLIPBOARD &&
            snapshot.quickPasteClip != null &&
            snapshot.prediction.activePrefix.isEmpty()

        if (snapshot.aiBarOpen) {
            quickPasteBar.visibility = GONE
            predictionsRow.visibility = GONE
            replyPromptChip.visibility = GONE
            aiScroll.visibility = VISIBLE
            rebuildAiChipsIfNeeded(snapshot)
        } else if (showQuickPaste) {
            aiScroll.visibility = GONE
            predictionsRow.visibility = GONE
            replyPromptChip.visibility = GONE
            quickPasteBar.visibility = VISIBLE
            val clip = snapshot.quickPasteClip!!
            quickPasteText.text = if (clip.sensitive) {
                "Paste ••••••••"
            } else {
                ClipboardHistoryEngine.formatPreview(clip, 32)
            }
        } else {
            aiScroll.visibility = GONE
            quickPasteBar.visibility = GONE
            val preds = snapshot.prediction.suggestions
            val showIncomingBanner = snapshot.latestIncoming != null &&
                snapshot.prediction.activePrefix.isEmpty() &&
                snapshot.suggestions.isEmpty() &&
                !snapshot.canUndoInsert

            if (showIncomingBanner) {
                predictionsRow.visibility = GONE
                replyPromptChip.visibility = VISIBLE
                val inc = snapshot.latestIncoming!!
                replyPromptChip.text = "Reply to ${inc.sender}: ${inc.text.replace("\n", " ")}"
            } else {
                replyPromptChip.visibility = GONE
                predictionsRow.visibility = VISIBLE
                val autoWord = snapshot.prediction.autoCommitCandidate
                for (i in 0 until 3) {
                    val slot = predictionSlots[i]
                    val word = preds.getOrNull(i)
                    if (word == null) {
                        slot.text = ""
                        slot.tag = null
                        slot.background = null
                        slot.isEnabled = false
                    } else {
                        val isAuto = autoWord != null && word.equals(autoWord, ignoreCase = false) && i == 0
                        slot.text = word
                        slot.tag = word
                        slot.isEnabled = true
                        slot.setTextColor(if (isAuto) KeyboardTheme.ACCENT_EMBER_HI else KeyboardTheme.INK_PRIMARY)
                        slot.typeface = if (isAuto) {
                            Typeface.create("sans-serif-medium", Typeface.BOLD)
                        } else {
                            Typeface.create("sans-serif", Typeface.NORMAL)
                        }
                        slot.background = if (isAuto) {
                            pressablePill(KeyboardTheme.ACCENT_EMBER_TINT, KeyboardTheme.KEY_PRESSED, dp(10), KeyboardTheme.ACCENT_EMBER_BORDER)
                        } else {
                            pressablePill(Color.TRANSPARENT, KeyboardTheme.SURFACE_PILL, dp(10))
                        }
                    }
                }
                predictionDividers[0].visibility = if (preds.size > 1) VISIBLE else INVISIBLE
                predictionDividers[1].visibility = if (preds.size > 2) VISIBLE else INVISIBLE
            }
        }
    }

    private fun rebuildAiChipsIfNeeded(snapshot: KeyboardUiSnapshot) {
        val sig = "${snapshot.registerFilter}|${snapshot.isLoadingSuggestions}"
        if (sig == lastAiRegisterSig && aiChipsRow.childCount > 0) return
        lastAiRegisterSig = sig
        aiChipsRow.removeAllViews()

        // Primary Draft button
        aiChipsRow.addView(
            pillButton(
                label = if (snapshot.isLoadingSuggestions) "Drafting…" else "Draft",
                bg = KeyboardTheme.ACCENT_EMBER_TINT,
                fg = KeyboardTheme.ACCENT_EMBER_HI,
                border = KeyboardTheme.ACCENT_EMBER_BORDER,
                bold = true
            ) { callbacks.onEmmaMagicClicked() }
        )

        // Register switcher
        val regLabel = when (snapshot.registerFilter) {
            "professional" -> "Pro"
            "non_professional" -> "Casual"
            else -> "Auto"
        }
        val regTint = when (snapshot.registerFilter) {
            "professional" -> KeyboardTheme.PRO_BADGE
            "non_professional" -> KeyboardTheme.CASUAL_BADGE
            else -> KeyboardTheme.INK_SECONDARY
        }
        aiChipsRow.addView(
            pillButton(
                label = regLabel,
                bg = KeyboardTheme.SURFACE_PILL,
                fg = regTint,
                border = KeyboardTheme.BORDER_HAIRLINE,
                bold = true
            ) { callbacks.onCycleRegister() }
        )

        KeyboardLayouts.chipsForRegister(snapshot.registerFilter).forEach { chip ->
            aiChipsRow.addView(
                pillButton(
                    label = chip.label,
                    bg = KeyboardTheme.SURFACE_PILL,
                    fg = KeyboardTheme.INK_PRIMARY,
                    border = KeyboardTheme.BORDER_HAIRLINE,
                    bold = false
                ) { callbacks.onStyleChipClicked(chip) }
            )
        }
    }

    private fun renderSuggestions(snapshot: KeyboardUiSnapshot) {
        if (snapshot.sensitiveField || snapshot.suggestions.isEmpty()) {
            if (suggestionStripScroll.visibility != GONE) {
                suggestionStripScroll.visibility = GONE
                suggestionStripRow.removeAllViews()
                lastSuggestionsRef = null
            }
            return
        }
        if (lastSuggestionsRef === snapshot.suggestions) return
        lastSuggestionsRef = snapshot.suggestions
        suggestionStripRow.removeAllViews()
        suggestionStripScroll.visibility = VISIBLE

        snapshot.suggestions.forEach { opt ->
            val card = LinearLayout(context).apply {
                orientation = VERTICAL
                background = pressablePill(KeyboardTheme.SURFACE_CARD, KeyboardTheme.KEY_PRESSED, dp(12), KeyboardTheme.BORDER_HAIRLINE)
                setPadding(dp(11), dp(8), dp(11), dp(8))
                layoutParams = LayoutParams(dp(224), LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = dp(8)
                }
                setOnClickListener {
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    callbacks.onSuggestionSelected(opt)
                }
            }

            val header = LinearLayout(context).apply {
                orientation = HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            header.addView(TextView(context).apply {
                text = opt.label
                setTextColor(KeyboardTheme.ACCENT_EMBER_HI)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
            })
            header.addView(TextView(context).apply {
                text = if (opt.register == "professional") "PRO" else "CASUAL"
                setTextColor(if (opt.register == "professional") KeyboardTheme.PRO_BADGE else KeyboardTheme.CASUAL_BADGE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                typeface = Typeface.DEFAULT_BOLD
            })

            val preview = TextView(context).apply {
                text = opt.reply
                setTextColor(KeyboardTheme.INK_PRIMARY)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                maxLines = 3
                ellipsize = TextUtils.TruncateAt.END
                setPadding(0, dp(4), 0, 0)
            }

            card.addView(header)
            card.addView(preview)
            suggestionStripRow.addView(card)
        }

        val closeBtn = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setTintedIcon(R.drawable.ic_kb_close, KeyboardTheme.INK_SECONDARY)
            setPadding(dp(8), dp(8), dp(8), dp(8))
            background = pressablePill(KeyboardTheme.SURFACE_PILL, KeyboardTheme.KEY_PRESSED, dp(18))
            layoutParams = LayoutParams(dp(36), dp(36))
            setOnClickListener {
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                callbacks.onDismissSuggestions()
            }
        }
        suggestionStripRow.addView(closeBtn)
    }

    private fun pillButton(
        label: String,
        bg: Int,
        fg: Int,
        border: Int,
        bold: Boolean,
        onClick: () -> Unit
    ): TextView = TextView(context).apply {
        text = label
        setTextColor(fg)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
        typeface = if (bold) Typeface.create("sans-serif-medium", Typeface.BOLD) else Typeface.create("sans-serif-medium", Typeface.NORMAL)
        gravity = Gravity.CENTER
        setPadding(dp(11), 0, dp(11), 0)
        background = pressablePill(bg, KeyboardTheme.KEY_PRESSED, dp(15), border)
        layoutParams = LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(30)).apply {
            marginEnd = dp(6)
        }
        setOnClickListener {
            performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            onClick()
        }
    }

    private fun ImageView.setTintedIcon(resId: Int, color: Int) {
        ContextCompat.getDrawable(context, resId)?.mutate()?.let { d ->
            DrawableCompat.setTint(d, color)
            setImageDrawable(d)
        }
    }

    private fun roundedRect(color: Int, radiusPx: Int, strokeColor: Int = Color.TRANSPARENT): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = radiusPx.toFloat()
            if (strokeColor != Color.TRANSPARENT) setStroke(1, strokeColor)
        }

    private fun pressablePill(
        normal: Int,
        pressed: Int,
        radiusPx: Int,
        strokeColor: Int = Color.TRANSPARENT
    ): StateListDrawable = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_pressed), roundedRect(pressed, radiusPx, strokeColor))
        addState(intArrayOf(), roundedRect(normal, radiusPx, strokeColor))
    }

    private fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).roundToInt()
}
