package com.wannlabs.emma.keyboard

import android.view.inputmethod.EditorInfo

enum class KeyboardPage {
    ALPHA,
    SYMBOLS_1,
    SYMBOLS_2,
    EMOJI,
    CLIPBOARD
}

enum class ShiftState {
    OFF,
    ONCE,
    CAPS_LOCK
}

enum class SpecialKey {
    SHIFT,
    BACKSPACE,
    MODE_SYMBOLS,
    MODE_SYMBOLS_2,
    MODE_ALPHA,
    GLOBE,
    SPACE,
    ENTER,
    EMOJI
}

enum class EnterAction {
    ENTER,
    SEARCH,
    SEND,
    DONE,
    NEXT
}

enum class KeyIcon {
    SHIFT_OFF,
    SHIFT_ONCE,
    SHIFT_CAPS,
    BACKSPACE,
    EMOJI,
    GLOBE,
    ENTER,
    SEARCH,
    SEND,
    DONE,
    NEXT
}

data class KeySpec(
    val label: String,
    val output: String = label,
    val weight: Float = 1f,
    val special: SpecialKey? = null,
    val icon: KeyIcon? = null,
    val hint: String? = null,
    val altChars: List<String> = emptyList(),
    val isAccent: Boolean = false,
    val isUtility: Boolean = false,
    val isNumberRow: Boolean = false,
    val isSpacer: Boolean = false
)

/**
 * Pure JVM-testable policy determining whether Emma Keyboard should render its
 * unfolded foldable split-thumb layout (matching Pixel Fold / tablet split ergonomics).
 */
object SplitKeyboardPolicy {
    const val AUTO_SPLIT_MIN_WIDTH_DP = 580

    fun shouldUseSplitLayout(layoutMode: String, availableWidthDp: Int): Boolean {
        return when (layoutMode.lowercase()) {
            "split" -> true
            "full" -> false
            else -> availableWidthDp >= AUTO_SPLIT_MIN_WIDTH_DP
        }
    }
}

data class KeyboardStyleChip(
    val id: String,
    val label: String,
    val register: String,
    val instruction: String
)

data class EmojiCategory(
    val id: String,
    val tabGlyph: String,
    val emojis: List<String>
)

/**
 * Clean Gboard-grade layouts with crisp vector icons, long-press accent/symbol trays,
 * subtle corner hints, and rich categorized emojis.
 */
object KeyboardLayouts {

    val NUMBER_ROW: List<KeySpec> = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")
        .map { KeySpec(label = it, output = it, weight = 1f, isNumberRow = true) }

    private val ALT_CHARS: Map<String, List<String>> = mapOf(
        "q" to listOf("1", "%"),
        "w" to listOf("2", "\\"),
        "e" to listOf("é", "è", "ê", "ë", "3"),
        "r" to listOf("4", "="),
        "t" to listOf("5", "["),
        "y" to listOf("6", "]"),
        "u" to listOf("ù", "û", "ü", "ú", "7"),
        "i" to listOf("î", "ï", "í", "8"),
        "o" to listOf("ô", "ö", "œ", "ó", "9"),
        "p" to listOf("0", "+"),
        "a" to listOf("à", "â", "ä", "æ", "@"),
        "s" to listOf("ß", "$", "#"),
        "d" to listOf("&"),
        "f" to listOf("_"),
        "g" to listOf("-"),
        "h" to listOf("+"),
        "j" to listOf("("),
        "k" to listOf(")"),
        "l" to listOf("/"),
        "z" to listOf("*"),
        "x" to listOf("\""),
        "c" to listOf("ç", "'"),
        "v" to listOf(":"),
        "b" to listOf(";"),
        "n" to listOf("ñ", "!"),
        "m" to listOf("?")
    )

    private val CORNER_HINTS: Map<String, String> = mapOf(
        "e" to "é",
        "a" to "à",
        "u" to "ù",
        "i" to "î",
        "o" to "ô",
        "c" to "ç",
        "n" to "ñ"
    )

    fun resolveEnterAction(imeOptions: Int): EnterAction {
        return when (imeOptions and EditorInfo.IME_MASK_ACTION) {
            EditorInfo.IME_ACTION_SEARCH -> EnterAction.SEARCH
            EditorInfo.IME_ACTION_SEND -> EnterAction.SEND
            EditorInfo.IME_ACTION_DONE -> EnterAction.DONE
            EditorInfo.IME_ACTION_NEXT, EditorInfo.IME_ACTION_GO -> EnterAction.NEXT
            else -> EnterAction.ENTER
        }
    }

