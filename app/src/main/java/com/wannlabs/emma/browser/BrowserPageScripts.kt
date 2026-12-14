package com.wannlabs.emma.browser

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.ceil

/**
 * Pure, unit-testable JavaScript generators & JSON parsers for Olvie Browser page capabilities:
 * - Document-start Web Console & Error bridge
 * - Interactive JS REPL evaluator
 * - Reading Mode article extractor
 * - In-page Text Highlighter (selection wrap, 1-tap paragraph mode, highlight restoration & scroll)
 * - Desktop Viewport & Zoom scripts
 * - Live Fingerprint & Storage Audit inspector
 */
object BrowserPageScripts {

    const val BRIDGE_CONSOLE = "__olvieConsoleBridge"
    const val BRIDGE_HIGHLIGHT = "__olvieHighlightBridge"

    /**
     * Document-start console & uncaught error interceptor.
     * Preserves original console behavior while forwarding formatted entries to native Kotlin.
     */
    fun buildConsoleHookJs(): String = """
        (function(){
          try {
            if (window.__olvieConsoleHooked) return;
            window.__olvieConsoleHooked = true;
            var fmt = function(v, depth){
              if (depth > 2) return '[Object]';
              if (v === null) return 'null';
              if (v === undefined) return 'undefined';
              var t = typeof v;
              if (t === 'string') return v;
              if (t === 'number' || t === 'boolean' || t === 'bigint') return String(v);
              if (t === 'symbol') return v.toString();
              if (t === 'function') return '[Function ' + (v.name || 'anonymous') + ']';
              if (v instanceof Error) return (v.name || 'Error') + ': ' + (v.message || '') + (v.stack ? '\n' + String(v.stack).split('\n').slice(0,3).join('\n') : '');
              try {
                if (Array.isArray(v)) {
                  return '[' + v.slice(0, 20).map(function(x){ return fmt(x, depth + 1); }).join(', ') + (v.length > 20 ? ', …' : '') + ']';
                }
                var s = JSON.stringify(v);
                if (s && s.length <= 600) return s;
                return s ? s.slice(0, 600) + '…' : Object.prototype.toString.call(v);
              } catch(e) {
                try { return String(v); } catch(_) { return '[Unserializable]'; }
              }
            };
            var emit = function(level, args, src, line){
              try {
                var bridge = window.$BRIDGE_CONSOLE;
                if (!bridge || typeof bridge.postMessage !== 'function') return;
                var msg = [];
                for (var i = 0; i < args.length; i++) msg.push(fmt(args[i], 0));
                bridge.postMessage(JSON.stringify({
                  level: level,
                  message: msg.join(' ').slice(0, 2000),
                  source: src || (location && location.hostname) || '',
                  line: line || 0
                }));
              } catch(e){}
            };
            var methods = [['log','LOG'],['info','INFO'],['debug','LOG'],['warn','WARN'],['error','ERROR']];
            for (var m = 0; m < methods.length; m++) {
              (function(fnName, lvl){
                var orig = console && console[fnName];
                if (typeof orig !== 'function') return;
                console[fnName] = function(){
                  emit(lvl, arguments, '', 0);
                  return orig.apply(this, arguments);
                };
              })(methods[m][0], methods[m][1]);
            }
            window.addEventListener('error', function(ev){
              if (!ev) return;
              var txt = ev.message || (ev.error ? fmt(ev.error, 0) : 'Script error');
              emit('ERROR', [txt], ev.filename || '', ev.lineno || 0);
            }, true);
            window.addEventListener('unhandledrejection', function(ev){
              var reason = ev && ev.reason !== undefined ? fmt(ev.reason, 0) : 'Unhandled Promise rejection';
              emit('ERROR', ['UnhandledRejection: ' + reason], '', 0);
            });
          } catch(e){}
        })();
    """.trimIndent()

