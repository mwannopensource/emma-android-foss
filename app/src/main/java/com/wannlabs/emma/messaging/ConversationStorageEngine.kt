package com.wannlabs.emma.messaging

import android.net.Uri

data class StoredMediaEntry(
    val messageId: Long,
    val threadId: Long,
    val part: MmsAttachmentPart,
    val senderName: String,
    val caption: String,
    val timestampMs: Long,
    val isIncoming: Boolean
)

data class StoredLinkEntry(
    val messageId: Long,
    val threadId: Long,
    val url: String,
    val domain: String,
    val senderName: String,
    val messageSnippet: String,
    val timestampMs: Long
)

data class ConversationStorageIndex(
    val media: List<StoredMediaEntry> = emptyList(),
    val files: List<StoredMediaEntry> = emptyList(),
    val links: List<StoredLinkEntry> = emptyList(),
    val totalMessages: Int = 0,
    val totalMediaBytes: Long = 0L,
    val totalFileBytes: Long = 0L
) {
    val totalBytes: Long get() = totalMediaBytes + totalFileBytes
}

/**
 * Pure indexing & search engine for Emma Messages Conversation Storage (Photos, Videos, Files, Links & Text).
 */
object ConversationStorageEngine {

    fun buildIndex(messages: List<SmsMmsMessage>): ConversationStorageIndex {
        val media = mutableListOf<StoredMediaEntry>()
        val files = mutableListOf<StoredMediaEntry>()
        val links = mutableListOf<StoredLinkEntry>()
        var mediaBytes = 0L
        var fileBytes = 0L

        for (msg in messages.sortedByDescending { it.timestampMs }) {
            // Index attachments
            msg.attachments.forEach { part ->
                val entry = StoredMediaEntry(
                    messageId = msg.id,
                    threadId = msg.threadId,
                    part = part,
                    senderName = msg.senderName,
                    caption = msg.body,
                    timestampMs = msg.timestampMs,
                    isIncoming = msg.isIncoming
                )
                if (part.isVisualMedia) {
                    media.add(entry)
                    mediaBytes += part.sizeBytes.coerceAtLeast(0L)
                } else {
                    files.add(entry)
                    fileBytes += part.sizeBytes.coerceAtLeast(0L)
                }
            }

            // Also include any legacy imageUris not already present in attachments
            if (msg.attachments.isEmpty() && msg.imageUris.isNotEmpty()) {
                msg.imageUris.forEachIndexed { idx, uri ->
                    media.add(
                        StoredMediaEntry(
                            messageId = msg.id,
                            threadId = msg.threadId,
                            part = MmsAttachmentPart(
                                partId = msg.id * 100 + idx,
                                uri = uri,
                                contentType = "image/jpeg",
                                fileName = "photo_${msg.id}_$idx.jpg",
                                sizeBytes = 0L
                            ),
                            senderName = msg.senderName,
                            caption = msg.body,
                            timestampMs = msg.timestampMs,
                            isIncoming = msg.isIncoming
                        )
                    )
                }
            }

            // Index shared links
            val urls = LinkPreviewEngine.extractUrls(msg.body)
            urls.forEach { url ->
                links.add(
                    StoredLinkEntry(
                        messageId = msg.id,
                        threadId = msg.threadId,
                        url = url,
                        domain = LinkPreviewEngine.extractDomain(url),
                        senderName = msg.senderName,
                        messageSnippet = msg.body.replace('\n', ' ').take(140),
                        timestampMs = msg.timestampMs
                    )
                )
            }
        }

        return ConversationStorageIndex(
            media = media,
            files = files,
            links = links,
            totalMessages = messages.size,
            totalMediaBytes = mediaBytes,
            totalFileBytes = fileBytes
        )
    }

    fun filterMedia(items: List<StoredMediaEntry>, query: String): List<StoredMediaEntry> {
        val q = query.trim().lowercase()
        if (q.isBlank()) return items
        return items.filter {
            it.part.fileName.lowercase().contains(q) ||
                it.part.contentType.lowercase().contains(q) ||
                it.caption.lowercase().contains(q) ||
                it.senderName.lowercase().contains(q)
        }
    }

    fun filterLinks(items: List<StoredLinkEntry>, query: String): List<StoredLinkEntry> {
        val q = query.trim().lowercase()
        if (q.isBlank()) return items
        return items.filter {
            it.url.lowercase().contains(q) ||
                it.domain.lowercase().contains(q) ||
                it.messageSnippet.lowercase().contains(q) ||
                it.senderName.lowercase().contains(q)
        }
    }

    fun filterMessages(messages: List<SmsMmsMessage>, query: String): List<SmsMmsMessage> {
        val q = query.trim().lowercase()
        if (q.isBlank()) return emptyList()
        return messages.filter { m ->
            m.body.lowercase().contains(q) ||
                m.senderName.lowercase().contains(q) ||
                m.subject.lowercase().contains(q) ||
                m.attachments.any { it.fileName.lowercase().contains(q) }
        }.sortedByDescending { it.timestampMs }
    }

    fun formatByteSize(bytes: Long): String {
        if (bytes <= 0L) return "—"
        return when {
            bytes < 1024L -> "$bytes B"
            bytes < 1024L * 1024L -> "${bytes / 1024L} KB"
            else -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
        }
    }
}
