package com.wannlabs.emma.auth

import com.wannlabs.emma.core.AuthUser
import com.wannlabs.emma.core.SecureBrowserPolicy
import com.wannlabs.emma.ui.components.WannlabsAppsCatalog
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WannlabsWebViewSsoTest {

    @Test
    fun ssoAllowlistAcceptsFirstPartyWannlabsAndRejectsUserAppsAndThirdParty() {
        assertTrue(WannlabsWebViewSso.isEligibleSsoTarget("https://docs.wannlabs.com/"))
        assertTrue(WannlabsWebViewSso.isEligibleSsoTarget("https://drive.wannlabs.com/"))
        assertTrue(WannlabsWebViewSso.isEligibleSsoTarget("https://mail.wannlabs.com/"))
        assertTrue(WannlabsWebViewSso.isEligibleSsoTarget("https://build.wannlabs.com/"))
        assertTrue(WannlabsWebViewSso.isEligibleSsoTarget("https://wannlabs.com/app/"))
        assertTrue(WannlabsWebViewSso.isEligibleSsoTarget("https://wannlabs.com/calendar/"))
        assertTrue(WannlabsWebViewSso.isEligibleSsoTarget("https://wannlabs.com/forms/"))

        assertFalse(WannlabsWebViewSso.isEligibleSsoTarget("https://user-demo.apps.wannlabs.com/"))
        assertFalse(WannlabsWebViewSso.isEligibleSsoTarget("https://apps.wannlabs.com/"))
        assertFalse(WannlabsWebViewSso.isEligibleSsoTarget("http://docs.wannlabs.com/"))
        assertFalse(WannlabsWebViewSso.isEligibleSsoTarget("https://example.com/"))

        assertFalse(SecureBrowserPolicy.isTrustedFirstPartyUrl("https://user-demo.apps.wannlabs.com/"))
        assertTrue(SecureBrowserPolicy.isTrustedFirstPartyUrl("https://docs.wannlabs.com/"))
        assertTrue(SecureBrowserPolicy.isTrustedFirstPartyUrl(WannlabsWebViewSso.BOOTSTRAP_URL))
        assertTrue(WannlabsWebViewSso.isBootstrapUrl(WannlabsWebViewSso.BOOTSTRAP_URL))
        assertTrue(WannlabsWebViewSso.isBootstrapUrl(WannlabsWebViewSso.BUILD_BOOTSTRAP_URL))
    }

    @Test
    fun buildsValidWannlabsSessionJsonAndRealOriginBootstrapHtml() {
        val user = AuthUser(id = "u-123", email = "alex@wannlabs.com", name = "Alex")
        val jsonStr = WannlabsWebViewSso.buildSessionJson(
            accessToken = "eyJ.access.token",
            refreshToken = "refresh_abc",
            expiresAtMs = 1_900_000_000_000L,
            user = user
        )
        val obj = JSONObject(jsonStr)
        assertEquals("eyJ.access.token", obj.getString("access_token"))
        assertEquals("refresh_abc", obj.getString("refresh_token"))
        assertEquals("bearer", obj.getString("token_type"))
        assertEquals(1_900_000_000L, obj.getLong("expires_at"))
        assertEquals("alex@wannlabs.com", obj.getJSONObject("user").getString("email"))
        assertEquals("Alex", obj.getJSONObject("user").getJSONObject("user_metadata").getString("full_name"))

        val html = WannlabsWebViewSso.buildBootstrapHtml(jsonStr, "https://drive.wannlabs.com/")
        assertTrue(html.contains("localStorage.setItem(\"wl-dash-session\""))
        assertTrue(html.contains("sessionStorage.removeItem('wl-ed-handoff')"))
        assertTrue(html.contains("wl_signed_in=1"))
        assertTrue(html.contains("https://drive.wannlabs.com/"))
        assertTrue(html.contains("http-equiv=\"refresh\""))
    }

    @Test
    fun resolvesPostBootstrapTargetsUniqueNoncesAndNativeAppSsoUri() {
        assertEquals(
            "https://docs.wannlabs.com/#wl_at=tok%2B123",
            WannlabsWebViewSso.resolvePostBootstrapTarget("https://docs.wannlabs.com/", "tok+123", "n1")
        )
        assertEquals(
            "${WannlabsWebViewSso.BUILD_BOOTSTRAP_URL}?n=n1",
            WannlabsWebViewSso.resolvePostBootstrapTarget("https://build.wannlabs.com/", "tok123", "n1")
        )
        assertEquals(
            "https://drive.wannlabs.com/",
            WannlabsWebViewSso.resolvePostBootstrapTarget("https://drive.wannlabs.com/", "tok123", "n1")
        )
        val u1 = WannlabsWebViewSso.buildUniqueBootstrapUrl(nonce = "abc")
        val u2 = WannlabsWebViewSso.buildUniqueBootstrapUrl(nonce = "def")
        assertTrue(u1 != u2)
        assertTrue(WannlabsWebViewSso.isBootstrapUrl(u1))
        assertTrue(WannlabsWebViewSso.isBootstrapUrl(u2))

        val calUri = WannlabsWebViewSso.buildNativeAppSsoUri(
            scheme = "wannlabs-calendar",
            accessToken = "eyJ.a.b",
            refreshToken = "ref1",
            expiresAtMs = 1_900_000_000_000L,
            user = AuthUser("u1", "alex@wannlabs.com", "Alex")
        )
        assertTrue(calUri.startsWith("wannlabs-calendar://sso#"))
        assertTrue(calUri.contains("access_token=eyJ.a.b"))
        assertTrue(calUri.contains("refresh_token=ref1"))
        assertTrue(calUri.contains("email=alex%40wannlabs.com"))

        assertEquals("calendar", WannlabsAppsCatalog.findByUrl("https://wannlabs.com/calendar/")?.key)
        assertEquals("forms", WannlabsAppsCatalog.findByUrl("https://wannlabs.com/forms/")?.key)
        assertEquals("docs", WannlabsAppsCatalog.findByUrl("https://docs.wannlabs.com/")?.key)
    }
}