    /**
     * Evaluates a user-entered JS expression inside the active tab and returns JSON `{ ok, output }`.
     */
    fun buildEvalReplJs(expression: String): String {
        val quotedCode = JSONObject.quote(expression)
        return """
            (function(){
              try {
                var code = $quotedCode;
                var res = (0, eval)(code);
                var out;
                if (res === undefined) out = 'undefined';
                else if (res === null) out = 'null';
                else if (typeof res === 'string') out = res;
                else if (typeof res === 'object') {
                  try { out = JSON.stringify(res, null, 2); } catch(e) { out = String(res); }
                } else {
                  out = String(res);
                }
                if (out && out.length > 4000) out = out.slice(0, 4000) + '…';
                return JSON.stringify({ ok: true, output: out });
              } catch (err) {
                var msg = err && err.message ? ((err.name || 'Error') + ': ' + err.message) : String(err);
                return JSON.stringify({ ok: false, output: msg });
              }
            })();
        """.trimIndent()
    }

    /**
     * Forces desktop viewport width (`1280px`) or restores responsive mobile viewport.
     */
    fun buildDesktopViewportJs(enabled: Boolean): String = if (enabled) {
        """
            (function(){
              var apply = function(){
                try {
                  var head = document.head || document.documentElement;
                  if (!head) return;
                  var meta = document.querySelector('meta[name="viewport"]');
                  if (!meta) {
                    meta = document.createElement('meta');
                    meta.name = 'viewport';
                    head.appendChild(meta);
                  }
                  meta.setAttribute('content', 'width=1280, initial-scale=0.35, minimum-scale=0.25, maximum-scale=5.0, user-scalable=yes');
                } catch(e){}
              };
              apply();
              if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', apply, { once: true });
            })();
        """.trimIndent()
    } else {
        """
            (function(){
              try {
                var meta = document.querySelector('meta[name="viewport"]');
                if (meta && String(meta.getAttribute('content') || '').indexOf('width=1280') >= 0) {
                  meta.setAttribute('content', 'width=device-width, initial-scale=1.0');
                }
              } catch(e){}
            })();
        """.trimIndent()
    }