    private fun enterIcon(action: EnterAction): KeyIcon = when (action) {
        EnterAction.SEARCH -> KeyIcon.SEARCH
        EnterAction.SEND -> KeyIcon.SEND
        EnterAction.DONE -> KeyIcon.DONE
        EnterAction.NEXT -> KeyIcon.NEXT
        EnterAction.ENTER -> KeyIcon.ENTER
    }

    private fun spacer(weight: Float): KeySpec =
        KeySpec(label = "", output = "", weight = weight, isSpacer = true)

    fun alphaRows(
        shifted: Boolean,
        capsLock: Boolean,
        enterLabel: String,
        enterAction: EnterAction = EnterAction.ENTER,
        frenchMode: Boolean = false,
        includeNumberRow: Boolean = true,
        splitMode: Boolean = false
    ): List<List<KeySpec>> {
        val upper = shifted || capsLock
        val shiftIcon = when {
            capsLock -> KeyIcon.SHIFT_CAPS
            shifted -> KeyIcon.SHIFT_ONCE
            else -> KeyIcon.SHIFT_OFF
        }

        fun letterKey(ch: String, numberHint: String? = null, forceNumberHint: Boolean = false): KeySpec {
            val out = if (upper) ch.uppercase() else ch
            val baseAlts = ALT_CHARS[ch].orEmpty().map { a ->
                if (upper && a.length == 1 && a[0].isLetter()) a.uppercase() else a
            }
            val alts = if (forceNumberHint && numberHint != null) {
                (listOf(numberHint) + baseAlts).distinct()
            } else {
                baseAlts
            }
            val hint = when {
                forceNumberHint && numberHint != null -> numberHint
                !includeNumberRow && numberHint != null -> numberHint
                else -> CORNER_HINTS[ch]
            }
            return KeySpec(label = out, output = out, hint = hint, altChars = alts)
        }

        if (splitMode) {
            val leftTop = listOf("q" to "1", "w" to "2", "e" to "3", "r" to "4", "t" to "5")
            val rightTop = listOf("y" to "6", "u" to "7", "i" to "8", "o" to "9", "p" to "0")
            val row1 = buildList {
                leftTop.forEach { (ch, num) -> add(letterKey(ch, num, forceNumberHint = true)) }
                add(spacer(2.35f))
                rightTop.forEach { (ch, num) -> add(letterKey(ch, num, forceNumberHint = true)) }
            }
            // Exact Pixel Fold / Gboard split ergonomics: duplicated 'g' on both halves & subtle outer indent
            val row2 = buildList {
                add(spacer(0.32f))
                listOf("a", "s", "d", "f", "g").forEach { add(letterKey(it)) }
                add(spacer(1.71f))
                listOf("g", "h", "j", "k", "l").forEach { add(letterKey(it)) }
                add(spacer(0.32f))
            }
            // Exact Pixel Fold / Gboard split ergonomics: duplicated 'v' on both halves
            val row3 = buildList {
                add(
                    KeySpec(
                        label = "",
                        output = "",
                        weight = 1.05f,
                        special = SpecialKey.SHIFT,
                        icon = shiftIcon,
                        isUtility = true,
                        isAccent = capsLock
                    )
                )
                listOf("z", "x", "c", "v").forEach { add(letterKey(it)) }
                add(spacer(2.25f))
                listOf("v", "b", "n", "m").forEach { add(letterKey(it)) }
                add(
                    KeySpec(
                        label = "",
                        output = "",
                        weight = 1.05f,
                        special = SpecialKey.BACKSPACE,
                        icon = KeyIcon.BACKSPACE,
                        isUtility = true
                    )
                )
            }
            return listOf(
                row1,
                row2,
                row3,
                bottomRow(
                    modeLabel = "?123",
                    modeSpecial = SpecialKey.MODE_SYMBOLS,
                    secondarySpecial = SpecialKey.EMOJI,
                    secondaryIcon = KeyIcon.EMOJI,
                    spaceLabel = if (frenchMode) "Olvie · FR" else "",
                    enterLabel = enterLabel,
                    enterAction = enterAction,
                    splitMode = true
                )
            )
        }

        val topLetters = listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p")
        val topHints = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")

        return buildList {
            if (includeNumberRow) add(NUMBER_ROW)
            add(topLetters.mapIndexed { idx, ch -> letterKey(ch, topHints[idx]) })
            add(listOf("a", "s", "d", "f", "g", "h", "j", "k", "l").map { letterKey(it) })
            add(
                buildList {
                    add(
                        KeySpec(
                            label = "",
                            output = "",
                            weight = 1.5f,
                            special = SpecialKey.SHIFT,
                            icon = shiftIcon,
                            isUtility = true,
                            isAccent = capsLock
                        )
                    )
                    listOf("z", "x", "c", "v", "b", "n", "m").forEach { add(letterKey(it)) }
                    add(
                        KeySpec(
                            label = "",
                            output = "",
                            weight = 1.5f,
                            special = SpecialKey.BACKSPACE,
                            icon = KeyIcon.BACKSPACE,
                            isUtility = true
                        )
                    )
                }
            )
            add(
                bottomRow(
                    modeLabel = "?123",
                    modeSpecial = SpecialKey.MODE_SYMBOLS,
                    secondarySpecial = SpecialKey.EMOJI,
                    secondaryIcon = KeyIcon.EMOJI,
                    spaceLabel = if (frenchMode) "Olvie · FR" else "Olvie",
                    enterLabel = enterLabel,
                    enterAction = enterAction,
                    splitMode = false
                )
            )
        }
    }

