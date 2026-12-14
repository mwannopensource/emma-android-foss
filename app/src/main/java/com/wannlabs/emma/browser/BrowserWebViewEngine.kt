package com.wannlabs.emma.browser

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import androidx.webkit.ProfileStore
import androidx.webkit.ScriptHandler
import androidx.webkit.UserAgentMetadata
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import androidx.webkit.WebViewMediaIntegrityApiStatusConfig
import com.wannlabs.emma.core.SecureBrowserPolicy

/**
 * Applies AndroidX WebKit (`1.14.0`) network-layer and engine-layer privacy hardening to a WebView:
 * - Isolated Chromium profiles (Private Browser vs Ghost Ephemeral vs Default Wannlabs SSO)
 * - Strips `X-Requested-With: com.wannlabs.emma` from external HTTP requests
 * - Overrides real HTTP `Sec-CH-UA*` Client Hints at Chromium's network layer
 * - Disables Ad Attribution Reporting, Play/WebView Media Integrity attestation, PaymentRequest & Prefetch
 * - Installs document-start JavaScript across ALL frames & iframes BEFORE page scripts execute
 */
object BrowserWebViewEngine {

    const val PROFILE_PRIVATE_BROWSER = "olvie_private_browser"
    const val PROFILE_GHOST_EPHEMERAL = "olvie_ghost_ephemeral"

    data class DocumentStartHandles(
        val antiFingerprint: ScriptHandler? = null,
        val consoleHook: ScriptHandler? = null,
        val desktopViewport: ScriptHandler? = null
    ) {
        fun removeAll() {
            runCatching { antiFingerprint?.remove() }
            runCatching { consoleHook?.remove() }
            runCatching { desktopViewport?.remove() }
        }
    }

