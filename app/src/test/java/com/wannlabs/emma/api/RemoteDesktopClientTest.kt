package com.wannlabs.emma.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class RemoteDesktopClientTest {

    @Test
    fun formatDeviceName_combinesManufacturerAndModelWithoutDuplication() {
        assertEquals(
            "Samsung SM-S928U",
            RemoteDesktopClient.formatDeviceName("samsung", "SM-S928U")
        )
        assertEquals(
            "Pixel 9 Pro",
            RemoteDesktopClient.formatDeviceName("Google", "Pixel 9 Pro")
                .removePrefix("Google ")
        )
        assertEquals(
            "Google Pixel 9 Pro",
            RemoteDesktopClient.formatDeviceName("google", "Pixel 9 Pro")
        )
        assertEquals(
            "Google Pixel 9 Pro",
            RemoteDesktopClient.formatDeviceName("Google", "Google Pixel 9 Pro")
        )
        assertEquals(
            "Olvie Android",
            RemoteDesktopClient.formatDeviceName(null, "")
        )
    }

    @Test
    fun buildAutoPairBody_includesStableDeviceIdAndOptionalPreviousToken() {
        val withPrev = RemoteDesktopClient.buildAutoPairBody(
            wannlabsToken = "wl-tok",
            deviceName = "Google Pixel 9 Pro",
            deviceId = "dev-uuid-123",
            previousToken = "old-token-abc"
        )
        assertEquals("wl-tok", withPrev.getString("wannlabsToken"))
        assertEquals("Google Pixel 9 Pro", withPrev.getString("deviceName"))
        assertEquals("dev-uuid-123", withPrev.getString("deviceId"))
        assertEquals("old-token-abc", withPrev.getString("previousToken"))

        val withoutPrev = RemoteDesktopClient.buildAutoPairBody(
            wannlabsToken = "wl-tok",
            deviceName = "Google Pixel 9 Pro",
            deviceId = "dev-uuid-123",
            previousToken = null
        )
        assertFalse(withoutPrev.has("previousToken"))
    }

    @Test
    fun buildManualPairBody_includesCodeDeviceIdAndOptionalPreviousToken() {
        val body = RemoteDesktopClient.buildManualPairBody(
            code = "166894",
            deviceName = "Samsung Galaxy S24",
            deviceId = "dev-uuid-456",
            previousToken = "prev-tok"
        )
        assertEquals("166894", body.getString("code"))
        assertEquals("Samsung Galaxy S24", body.getString("deviceName"))
        assertEquals("dev-uuid-456", body.getString("deviceId"))
        assertEquals("prev-tok", body.getString("previousToken"))
    }

    @Test
    fun normalizeHostUrl_handlesBareLanIpAndHttpsTunnel() {
        assertEquals("http://192.168.1.42:4747", RemoteDesktopClient.normalizeHostUrl("192.168.1.42:4747"))
        assertEquals("http://192.168.1.42:4747", RemoteDesktopClient.normalizeHostUrl("http://192.168.1.42:4747/"))
        assertEquals("https://mac.ts.net", RemoteDesktopClient.normalizeHostUrl("https://mac.ts.net/"))
        assertNull(RemoteDesktopClient.normalizeHostUrl("   "))
    }

    @Test
    fun normalizeCandidateUrls_preservesPriorityOrderAndDeduplicates() {
        val urls = RemoteDesktopClient.normalizeCandidateUrls(
            listOf(
                "https://abc.trycloudflare.com/",
                "  ",
                "192.168.0.50:4747",
                "http://192.168.0.50:4747/",
                "https://abc.trycloudflare.com"
            )
        )
        assertEquals(
            listOf("https://abc.trycloudflare.com", "http://192.168.0.50:4747"),
            urls
        )
    }
}