    fun symbols1Rows(
        enterLabel: String,
        enterAction: EnterAction = EnterAction.ENTER,
        splitMode: Boolean = false
    ): List<List<KeySpec>> {
        if (splitMode) {
            return listOf(
                listOf("1", "2", "3", "4", "5").map { KeySpec(it) } + listOf(spacer(2.35f)) +
                    listOf("6", "7", "8", "9", "0").map { KeySpec(it) },
                listOf("@", "#", "$", "_", "&").map { KeySpec(it) } + listOf(spacer(2.35f)) +
                    listOf("-", "+", "(", ")", "/").map { KeySpec(it) },
                buildList {
                    add(KeySpec("=\\<", "", weight = 1.05f, special = SpecialKey.MODE_SYMBOLS_2, isUtility = true))
                    listOf("*", "\"", "'", ":").forEach { add(KeySpec(it)) }
                    add(spacer(2.25f))
                    listOf(";", "!", "?", "%").forEach { add(KeySpec(it)) }
                    add(KeySpec("", "", weight = 1.05f, special = SpecialKey.BACKSPACE, icon = KeyIcon.BACKSPACE, isUtility = true))
                },
                bottomRow(
                    modeLabel = "ABC",
                    modeSpecial = SpecialKey.MODE_ALPHA,
                    secondarySpecial = SpecialKey.GLOBE,
                    secondaryIcon = KeyIcon.GLOBE,
                    spaceLabel = "",
                    enterLabel = enterLabel,
                    enterAction = enterAction,
                    splitMode = true
                )
            )
        }
        return listOf(
            NUMBER_ROW,
            listOf("@", "#", "$", "_", "&", "-", "+", "(", ")", "/").map { KeySpec(it) },
            listOf("*", "\"", "'", ":", ";", "!", "?", "%", "=").map { KeySpec(it) },
            buildList {
                add(KeySpec("=\\<", "", weight = 1.5f, special = SpecialKey.MODE_SYMBOLS_2, isUtility = true))
                listOf("~", "`", "|", "•", "\\", "[", "]").forEach { add(KeySpec(it)) }
                add(KeySpec("", "", weight = 1.5f, special = SpecialKey.BACKSPACE, icon = KeyIcon.BACKSPACE, isUtility = true))
            },
            bottomRow(
                modeLabel = "ABC",
                modeSpecial = SpecialKey.MODE_ALPHA,
                secondarySpecial = SpecialKey.GLOBE,
                secondaryIcon = KeyIcon.GLOBE,
                spaceLabel = "Olvie",
                enterLabel = enterLabel,
                enterAction = enterAction,
                splitMode = false
            )
        )
    }

