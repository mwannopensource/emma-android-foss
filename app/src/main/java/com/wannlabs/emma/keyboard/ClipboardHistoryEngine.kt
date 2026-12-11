package com.wannlabs.emma.keyboard

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
data class ClipboardItem(
    val id: String,
    val text: String,
    val timestampMs: Long,
    val pinned: Boolean = false,
    val sensitive: Boolean = false
)

/**
 * Pure on-device clipboard / pasteboard history engine for Emma Android's built-in keyboard.
 */
class ClipboardHistoryEngine(initialItems: List<ClipboardItem> = emptyList()) {

    private val entries = ArrayList<ClipboardItem>()

    init {
        initialItems
            .filter { !it.sensitive && it.text.isNotBlank() }
            .forEach { entries.add(it) }
    }

    @Synchronized
    fun recordClip(
        rawText: String,
        timestampMs: Long = System.currentTimeMillis(),
        sensitive: Boolean = false
    ): ClipboardItem? {
        val text = rawText.take(MAX_CLIP_LENGTH)
        if (text.isBlank()) return null

        pruneExpiredLocked(timestampMs)

        val existingIdx = entries.indexOfFirst { it.text == text }
        if (existingIdx >= 0) {
            val existing = entries.removeAt(existingIdx)
            val updated = existing.copy(
                timestampMs = timestampMs,
                sensitive = existing.sensitive || sensitive,
                pinned = if (sensitive) false else existing.pinned
            )
            entries.add(0, updated)
            trimUnpinnedLocked()
            return updated
        }

        val created = ClipboardItem(
            id = UUID.randomUUID().toString(),
            text = text,
            timestampMs = timestampMs,
            pinned = false,
            sensitive = sensitive
        )
        entries.add(0, created)
        trimUnpinnedLocked()
        return created
    }

    @Synchronized
    fun togglePin(id: String): Boolean {
        val idx = entries.indexOfFirst { it.id == id }
        if (idx < 0) return false
        val item = entries[idx]
        if (item.sensitive) return false
        entries[idx] = item.copy(pinned = !item.pinned)
        return true
    }

    @Synchronized
    fun deleteItem(id: String): Boolean = entries.removeAll { it.id == id }

    @Synchronized
    fun clearUnpinned(): Int {
        val before = entries.size
        entries.removeAll { !it.pinned }
        return before - entries.size
    }

    @Synchronized
    fun items(nowMs: Long = System.currentTimeMillis()): List<ClipboardItem> {
        pruneExpiredLocked(nowMs)
        val pinned = entries.filter { it.pinned }.sortedByDescending { it.timestampMs }
        val recent = entries.filter { !it.pinned }.sortedByDescending { it.timestampMs }
        return pinned + recent
    }

    @Synchronized
    fun quickPasteItem(
        nowMs: Long = System.currentTimeMillis(),
        dismissedClipId: String? = null
    ): ClipboardItem? {
        pruneExpiredLocked(nowMs)
        val latest = entries.maxByOrNull { it.timestampMs } ?: return null
        if (latest.id == dismissedClipId) return null
        val maxAge = if (latest.sensitive) SENSITIVE_TTL_MS else QUICK_PASTE_WINDOW_MS
        return if (nowMs - latest.timestampMs in 0L..maxAge) latest else null
    }

    @Synchronized
    fun persistableSnapshot(nowMs: Long = System.currentTimeMillis()): List<ClipboardItem> {
        pruneExpiredLocked(nowMs)
        return entries.filter { !it.sensitive }.toList()
    }

    private fun pruneExpiredLocked(nowMs: Long) {
        entries.removeAll { item ->
            val age = nowMs - item.timestampMs
            when {
                item.sensitive -> age > SENSITIVE_TTL_MS
                item.pinned -> false
                else -> age > UNPINNED_TTL_MS
            }
        }
    }

    private fun trimUnpinnedLocked() {
        var unpinnedSeen = 0
        val iter = entries.iterator()
        while (iter.hasNext()) {
            val item = iter.next()
            if (!item.pinned) {
                unpinnedSeen += 1
                if (unpinnedSeen > MAX_UNPINNED_ITEMS) iter.remove()
            }
        }
    }

    companion object {
        const val MAX_UNPINNED_ITEMS = 24
        const val MAX_CLIP_LENGTH = 8_000
        const val SENSITIVE_TTL_MS = 2 * 60 * 1000L
        const val QUICK_PASTE_WINDOW_MS = 10 * 60 * 1000L
        const val UNPINNED_TTL_MS = 24 * 60 * 60 * 1000L

        fun formatPreview(item: ClipboardItem, maxChars: Int = 34): String {
            if (item.sensitive) return "••••••••"
            val collapsed = item.text.replace(Regex("\\s+"), " ").trim()
            return if (collapsed.length <= maxChars) collapsed else "${collapsed.take(maxChars - 1)}…"
        }
    }
}
