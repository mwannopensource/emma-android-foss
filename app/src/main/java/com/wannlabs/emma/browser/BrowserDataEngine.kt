package com.wannlabs.emma.browser

import com.wannlabs.emma.auth.WannlabsWebViewSso
import com.wannlabs.emma.core.SecureBrowserPolicy
import java.net.URI
import java.util.UUID

/**
 * Pure, deterministic state transformations for Olvie Private Browser's encrypted local data:
 * history, bookmarks, text highlights, and persisted regular tabs (Ghost tabs never persist).
 */
object BrowserDataEngine {

    const val MAX_HISTORY_ITEMS = 400
    const val MAX_BOOKMARKS = 120
    const val MAX_HIGHLIGHTS = 500
    const val MAX_PERSISTED_TABS = 25

    val DEFAULT_BOOKMARKS: List<BrowserBookmarkItem> = listOf(
        BrowserBookmarkItem("bm_ddg", "https://duckduckgo.com/", "DuckDuckGo", 1L),
        BrowserBookmarkItem("bm_wiki", "https://en.wikipedia.org/", "Wikipedia", 2L),
        BrowserBookmarkItem("bm_gh", "https://github.com/", "GitHub", 3L),
        BrowserBookmarkItem("bm_hn", "https://news.ycombinator.com/", "Hacker News", 4L),
        BrowserBookmarkItem("bm_wl", "https://wannlabs.com/app/", "Wannlabs", 5L),
        BrowserBookmarkItem("bm_fp", "https://browserleaks.com/javascript", "Fingerprint Test", 6L)
    )

    fun canonicalUrlForMatch(rawUrl: String): String {
        val redacted = SecureBrowserPolicy.redactSensitiveUrlFragment(rawUrl.trim())
        val noFrag = redacted.substringBefore('#')
        return noFrag.trimEnd('/')
    }

    fun recordHistoryVisit(
        existing: List<BrowserHistoryItem>,
        rawUrl: String,
        rawTitle: String,
        saveHistory: Boolean,
        isGhost: Boolean,
        stripTracking: Boolean = true,
        nowMs: Long = System.currentTimeMillis()
    ): List<BrowserHistoryItem> {
        if (!saveHistory || isGhost) return existing
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return existing
        if (!SecureBrowserPolicy.isSafeNavigationUrl(trimmed)) return existing
        if (WannlabsWebViewSso.isBootstrapUrl(trimmed)) return existing

        val redacted = SecureBrowserPolicy.redactSensitiveUrlFragment(trimmed)
        val cleanUrl = if (stripTracking) SecureBrowserPolicy.stripTrackingParams(redacted) else redacted
        val fallbackTitle = runCatching { URI(cleanUrl).host?.removePrefix("www.") }.getOrNull().orEmpty()
        val cleanTitle = rawTitle.trim().ifBlank { fallbackTitle.ifBlank { cleanUrl } }.take(140)

        val matchKey = canonicalUrlForMatch(cleanUrl)
        // Deduplicate against recent entry for same URL so reload/redirect chains don't spam history
        val filtered = existing.filterNot {
            canonicalUrlForMatch(it.url).equals(matchKey, ignoreCase = true) &&
                (nowMs - it.visitedAtMs) in 0L..900_000L
        }
        val item = BrowserHistoryItem(
            id = UUID.randomUUID().toString(),
            url = cleanUrl,
            title = cleanTitle,
            visitedAtMs = nowMs
        )
        return (listOf(item) + filtered).take(MAX_HISTORY_ITEMS)
    }