    fun symbols2Rows(
        enterLabel: String,
        enterAction: EnterAction = EnterAction.ENTER,
        splitMode: Boolean = false
    ): List<List<KeySpec>> {
        if (splitMode) {
            return listOf(
                listOf("~", "`", "|", "•", "√").map { KeySpec(it) } + listOf(spacer(2.35f)) +
                    listOf("π", "÷", "×", "§", "Δ").map { KeySpec(it) },
                listOf("£", "¢", "€", "¥", "^").map { KeySpec(it) } + listOf(spacer(2.35f)) +
                    listOf("°", "=", "{", "}", "\\").map { KeySpec(it) },
                buildList {
                    add(KeySpec("?123", "", weight = 1.05f, special = SpecialKey.MODE_SYMBOLS, isUtility = true))
                    listOf("©", "®", "™", "[").forEach { add(KeySpec(it)) }
                    add(spacer(2.25f))
                    listOf("]", "<", ">", "—").forEach { add(KeySpec(it)) }
                    add(KeySpec("", "", weight = 1.05f, special = SpecialKey.BACKSPACE, icon = KeyIcon.BACKSPACE, isUtility = true))
                },
                bottomRow(
                    modeLabel = "ABC",
                    modeSpecial = SpecialKey.MODE_ALPHA,
                    secondarySpecial = SpecialKey.GLOBE,
                    secondaryIcon = KeyIcon.GLOBE,
                    spaceLabel = "",
                    enterLabel = enterLabel,
                    enterAction = enterAction,
                    splitMode = true
                )
            )
        }
        return listOf(
            listOf("~", "`", "|", "•", "√", "π", "÷", "×", "§", "Δ").map { KeySpec(it) },
            listOf("£", "¢", "€", "¥", "^", "°", "{", "}", "\\", "%").map { KeySpec(it) },
            listOf("©", "®", "™", "✓", "[", "]", "<", ">", "—").map { KeySpec(it) },
            buildList {
                add(KeySpec("?123", "", weight = 1.5f, special = SpecialKey.MODE_SYMBOLS, isUtility = true))
                listOf("é", "è", "ê", "à", "ç", "ô", "û").forEach { add(KeySpec(it)) }
                add(KeySpec("", "", weight = 1.5f, special = SpecialKey.BACKSPACE, icon = KeyIcon.BACKSPACE, isUtility = true))
            },
            bottomRow(
                modeLabel = "ABC",
                modeSpecial = SpecialKey.MODE_ALPHA,
                secondarySpecial = SpecialKey.GLOBE,
                secondaryIcon = KeyIcon.GLOBE,
                spaceLabel = "Olvie",
                enterLabel = enterLabel,
                enterAction = enterAction,
                splitMode = false
            )
        )
    }

    // Kept for backwards test compatibility
    val EMOJI_ROWS: List<List<KeySpec>> = listOf(
        listOf("😂", "❤️", "🔥", "👍", "🙏", "😊", "🙌", "✨"),
        listOf("😅", "😍", "🎉", "💯", "🤝", "😎", "🤔", "😭"),
        listOf("👏", "💛", "🚀", "☕", "📅", "✅", "⚡", "👀"),
        listOf("😄", "🫶", "💪", "🎯", "📱", "💼", "🏡", "🌟")
    ).map { row -> row.map { KeySpec(it, it, weight = 1f) } } + listOf(
        listOf(
            KeySpec("ABC", "", weight = 1.6f, special = SpecialKey.MODE_ALPHA, isUtility = true),
            KeySpec("", "", weight = 1.0f, special = SpecialKey.GLOBE, icon = KeyIcon.GLOBE, isUtility = true),
            KeySpec("Olvie", " ", weight = 3.8f, special = SpecialKey.SPACE),
            KeySpec("", "", weight = 1.6f, special = SpecialKey.BACKSPACE, icon = KeyIcon.BACKSPACE, isUtility = true)
        )
    )

    val EMOJI_CATEGORIES: List<EmojiCategory> = listOf(
        EmojiCategory(
            id = "smileys",
            tabGlyph = "😀",
            emojis = listOf(
                "😂", "😭", "😊", "😅", "😍", "🥰", "😎", "🤔",
                "😄", "😁", "🤣", "🙂", "😉", "😌", "😏", "😬",
                "😮", "😱", "🤯", "😴", "🥳", "🤩", "😇", "🥺",
                "😤", "😡", "🤬", "🫡", "🫠", "🫣", "🤫", "🙄"
            )
        ),
        EmojiCategory(
            id = "gestures",
            tabGlyph = "👍",
            emojis = listOf(
                "👍", "👎", "🙌", "🙏", "👏", "🤝", "🫶", "💪",
                "👌", "✌️", "🤞", "🤙", "👋", "🤚", "✋", "👊",
                "✊", "🤜", "🤛", "👆", "👇", "👉", "👈", "☝️"
            )
        ),
        EmojiCategory(
            id = "hearts",
            tabGlyph = "❤️",
            emojis = listOf(
                "❤️", "🧡", "💛", "💚", "💙", "💜", "🖤", "🤍",
                "🔥", "✨", "💯", "⚡", "💥", "🌟", "💫", "🎉",
                "🎊", "🏆", "🥇", "🎯", "🚀", "💎", "👑", "🌈"
            )
        ),
        EmojiCategory(
            id = "work",
            tabGlyph = "💼",
            emojis = listOf(
                "📱", "💻", "⌨️", "🖥️", "📧", "📅", "📌", "📝",
                "✅", "❌", "⚠️", "🔒", "🔑", "🔔", "📣", "💡",
                "📊", "📈", "💰", "💳", "🏠", "🚗", "✈️", "☕"
            )
        )
    )