    /**
     * Clean Readability-style DOM article extractor for distraction-free Reading Mode.
     */
    fun buildReaderExtractJs(): String = """
        (function(){
          try {
            var title = '';
            var h1 = document.querySelector('article h1, main h1, h1');
            if (h1 && h1.innerText && h1.innerText.trim().length > 3) title = h1.innerText.trim();
            if (!title) {
              var og = document.querySelector('meta[property="og:title"]');
              title = (og && og.content) || document.title || '';
            }
            var bylineEl = document.querySelector('meta[name="author"], [rel="author"], .author, .byline, [itemprop="author"]');
            var byline = bylineEl ? (bylineEl.content || bylineEl.innerText || '').trim().slice(0, 120) : '';
            var siteEl = document.querySelector('meta[property="og:site_name"]');
            var siteName = (siteEl && siteEl.content) ? siteEl.content.trim() : (location.hostname || '').replace(/^www\./, '');

            var candidates = Array.prototype.slice.call(document.querySelectorAll('article, main, [role="main"], .post-content, .article-content, .entry-content, .story-body, #content, #main'));
            var best = null;
            var bestScore = -1;
            var scoreEl = function(el){
              var ps = el.querySelectorAll('p');
              var chars = 0;
              for (var i = 0; i < ps.length; i++) {
                var t = (ps[i].innerText || '').trim();
                if (t.length >= 25) chars += t.length;
              }
              return chars + ps.length * 40;
            };
            for (var ci = 0; ci < candidates.length; ci++) {
              var sc = scoreEl(candidates[ci]);
              if (sc > bestScore) { bestScore = sc; best = candidates[ci]; }
            }
            if (!best || bestScore < 160) best = document.body;

            var blocks = [];
            var seen = {};
            var skipRe = /(nav|footer|header|aside|cookie|banner|consent|popup|modal|sidebar|comment|related|promo|advert|share|social|menu|newsletter)/i;
            var isHiddenOrNoise = function(node){
              var cur = node;
              var steps = 0;
              while (cur && cur !== document.body && steps < 6) {
                var tag = (cur.tagName || '').toLowerCase();
                if (tag === 'nav' || tag === 'footer' || tag === 'aside' || tag === 'script' || tag === 'style' || tag === 'noscript' || tag === 'form') return true;
                var idCls = (cur.id || '') + ' ' + (typeof cur.className === 'string' ? cur.className : '');
                if (idCls && skipRe.test(idCls) && cur !== best) return true;
                try {
                  var cs = window.getComputedStyle(cur);
                  if (cs && (cs.display === 'none' || cs.visibility === 'hidden')) return true;
                } catch(e){}
                cur = cur.parentElement;
                steps++;
              }
              return false;
            };

            var nodes = best ? best.querySelectorAll('h1,h2,h3,p,blockquote,pre,li') : [];
            var wordCount = 0;
            for (var i = 0; i < nodes.length && blocks.length < 220; i++) {
              var n = nodes[i];
              if (isHiddenOrNoise(n)) continue;
              var tag = (n.tagName || 'p').toLowerCase();
              var txt = (n.innerText || '').replace(/\s+/g, ' ').trim();
              if (tag === 'pre') txt = (n.innerText || '').trim();
              if (!txt) continue;
              if (tag === 'p' && txt.length < 22) continue;
              if (tag === 'li' && txt.length < 12) continue;
              if (tag === 'h1' && txt === title) continue;
              var key = tag + ':' + txt.slice(0, 120);
              if (seen[key]) continue;
              seen[key] = true;
              blocks.push({ tag: tag, text: txt.slice(0, 2400) });
              wordCount += txt.split(/\s+/).length;
            }
            if (blocks.length === 0 && document.body) {
              var raw = (document.body.innerText || '').split(/\n+/).map(function(s){ return s.trim(); }).filter(function(s){ return s.length > 25; }).slice(0, 60);
              for (var r = 0; r < raw.length; r++) {
                blocks.push({ tag: 'p', text: raw[r].slice(0, 2400) });
                wordCount += raw[r].split(/\s+/).length;
              }
            }
            return JSON.stringify({
              title: title.slice(0, 200),
              byline: byline,
              siteName: siteName.slice(0, 80),
              wordCount: wordCount,
              blocks: blocks
            });
          } catch (e) {
            return JSON.stringify({ title: document.title || '', byline: '', siteName: '', wordCount: 0, blocks: [] });
          }
        })();
    """.trimIndent()

    /**
     * Highlights the currently selected text range inside the WebView with a `<mark>` tag
     * and returns JSON `{ ok, text, error }`.
     */
    fun buildHighlightSelectionJs(id: String, colorHex: String): String {
        val qId = JSONObject.quote(id)
        val qColor = JSONObject.quote(colorHex)
        return """
            (function(){
              try {
                var sel = window.getSelection ? window.getSelection() : null;
                var txt = sel ? String(sel.toString() || '').replace(/\s+/g, ' ').trim() : '';
                if (!sel || sel.rangeCount === 0 || txt.length < 2) {
                  return JSON.stringify({ ok: false, text: '', error: 'Select text on the page first, or enable Tap Paragraph mode.' });
                }
                var range = sel.getRangeAt(0);
                var mark = document.createElement('mark');
                mark.setAttribute('data-olvie-hl-id', $qId);
                mark.style.backgroundColor = $qColor;
                mark.style.color = '#140E0B';
                mark.style.borderRadius = '3px';
                mark.style.padding = '1px 3px';
                try {
                  range.surroundContents(mark);
                } catch (e) {
                  var frag = range.extractContents();
                  mark.appendChild(frag);
                  range.insertNode(mark);
                }
                sel.removeAllRanges();
                return JSON.stringify({ ok: true, text: txt.slice(0, 1200) });
              } catch (err) {
                return JSON.stringify({ ok: false, text: '', error: String(err) });
              }
            })();
        """.trimIndent()
    }

