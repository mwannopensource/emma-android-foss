package com.wannlabs.emma.browser

import com.wannlabs.emma.core.SecureBrowserPolicy
import com.wannlabs.emma.core.WebSearchEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserAndPrivacyEngineTest {

    @Test
    fun stealthAndMinimalProfilesHideAndroidPhoneAndWebViewIdentity() {
        val stealthUa = SecureBrowserPolicy.resolveEffectiveUserAgent(FingerprintProfile.STEALTH, desktopMode = false)
        assertFalse(stealthUa.contains("Android", ignoreCase = true))
        assertFalse(stealthUa.contains("Mobile", ignoreCase = true))
        assertFalse(stealthUa.contains("; wv"))
        assertTrue(stealthUa.contains("Windows NT 10.0"))

        val mobileUa = SecureBrowserPolicy.resolveEffectiveUserAgent(FingerprintProfile.GENERIC_MOBILE, desktopMode = false)
        assertTrue(mobileUa.contains("Android 10; K"))
        assertFalse(mobileUa.contains("; wv"))

        val mobileWithDesktop = SecureBrowserPolicy.resolveEffectiveUserAgent(FingerprintProfile.GENERIC_MOBILE, desktopMode = true)
        assertEquals(SecureBrowserPolicy.STEALTH_DESKTOP_UA, mobileWithDesktop)

        val minimalUa = SecureBrowserPolicy.resolveEffectiveUserAgent(FingerprintProfile.STRICT_MINIMAL, desktopMode = false)
        assertEquals("Mozilla/5.0", minimalUa)
    }

    @Test
    fun documentStartAntiFingerprintJsMasksDeviceTypeBrowserSensorsAndBypassesTrustedDomains() {
        val js = SecureBrowserPolicy.buildAntiFingerprintJs(
            seed = 4242,
            profile = FingerprintProfile.STEALTH,
            desktopMode = false,
            antiFingerprinting = true,
            blockWebRtcLeaks = true,
            spoofTimezoneUtc = true,
            trustedDomains = listOf("corp.example.org")
        )
        assertTrue(js.contains("corp.example.org"))
        assertTrue(js.contains("apps.wannlabs.com"))
        assertTrue(js.contains("'Win32'"))
        assertTrue(js.contains("maxTouchPoints', 0"))
        assertTrue(js.contains("DeviceOrientationEvent"))
        assertTrue(js.contains("pointer\\s*:\\s*coarse"))
        assertTrue(js.contains("timeZone = 'UTC'"))
        assertTrue(js.contains("Generic Renderer"))
        assertTrue(js.contains("cloneWithNoise"))
        assertTrue(js.contains("iceTransportPolicy: 'relay'"))
        assertTrue(js.contains("speechSynthesis"))

        val headers = SecureBrowserPolicy.privacyHeaders(FingerprintProfile.STEALTH, desktopMode = false)
        assertEquals("1", headers["DNT"])
        assertEquals("1", headers["Sec-GPC"])
        assertEquals("?0", headers["Sec-CH-UA-Mobile"])
        assertEquals("\"Windows\"", headers["Sec-CH-UA-Platform"])
    }

    @Test
    fun stripsTrackingParametersAndUpgradesExternalHttpSafely() {
        val dirty = "https://example.com/article?id=42&utm_source=twitter&fbclid=abc123&gclid=xyz&ref_src=share#top"
        assertEquals("https://example.com/article?id=42#top", SecureBrowserPolicy.stripTrackingParams(dirty))

        val onlyTrackers = "https://example.com/news?utm_campaign=launch&si=token123"
        assertEquals("https://example.com/news", SecureBrowserPolicy.stripTrackingParams(onlyTrackers))

        assertEquals("https://example.com/page", SecureBrowserPolicy.upgradeToHttpsIfSafe("http://example.com/page"))
        assertEquals("http://localhost:8080/api", SecureBrowserPolicy.upgradeToHttpsIfSafe("http://localhost:8080/api"))
        assertEquals("http://192.168.1.50:3000/", SecureBrowserPolicy.upgradeToHttpsIfSafe("http://192.168.1.50:3000/"))
        assertEquals("http://10.0.0.5/", SecureBrowserPolicy.upgradeToHttpsIfSafe("http://10.0.0.5/"))

        assertEquals(
            "https://search.brave.com/search?q=olvie+browser",
            SecureBrowserPolicy.normalizeBrowserInputUrl("olvie browser", WebSearchEngine.BRAVE)
        )
    }

    @Test
    fun blocksFingerprintingScriptPathsOnExternalSitesButNotTrustedSites() {
        assertTrue(
            SecureBrowserPolicy.isTrackerUrl(
                "https://cdn.some-unknown-host.example/js/fp.min.js",
                "https://shop.example.com/"
            )
        )
        assertFalse(
            SecureBrowserPolicy.isTrackerUrl(
                "https://cdn.some-unknown-host.example/js/fp.min.js",
                "https://docs.wannlabs.com/"
            )
        )
    }

    @Test
    fun historyEngineRecordsRegularVisitsSkipsGhostRedactsTokensAndSupportsClearing() {
        val t0 = 1_700_000_000_000L
        var history = emptyList<BrowserHistoryItem>()

        // Ghost tab MUST NEVER write to history
        history = BrowserDataEngine.recordHistoryVisit(
            existing = history,
            rawUrl = "https://secret.example.com/",
            rawTitle = "Secret",
            saveHistory = true,
            isGhost = true,
            nowMs = t0
        )
        assertTrue(history.isEmpty())

        // Regular tab redacts #wl_at and strips utm_source
        history = BrowserDataEngine.recordHistoryVisit(
            existing = history,
            rawUrl = "https://example.com/post?id=7&utm_source=x#wl_at=SECRET_JWT",
            rawTitle = "Great Article",
            saveHistory = true,
            isGhost = false,
            stripTracking = true,
            nowMs = t0
        )
        assertEquals(1, history.size)
        assertEquals("https://example.com/post?id=7", history.first().url)
        assertFalse(history.first().url.contains("SECRET_JWT"))

        // Second visit later
        history = BrowserDataEngine.recordHistoryVisit(
            existing = history,
            rawUrl = "https://wikipedia.org/wiki/Privacy",
            rawTitle = "Privacy - Wikipedia",
            saveHistory = true,
            isGhost = false,
            nowMs = t0 + 7_200_000L
        )
        assertEquals(2, history.size)
        assertEquals(1, BrowserDataEngine.filterHistory(history, "wiki").size)

        // Clear last hour leaves older entry intact
        val afterHourClear = BrowserDataEngine.clearHistorySince(history, t0 + 3_600_000L)
        assertEquals(1, afterHourClear.size)
        assertEquals("Great Article", afterHourClear.first().title)

        // Clear all
        assertTrue(BrowserDataEngine.clearHistorySince(history, 0L).isEmpty())
    }

    @Test
    fun bookmarksHighlightsAndTabPersistenceExcludeGhostTabs() {
        val (bms1, added) = BrowserDataEngine.toggleBookmark(emptyList(), "https://github.com/?utm_medium=email", "GitHub")
        assertTrue(added)
        assertTrue(BrowserDataEngine.isBookmarked(bms1, "https://github.com/"))
        val (bms2, addedAgain) = BrowserDataEngine.toggleBookmark(bms1, "https://github.com/", "GitHub")
        assertFalse(addedAgain)
        assertTrue(bms2.isEmpty())

        var hls = BrowserDataEngine.addHighlight(
            existing = emptyList(),
            rawUrl = "https://example.com/guide#section2",
            pageTitle = "Privacy Guide",
            quoteText = "Always mask browser fingerprints at document start.",
            colorHex = "#2DD4BF",
            id = "hl_1"
        )
        assertEquals(1, hls.size)
        assertEquals(1, BrowserDataEngine.highlightsForUrl(hls, "https://example.com/guide").size)
        hls = BrowserDataEngine.updateHighlightNote(hls, "hl_1", "Key takeaway")
        val md = BrowserDataEngine.exportHighlightsMarkdown(hls)
        assertTrue(md.contains("Privacy Guide"))
        assertTrue(md.contains("> Always mask browser fingerprints"))
        assertTrue(md.contains("Note: Key takeaway"))

        val tabs = listOf(
            BrowserTabRecord("t1", "https://docs.wannlabs.com/#wl_at=SECRET", "Docs", isGhost = false, zoomPercent = 300),
            BrowserTabRecord("t2", "https://private.example.com/", "Ghost", isGhost = true)
        )
        val persisted = BrowserDataEngine.sanitizeTabsForPersistence(tabs)
        assertEquals(1, persisted.size)
        assertEquals("t1", persisted.first().id)
        assertFalse(persisted.first().url.contains("SECRET"))
        assertEquals(250, persisted.first().zoomPercent)
    }

    @Test
    fun pageScriptParsersDecodeReaderArticleFingerprintAuditAndConsoleBridge() {
        val readerJson = "\"{\\\"title\\\":\\\"Zero Tracking\\\",\\\"byline\\\":\\\"Ada\\\",\\\"siteName\\\":\\\"example.com\\\",\\\"wordCount\\\":450,\\\"blocks\\\":[{\\\"tag\\\":\\\"p\\\",\\\"text\\\":\\\"Privacy matters.\\\"}]}\""
        val article = BrowserPageScripts.parseReaderArticleJson(readerJson, "https://example.com/zero")
        assertNotNull(article)
        assertEquals("Zero Tracking", article!!.title)
        assertEquals(3, article.readTimeMinutes)
        assertEquals(1, article.blocks.size)

        val auditJson = "\"{\\\"userAgent\\\":\\\"Mozilla/5.0 (Windows NT 10.0; Win64; x64)\\\",\\\"platform\\\":\\\"Win32\\\",\\\"maxTouchPoints\\\":\\\"0\\\",\\\"hasBatteryApi\\\":false,\\\"hasSensors\\\":false,\\\"shieldSeed\\\":\\\"4259\\\"}\""
        val audit = BrowserPageScripts.parseFingerprintAuditJson(auditJson)
        assertNotNull(audit)
        assertEquals("Win32", audit!!.platform)
        assertEquals("0", audit.maxTouchPoints)
        assertFalse(audit.hasBatteryApi)
        assertFalse(audit.hasSensors)

        val log = BrowserPageScripts.parseConsoleBridgePayload(
            """{"level":"ERROR","message":"ReferenceError: foo is not defined","source":"app.js","line":42}""",
            99L
        )
        assertNotNull(log)
        assertEquals(ConsoleLogLevel.ERROR, log!!.level)
        assertEquals(42, log.lineNumber)

        val (ok, output) = BrowserPageScripts.parseReplEvalResult("\"{\\\"ok\\\":true,\\\"output\\\":\\\"Win32\\\"}\"")
        assertTrue(ok)
        assertEquals("Win32", output)
        assertNull(BrowserPageScripts.unwrapEvalJsString("null"))
    }
}
