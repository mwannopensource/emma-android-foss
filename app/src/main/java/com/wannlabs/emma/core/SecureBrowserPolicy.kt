package com.wannlabs.emma.core

import com.wannlabs.emma.browser.FingerprintProfile
import java.net.URI
import java.net.URLEncoder
import kotlin.math.abs

/**
 * Pure trust-boundary, tracker-blocking, URL-sanitization, and anti-fingerprinting policy
 * for Olvie Android's Private Browser.
 *
 * - First-party Wannlabs apps (and user-approved trusted domains) bypass anti-fingerprinting and keep SSO.
 * - External third-party sites automatically run with:
 *   - Stripped X-Requested-With header & spoofed HTTP Sec-CH-UA Client Hints (via AndroidX WebKit)
 *   - Uniform Stealth identity hiding device type (Android/mobile/phone model/touch/sensors) & real browser (WebView/Olvie)
 *   - Document-start anti-fingerprinting across all frames & iframes (Navigator, Screen, DPR, matchMedia,
 *     WebGL, Canvas clone-noise, Audio/Analyser, Sensors, MediaDevices, SpeechVoices, Timezone UTC,
 *     Performance timer coarsening, WebRTC IP-leak relay/blocking)
 *   - Tracker/fingerprinter domain & script path blocking, tracking query parameter stripping, & HTTPS upgrade.
 */
object SecureBrowserPolicy {

    val DEFAULT_TRUSTED_DOMAINS: List<String> = listOf(
        "wannlabs.com",
        "getopensign.com",
        "localhost",
        "127.0.0.1"
    )

    /** Uniform desktop crowd-blend UA — hides Android, mobile device type, phone model, WebView `; wv`, and Olvie. */
    const val STEALTH_DESKTOP_UA: String =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    /** Standard generic Android Chrome UA — hides WebView `; wv)` token and phone hardware model. */
    const val GENERIC_MOBILE_CHROME_UA: String =
        "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    /** Bare minimal UA — reveals zero OS, zero device type, and zero browser brand/version tokens. */
    const val STRICT_MINIMAL_UA: String = "Mozilla/5.0"

    val TRACKER_DOMAINS: List<String> = listOf(
        "google-analytics.com",
        "ssl.google-analytics.com",
        "googletagmanager.com",
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "pagead2.googlesyndication.com",
        "adservice.google.com",
        "fundingchoicesmessages.google.com",
        "connect.facebook.net",
        "pixel.facebook.com",
        "an.facebook.com",
        "analytics.tiktok.com",
        "business-api.tiktok.com",
        "sc-static.net",
        "tr.snapchat.com",
        "static.hotjar.com",
        "script.hotjar.com",
        "vars.hotjar.com",
        "fullstory.com",
        "rs.fullstory.com",
        "edge.fullstory.com",
        "api.mixpanel.com",
        "cdn.mxpnl.com",
        "cdn.segment.com",
        "api.segment.io",
        "api.amplitude.com",
        "cdn.amplitude.com",
        "fpjs.io",
        "fpcdn.io",
        "api.fpjs.io",
        "openfpcdn.io",
        "fpnpmcdn.net",
        "fptls.com",
        "static.criteo.net",
        "bidder.criteo.com",
        "gum.criteo.com",
        "cdn.taboola.com",
        "trc.taboola.com",
        "widgets.outbrain.com",
        "log.outbrain.com",
        "sb.scorecardresearch.com",
        "pixel.quantserve.com",
        "clarity.ms",
        "c.clarity.ms",
        "bat.bing.com",
        "px.ads.linkedin.com",
        "snap.licdn.com",
        "analytics.twitter.com",
        "static.ads-twitter.com",
        "t.co",
        "mc.yandex.ru",
        "heapanalytics.com",
        "cdn.heapanalytics.com",
        "mouseflow.com",
        "crazyegg.com",
        "luckyorange.com",
        "logrocket.io",
        "cdn.lr-ingest.io",
        "newrelic.com",
        "bam.nr-data.net",
        "js-agent.newrelic.com",
        "browser-intake-datadoghq.com",
        "rum.browser-intake-datadoghq.com",
        "cdn.cookielaw.org",
        "geolocation.onetrust.com",
        "adnxs.com",
        "ib.adnxs.com",
        "rubiconproject.com",
        "pubmatic.com",
        "openx.net",
        "casalemedia.com",
        "amazon-adsystem.com",
        "c.amazon-adsystem.com",
        "ads-api.twitter.com",
        "events.reddit.com",
        "alb.reddit.com",
        "ct.pinterest.com",
        "s.pinimg.com",
        "branch.io",
        "app.link",
        "adjust.com",
        "appsflyer.com",
        "onesignal.com",
        "cdn.onesignal.com",
        "bugsnag.com",
        "sentry-cdn.com",
        "intercom.io",
        "widget.intercom.io",
        "cdn.pendo.io",
        "data.pendo.io",
        "posthog.com",
        "us.i.posthog.com",
        "eu.i.posthog.com",
        "plausible.io",
        "demdex.net",
        "omtrdc.net",
        "2o7.net",
        "krxd.net",
        "bluekai.com",
        "bkrtx.com",
        "exelator.com",
        "rlcdn.com",
        "tapad.com",
        "adsrvr.org",
        "matomo.cloud",
        "chartbeat.com",
        "static.chartbeat.com",
        "kissmetrics.com",
        "optimizely.com",
        "cdn.optimizely.com"
    )