    /**
     * Enables or disables 1-tap paragraph highlighting mode inside the WebView.
     */
    fun buildTapToHighlightModeJs(enabled: Boolean, colorHex: String): String {
        val qColor = JSONObject.quote(colorHex)
        return """
            (function(){
              try {
                window.__olvieTapHighlightColor = $qColor;
                if (!window.__olvieTapHighlightHandler) {
                  window.__olvieTapHighlightHandler = function(ev){
                    if (!window.__olvieTapHighlightOn) return;
                    var el = ev.target && ev.target.closest ? ev.target.closest('p,li,blockquote,h1,h2,h3,h4') : null;
                    if (!el) return;
                    var txt = (el.innerText || '').replace(/\s+/g, ' ').trim();
                    if (txt.length < 8) return;
                    ev.preventDefault();
                    ev.stopPropagation();
                    var hlId = 'hl_' + Date.now() + '_' + Math.floor(Math.random() * 9999);
                    el.setAttribute('data-olvie-hl-id', hlId);
                    el.style.backgroundColor = (window.__olvieTapHighlightColor || '#FFA54C') + '44';
                    el.style.borderLeft = '3px solid ' + (window.__olvieTapHighlightColor || '#FFA54C');
                    el.style.paddingLeft = '6px';
                    el.style.borderRadius = '4px';
                    var b = window.$BRIDGE_HIGHLIGHT;
                    if (b && typeof b.postMessage === 'function') {
                      b.postMessage(JSON.stringify({
                        id: hlId,
                        text: txt.slice(0, 1200),
                        colorHex: window.__olvieTapHighlightColor || '#FFA54C'
                      }));
                    }
                  };
                  document.addEventListener('click', window.__olvieTapHighlightHandler, true);
                }
                window.__olvieTapHighlightOn = ${if (enabled) "true" else "false"};
              } catch(e){}
            })();
        """.trimIndent()
    }

    /**
     * Re-applies previously saved highlights onto matching text nodes when revisiting a URL.
     */
    fun buildRestoreHighlightsJs(highlights: List<BrowserHighlightItem>): String {
        if (highlights.isEmpty()) return ""
        val arr = JSONArray()
        highlights.take(40).forEach { hl ->
            arr.put(
                JSONObject()
                    .put("id", hl.id)
                    .put("text", hl.text.take(180))
                    .put("color", hl.colorHex)
            )
        }
        val payload = arr.toString()
        return """
            (function(){
              try {
                var items = $payload;
                if (!document.body || !items || !items.length) return;
                for (var hi = 0; hi < items.length; hi++) {
                  var item = items[hi];
                  if (document.querySelector('[data-olvie-hl-id="' + item.id.replace(/"/g, '') + '"]')) continue;
                  var needle = (item.text || '').trim();
                  if (needle.length < 4) continue;
                  var needleLow = needle.toLowerCase();
                  var walker = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT, null);
                  var node;
                  var matched = false;
                  while ((node = walker.nextNode()) && !matched) {
                    var parentTag = node.parentElement ? node.parentElement.tagName : '';
                    if (parentTag === 'SCRIPT' || parentTag === 'STYLE' || parentTag === 'MARK') continue;
                    var val = node.nodeValue || '';
                    var idx = val.toLowerCase().indexOf(needleLow);
                    if (idx >= 0) {
                      var range = document.createRange();
                      range.setStart(node, idx);
                      range.setEnd(node, Math.min(val.length, idx + needle.length));
                      var mark = document.createElement('mark');
                      mark.setAttribute('data-olvie-hl-id', item.id);
                      mark.style.backgroundColor = item.color || '#FFA54C';
                      mark.style.color = '#140E0B';
                      mark.style.borderRadius = '3px';
                      mark.style.padding = '1px 3px';
                      try { range.surroundContents(mark); matched = true; } catch(e){}
                    }
                  }
                }
              } catch(e){}
            })();
        """.trimIndent()
    }