    /**
     * Must be invoked immediately after `WebView(context)` construction before any `loadUrl`.
     * Returns true if isolated multi-profile assignment succeeded.
     */
    fun assignIsolatedProfile(webView: WebView, isGhost: Boolean): Boolean {
        val target = if (isGhost) PROFILE_GHOST_EPHEMERAL else PROFILE_PRIVATE_BROWSER
        return runCatching {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
                WebViewCompat.setProfile(webView, target)
                true
            } else {
                false
            }
        }.getOrDefault(false)
    }

    fun cookieManagerFor(webView: WebView): CookieManager =
        runCatching {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
                WebViewCompat.getProfile(webView).cookieManager
            } else {
                CookieManager.getInstance()
            }
        }.getOrElse { CookieManager.getInstance() }

    /**
     * Configures baseline WebSettings + WebKit privacy hardening flags for an Olvie Browser WebView.
     */
    @SuppressLint("SetJavaScriptEnabled")
    fun applyBaseSettings(webView: WebView) {
        val s = webView.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        @Suppress("DEPRECATION")
        s.databaseEnabled = true
        s.allowFileAccess = false
        s.allowContentAccess = true
        s.mediaPlaybackRequiresUserGesture = false
        s.javaScriptCanOpenWindowsAutomatically = true
        s.setSupportMultipleWindows(true)
        s.loadWithOverviewMode = true
        s.useWideViewPort = true
        s.setSupportZoom(true)
        s.builtInZoomControls = true
        s.displayZoomControls = false
        @Suppress("DEPRECATION")
        s.saveFormData = false

        // Disable Chrome Ad Attribution, Play/WebView Media Integrity, PaymentRequest, and Speculative Prefetch
        runCatching {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.ATTRIBUTION_REGISTRATION_BEHAVIOR)) {
                WebSettingsCompat.setAttributionRegistrationBehavior(
                    s,
                    WebSettingsCompat.ATTRIBUTION_BEHAVIOR_DISABLED
                )
            }
        }
        runCatching {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.WEBVIEW_MEDIA_INTEGRITY_API_STATUS)) {
                val cfg = WebViewMediaIntegrityApiStatusConfig.Builder(
                    WebViewMediaIntegrityApiStatusConfig.WEBVIEW_MEDIA_INTEGRITY_API_DISABLED
                ).build()
                WebSettingsCompat.setWebViewMediaIntegrityApiStatus(s, cfg)
            }
        }
        runCatching {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.PAYMENT_REQUEST)) {
                WebSettingsCompat.setPaymentRequestEnabled(s, false)
                WebSettingsCompat.setHasEnrolledInstrumentEnabled(s, false)
            }
        }
        runCatching {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.SPECULATIVE_LOADING)) {
                WebSettingsCompat.setSpeculativeLoadingStatus(
                    s,
                    WebSettingsCompat.SPECULATIVE_LOADING_DISABLED
                )
            }
        }
        runCatching {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) {
                // Completely strip X-Requested-With: com.wannlabs.emma on all origins
                WebSettingsCompat.setRequestedWithHeaderOriginAllowList(s, emptySet())
            }
        }
    }

    /**
     * Applies per-navigation privacy, UA, HTTP Sec-CH-UA Client Hints, cookie, zoom, and JS rules.
     */
    @SuppressLint("SetJavaScriptEnabled")
    fun applyUrlPolicy(
        webView: WebView,
        targetUrl: String,
        defaultUserAgent: String?,
        config: BrowserSettingsConfig,
        trustedDomains: List<String>,
        desktopMode: Boolean,
        zoomPercent: Int,
        shieldPausedForTab: Boolean,
        isGhost: Boolean
    ) {
        val s = webView.settings
        val cm = cookieManagerFor(webView)
        cm.setAcceptCookie(true)
        s.textZoom = zoomPercent.coerceIn(50, 250)

        val trusted = SecureBrowserPolicy.isTrustedFirstPartyUrl(targetUrl, trustedDomains)
        val shieldActive = !trusted && config.shieldEnabled && !shieldPausedForTab

        if (trusted) {
            s.javaScriptEnabled = true
            cm.setAcceptThirdPartyCookies(webView, true)
            defaultUserAgent?.let { s.userAgentString = it }
            s.cacheMode = WebSettings.LOAD_DEFAULT
            s.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            applyClientHintsMetadata(s, profile = null, desktopMode = desktopMode, trusted = true)
        } else if (shieldActive) {
            s.javaScriptEnabled = !config.blockJavaScriptOnUntrusted
            cm.setAcceptThirdPartyCookies(webView, !config.blockThirdPartyCookies)
            if (config.antiFingerprinting) {
                s.userAgentString = SecureBrowserPolicy.resolveEffectiveUserAgent(
                    profile = config.fingerprintProfile,
                    desktopMode = desktopMode
                )
                applyClientHintsMetadata(
                    s,
                    profile = config.fingerprintProfile,
                    desktopMode = desktopMode,
                    trusted = false
                )
            } else if (desktopMode) {
                s.userAgentString = SecureBrowserPolicy.STEALTH_DESKTOP_UA
                applyClientHintsMetadata(s, profile = FingerprintProfile.STEALTH, desktopMode = true, trusted = false)
            } else {
                defaultUserAgent?.let { s.userAgentString = it }
            }
            s.cacheMode = if (isGhost) WebSettings.LOAD_NO_CACHE else WebSettings.LOAD_DEFAULT
            s.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            s.setGeolocationEnabled(false)
        } else {
            // Shield paused on external site
            s.javaScriptEnabled = true
            cm.setAcceptThirdPartyCookies(webView, !config.blockThirdPartyCookies)
            s.userAgentString = if (desktopMode) {
                SecureBrowserPolicy.STEALTH_DESKTOP_UA
            } else {
                defaultUserAgent ?: SecureBrowserPolicy.GENERIC_MOBILE_CHROME_UA
            }
            s.cacheMode = if (isGhost) WebSettings.LOAD_NO_CACHE else WebSettings.LOAD_DEFAULT
            s.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            s.setGeolocationEnabled(false)
        }

        // Always keep X-Requested-With stripped on external sites
        runCatching {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) {
                WebSettingsCompat.setRequestedWithHeaderOriginAllowList(s, emptySet())
            }
        }
    }

    private fun applyClientHintsMetadata(
        settings: WebSettings,
        profile: FingerprintProfile?,
        desktopMode: Boolean,
        trusted: Boolean
    ) {
        runCatching {
            if (!WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA)) return
            if (trusted || profile == null) {
                // Reset to empty default builder only if needed; avoid exposing model on external sites
                return
            }
            val meta = when {
                profile == FingerprintProfile.STRICT_MINIMAL -> {
                    UserAgentMetadata.Builder()
                        .setBrandVersionList(emptyList())
                        .setPlatform("")
                        .setPlatformVersion("")
                        .setArchitecture("")
                        .setModel("")
                        .setMobile(false)
                        .setFullVersion("")
                        .setBitness(UserAgentMetadata.BITNESS_DEFAULT)
                        .setWow64(false)
                        .build()
                }
                desktopMode || profile == FingerprintProfile.STEALTH -> {
                    val brands = listOf(
                        UserAgentMetadata.BrandVersion.Builder()
                            .setBrand("Chromium")
                            .setMajorVersion("131")
                            .setFullVersion("131.0.0.0")
                            .build(),
                        UserAgentMetadata.BrandVersion.Builder()
                            .setBrand("Not_A Brand")
                            .setMajorVersion("24")
                            .setFullVersion("24.0.0.0")
                            .build()
                    )
                    UserAgentMetadata.Builder()
                        .setBrandVersionList(brands)
                        .setPlatform("Windows")
                        .setPlatformVersion("10.0.0")
                        .setArchitecture("x86")
                        .setModel("")
                        .setMobile(false)
                        .setFullVersion("131.0.0.0")
                        .setBitness(64)
                        .setWow64(false)
                        .build()
                }
                else -> {
                    val brands = listOf(
                        UserAgentMetadata.BrandVersion.Builder()
                            .setBrand("Chromium")
                            .setMajorVersion("131")
                            .setFullVersion("131.0.0.0")
                            .build(),
                        UserAgentMetadata.BrandVersion.Builder()
                            .setBrand("Not_A Brand")
                            .setMajorVersion("24")
                            .setFullVersion("24.0.0.0")
                            .build()
                    )
                    UserAgentMetadata.Builder()
                        .setBrandVersionList(brands)
                        .setPlatform("Android")
                        .setPlatformVersion("10.0.0")
                        .setArchitecture("")
                        .setModel("")
                        .setMobile(true)
                        .setFullVersion("131.0.0.0")
                        .setBitness(UserAgentMetadata.BITNESS_DEFAULT)
                        .setWow64(false)
                        .build()
                }
            }
            WebSettingsCompat.setUserAgentMetadata(settings, meta)
        }
    }

    /**
     * Installs document-start JavaScript across all origins/frames BEFORE any page script runs.
     * Safely replaces any previous handles so rotating identity or toggling settings takes effect cleanly.
     */
    fun installDocumentStartScripts(
        webView: WebView,
        previous: DocumentStartHandles?,
        seed: Int,
        config: BrowserSettingsConfig,
        trustedDomains: List<String>,
        desktopMode: Boolean,
        shieldPausedForTab: Boolean,
        installConsoleHook: Boolean = true
    ): DocumentStartHandles {
        previous?.removeAll()
        if (!runCatching { WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT) }.getOrDefault(false)) {
            return DocumentStartHandles()
        }
        val origins = setOf("*")
        val shieldHandle = if (config.shieldEnabled && !shieldPausedForTab && (config.antiFingerprinting || config.blockWebRtcLeaks)) {
            val shieldJs = SecureBrowserPolicy.buildAntiFingerprintJs(
                seed = seed,
                profile = config.fingerprintProfile,
                desktopMode = desktopMode,
                antiFingerprinting = config.antiFingerprinting,
                blockWebRtcLeaks = config.blockWebRtcLeaks,
                spoofTimezoneUtc = config.spoofTimezoneUtc,
                trustedDomains = trustedDomains
            )
            runCatching { WebViewCompat.addDocumentStartJavaScript(webView, shieldJs, origins) }.getOrNull()
        } else {
            null
        }
        val consoleHandle = if (installConsoleHook) {
            runCatching {
                WebViewCompat.addDocumentStartJavaScript(webView, BrowserPageScripts.buildConsoleHookJs(), origins)
            }.getOrNull()
        } else {
            null
        }
        val desktopHandle = if (desktopMode) {
            runCatching {
                WebViewCompat.addDocumentStartJavaScript(webView, BrowserPageScripts.buildDesktopViewportJs(true), origins)
            }.getOrNull()
        } else {
            null
        }
        return DocumentStartHandles(
            antiFingerprint = shieldHandle,
            consoleHook = consoleHandle,
            desktopViewport = desktopHandle
        )
    }

    /**
     * Wipes cookies, WebStorage, and cache for an isolated profile (or the given WebView)
     * without logging out Wannlabs standalone apps running in the Default profile.
     */
    fun burnProfileData(webView: WebView?, profileName: String) {
        runCatching {
            webView?.clearCache(true)
            webView?.clearFormData()
        }
        val wipedMulti = runCatching {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
                val profile = ProfileStore.getInstance().getProfile(profileName)
                if (profile != null) {
                    profile.cookieManager.removeAllCookies(null)
                    profile.cookieManager.flush()
                    profile.webStorage.deleteAllData()
                    profile.geolocationPermissions.clearAll()
                    return@runCatching true
                }
            }
            false
        }.getOrDefault(false)

        if (!wipedMulti && webView != null) {
            runCatching {
                webView.clearCache(true)
                WebStorage.getInstance().deleteAllData()
            }
        }
    }
}