    private fun bottomRow(
        modeLabel: String,
        modeSpecial: SpecialKey,
        secondarySpecial: SpecialKey,
        secondaryIcon: KeyIcon,
        spaceLabel: String,
        enterLabel: String,
        enterAction: EnterAction,
        splitMode: Boolean = false
    ): List<KeySpec> = listOf(
        KeySpec(label = modeLabel, output = "", weight = if (splitMode) 1.28f else 1.38f, special = modeSpecial, isUtility = true),
        KeySpec(
            label = ",",
            output = ",",
            weight = if (splitMode) 0.92f else 0.88f,
            altChars = listOf(",", ";", ":", "(", ")", "-"),
            isUtility = true
        ),
        KeySpec(
            label = "",
            output = "",
            weight = if (splitMode) 0.96f else 0.98f,
            special = secondarySpecial,
            icon = secondaryIcon,
            isUtility = true
        ),
        KeySpec(
            label = spaceLabel,
            output = " ",
            weight = if (splitMode) 6.90f else 4.10f,
            special = SpecialKey.SPACE
        ),
        KeySpec(
            label = ".",
            output = ".",
            weight = if (splitMode) 0.92f else 0.90f,
            hint = "?",
            altChars = listOf(".", "?", "!", ",", "'", "\"", ":", ";", "-", "/"),
            isUtility = true
        ),
        KeySpec(
            label = enterLabel,
            output = "",
            weight = if (splitMode) 1.42f else 1.56f,
            special = SpecialKey.ENTER,
            icon = enterIcon(enterAction),
            isAccent = true
        )
    )

    val STYLE_CHIPS: List<KeyboardStyleChip> = listOf(
        KeyboardStyleChip("match_me", "Match Me", "auto", "Reply matching my natural writing habits"),
        KeyboardStyleChip("warm_professional", "Warm Pro", "professional", "Warm, articulate professional reply"),
        KeyboardStyleChip("executive_brief", "Executive", "professional", "Crisp executive summary with clear next step"),
        KeyboardStyleChip("crisp_direct", "Crisp", "professional", "Short, direct professional answer"),
        KeyboardStyleChip("polite_boundary", "Boundary", "professional", "Clear, polite boundary without friction"),
        KeyboardStyleChip("diplomatic_decline", "Polite Decline", "professional", "Diplomatic decline preserving goodwill"),
        KeyboardStyleChip("de_escalation", "De-escalate", "professional", "Calm de-escalation with concrete fix"),
        KeyboardStyleChip("scheduling_confirm", "Confirm Time", "professional", "Confirm or propose time slots cleanly"),
        KeyboardStyleChip("casual_friend", "Casual", "non_professional", "Relaxed natural reply to a friend"),
        KeyboardStyleChip("rapid_fire_sms", "Quick Text", "non_professional", "Ultra-short conversational text"),
        KeyboardStyleChip("playful_banter", "Playful", "non_professional", "Lighthearted playful reply"),
        KeyboardStyleChip("chill_decline", "Raincheck", "non_professional", "Easygoing chill decline with raincheck"),
        KeyboardStyleChip("running_late", "Running Late", "non_professional", "Quick running-late heads-up with ETA"),
        KeyboardStyleChip("supportive_empathy", "Supportive", "non_professional", "Warm empathetic supportive reply"),
        KeyboardStyleChip("hype_congrats", "Hype!", "non_professional", "Enthusiastic celebratory reply")
    )

    fun chipsForRegister(registerFilter: String): List<KeyboardStyleChip> {
        return when (registerFilter) {
            "professional" -> STYLE_CHIPS.filter { it.id == "match_me" || it.register == "professional" }
            "non_professional" -> STYLE_CHIPS.filter { it.id == "match_me" || it.register == "non_professional" }
            else -> STYLE_CHIPS
        }
    }
}
