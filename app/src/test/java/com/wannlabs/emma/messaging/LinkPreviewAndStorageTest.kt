package com.wannlabs.emma.messaging

import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkPreviewAndStorageTest {

    @Test
    fun extractsUrlsAndGuardsAgainstSsrfHosts() {
        val urls = LinkPreviewEngine.extractUrls("Check https://wannlabs.com/docs and www.example.org/pic.jpg!")
        assertEquals(listOf("https://wannlabs.com/docs", "https://www.example.org/pic.jpg"), urls)
        assertTrue(LinkPreviewEngine.isDirectImageUrl("https://cdn.example.org/photo.webp?w=800"))
        assertFalse(LinkPreviewEngine.isDirectImageUrl("https://example.org/article"))

        assertTrue(LinkPreviewEngine.isSafePublicPreviewUrl("https://wannlabs.com/downloads/"))
        assertFalse(LinkPreviewEngine.isSafePublicPreviewUrl("http://127.0.0.1:8080/secret"))
        assertFalse(LinkPreviewEngine.isSafePublicPreviewUrl("http://192.168.1.10/admin"))
        assertFalse(LinkPreviewEngine.isSafePublicPreviewUrl("http://localhost/test"))
    }

    @Test
    fun parsesOpenGraphMetaAndResolvesRelativeImageUrls() {
        val html = """
            <html><head>
              <title>Fallback Title</title>
              <meta property="og:title" content="Calgary Sunset &amp; Mountains" />
              <meta property="og:description" content="Beautiful evening view." />
              <meta property="og:image" content="/images/sunset.jpg" />
              <meta property="og:site_name" content="PhotoBlog" />
            </head></html>
        """.trimIndent()

        val parsed = LinkPreviewEngine.parseHtmlPreview("https://photos.example.com/posts/1", html)
        assertEquals("Calgary Sunset & Mountains", parsed.title)
        assertEquals("Beautiful evening view.", parsed.description)
        assertEquals("https://photos.example.com/images/sunset.jpg", parsed.imageUrl)
        assertEquals("PhotoBlog", parsed.siteName)
    }

    @Test
    fun conversationStorageIndexesAndSearchesMediaFilesAndLinks() {
        val photo = MmsAttachmentPart(1L, null, "image/jpeg", "trip_photo.jpg", 240_000L)
        val pdf = MmsAttachmentPart(2L, null, "application/pdf", "lease_contract.pdf", 512_000L)
        val msgs = listOf(
            SmsMmsMessage(10L, 1L, true, true, "+14035551111", "Jordan", "Check this out https://wannlabs.com/app/", 2000L, attachments = listOf(photo)),
            SmsMmsMessage(11L, 1L, true, false, "+14035551111", "You", "Signed contract attached", 3000L, attachments = listOf(pdf))
        )

        val idx = ConversationStorageEngine.buildIndex(msgs)
        assertEquals(1, idx.media.size)
        assertEquals(1, idx.files.size)
        assertEquals(1, idx.links.size)
        assertEquals(752_000L, idx.totalBytes)

        assertEquals(1, ConversationStorageEngine.filterMedia(idx.files, "lease").size)
        assertEquals(1, ConversationStorageEngine.filterLinks(idx.links, "wannlabs").size)
        assertEquals(1, ConversationStorageEngine.filterMessages(msgs, "contract").size)
        assertEquals("500 KB", ConversationStorageEngine.formatByteSize(512_000L))
    }
}
