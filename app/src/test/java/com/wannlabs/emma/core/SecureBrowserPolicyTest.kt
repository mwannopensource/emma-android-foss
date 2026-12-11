package com.wannlabs.emma.core

import com.wannlabs.emma.keyboard.ClipboardHistoryEngine
import com.wannlabs.emma.keyboard.EmmaKeyboardController
import com.wannlabs.emma.keyboard.KeyboardPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SecureBrowserPolicyTest {

    @Test
    fun trustedDomainsBypassAntiFingerprintingWhileRejectingSpoofs() {
        assertTrue(SecureBrowserPolicy.isTrustedFirstPartyUrl("https://docs.wannlabs.com/?file=123"))
        assertTrue(SecureBrowserPolicy.isTrustedFirstPartyUrl("https://build.wannlabs.com/studio"))
        assertTrue(SecureBrowserPolicy.isTrustedFirstPartyUrl("https://sb.getopensign.com/auth/v1/user"))
        assertTrue(SecureBrowserPolicy.isTrustedFirstPartyUrl("http://localhost:4747/"))

        assertFalse(SecureBrowserPolicy.isTrustedFirstPartyUrl("https://evil-wannlabs.com/"))
        assertFalse(SecureBrowserPolicy.isTrustedFirstPartyUrl("https://wannlabs.com.attacker.io/"))
        assertFalse(SecureBrowserPolicy.isTrustedFirstPartyUrl("https://example.com/"))
        assertFalse(SecureBrowserPolicy.isTrustedFirstPartyUrl("javascript:alert(1)"))

        assertTrue(
            SecureBrowserPolicy.isTrustedFirstPartyUrl(
                "https://app.acme-trusted.example/home",
                listOf("acme-trusted.example")
            )
        )
        assertFalse(
            SecureBrowserPolicy.isTrustedFirstPartyUrl(
                "https://notacme-trusted.example/",
                listOf("acme-trusted.example")
            )
        )
    }

    @Test
    fun trackerBlockerBlocksExternalTrackersButNeverTouchesTrustedApps() {
        assertTrue(
            SecureBrowserPolicy.isTrackerUrl(
                "https://www.google-analytics.com/g/collect",
                "https://news.example.com/post"
            )
        )
        assertTrue(
            SecureBrowserPolicy.isTrackerUrl(
                "https://api.fpjs.io/v3",
                "https://shop.example.com/"
            )
        )
        assertFalse(
            SecureBrowserPolicy.isTrackerUrl(
                "https://www.google-analytics.com/g/collect",
                "https://docs.wannlabs.com/"
            )
        )
        assertFalse(
            SecureBrowserPolicy.isTrackerUrl(
                "https://github.com/assets/app.js",
                "https://github.com/"
            )
        )
    }

    @Test
    fun normalizesBrowserInputsAndRejectsDangerousSchemes() {
        assertEquals("https://github.com", SecureBrowserPolicy.normalizeBrowserInputUrl("github.com"))
        assertEquals(
            "https://duckduckgo.com/?q=privacy+test",
            SecureBrowserPolicy.normalizeBrowserInputUrl("privacy test")
        )
        assertNull(SecureBrowserPolicy.normalizeBrowserInputUrl("javascript:alert(1)"))
        assertNull(SecureBrowserPolicy.normalizeBrowserInputUrl("file:///etc/passwd"))
        assertNull(SecureBrowserPolicy.normalizeBrowserInputUrl("content://settings/secure"))
        assertEquals("myapp.com", SecureBrowserPolicy.sanitizeTrustedDomain("https://*.MyApp.com/path"))
    }

    @Test
    fun buildsPerSessionAntiFingerprintShieldAndGenericUa() {
        assertFalse(SecureBrowserPolicy.GENERIC_MOBILE_CHROME_UA.contains("; wv"))
        val js1 = SecureBrowserPolicy.buildAntiFingerprintJs(1234, antiFingerprinting = true, blockWebRtcLeaks = true)
        val js2 = SecureBrowserPolicy.buildAntiFingerprintJs(5678, antiFingerprinting = true, blockWebRtcLeaks = true)
        assertTrue(js1.contains("Generic Vendor"))
        assertTrue(js1.contains("globalPrivacyControl"))
        assertTrue(js1.contains("iceTransportPolicy"))
        assertFalse(js1 == js2)
    }

    @Test
    fun builtInKeyboardClipboardEngineHandlesPinsAndSensitiveExpiry() {
        val t0 = 1_700_000_000_000L
        val engine = ClipboardHistoryEngine()
        val normal = engine.recordClip("Copied note", t0)!!
        assertTrue(engine.togglePin(normal.id))

        val secret = engine.recordClip("pw-secret-99", t0 + 1_000L, sensitive = true)!!
        assertEquals("••••••••", ClipboardHistoryEngine.formatPreview(secret))
        assertFalse(engine.togglePin(secret.id))
        assertTrue(engine.persistableSnapshot(t0 + 2_000L).none { it.sensitive })
        assertTrue(engine.items(t0 + 200_000L).none { it.id == secret.id })

        val ctrl = EmmaKeyboardController()
        ctrl.updateClipboardState(engine.items(t0 + 2_000L), secret, true)
        assertNotNull(ctrl.state.quickPasteClip)
        ctrl.toggleClipboardPage()
        assertEquals(KeyboardPage.CLIPBOARD, ctrl.state.page)
    }
}
