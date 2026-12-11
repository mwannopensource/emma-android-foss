package com.wannlabs.emma.auth

import com.wannlabs.emma.core.AuthUser
import org.json.JSONObject
import java.net.URI
import java.net.URLEncoder

/**
 * First-party Wannlabs WebView SSO helper.
 *
 * Uses genuine HTTPS origin bootstrap URLs intercepted in-memory via WebViewClient.shouldInterceptRequest
 * (never loadDataWithBaseURL / about:blank), so Chromium grants real https://wannlabs.com and
 * https://build.wannlabs.com localStorage partitions:
 *  - Seeds localStorage['wl-dash-session'] + wl_signed_in=1 cookie on https://wannlabs.com
 *    (read directly by /calendar/, /forms/, /app/, /chat/ and via drive-bridge.html / mail-sso.html
 *    by Drive, Mail, and all 13 Wannlabs editors).
 *  - Seeds localStorage['sb-sb-auth-token'] on https://build.wannlabs.com for instant Builder/Ember login.
 *  - Appends #wl_at=<token> for the 13 editor subdomains (consumed & stripped by editor.js) for instant boot.
 *  - Explicitly excludes user-hosted *.apps.wannlabs.com subdomains.
 */
object WannlabsWebViewSso {

    const val SESSION_STORAGE_KEY = "wl-dash-session"
    const val SUPABASE_AUTH_STORAGE_KEY = "sb-sb-auth-token"
    const val SIGNED_IN_COOKIE =
        "wl_signed_in=1; Domain=.wannlabs.com; Path=/; Max-Age=34560000; Secure; SameSite=Lax"
    const val CLEAR_SIGNED_IN_COOKIE =
        "wl_signed_in=; Domain=.wannlabs.com; Path=/; Max-Age=0; Secure; SameSite=Lax"
    const val BOOTSTRAP_URL = "https://wannlabs.com/__emma_sso_bootstrap__"
    const val BUILD_BOOTSTRAP_URL = "https://build.wannlabs.com/__emma_sso_bootstrap__"

    /**
     * Generates a unique per-launch bootstrap URL so Chromium WebView NEVER serves a cached
     * redirect from a previously opened Wannlabs app (e.g. Docs).
     */
    fun buildUniqueBootstrapUrl(baseBootstrapUrl: String = BOOTSTRAP_URL, nonce: String): String {
        val safeNonce = URLEncoder.encode(nonce.ifBlank { System.nanoTime().toString() }, "UTF-8")
        return "$baseBootstrapUrl?n=$safeNonce"
    }

    private val FIRST_PARTY_WANNLABS_HOSTS: Set<String> = setOf(
        "wannlabs.com",
        "www.wannlabs.com",
        "build.wannlabs.com",
        "drive.wannlabs.com",
        "docs.wannlabs.com",
        "sheets.wannlabs.com",
        "ppt.wannlabs.com",
        "imagewin.wannlabs.com",
        "light.wannlabs.com",
        "vector.wannlabs.com",
        "pdf.wannlabs.com",
        "fig.wannlabs.com",
        "design.wannlabs.com",
        "film.wannlabs.com",
        "effects.wannlabs.com",
        "sound.wannlabs.com",
        "cad.wannlabs.com",
        "forms.wannlabs.com",
        "mail.wannlabs.com",
        "calendar.wannlabs.com",
        "meet.wannlabs.com",
        "chat.wannlabs.com",
        "desktop.wannlabs.com",
        "phone.wannlabs.com",
        "prime.wannlabs.com",
        "sign.wannlabs.com",
        "git.wannlabs.com",
        "stats.wannlabs.com"
    )

    private val EDITOR_SUBDOMAIN_HOSTS: Set<String> = setOf(
        "docs.wannlabs.com",
        "sheets.wannlabs.com",
        "ppt.wannlabs.com",
        "imagewin.wannlabs.com",
        "light.wannlabs.com",
        "vector.wannlabs.com",
        "pdf.wannlabs.com",
        "fig.wannlabs.com",
        "design.wannlabs.com",
        "film.wannlabs.com",
        "effects.wannlabs.com",
        "sound.wannlabs.com",
        "cad.wannlabs.com"
    )