    fun buildScrollToHighlightJs(id: String): String {
        val qId = JSONObject.quote(id)
        return """
            (function(){
              try {
                var el = document.querySelector('[data-olvie-hl-id=' + $qId + ']');
                if (el && el.scrollIntoView) el.scrollIntoView({ behavior: 'smooth', block: 'center' });
              } catch(e){}
            })();
        """.trimIndent()
    }

    /**
     * Live fingerprint audit run inside the active tab's JS context to prove what the page sees.
     */
    fun buildFingerprintAuditJs(): String = """
        (function(){
          try {
            var glVendor = 'none', glRenderer = 'none';
            try {
              var c = document.createElement('canvas');
              var gl = c.getContext('webgl') || c.getContext('experimental-webgl');
              if (gl) {
                glVendor = String(gl.getParameter(37445) || gl.getParameter(7936) || '');
                glRenderer = String(gl.getParameter(37446) || gl.getParameter(7937) || '');
              }
            } catch(e){}
            var tz = '';
            try { tz = Intl.DateTimeFormat().resolvedOptions().timeZone + ' (offset ' + new Date().getTimezoneOffset() + ')'; } catch(e){}
            var voices = 0;
            try { voices = window.speechSynthesis && window.speechSynthesis.getVoices ? window.speechSynthesis.getVoices().length : 0; } catch(e){}
            var lsKeys = 0, ssKeys = 0, cookies = 0;
            try { lsKeys = window.localStorage ? window.localStorage.length : 0; } catch(e){}
            try { ssKeys = window.sessionStorage ? window.sessionStorage.length : 0; } catch(e){}
            try { cookies = document.cookie ? document.cookie.split(';').filter(function(x){ return x.trim().length > 0; }).length : 0; } catch(e){}
            var uad = navigator.userAgentData;
            return JSON.stringify({
              userAgent: String(navigator.userAgent || ''),
              platform: String(navigator.platform || ''),
              vendor: String(navigator.vendor || ''),
              uaDataPlatform: uad ? String(uad.platform || '') : 'hidden',
              uaDataMobile: uad ? String(uad.mobile) : 'hidden',
              uaDataModel: '',
              hardwareConcurrency: String(navigator.hardwareConcurrency),
              deviceMemory: String(navigator.deviceMemory),
              maxTouchPoints: String(navigator.maxTouchPoints),
              screenSummary: screen.width + 'x' + screen.height + ' (depth ' + screen.colorDepth + ')',
              dpr: String(window.devicePixelRatio),
              webglVendor: glVendor,
              webglRenderer: glRenderer,
              timezone: tz,
              languages: Array.isArray(navigator.languages) ? navigator.languages.join(', ') : String(navigator.language || ''),
              dnt: String(navigator.doNotTrack || ''),
              gpc: String(navigator.globalPrivacyControl),
              hasBatteryApi: typeof navigator.getBattery === 'function',
              hasConnectionApi: !!navigator.connection,
              hasSensors: typeof window.DeviceOrientationEvent !== 'undefined' || typeof window.Accelerometer !== 'undefined',
              voicesCount: voices,
              mediaDevicesCount: 0,
              cookiesCount: cookies,
              localStorageKeys: lsKeys,
              sessionStorageKeys: ssKeys,
              shieldSeed: String(window.__wlSecureShieldSeed || 'bypassed')
            });
          } catch(e) {
            return JSON.stringify({ userAgent: 'audit-error: ' + String(e) });
          }
        })();
    """.trimIndent()

    /**
     * Unwraps double-encoded JSON strings returned by `WebView.evaluateJavascript(...)`.
     */
    fun unwrapEvalJsString(raw: String?): String? {
        if (raw.isNullOrBlank() || raw == "null") return null
        val trimmed = raw.trim()
        if (trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
            return runCatching { JSONObject("{\"v\":$trimmed}").getString("v") }.getOrNull()
        }
        return trimmed
    }

