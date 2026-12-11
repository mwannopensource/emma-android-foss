package com.wannlabs.emma.search

import com.wannlabs.emma.core.EmmaSearchMode
import com.wannlabs.emma.core.RecentSearchItem
import com.wannlabs.emma.core.SecureBrowserPolicy
import com.wannlabs.emma.core.WebSearchEngine
import com.wannlabs.emma.ui.components.WannlabsAppInfo
import com.wannlabs.emma.ui.components.WannlabsAppsCatalog
import java.net.URLEncoder
import kotlin.math.abs

sealed interface QuickQueryIntent {
    data class MathResult(val expression: String, val formattedResult: String) : QuickQueryIntent
    data class DirectUrl(val url: String, val hostLabel: String) : QuickQueryIntent
    data class PhoneNumber(val number: String) : QuickQueryIntent
    data object GeneralQuery : QuickQueryIntent
}

/**
 * Pure, unit-testable engine backing Emma Search (Google Search bar replacement):
 * - Instant math evaluation, URL/domain detection, phone detection
 * - Private web search URL builder (DuckDuckGo, Brave, Startpage, Google)
 * - Wannlabs Apps filtering & search history management
 */
object EmmaSearchEngine {

    private val PHONE_RE = Regex("^\\+?[0-9][0-9\\s().-]{5,18}$")
    private val MATH_CHARS_RE = Regex("^[0-9+\\-*/().%\\s]+$")

    fun classifyQuery(rawQuery: String): QuickQueryIntent {
        val q = rawQuery.trim()
        if (q.isBlank()) return QuickQueryIntent.GeneralQuery

        // 1. Math expression check (must contain at least one operator and digit)
        if (MATH_CHARS_RE.matches(q) && q.any { it in "+-*/%" } && q.any { it.isDigit() } && !PHONE_RE.matches(q)) {
            val evaluated = evaluateSimpleMath(q)
            if (evaluated != null) {
                return QuickQueryIntent.MathResult(q, formatNumber(evaluated))
            }
        }

        // 2. Direct URL or domain check
        if (looksLikeUrlOrDomain(q)) {
            val normalized = SecureBrowserPolicy.normalizeBrowserInputUrl(q)
            if (normalized != null && !normalized.startsWith("https://duckduckgo.com/?q=")) {
                val host = runCatching { java.net.URI(normalized).host.orEmpty() }.getOrDefault(q)
                return QuickQueryIntent.DirectUrl(normalized, host.ifBlank { q })
            }
        }

        // 3. Phone number check
        if (PHONE_RE.matches(q) && q.count { it.isDigit() } >= 7) {
            return QuickQueryIntent.PhoneNumber(q)
        }

        return QuickQueryIntent.GeneralQuery
    }

    fun looksLikeUrlOrDomain(raw: String): Boolean {
        val q = raw.trim()
        if (q.isBlank() || q.any { it.isWhitespace() }) return false
        if (q.startsWith("http://", true) || q.startsWith("https://", true)) return true
        val dotIdx = q.indexOf('.')
        if (dotIdx <= 0 || dotIdx >= q.length - 2) return false
        val tld = q.substringAfterLast('.').substringBefore('/').substringBefore('?')
        return tld.length in 2..15 && tld.all { it.isLetter() }
    }

    fun buildWebSearchUrl(rawQuery: String, engine: WebSearchEngine): String {
        val q = rawQuery.trim()
        if (q.isBlank()) return engine.searchUrlTemplate.replace("%s", "")
        if (looksLikeUrlOrDomain(q)) {
            val direct = SecureBrowserPolicy.normalizeBrowserInputUrl(q)
            if (direct != null) return direct
        }
        val encoded = URLEncoder.encode(q, "UTF-8")
        return engine.searchUrlTemplate.replace("%s", encoded)
    }

    fun filterWannlabsApps(query: String): List<WannlabsAppInfo> {
        val q = query.trim().lowercase()
        if (q.isBlank()) return emptyList()
        return WannlabsAppsCatalog.ALL_APPS.filter { app ->
            app.name.lowercase().contains(q) ||
                app.subtitle.lowercase().contains(q) ||
                app.category.lowercase().contains(q) ||
                app.key.lowercase().contains(q)
        }.take(6)
    }

    fun recordRecentSearch(
        existing: List<RecentSearchItem>,
        query: String,
        mode: EmmaSearchMode,
        nowMs: Long = System.currentTimeMillis()
    ): List<RecentSearchItem> {
        val clean = query.trim()
        if (clean.isBlank()) return existing
        val filtered = existing.filterNot { it.query.equals(clean, ignoreCase = true) }
        return (listOf(RecentSearchItem(clean, mode, nowMs)) + filtered).take(25)
    }

    /**
     * Safe recursive-descent arithmetic evaluator supporting +, -, *, /, %, parentheses, and decimals.
     */
    fun evaluateSimpleMath(expression: String): Double? {
        val clean = expression.replace("\\s+".toRegex(), "")
        if (clean.isBlank() || !MATH_CHARS_RE.matches(clean)) return null
        return runCatching {
            val parser = MathParser(clean)
            val value = parser.parseExpression()
            if (parser.pos != clean.length || value.isNaN() || value.isInfinite()) null else value
        }.getOrNull()
    }

    private fun formatNumber(value: Double): String {
        val rounded = value.toLong()
        return if (abs(value - rounded.toDouble()) < 1e-9) {
            rounded.toString()
        } else {
            "%.6f".format(value).trimEnd('0').trimEnd('.')
        }
    }

    private class MathParser(private val s: String) {
        var pos = 0

        fun parseExpression(): Double {
            var x = parseTerm()
            while (pos < s.length) {
                when (s[pos]) {
                    '+' -> { pos++; x += parseTerm() }
                    '-' -> { pos++; x -= parseTerm() }
                    else -> break
                }
            }
            return x
        }

        private fun parseTerm(): Double {
            var x = parseFactor()
            while (pos < s.length) {
                when (s[pos]) {
                    '*' -> { pos++; x *= parseFactor() }
                    '/' -> {
                        pos++
                        val d = parseFactor()
                        if (d == 0.0) error("Divide by zero")
                        x /= d
                    }
                    '%' -> {
                        pos++
                        val d = parseFactor()
                        if (d == 0.0) error("Mod by zero")
                        x %= d
                    }
                    else -> break
                }
            }
            return x
        }

        private fun parseFactor(): Double {
            if (pos >= s.length) error("Unexpected end")
            return when (s[pos]) {
                '+' -> { pos++; parseFactor() }
                '-' -> { pos++; -parseFactor() }
                '(' -> {
                    pos++
                    val v = parseExpression()
                    if (pos >= s.length || s[pos] != ')') error("Unmatched parenthesis")
                    pos++
                    v
                }
                else -> {
                    val start = pos
                    while (pos < s.length && (s[pos].isDigit() || s[pos] == '.')) pos++
                    if (start == pos) error("Expected number")
                    s.substring(start, pos).toDouble()
                }
            }
        }
    }
}