    fun filterHistory(items: List<BrowserHistoryItem>, query: String): List<BrowserHistoryItem> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return items
        return items.filter {
            it.title.lowercase().contains(q) || it.url.lowercase().contains(q)
        }
    }

    fun removeHistoryItem(items: List<BrowserHistoryItem>, id: String): List<BrowserHistoryItem> =
        items.filterNot { it.id == id }

    /**
     * Removes history entries visited on or after [cutoffMs]. Passing `0L` clears all history.
     */
    fun clearHistorySince(items: List<BrowserHistoryItem>, cutoffMs: Long): List<BrowserHistoryItem> {
        if (cutoffMs <= 0L) return emptyList()
        return items.filter { it.visitedAtMs < cutoffMs }
    }

    fun isBookmarked(bookmarks: List<BrowserBookmarkItem>, rawUrl: String): Boolean {
        val target = canonicalUrlForMatch(rawUrl)
        if (target.isBlank()) return false
        return bookmarks.any { canonicalUrlForMatch(it.url).equals(target, ignoreCase = true) }
    }

    fun toggleBookmark(
        existing: List<BrowserBookmarkItem>,
        rawUrl: String,
        rawTitle: String,
        nowMs: Long = System.currentTimeMillis()
    ): Pair<List<BrowserBookmarkItem>, Boolean> {
        val cleanUrl = SecureBrowserPolicy.stripTrackingParams(
            SecureBrowserPolicy.redactSensitiveUrlFragment(rawUrl.trim())
        )
        if (!SecureBrowserPolicy.isSafeNavigationUrl(cleanUrl)) return existing to false
        val target = canonicalUrlForMatch(cleanUrl)
        val already = existing.any { canonicalUrlForMatch(it.url).equals(target, ignoreCase = true) }
        return if (already) {
            existing.filterNot { canonicalUrlForMatch(it.url).equals(target, ignoreCase = true) } to false
        } else {
            val title = rawTitle.trim().ifBlank {
                runCatching { URI(cleanUrl).host?.removePrefix("www.") }.getOrNull().orEmpty().ifBlank { cleanUrl }
            }.take(100)
            val added = BrowserBookmarkItem(
                id = UUID.randomUUID().toString(),
                url = cleanUrl,
                title = title,
                createdAtMs = nowMs
            )
            (listOf(added) + existing).take(MAX_BOOKMARKS) to true
        }
    }

    fun addHighlight(
        existing: List<BrowserHighlightItem>,
        rawUrl: String,
        pageTitle: String,
        quoteText: String,
        colorHex: String = "#FFA54C",
        note: String = "",
        id: String = UUID.randomUUID().toString(),
        nowMs: Long = System.currentTimeMillis()
    ): List<BrowserHighlightItem> {
        val cleanText = quoteText.trim().replace(Regex("\\s+"), " ").take(1200)
        if (cleanText.isEmpty()) return existing
        val cleanUrl = SecureBrowserPolicy.stripTrackingParams(
            SecureBrowserPolicy.redactSensitiveUrlFragment(rawUrl.trim())
        )
        if (!SecureBrowserPolicy.isSafeNavigationUrl(cleanUrl)) return existing
        val canonical = canonicalUrlForMatch(cleanUrl)
        // Avoid exact duplicate highlight on the same page
        if (existing.any {
                canonicalUrlForMatch(it.url).equals(canonical, ignoreCase = true) &&
                    it.text.equals(cleanText, ignoreCase = true)
            }
        ) {
            return existing
        }
        val item = BrowserHighlightItem(
            id = id,
            url = cleanUrl,
            pageTitle = pageTitle.trim().ifBlank { cleanUrl }.take(120),
            text = cleanText,
            colorHex = colorHex.ifBlank { "#FFA54C" },
            note = note.trim().take(500),
            createdAtMs = nowMs
        )
        return (listOf(item) + existing).take(MAX_HIGHLIGHTS)
    }

    fun updateHighlightNote(
        existing: List<BrowserHighlightItem>,
        id: String,
        note: String
    ): List<BrowserHighlightItem> = existing.map {
        if (it.id == id) it.copy(note = note.trim().take(500)) else it
    }

    fun removeHighlight(existing: List<BrowserHighlightItem>, id: String): List<BrowserHighlightItem> =
        existing.filterNot { it.id == id }

    fun highlightsForUrl(existing: List<BrowserHighlightItem>, rawUrl: String): List<BrowserHighlightItem> {
        val target = canonicalUrlForMatch(rawUrl)
        if (target.isBlank()) return emptyList()
        return existing.filter { canonicalUrlForMatch(it.url).equals(target, ignoreCase = true) }
    }

    fun filterHighlights(existing: List<BrowserHighlightItem>, query: String): List<BrowserHighlightItem> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return existing
        return existing.filter {
            it.text.lowercase().contains(q) ||
                it.pageTitle.lowercase().contains(q) ||
                it.url.lowercase().contains(q) ||
                it.note.lowercase().contains(q)
        }
    }

    fun exportHighlightsMarkdown(items: List<BrowserHighlightItem>): String {
        if (items.isEmpty()) return "# Olvie Browser Highlights\n\nNo highlights saved yet."
        val grouped = items.groupBy { it.url }
        return buildString {
            appendLine("# Olvie Browser Highlights")
            appendLine()
            grouped.forEach { (url, group) ->
                val title = group.firstOrNull()?.pageTitle?.ifBlank { url } ?: url
                appendLine("## [$title]($url)")
                appendLine()
                group.forEach { hl ->
                    appendLine("> ${hl.text}")
                    if (hl.note.isNotBlank()) {
                        appendLine("- Note: ${hl.note}")
                    }
                    appendLine()
                }
            }
        }.trimEnd()
    }

    /**
     * Strips Ghost (ephemeral) tabs and redacts any sensitive tokens before persisting tabs locally.
     */
    fun sanitizeTabsForPersistence(tabs: List<BrowserTabRecord>): List<BrowserTabRecord> =
        tabs.filterNot { it.isGhost }
            .take(MAX_PERSISTED_TABS)
            .map { tab ->
                tab.copy(
                    url = SecureBrowserPolicy.redactSensitiveUrlFragment(tab.url.trim()),
                    zoomPercent = tab.zoomPercent.coerceIn(50, 250)
                )
            }
}