    private val TRACKER_PATH_PATTERNS: List<String> = listOf(
        "/fingerprint",
        "/fp.min.js",
        "/fpjs",
        "/fbevents.js",
        "/gtm.js",
        "/gtag/js",
        "/analytics.js",
        "/clarity.js",
        "/hotjar-",
        "/fullstory",
        "/mixpanel",
        "/amplitude",
        "/segment.min.js",
        "/g/collect",
        "/j/collect"
    )

    val TRACKING_QUERY_PARAMS: Set<String> = setOf(
        "utm_source", "utm_medium", "utm_campaign", "utm_term", "utm_content",
        "utm_id", "utm_source_platform", "utm_creative_format", "utm_marketing_tactic",
        "fbclid", "gclid", "gbraid", "wbraid", "dclid", "msclkid",
        "ttclid", "twclid", "yclid", "igshid", "mc_cid", "mc_eid",
        "mkt_tok", "_hsenc", "_hsmi", "hsctatracking", "ref_src",
        "ref_url", "si", "oly_anon_id", "oly_enc_id", "vero_id",
        "wickedid", "s_cid", "rb_clickid", "irclickid"
    )

    private val DOMAIN_RE = Regex("^(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]{2,63}$|^localhost$", RegexOption.IGNORE_CASE)
    private val UNSAFE_SCHEME_RE = Regex("^(javascript|data|file|content|vbscript|about):", RegexOption.IGNORE_CASE)
    private val PRIVATE_HOST_RE = Regex(
        "^(localhost|127\\.\\d+\\.\\d+\\.\\d+|10\\.\\d+\\.\\d+\\.\\d+|192\\.168\\.\\d+\\.\\d+|172\\.(1[6-9]|2\\d|3[0-1])\\.\\d+\\.\\d+|\\[::1\\]|.+\\.local)$",
        RegexOption.IGNORE_CASE
    )

    fun resolveEffectiveUserAgent(
        profile: FingerprintProfile = FingerprintProfile.STEALTH,
        desktopMode: Boolean = false
    ): String {
        if (profile == FingerprintProfile.STRICT_MINIMAL) return STRICT_MINIMAL_UA
        if (desktopMode || profile == FingerprintProfile.STEALTH) return STEALTH_DESKTOP_UA
        return GENERIC_MOBILE_CHROME_UA
    }

    fun sanitizeTrustedDomain(raw: String): String? {
        var candidate = raw.trim().lowercase()
        if (candidate.isEmpty() || UNSAFE_SCHEME_RE.containsMatchIn(candidate)) return null
        if (candidate.startsWith("http://") || candidate.startsWith("https://")) {
            val fromUri = runCatching { URI(candidate).host?.lowercase() }.getOrNull()
            candidate = if (!fromUri.isNullOrBlank()) {
                fromUri
            } else {
                candidate.removePrefix("https://").removePrefix("http://")
            }
        }
        candidate = candidate.removePrefix("*.").trim('.').substringBefore('/').substringBefore(':')
        if (candidate.isEmpty() || candidate.length > 253) return null
        return if (DOMAIN_RE.matches(candidate)) candidate else null
    }