    fun isEligibleSsoTarget(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase() ?: return false
        if (scheme != "https") return false
        val host = uri.host?.lowercase()?.trimEnd('.') ?: return false
        // Explicitly never grant SSO tokens to user-published *.apps.wannlabs.com sites
        if (host.endsWith(".apps.wannlabs.com") || host == "apps.wannlabs.com") return false
        return host in FIRST_PARTY_WANNLABS_HOSTS
    }

    fun isBootstrapUrl(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        val clean = rawUrl.substringBefore('?').substringBefore('#')
        return clean.equals(BOOTSTRAP_URL, ignoreCase = true) ||
            clean.equals(BUILD_BOOTSTRAP_URL, ignoreCase = true)
    }

    fun isBuildOrigin(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        val host = runCatching { URI(rawUrl.trim()).host?.lowercase()?.trimEnd('.') }.getOrNull() ?: return false
        return host == "build.wannlabs.com"
    }

    fun isEditorOrigin(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        val host = runCatching { URI(rawUrl.trim()).host?.lowercase()?.trimEnd('.') }.getOrNull() ?: return false
        return host in EDITOR_SUBDOMAIN_HOSTS
    }

    /**
     * Resolves the immediate destination after https://wannlabs.com/__emma_sso_bootstrap__ runs:
     * - build.wannlabs.com hops briefly through build.wannlabs.com/__emma_sso_bootstrap__ to seed sb-sb-auth-token.
     * - The 13 Wannlabs editors receive #wl_at=<accessToken> (immediately stripped by editor.js) for zero-wait boot.
     * - All other first-party apps navigate straight to targetUrl.
     */
    fun resolvePostBootstrapTarget(
        targetUrl: String,
        accessToken: String,
        nonce: String = System.nanoTime().toString()
    ): String {
        if (isBuildOrigin(targetUrl)) return buildUniqueBootstrapUrl(BUILD_BOOTSTRAP_URL, nonce)
        if (isEditorOrigin(targetUrl) && accessToken.isNotBlank() && !targetUrl.contains('#')) {
            val encoded = URLEncoder.encode(accessToken, "UTF-8")
            return "$targetUrl#wl_at=$encoded"
        }
        return targetUrl
    }

    /**
     * Builds a package-locked deep-link URI to pass Emma's active Supabase session straight into
     * native Wannlabs Android apps (e.g. wannlabs-calendar://sso#...) with zero re-login.
     */
    fun buildNativeAppSsoUri(
        scheme: String,
        accessToken: String,
        refreshToken: String?,
        expiresAtMs: Long,
        user: AuthUser?
    ): String {
        val parts = mutableListOf(
            "access_token=${URLEncoder.encode(accessToken, "UTF-8")}"
        )
        if (!refreshToken.isNullOrBlank()) {
            parts.add("refresh_token=${URLEncoder.encode(refreshToken, "UTF-8")}")
        }
        if (expiresAtMs > 0L) {
            parts.add("expires_at=$expiresAtMs")
        }
        val email = user?.email?.takeIf { it.isNotBlank() }
        if (email != null) {
            parts.add("email=${URLEncoder.encode(email, "UTF-8")}")
        }
        val name = user?.name?.takeIf { it.isNotBlank() }
        if (name != null) {
            parts.add("name=${URLEncoder.encode(name, "UTF-8")}")
        }
        return "$scheme://sso#${parts.joinToString("&")}"
    }