    fun parseReaderArticleJson(rawEvalResult: String?, url: String): ReaderArticle? {
        val unwrapped = unwrapEvalJsString(rawEvalResult) ?: return null
        return runCatching {
            val obj = JSONObject(unwrapped)
            val title = obj.optString("title", "").trim()
            val byline = obj.optString("byline", "").trim()
            val siteName = obj.optString("siteName", "").trim()
            val words = obj.optInt("wordCount", 0)
            val arr = obj.optJSONArray("blocks") ?: JSONArray()
            val blocks = buildList {
                for (i in 0 until arr.length()) {
                    val b = arr.optJSONObject(i) ?: continue
                    val tag = b.optString("tag", "p")
                    val txt = b.optString("text", "").trim()
                    if (txt.isNotEmpty()) add(ReaderBlock(tag = tag, text = txt))
                }
            }
            if (blocks.isEmpty()) return null
            ReaderArticle(
                url = url,
                title = title.ifBlank { siteName.ifBlank { url } },
                byline = byline,
                siteName = siteName,
                readTimeMinutes = ceil(words / 220.0).toInt().coerceAtLeast(1),
                blocks = blocks
            )
        }.getOrNull()
    }

    fun parseFingerprintAuditJson(rawEvalResult: String?): FingerprintAuditReport? {
        val unwrapped = unwrapEvalJsString(rawEvalResult) ?: return null
        return runCatching {
            val o = JSONObject(unwrapped)
            FingerprintAuditReport(
                userAgent = o.optString("userAgent"),
                platform = o.optString("platform"),
                vendor = o.optString("vendor"),
                uaDataPlatform = o.optString("uaDataPlatform"),
                uaDataMobile = o.optString("uaDataMobile"),
                uaDataModel = o.optString("uaDataModel"),
                hardwareConcurrency = o.optString("hardwareConcurrency"),
                deviceMemory = o.optString("deviceMemory"),
                maxTouchPoints = o.optString("maxTouchPoints"),
                screenSummary = o.optString("screenSummary"),
                dpr = o.optString("dpr"),
                webglVendor = o.optString("webglVendor"),
                webglRenderer = o.optString("webglRenderer"),
                timezone = o.optString("timezone"),
                languages = o.optString("languages"),
                dnt = o.optString("dnt"),
                gpc = o.optString("gpc"),
                hasBatteryApi = o.optBoolean("hasBatteryApi"),
                hasConnectionApi = o.optBoolean("hasConnectionApi"),
                hasSensors = o.optBoolean("hasSensors"),
                voicesCount = o.optInt("voicesCount"),
                mediaDevicesCount = o.optInt("mediaDevicesCount"),
                cookiesCount = o.optInt("cookiesCount"),
                localStorageKeys = o.optInt("localStorageKeys"),
                sessionStorageKeys = o.optInt("sessionStorageKeys"),
                shieldSeed = o.optString("shieldSeed")
            )
        }.getOrNull()
    }

    fun parseConsoleBridgePayload(rawJson: String, nextId: Long): ConsoleLogEntry? {
        return runCatching {
            val o = JSONObject(rawJson)
            val lvl = when (o.optString("level").uppercase()) {
                "ERROR" -> ConsoleLogLevel.ERROR
                "WARN" -> ConsoleLogLevel.WARN
                "INFO" -> ConsoleLogLevel.INFO
                else -> ConsoleLogLevel.LOG
            }
            val msg = o.optString("message").trim()
            if (msg.isEmpty()) return null
            ConsoleLogEntry(
                id = nextId,
                level = lvl,
                message = msg,
                source = o.optString("source"),
                lineNumber = o.optInt("line", 0)
            )
        }.getOrNull()
    }

    fun parseReplEvalResult(rawEvalResult: String?): Pair<Boolean, String> {
        val unwrapped = unwrapEvalJsString(rawEvalResult) ?: return false to "No response from page"
        return runCatching {
            val o = JSONObject(unwrapped)
            o.optBoolean("ok", true) to o.optString("output", "undefined")
        }.getOrElse { true to unwrapped }
    }
}
