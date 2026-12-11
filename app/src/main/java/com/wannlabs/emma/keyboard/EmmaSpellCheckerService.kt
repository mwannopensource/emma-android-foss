package com.wannlabs.emma.keyboard

import android.content.Context
import android.service.textservice.SpellCheckerService
import android.view.textservice.SuggestionsInfo
import android.view.textservice.TextInfo
import com.wannlabs.emma.core.EmmaApp

/**
 * Android System Spell Checker Service backed by Emma's on-device frequency dictionary,
 * QWERTY-proximity typo engine, and personal learned vocabulary.
 *
 * Enable in Android Settings -> System -> Keyboard -> Spell checker -> Emma Spell Checker.
 */
class EmmaSpellCheckerService : SpellCheckerService() {

    override fun createSession(): Session = EmmaSpellSession(applicationContext)

    private class EmmaSpellSession(private val appContext: Context) : Session() {
        private var preferFrench: Boolean = false

        override fun onCreate() {
            preferFrench = locale?.lowercase()?.startsWith("fr") == true
            runCatching { EmmaApp.containerOf(appContext).wordEngine.ensureLoaded(appContext) }
        }

        override fun onGetSuggestions(textInfo: TextInfo?, suggestionsLimit: Int): SuggestionsInfo {
            val word = textInfo?.text?.trim().orEmpty()
            val engine = runCatching { EmmaApp.containerOf(appContext).wordEngine }.getOrNull()
            if (word.isEmpty() || engine == null) {
                return SuggestionsInfo(SuggestionsInfo.RESULT_ATTR_IN_THE_DICTIONARY, emptyArray()).apply {
                    if (textInfo != null) setCookieAndSequence(textInfo.cookie, textInfo.sequence)
                }
            }
            engine.ensureLoaded(appContext)

            if (engine.isValidWord(word, preferFrench)) {
                return SuggestionsInfo(SuggestionsInfo.RESULT_ATTR_IN_THE_DICTIONARY, emptyArray()).apply {
                    textInfo?.let { setCookieAndSequence(it.cookie, it.sequence) }
                }
            }

            val suggestions = engine.suggestForSpellChecker(
                rawWord = word,
                limit = suggestionsLimit.coerceIn(1, 6),
                preferFrench = preferFrench
            )
            val attrs = if (suggestions.isNotEmpty()) {
                SuggestionsInfo.RESULT_ATTR_LOOKS_LIKE_TYPO or SuggestionsInfo.RESULT_ATTR_HAS_RECOMMENDED_SUGGESTIONS
            } else {
                SuggestionsInfo.RESULT_ATTR_LOOKS_LIKE_TYPO
            }
            return SuggestionsInfo(attrs, suggestions.toTypedArray()).apply {
                textInfo?.let { setCookieAndSequence(it.cookie, it.sequence) }
            }
        }
    }
}
