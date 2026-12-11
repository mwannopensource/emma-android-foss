package com.wannlabs.emma.core

import java.net.URI
import java.net.URLEncoder
import kotlin.math.abs

/**
 * Pure trust-boundary and anti-fingerprinting policy for Emma Android's Secure Browser.
 * - First-party Wannlabs apps (and user-approved trusted domains) bypass anti-fingerprinting and keep SSO.
 * - External third-party sites automatically run with tracker blocking, generic UA, stripped client hints,
 *   blocked third-party cookies, permission lockdown, and per-session Canvas/WebGL/Audio/WebRTC shielding.
 */
object SecureBrowserPolicy {

    val DEFAULT_TRUSTED_DOMAINS: List<String> = listOf(
        "wannlabs.com",
        "getopensign.com",
        "localhost",
        "127.0.0.1"
    )

    /** Standard generic Android Chrome UA — hides WebView `; wv)` token and phone hardware model. */
    const val GENERIC_MOBILE_CHROME_UA: String =
        "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    val TRACKER_DOMAINS: List<String> = listOf(
        "google-analytics.com",
        "googletagmanager.com",
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "pagead2.googlesyndication.com",
        "adservice.google.com",
        "connect.facebook.net",
        "pixel.facebook.com",
        "analytics.tiktok.com",
        "sc-static.net",
        "tr.snapchat.com",
        "static.hotjar.com",
        "script.hotjar.com",
        "vars.hotjar.com",
        "fullstory.com",
        "rs.fullstory.com",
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
        "static.criteo.net",
        "bidder.criteo.com",
        "cdn.taboola.com",
        "trc.taboola.com",
        "widgets.outbrain.com",
        "sb.scorecardresearch.com",
        "pixel.quantserve.com",
        "clarity.ms",
        "bat.bing.com",
        "px.ads.linkedin.com",
        "snap.licdn.com",
        "analytics.twitter.com",
        "static.ads-twitter.com",
        "mc.yandex.ru",
        "heapanalytics.com",
        "cdn.heapanalytics.com",
        "mouseflow.com",
        "crazyegg.com",
        "luckyorange.com",
        "logrocket.io",
        "cdn.lr-ingest.io",
        "newrelic.com",
        "bam.nr-data.net"
    )

    private val DOMAIN_RE = Regex("^(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]{2,63}$|^localhost$", RegexOption.IGNORE_CASE)
    private val UNSAFE_SCHEME_RE = Regex("^(javascript|data|file|content|vbscript|about):", RegexOption.IGNORE_CASE)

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
        val host = runCatching { URI(rawUrl.trim()).host?.lowercase().orEmpty() }.getOrDefault("")
        if (host.isEmpty()) return false
        return TRACKER_DOMAINS.any { hostMatches(host, it) }
    }

    fun normalizeBrowserInputUrl(rawInput: String): String? {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return null
        if (UNSAFE_SCHEME_RE.containsMatchIn(trimmed)) return null

        val looksLikeDomain = trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true) ||
            (!trimmed.any { it.isWhitespace() } && (trimmed.contains('.') || trimmed.startsWith("localhost", ignoreCase = true)))

        if (!looksLikeDomain) {
            val encoded = URLEncoder.encode(trimmed, "UTF-8")
            return "https://duckduckgo.com/?q=$encoded"
        }

        val withScheme = if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
            trimmed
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

    fun privacyHeaders(): Map<String, String> = mapOf(
        "DNT" to "1",
        "Sec-GPC" to "1"
    )

    fun buildAntiFingerprintJs(
        seed: Int,
        antiFingerprinting: Boolean = true,
        blockWebRtcLeaks: Boolean = true
    ): String {
        val safeSeed = (abs(seed) % 9973) + 17
        return """
            (function(){
              try {
                if (window.__wlSecureShieldSeed === $safeSeed) return;
                window.__wlSecureShieldSeed = $safeSeed;
                var SEED = $safeSeed;
                if (${if (antiFingerprinting) "true" else "false"}) {
                  var ro = function(o, k, v){ try { Object.defineProperty(o, k, { get: function(){ return v; }, configurable: true }); } catch(e){} };
                  ro(navigator, 'hardwareConcurrency', 4);
                  ro(navigator, 'deviceMemory', 8);
                  ro(navigator, 'webdriver', false);
                  ro(navigator, 'doNotTrack', '1');
                  ro(navigator, 'globalPrivacyControl', true);
                  ro(navigator, 'plugins', Object.freeze([]));
                  ro(navigator, 'mimeTypes', Object.freeze([]));
                  ro(navigator, 'getBattery', undefined);
                  ro(navigator, 'connection', undefined);
                  ro(navigator, 'languages', Object.freeze(['en-US', 'en']));
                  if (navigator.userAgentData) {
                    ro(navigator, 'userAgentData', {
                      brands: [{brand:'Chromium',version:'131'},{brand:'Not_A Brand',version:'24'}],
                      mobile: true,
                      platform: 'Android',
                      getHighEntropyValues: function(){
                        return Promise.resolve({
                          brands:[{brand:'Chromium',version:'131'}],
                          mobile:true,
                          platform:'Android',
                          platformVersion:'10.0.0',
                          model:'',
                          uaFullVersion:'131.0.0.0'
                        });
                      }
                    });
                  }
                  ro(screen, 'colorDepth', 24);
                  ro(screen, 'pixelDepth', 24);
                  var patchGL = function(p){
                    if (!p || typeof p.getParameter !== 'function') return;
                    var orig = p.getParameter;
                    p.getParameter = function(param){
                      if (param === 37445) return 'Generic Vendor';
                      if (param === 37446) return 'Generic Renderer';
                      return orig.apply(this, arguments);
                    };
                  };
                  if (typeof WebGLRenderingContext !== 'undefined') patchGL(WebGLRenderingContext.prototype);
                  if (typeof WebGL2RenderingContext !== 'undefined') patchGL(WebGL2RenderingContext.prototype);
                  if (typeof HTMLCanvasElement !== 'undefined') {
                    var origToDataURL = HTMLCanvasElement.prototype.toDataURL;
                    HTMLCanvasElement.prototype.toDataURL = function(){
                      try {
                        var ctx = this.getContext && this.getContext('2d');
                        if (ctx && this.width > 0 && this.height > 0) {
                          var x = SEED % Math.min(this.width, 32);
                          var y = (SEED * 7) % Math.min(this.height, 32);
                          var img = ctx.getImageData(x, y, 1, 1);
                          img.data[0] = (img.data[0] ^ ((SEED & 1) ? 1 : 2)) & 255;
                          ctx.putImageData(img, x, y);
                        }
                      } catch(e){}
                      return origToDataURL.apply(this, arguments);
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
                }
                if (${if (blockWebRtcLeaks) "true" else "false"} && typeof window.RTCPeerConnection === 'function') {
                  var OrigRTC = window.RTCPeerConnection;
                  window.RTCPeerConnection = function(cfg, c){
                    var safeCfg = cfg ? Object.assign({}, cfg, { iceTransportPolicy: 'relay' }) : { iceTransportPolicy: 'relay' };
                    return new OrigRTC(safeCfg, c);
                  };
                  window.RTCPeerConnection.prototype = OrigRTC.prototype;
                }
              } catch(e){}
            })();
        """.trimIndent()
    }
}