    fun buildSessionJson(
        accessToken: String,
        refreshToken: String?,
        expiresAtMs: Long,
        user: AuthUser?
    ): String {
        val nowSec = System.currentTimeMillis() / 1000L
        val expiresAtSec = if (expiresAtMs > 0L) {
            expiresAtMs / 1000L
        } else {
            nowSec + 3600L
        }
        val expiresIn = (expiresAtSec - nowSec).coerceAtLeast(60L)
        val userMeta = JSONObject().apply {
            val displayName = user?.name?.takeIf { it.isNotBlank() } ?: ""
            if (displayName.isNotBlank()) {
                put("full_name", displayName)
                put("name", displayName)
            }
        }
        val userObj = JSONObject().apply {
            put("id", user?.id ?: "")
            put("email", user?.email ?: "")
            put("user_metadata", userMeta)
        }
        return JSONObject().apply {
            put("access_token", accessToken)
            if (!refreshToken.isNullOrBlank()) put("refresh_token", refreshToken)
            put("token_type", "bearer")
            put("expires_in", expiresIn)
            put("expires_at", expiresAtSec)
            put("user", userObj)
        }.toString()
    }

    /**
     * Builds the lightweight real-origin bootstrap HTML returned from shouldInterceptRequest.
     * Writes the session to localStorage on the genuine HTTPS origin, sets wl_signed_in=1 when
     * requested, then navigates to nextUrl via location.replace + meta-refresh + manual link fallback.
     */
    fun buildBootstrapHtml(
        sessionJson: String,
        targetUrl: String,
        storageKey: String = SESSION_STORAGE_KEY,
        setSignedInCookie: Boolean = true
    ): String {
        val quotedKey = JSONObject.quote(storageKey)
        val quotedSession = JSONObject.quote(sessionJson)
        val quotedTarget = JSONObject.quote(targetUrl)
        val escapedHref = escapeHtmlAttr(targetUrl)
        val cookieLine = if (setSignedInCookie) {
            "document.cookie = '$SIGNED_IN_COOKIE';"
        } else {
            ""
        }
        return """
            <!doctype html>
            <html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
            <meta http-equiv="refresh" content="1;url=$escapedHref">
            <style>body{margin:0;background:#0e0f13;color:#f5f2ee;font:14px/1.5 system-ui,sans-serif;display:grid;place-items:center;height:100vh;text-align:center}a{color:#ff9a4c;font-weight:600;text-decoration:none}</style>
            </head><body>
            <div><div>Signing into Wannlabs&hellip;</div><div style="margin-top:10px;font-size:12px"><a href="$escapedHref">Continue now &rarr;</a></div></div>
            <script>
            (function(){
              try {
                sessionStorage.removeItem('wl-ed-handoff');
                sessionStorage.removeItem('wl-next');
                localStorage.setItem($quotedKey, $quotedSession);
                $cookieLine
              } catch (e) {}
              setTimeout(function(){ window.location.replace($quotedTarget); }, 25);
            })();
            </script>
            </body></html>
        """.trimIndent()
    }

    /**
     * Seeds localStorage safely on first-party Wannlabs origins during normal navigation.
     */
    fun buildOriginSeedJs(sessionJson: String): String {
        val quotedSession = JSONObject.quote(sessionJson)
        return """
            (function(){
              try {
                var host = (location.hostname || '').toLowerCase();
                if (host === 'apps.wannlabs.com' || host.endsWith('.apps.wannlabs.com')) return;
                if (host === 'wannlabs.com' || host === 'www.wannlabs.com') {
                  localStorage.setItem('$SESSION_STORAGE_KEY', $quotedSession);
                  document.cookie = '$SIGNED_IN_COOKIE';
                } else if (host === 'build.wannlabs.com') {
                  localStorage.setItem('$SUPABASE_AUTH_STORAGE_KEY', $quotedSession);
                  document.cookie = '$SIGNED_IN_COOKIE';
                }
              } catch (e) {}
            })();
        """.trimIndent()
    }

    private fun escapeHtmlAttr(value: String): String = buildString(value.length + 16) {
        for (ch in value) {
            when (ch) {
                '&' -> append("&amp;")
                '"' -> append("&quot;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '\'' -> append("&#39;")
                else -> append(ch)
            }
        }
    }
}