    private fun hostMatches(hostname: String, domain: String): Boolean {
        val h = hostname.lowercase().trimEnd('.')
        val d = domain.lowercase().removePrefix("*.").trim('.')
        if (h.isEmpty() || d.isEmpty()) return false
        return h == d || h.endsWith(".$d")
    }

    fun isTrustedFirstPartyUrl(
        rawUrl: String?,
        extraTrustedDomains: List<String> = emptyList()
    ): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase() ?: return false
        if (scheme != "https" && scheme != "http") return false
        val host = uri.host?.lowercase() ?: return false
        // Never treat user-published *.apps.wannlabs.com sites as first-party Wannlabs platform apps
        if (host == "apps.wannlabs.com" || host.endsWith(".apps.wannlabs.com")) return false
        if (DEFAULT_TRUSTED_DOMAINS.any { hostMatches(host, it) }) return true
        return extraTrustedDomains.any { hostMatches(host, it) }
    }

    fun isTrackerUrl(rawUrl: String?, pageUrl: String?, extraTrustedDomains: List<String> = emptyList()): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        if (isTrustedFirstPartyUrl(rawUrl, extraTrustedDomains) || isTrustedFirstPartyUrl(pageUrl, extraTrustedDomains)) {
            return false
        }
        val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return false
        val host = uri.host?.lowercase().orEmpty()
        if (host.isEmpty()) return false
        if (TRACKER_DOMAINS.any { hostMatches(host, it) }) return true
        val path = uri.rawPath?.lowercase().orEmpty()
        if (path.isNotEmpty() && TRACKER_PATH_PATTERNS.any { path.contains(it) }) {
            // Only block path-matched scripts when third-party OR explicit fingerprinting script
            val pageHost = runCatching { URI(pageUrl?.trim().orEmpty()).host?.lowercase().orEmpty() }.getOrDefault("")
            val isExplicitFp = path.contains("/fingerprint") || path.contains("/fp.min.js") || path.contains("/fpjs")
            if (isExplicitFp || (pageHost.isNotEmpty() && !sameSite(host, pageHost))) {
                return true
            }
        }
        return false
    }

    private fun sameSite(hostA: String, hostB: String): Boolean {
        val a = hostA.lowercase().trimEnd('.')
        val b = hostB.lowercase().trimEnd('.')
        if (a == b) return true
        val rootA = a.split('.').takeLast(2).joinToString(".")
        val rootB = b.split('.').takeLast(2).joinToString(".")
        return rootA.isNotEmpty() && rootA == rootB
    }

    /**
     * Strips known cross-site tracking query parameters (`utm_*`, `fbclid`, `gclid`, etc.)
     * while preserving functional query parameters and fragments.
     */
    fun stripTrackingParams(rawUrl: String): String {
        val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return rawUrl
        val rawQuery = uri.rawQuery ?: return rawUrl
        if (rawQuery.isBlank()) return rawUrl
        val parts = rawQuery.split('&').filter { it.isNotEmpty() }
        val kept = parts.filterNot { part ->
            val key = part.substringBefore('=').lowercase()
            key in TRACKING_QUERY_PARAMS || key.startsWith("utm_")
        }
        if (kept.size == parts.size) return rawUrl
        val prefix = rawUrl.substringBefore('?')
        val frag = uri.rawFragment?.let { "#$it" }.orEmpty()
        return if (kept.isEmpty()) {
            "$prefix$frag"
        } else {
            "$prefix?${kept.joinToString("&")}$frag"
        }
    }

    /**
     * Upgrades external `http://` URLs to `https://`, skipping localhost and private LAN hosts.
     */
    fun upgradeToHttpsIfSafe(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (!trimmed.startsWith("http://", ignoreCase = true)) return trimmed
        val host = runCatching { URI(trimmed).host?.lowercase().orEmpty() }.getOrDefault("")
        if (host.isEmpty() || PRIVATE_HOST_RE.matches(host)) return trimmed
        return "https://" + trimmed.substring(7)
    }

    fun normalizeBrowserInputUrl(
        rawInput: String,
        searchEngine: WebSearchEngine = WebSearchEngine.DUCKDUCKGO
    ): String? {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return null
        if (UNSAFE_SCHEME_RE.containsMatchIn(trimmed)) return null

        val looksLikeDomain = trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true) ||
            (!trimmed.any { it.isWhitespace() } && (trimmed.contains('.') || trimmed.startsWith("localhost", ignoreCase = true)))

        if (!looksLikeDomain) {
            val encoded = URLEncoder.encode(trimmed, "UTF-8")
            return searchEngine.searchUrlTemplate.replace("%s", encoded)
        }

        val withScheme = if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
            trimmed
        } else if (trimmed.startsWith("localhost", true) || PRIVATE_HOST_RE.matches(trimmed.substringBefore('/').substringBefore(':'))) {
            "http://$trimmed"
        } else {
            "https://$trimmed"
        }
        val uri = runCatching { URI(withScheme) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "https" && scheme != "http") return null
        if (uri.host.isNullOrBlank()) return null
        return uri.toASCIIString()
    }

    fun isSafeNavigationUrl(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        val scheme = runCatching { URI(rawUrl.trim()).scheme?.lowercase() }.getOrNull() ?: return false
        return scheme == "https" || scheme == "http"
    }

    fun redactSensitiveUrlFragment(rawUrl: String): String {
        val idx = rawUrl.indexOf("#wl_at=")
        return if (idx >= 0) rawUrl.substring(0, idx) else rawUrl
    }

    fun privacyHeaders(
        profile: FingerprintProfile = FingerprintProfile.STEALTH,
        desktopMode: Boolean = false
    ): Map<String, String> {
        val base = linkedMapOf(
            "DNT" to "1",
            "Sec-GPC" to "1",
            "Accept-Language" to "en-US,en;q=0.9"
        )
        when {
            profile == FingerprintProfile.STRICT_MINIMAL -> {
                base["Sec-CH-UA"] = ""
                base["Sec-CH-UA-Mobile"] = "?0"
                base["Sec-CH-UA-Platform"] = "\"\""
            }
            desktopMode || profile == FingerprintProfile.STEALTH -> {
                base["Sec-CH-UA"] = "\"Chromium\";v=\"131\", \"Not_A Brand\";v=\"24\""
                base["Sec-CH-UA-Mobile"] = "?0"
                base["Sec-CH-UA-Platform"] = "\"Windows\""
            }
            else -> {
                base["Sec-CH-UA"] = "\"Chromium\";v=\"131\", \"Not_A Brand\";v=\"24\""
                base["Sec-CH-UA-Mobile"] = "?1"
                base["Sec-CH-UA-Platform"] = "\"Android\""
            }
        }
        return base
    }

    /**
     * Backward-compatible overload preserving existing callers/tests.
     */
    fun buildAntiFingerprintJs(
        seed: Int,
        antiFingerprinting: Boolean = true,
        blockWebRtcLeaks: Boolean = true
    ): String = buildAntiFingerprintJs(
        seed = seed,
        profile = FingerprintProfile.STEALTH,
        desktopMode = false,
        antiFingerprinting = antiFingerprinting,
        blockWebRtcLeaks = blockWebRtcLeaks,
        spoofTimezoneUtc = true,
        trustedDomains = emptyList()
    )

    /**
     * Builds the document-start anti-fingerprinting shield injected across all frames & iframes
     * BEFORE page scripts execute. Trusted first-party Wannlabs & user-approved domains are
     * automatically bypassed in-script while `about:blank` / sandboxed fingerprinter iframes
     * remain fully shielded.
     */
    fun buildAntiFingerprintJs(
        seed: Int,
        profile: FingerprintProfile = FingerprintProfile.STEALTH,
        desktopMode: Boolean = false,
        antiFingerprinting: Boolean = true,
        blockWebRtcLeaks: Boolean = true,
        spoofTimezoneUtc: Boolean = true,
        trustedDomains: List<String> = emptyList()
    ): String {
        val safeSeed = (abs(seed) % 9973) + 17
        val effectiveUa = resolveEffectiveUserAgent(profile, desktopMode)
        val isMinimal = profile == FingerprintProfile.STRICT_MINIMAL
        val isDesktopMask = isMinimal || desktopMode || profile == FingerprintProfile.STEALTH

        val platformStr = when {
            isMinimal -> ""
            isDesktopMask -> "Win32"
            else -> "Linux armv8l"
        }
        val appVersionStr = effectiveUa.removePrefix("Mozilla/")
        val uaDataPlatform = when {
            isMinimal -> ""
            isDesktopMask -> "Windows"
            else -> "Android"
        }
        val uaDataMobile = !isDesktopMask
        val maxTouchPoints = if (isDesktopMask) 0 else 1
        val screenW = if (isDesktopMask) 1920 else 390
        val screenH = if (isDesktopMask) 1080 else 844
        val availH = if (isDesktopMask) 1040 else 844
        val dpr = if (isDesktopMask) 1 else 2

        val allTrusted = (DEFAULT_TRUSTED_DOMAINS + trustedDomains)
            .mapNotNull { sanitizeTrustedDomain(it) }
            .distinct()
        val trustedArrayJs = allTrusted.joinToString(",") { "'${escapeJs(it)}'" }

        val uaDataJs = if (isMinimal) {
            "ro(Navigator.prototype, 'userAgentData', undefined); ro(navigator, 'userAgentData', undefined);"
        } else {
            val arch = if (isDesktopMask) "x86" else ""
            val bitness = if (isDesktopMask) "64" else ""
            """
            var fakeUaData = Object.freeze({
              brands: Object.freeze([{brand:'Chromium',version:'131'},{brand:'Not_A Brand',version:'24'}]),
              mobile: $uaDataMobile,
              platform: '$uaDataPlatform',
              toJSON: function(){ return { brands: this.brands, mobile: this.mobile, platform: this.platform }; },
              getHighEntropyValues: function(hints){
                return Promise.resolve({
                  architecture: '$arch',
                  bitness: '$bitness',
                  brands: [{brand:'Chromium',version:'131'},{brand:'Not_A Brand',version:'24'}],
                  fullVersionList: [{brand:'Chromium',version:'131.0.0.0'},{brand:'Not_A Brand',version:'24.0.0.0'}],
                  mobile: $uaDataMobile,
                  model: '',
                  platform: '$uaDataPlatform',
                  platformVersion: '10.0.0',
                  uaFullVersion: '131.0.0.0',
                  wow64: false
                });
              }
            });
            ro(Navigator.prototype, 'userAgentData', fakeUaData);
            ro(navigator, 'userAgentData', fakeUaData);
            """.trimIndent()
        }

        val desktopExtrasJs = if (isDesktopMask) {
            """
            try {
              var fakeOrient = Object.freeze({
                type: 'landscape-primary',
                angle: 0,
                onchange: null,
                lock: function(){ return Promise.resolve(); },
                unlock: function(){},
                addEventListener: function(){},
                removeEventListener: function(){},
                dispatchEvent: function(){ return false; }
              });
              ro(Screen.prototype, 'orientation', fakeOrient);
              ro(screen, 'orientation', fakeOrient);
            } catch(e){}
            if (typeof window.matchMedia === 'function') {
              var origMM = window.matchMedia;
              window.matchMedia = function(q){
                var res = origMM.call(window, q);
                try {
                  var ql = String(q || '').toLowerCase();
                  var override = null;
                  if (/(?:any-)?pointer\s*:\s*coarse/.test(ql) || /(?:any-)?hover\s*:\s*none/.test(ql) || /color-gamut\s*:\s*p3/.test(ql) || /dynamic-range\s*:\s*high/.test(ql)) {
                    override = false;
                  } else if (/(?:any-)?pointer\s*:\s*fine/.test(ql) || /(?:any-)?hover\s*:\s*hover/.test(ql)) {
                    override = true;
                  }
                  if (override !== null) {
                    return {
                      matches: override,
                      media: q,
                      onchange: null,
                      addListener: function(){},
                      removeListener: function(){},
                      addEventListener: function(){},
                      removeEventListener: function(){},
                      dispatchEvent: function(){ return false; }
                    };
                  }
                } catch(e){}
                return res;
              };
            }
            var sensorNames = ['DeviceOrientationEvent','DeviceMotionEvent','Accelerometer','Gyroscope','Magnetometer','LinearAccelerationSensor','GravitySensor','AbsoluteOrientationSensor','RelativeOrientationSensor','AmbientLightSensor'];
            for (var si = 0; si < sensorNames.length; si++) {
              try { ro(window, sensorNames[si], undefined); } catch(e){}
            }
            """.trimIndent()
        } else {
            ""
        }

        val tzJs = if (spoofTimezoneUtc) {
            """
            try {
              Date.prototype.getTimezoneOffset = function(){ return 0; };
              if (typeof Intl !== 'undefined' && Intl.DateTimeFormat && Intl.DateTimeFormat.prototype.resolvedOptions) {
                var origResolved = Intl.DateTimeFormat.prototype.resolvedOptions;
                Intl.DateTimeFormat.prototype.resolvedOptions = function(){
                  var o = origResolved.apply(this, arguments);
                  try { o.timeZone = 'UTC'; o.locale = 'en-US'; } catch(e){}
                  return o;
                };
              }
            } catch(e){}
            """.trimIndent()
        } else {
            ""
        }

        val webRtcJs = if (blockWebRtcLeaks) {
            if (isMinimal) {
                """
                try {
                  var blockedRtc = function(){ throw new DOMException('WebRTC disabled by privacy shield', 'SecurityError'); };
                  ro(window, 'RTCPeerConnection', blockedRtc);
                  ro(window, 'webkitRTCPeerConnection', blockedRtc);
                  ro(window, 'mozRTCPeerConnection', blockedRtc);
                } catch(e){}
                """.trimIndent()
            } else {
                """
                var wrapRtc = function(name){
                  var OrigRTC = window[name];
                  if (typeof OrigRTC !== 'function') return;
                  var SafeRTC = function(cfg, c){
                    var safeCfg = cfg ? Object.assign({}, cfg, { iceTransportPolicy: 'relay' }) : { iceTransportPolicy: 'relay' };
                    var pc = new OrigRTC(safeCfg, c);
                    try {
                      var origAdd = pc.addEventListener.bind(pc);
                      pc.addEventListener = function(type, listener, opts){
                        if (type === 'icecandidate' && typeof listener === 'function') {
                          return origAdd(type, function(ev){
                            var cand = ev && ev.candidate && ev.candidate.candidate ? String(ev.candidate.candidate) : '';
                            if (cand && (cand.indexOf('typ host') >= 0 || cand.indexOf('.local') >= 0)) return;
                            return listener.call(this, ev);
                          }, opts);
                        }
                        return origAdd(type, listener, opts);
                      };
                    } catch(e){}
                    return pc;
                  };
                  SafeRTC.prototype = OrigRTC.prototype;
                  try { window[name] = SafeRTC; } catch(e){}
                };
                wrapRtc('RTCPeerConnection');
                wrapRtc('webkitRTCPeerConnection');
                """.trimIndent()
            }
        } else {
            ""
        }

        val shieldSignature = "${safeSeed}_${profile.name}_${if (desktopMode) 1 else 0}_${if (spoofTimezoneUtc) 1 else 0}"
        return """
            (function(){
              try {
                var TRUSTED = [$trustedArrayJs];
                var host = (typeof location !== 'undefined' && location.hostname) ? String(location.hostname).toLowerCase().replace(/\.$/, '') : '';
                var isApps = (host === 'apps.wannlabs.com' || host.slice(-18) === '.apps.wannlabs.com');
                if (host && !isApps) {
                  for (var ti = 0; ti < TRUSTED.length; ti++) {
                    var td = TRUSTED[ti];
                    if (host === td || host.slice(-(td.length + 1)) === '.' + td) return;
                  }
                }
                if (window.__wlSecureShieldSig === '$shieldSignature') return;
                window.__wlSecureShieldSig = '$shieldSignature';
                window.__wlSecureShieldSeed = $safeSeed;
                var SEED = $safeSeed;
                var ro = function(o, k, v){
                  try { Object.defineProperty(o, k, { get: function(){ return v; }, configurable: true }); } catch(e){}
                };
                if (${if (antiFingerprinting) "true" else "false"}) {
                  var navTargets = [typeof Navigator !== 'undefined' ? Navigator.prototype : null, navigator];
                  for (var ni = 0; ni < navTargets.length; ni++) {
                    var nt = navTargets[ni];
                    if (!nt) continue;
                    ro(nt, 'userAgent', '${escapeJs(effectiveUa)}');
                    ro(nt, 'appVersion', '${escapeJs(appVersionStr)}');
                    ro(nt, 'platform', '${escapeJs(platformStr)}');
                    ro(nt, 'vendor', '');
                    ro(nt, 'appName', 'Netscape');
                    ro(nt, 'appCodeName', 'Mozilla');
                    ro(nt, 'productSub', '20030107');
                    ro(nt, 'oscpu', undefined);
                    ro(nt, 'buildID', undefined);
                    ro(nt, 'hardwareConcurrency', 4);
                    ro(nt, 'deviceMemory', 8);
                    ro(nt, 'maxTouchPoints', $maxTouchPoints);
                    ro(nt, 'webdriver', false);
                    ro(nt, 'doNotTrack', '1');
                    ro(nt, 'globalPrivacyControl', true);
                    ro(nt, 'pdfViewerEnabled', false);
                    ro(nt, 'plugins', Object.freeze([]));
                    ro(nt, 'mimeTypes', Object.freeze([]));
                    ro(nt, 'language', 'en-US');
                    ro(nt, 'languages', Object.freeze(['en-US', 'en']));
                    ro(nt, 'getBattery', undefined);
                    ro(nt, 'connection', undefined);
                    ro(nt, 'mozConnection', undefined);
                    ro(nt, 'webkitConnection', undefined);
                    ro(nt, 'vibrate', undefined);
                    ro(nt, 'bluetooth', undefined);
                    ro(nt, 'usb', undefined);
                    ro(nt, 'hid', undefined);
                    ro(nt, 'serial', undefined);
                    ro(nt, 'nfc', undefined);
                    ro(nt, 'xr', undefined);
                    ro(nt, 'keyboard', undefined);
                    ro(nt, 'devicePosture', undefined);
                    ro(nt, 'getInstalledRelatedApps', undefined);
                  }
                  ro(window, 'chrome', undefined);
                  $uaDataJs
                  if (navigator.mediaDevices && typeof navigator.mediaDevices.enumerateDevices === 'function') {
                    try { navigator.mediaDevices.enumerateDevices = function(){ return Promise.resolve([]); }; } catch(e){}
                  }
                  if (typeof window.speechSynthesis !== 'undefined' && typeof window.speechSynthesis.getVoices === 'function') {
                    try { window.speechSynthesis.getVoices = function(){ return []; }; } catch(e){}
                  }
                  if (navigator.storage && typeof navigator.storage.estimate === 'function') {
                    try { navigator.storage.estimate = function(){ return Promise.resolve({ quota: 2147483648, usage: 0 }); }; } catch(e){}
                  }
                  var scrTargets = [typeof Screen !== 'undefined' ? Screen.prototype : null, screen];
                  for (var sci = 0; sci < scrTargets.length; sci++) {
                    var st = scrTargets[sci];
                    if (!st) continue;
                    ro(st, 'width', $screenW);
                    ro(st, 'height', $screenH);
                    ro(st, 'availWidth', $screenW);
                    ro(st, 'availHeight', $availH);
                    ro(st, 'availLeft', 0);
                    ro(st, 'availTop', 0);
                    ro(st, 'colorDepth', 24);
                    ro(st, 'pixelDepth', 24);
                  }
                  ro(window, 'devicePixelRatio', $dpr);
                  try {
                    Object.defineProperty(window, 'outerWidth', { get: function(){ return window.innerWidth; }, configurable: true });
                    Object.defineProperty(window, 'outerHeight', { get: function(){ return window.innerHeight; }, configurable: true });
                  } catch(e){}
                  $desktopExtrasJs
                  $tzJs
                  if (typeof performance !== 'undefined' && typeof performance.now === 'function') {
                    var origPerfNow = performance.now.bind(performance);
                    performance.now = function(){ return Math.floor(origPerfNow() * 10) / 10; };
                  }
                  var patchGL = function(p){
                    if (!p || typeof p.getParameter !== 'function') return;
                    var origGetParam = p.getParameter;
                    p.getParameter = function(param){
                      if (param === 37445) return 'Generic Vendor';
                      if (param === 37446) return 'Generic Renderer';
                      if (param === 7936) return 'WebKit';
                      if (param === 7937) return 'WebKit WebGL';
                      if (param === 7938) return 'WebGL 1.0';
                      if (param === 35724) return 'WebGL GLSL ES 1.0';
                      return origGetParam.apply(this, arguments);
                    };
                    if (typeof p.readPixels === 'function') {
                      var origRead = p.readPixels;
                      p.readPixels = function(){
                        var r = origRead.apply(this, arguments);
                        try {
                          var pixels = arguments[6];
                          if (pixels && pixels.length > 3) {
                            pixels[0] = (pixels[0] ^ ((SEED & 1) ? 1 : 2)) & 255;
                          }
                        } catch(e){}
                        return r;
                      };
                    }
                  };
                  if (typeof WebGLRenderingContext !== 'undefined') patchGL(WebGLRenderingContext.prototype);
                  if (typeof WebGL2RenderingContext !== 'undefined') patchGL(WebGL2RenderingContext.prototype);
                  if (typeof HTMLCanvasElement !== 'undefined') {
                    var cloneWithNoise = function(src){
                      if (!src || src.width <= 0 || src.height <= 0 || (src.width * src.height) > 2500000) return src;
                      var c = document.createElement('canvas');
                      c.width = src.width;
                      c.height = src.height;
                      var g = c.getContext('2d');
                      if (!g) return src;
                      g.drawImage(src, 0, 0);
                      var x = SEED % Math.min(c.width, 32);
                      var y = (SEED * 7) % Math.min(c.height, 32);
                      var img = g.getImageData(x, y, 1, 1);
                      img.data[0] = (img.data[0] ^ ((SEED & 1) ? 1 : 2)) & 255;
                      g.putImageData(img, x, y);
                      return c;
                    };
                    var origToDataURL = HTMLCanvasElement.prototype.toDataURL;
                    HTMLCanvasElement.prototype.toDataURL = function(){
                      try { return origToDataURL.apply(cloneWithNoise(this), arguments); } catch(e){}
                      return origToDataURL.apply(this, arguments);
                    };
                    if (typeof HTMLCanvasElement.prototype.toBlob === 'function') {
                      var origToBlob = HTMLCanvasElement.prototype.toBlob;
                      HTMLCanvasElement.prototype.toBlob = function(){
                        try { return origToBlob.apply(cloneWithNoise(this), arguments); } catch(e){}
                        return origToBlob.apply(this, arguments);
                      };
                    }
                  }
                  if (typeof CanvasRenderingContext2D !== 'undefined' && typeof CanvasRenderingContext2D.prototype.getImageData === 'function') {
                    var origGetImg = CanvasRenderingContext2D.prototype.getImageData;
                    CanvasRenderingContext2D.prototype.getImageData = function(){
                      var img = origGetImg.apply(this, arguments);
                      try {
                        if (img && img.data && img.data.length > 3) {
                          img.data[0] = (img.data[0] ^ ((SEED & 1) ? 1 : 2)) & 255;
                        }
                      } catch(e){}
                      return img;
                    };
                  }
                  if (typeof AudioBuffer !== 'undefined' && typeof AudioBuffer.prototype.getChannelData === 'function') {
                    var origCh = AudioBuffer.prototype.getChannelData;
                    AudioBuffer.prototype.getChannelData = function(){
                      var buf = origCh.apply(this, arguments);
                      try {
                        if (buf && buf.length > 0 && !buf.__wlNoised) {
                          var idx = SEED % buf.length;
                          buf[idx] = buf[idx] + ((SEED % 2 === 0 ? 1 : -1) * 1e-7);
                          buf.__wlNoised = true;
                        }
                      } catch(e){}
                      return buf;
                    };
                  }
                  if (typeof AnalyserNode !== 'undefined' && typeof AnalyserNode.prototype.getFloatFrequencyData === 'function') {
                    var origFreq = AnalyserNode.prototype.getFloatFrequencyData;
                    AnalyserNode.prototype.getFloatFrequencyData = function(arr){
                      var r = origFreq.apply(this, arguments);
                      try { if (arr && arr.length > 0) arr[SEED % arr.length] += ((SEED % 2 === 0 ? 1 : -1) * 1e-4); } catch(e){}
                      return r;
                    };
                  }
                }
                $webRtcJs
              } catch(e){}
            })();
        """.trimIndent()
    }

    private fun escapeJs(raw: String): String =
        raw.replace("\\", "\\\\").replace("'", "\\'").replace("\n", "\\n").replace("\r", "")
}
