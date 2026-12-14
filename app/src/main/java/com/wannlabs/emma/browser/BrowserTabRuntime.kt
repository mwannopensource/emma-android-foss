package com.wannlabs.emma.browser

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Message
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.wannlabs.emma.auth.WannlabsWebViewSso
import com.wannlabs.emma.core.SecureBrowserPolicy
import com.wannlabs.emma.netguard.NetGuardEventSource
import com.wannlabs.emma.netguard.NetGuardRuntimeBus
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.net.URI
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.random.Random

/**
 * Live state and dedicated WebView holder for a single browser tab.
 * Keeping one WebView per loaded tab allows instant zero-reload tab switching while
 * isolating Ghost tabs into an ephemeral Chromium WebView profile.
 */
class LiveBrowserTab(
    val id: String = UUID.randomUUID().toString(),
    initialUrl: String = "",
    initialTitle: String = "New Tab",
    val isGhost: Boolean = false,
    initialDesktopMode: Boolean = false,
    initialZoomPercent: Int = 100,
    initialShieldPaused: Boolean = false
) {
    var url by mutableStateOf(initialUrl)
    var title by mutableStateOf(initialTitle.ifBlank { "New Tab" })
    var desktopMode by mutableStateOf(initialDesktopMode)
    var zoomPercent by mutableIntStateOf(initialZoomPercent.coerceIn(50, 250))
    var shieldPaused by mutableStateOf(initialShieldPaused)
    var loading by mutableStateOf(false)
    var loadProgress by mutableIntStateOf(0)
    var canGoBack by mutableStateOf(false)
    var canGoForward by mutableStateOf(false)
    var loadError by mutableStateOf<String?>(null)
    var blockedTrackers by mutableIntStateOf(0)
    var sessionSeed by mutableIntStateOf(Random.nextInt(100, 9900))
    var pendingHighlightScrollId by mutableStateOf<String?>(null)

    val blockedHosts = mutableStateListOf<String>()
    val consoleLogs = mutableStateListOf<ConsoleLogEntry>()
    val networkLogs = mutableStateListOf<NetworkLogEntry>()
    var readerArticle by mutableStateOf<ReaderArticle?>(null)
    var auditReport by mutableStateOf<FingerprintAuditReport?>(null)

    var webView: WebView? = null
    var defaultUserAgent: String? = null
    var docStartHandles: BrowserWebViewEngine.DocumentStartHandles? = null
    val currentPageUrlRef = AtomicReference(initialUrl)
    val bootstrapNonceRef = AtomicReference(UUID.randomUUID().toString())
    val lastHttpFallbackUrlRef = AtomicReference<String?>(null)
    var webMessageConsoleActive: Boolean = false

    fun toRecord(): BrowserTabRecord = BrowserTabRecord(
        id = id,
        url = url,
        title = title,
        isGhost = isGhost,
        desktopMode = desktopMode,
        zoomPercent = zoomPercent,
        shieldPaused = shieldPaused,
        lastActiveMs = System.currentTimeMillis()
    )

    fun toCardItem(): TabCardItem = TabCardItem(
        id = id,
        title = title,
        url = url,
        isGhost = isGhost,
        desktopMode = desktopMode,
        zoomPercent = zoomPercent,
        blockedTrackers = blockedTrackers,
        shieldPaused = shieldPaused,
        loading = loading
    )

    fun appendConsole(entry: ConsoleLogEntry) {
        consoleLogs.add(entry)
        if (consoleLogs.size > 400) {
            consoleLogs.removeRange(0, consoleLogs.size - 400)
        }
    }

    fun appendNetwork(entry: NetworkLogEntry) {
        networkLogs.add(0, entry)
        if (networkLogs.size > 250) {
            networkLogs.removeRange(250, networkLogs.size)
        }
        if (entry.blocked && entry.host.isNotBlank()) {
            blockedTrackers += 1
            if (blockedHosts.size < 80) blockedHosts.add(entry.host)
        }
    }

    fun destroyWebView() {
        runCatching { docStartHandles?.removeAll() }
        docStartHandles = null
        val wv = webView
        webView = null
        if (wv != null) {
            runCatching {
                if (isGhost) {
                    wv.clearCache(true)
                    wv.clearHistory()
                    wv.clearFormData()
                }
                (wv.parent as? ViewGroup)?.removeView(wv)
                wv.stopLoading()
                wv.destroy()
            }
        }
    }
}

interface BrowserTabHostCallbacks {
    fun getSettings(): BrowserSettingsConfig
    fun getTrustedDomains(): List<String>
    fun getSsoPayload(): Pair<String, String>?
    fun getHighlightsForUrl(url: String): List<BrowserHighlightItem>
    fun onRecordHistory(tab: LiveBrowserTab, url: String, title: String)
    fun onOpenUrlInNewTab(url: String, ghost: Boolean)
    fun onTapHighlightCaptured(tab: LiveBrowserTab, id: String, text: String, colorHex: String)
    fun onLongPressLink(url: String)
    fun onLaunchFileChooser(callback: ValueCallback<Array<Uri>>, params: WebChromeClient.FileChooserParams?): Boolean
    fun onDeepLinkIntent(url: String): Boolean
}

/**
 * Constructs hardened WebView instances wired to a [LiveBrowserTab] and [BrowserTabHostCallbacks].
 */
object BrowserWebViewFactory {

    private val logIdSeq = AtomicLong(1L)
    fun nextLogId(): Long = logIdSeq.getAndIncrement()

    @SuppressLint("SetJavaScriptEnabled")
    fun createWebView(
        context: Context,
        tab: LiveBrowserTab,
        callbacks: BrowserTabHostCallbacks
    ): WebView {
        val wv = WebView(context)
        wv.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        wv.setBackgroundColor(android.graphics.Color.parseColor("#0E0F13"))

        // Isolate private browser & ghost tabs into dedicated WebView profiles (before any loadUrl)
        BrowserWebViewEngine.assignIsolatedProfile(wv, isGhost = tab.isGhost)
        tab.defaultUserAgent = wv.settings.userAgentString
        BrowserWebViewEngine.applyBaseSettings(wv)

        // Register native WebMessage listeners for document-start Console & 1-Tap Highlight bridges
        runCatching {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
                WebViewCompat.addWebMessageListener(
                    wv,
                    BrowserPageScripts.BRIDGE_CONSOLE,
                    setOf("*")
                ) { _, message, _, _, _ ->
                    val data = message.data ?: return@addWebMessageListener
                    val parsed = BrowserPageScripts.parseConsoleBridgePayload(data, nextLogId())
                    if (parsed != null) {
                        wv.post { tab.appendConsole(parsed) }
                    }
                }
                tab.webMessageConsoleActive = true

                WebViewCompat.addWebMessageListener(
                    wv,
                    BrowserPageScripts.BRIDGE_HIGHLIGHT,
                    setOf("*")
                ) { _, message, _, _, _ ->
                    val data = message.data ?: return@addWebMessageListener
                    runCatching {
                        val obj = JSONObject(data)
                        val hlId = obj.optString("id").ifBlank { UUID.randomUUID().toString() }
                        val text = obj.optString("text").trim()
                        val color = obj.optString("colorHex", "#FFA54C")
                        if (text.isNotEmpty()) {
                            wv.post { callbacks.onTapHighlightCaptured(tab, hlId, text, color) }
                        }
                    }
                }
            }
        }

        // Long-press link detection ("Open in New Tab", "Open in Ghost Tab", "Copy Clean Link")
        wv.setOnLongClickListener { view ->
            val hit = (view as? WebView)?.hitTestResult
            val link = when (hit?.type) {
                WebView.HitTestResult.SRC_ANCHOR_TYPE,
                WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE -> hit.extra
                else -> null
            }
            if (!link.isNullOrBlank() && SecureBrowserPolicy.isSafeNavigationUrl(link)) {
                callbacks.onLongPressLink(link)
                true
            } else {
                false
            }
        }

        // Privacy-safe DownloadManager listener
        wv.setDownloadListener { dlUrl, _, contentDisposition, mimeType, _ ->
            runCatching {
                val cfg = callbacks.getSettings()
                val safeUa = SecureBrowserPolicy.resolveEffectiveUserAgent(cfg.fingerprintProfile, tab.desktopMode)
                val fileName = URLUtil.guessFileName(dlUrl, contentDisposition, mimeType)
                val req = DownloadManager.Request(Uri.parse(dlUrl)).apply {
                    setMimeType(mimeType)
                    addRequestHeader("User-Agent", safeUa)
                    BrowserWebViewEngine.cookieManagerFor(wv).getCookie(dlUrl)?.let { addRequestHeader("Cookie", it) }
                    setTitle(fileName)
                    setDescription("Downloading via Olvie Browser")
                    setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
                }
                val dm = context.getSystemService(DownloadManager::class.java)
                dm?.enqueue(req)
                Toast.makeText(context, "Downloading $fileName…", Toast.LENGTH_SHORT).show()
            }.onFailure {
                Toast.makeText(context, "Couldn't start download.", Toast.LENGTH_SHORT).show()
            }
        }

        wv.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                tab.loadProgress = newProgress
                if (newProgress >= 100) tab.loading = false
            }

            override fun onReceivedTitle(view: WebView?, newTitle: String?) {
                val clean = newTitle?.trim().orEmpty()
                if (clean.isNotBlank() && !clean.startsWith("about:") && !WannlabsWebViewSso.isBootstrapUrl(tab.url)) {
                    tab.title = clean
                    if (tab.url.isNotBlank()) {
                        callbacks.onRecordHistory(tab, tab.url, clean)
                    }
                }
            }

            override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                // Fallback when WEB_MESSAGE_LISTENER is unavailable
                if (consoleMessage != null && !tab.webMessageConsoleActive) {
                    val lvl = when (consoleMessage.messageLevel()) {
                        ConsoleMessage.MessageLevel.ERROR -> ConsoleLogLevel.ERROR
                        ConsoleMessage.MessageLevel.WARNING -> ConsoleLogLevel.WARN
                        ConsoleMessage.MessageLevel.LOG,
                        ConsoleMessage.MessageLevel.DEBUG -> ConsoleLogLevel.LOG
                        else -> ConsoleLogLevel.INFO
                    }
                    tab.appendConsole(
                        ConsoleLogEntry(
                            id = nextLogId(),
                            level = lvl,
                            message = consoleMessage.message().orEmpty(),
                            source = consoleMessage.sourceId().orEmpty(),
                            lineNumber = consoleMessage.lineNumber()
                        )
                    )
                }
                return true
            }

            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message?
            ): Boolean {
                val hitUrl = view?.hitTestResult?.extra
                if (!hitUrl.isNullOrBlank() && SecureBrowserPolicy.isSafeNavigationUrl(hitUrl)) {
                    callbacks.onOpenUrlInNewTab(hitUrl, tab.isGhost)
                    return false
                }
                // Intercept window.open target URL via a lightweight ephemeral WebView transport
                val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                val tempWv = WebView(context).apply {
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(v: WebView?, req: WebResourceRequest?): Boolean {
                            val target = req?.url?.toString()
                            if (!target.isNullOrBlank() && SecureBrowserPolicy.isSafeNavigationUrl(target)) {
                                callbacks.onOpenUrlInNewTab(target, tab.isGhost)
                            }
                            runCatching { v?.destroy() }
                            return true
                        }
                    }
                }
                transport.webView = tempWv
                resultMsg.sendToTarget()
                return true
            }

            override fun onGeolocationPermissionsShowPrompt(
                origin: String?,
                callback: GeolocationPermissions.Callback?
            ) {
                val allow = SecureBrowserPolicy.isTrustedFirstPartyUrl(origin, callbacks.getTrustedDomains())
                callback?.invoke(origin, allow, false)
            }

            override fun onPermissionRequest(request: PermissionRequest?) {
                val origin = request?.origin?.toString()
                if (SecureBrowserPolicy.isTrustedFirstPartyUrl(origin, callbacks.getTrustedDomains())) {
                    request?.grant(request.resources)
                } else {
                    request?.deny()
                }
            }

            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                if (filePathCallback == null) return false
                return callbacks.onLaunchFileChooser(filePathCallback, fileChooserParams)
            }
        }

        wv.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                tab.loading = true
                if (url.isNullOrBlank() || isInternalBlank(url)) return
                val cfg = callbacks.getSettings()
                val trustedDomains = callbacks.getTrustedDomains()
                if (!WannlabsWebViewSso.isBootstrapUrl(url)) {
                    tab.loadError = null
                    val redacted = SecureBrowserPolicy.redactSensitiveUrlFragment(url)
                    tab.url = redacted
                    tab.currentPageUrlRef.set(redacted)
                    tab.canGoBack = view?.canGoBack() == true
                    tab.canGoForward = view?.canGoForward() == true
                }
                view?.let {
                    BrowserWebViewEngine.applyUrlPolicy(
                        webView = it,
                        targetUrl = url,
                        defaultUserAgent = tab.defaultUserAgent,
                        config = cfg,
                        trustedDomains = trustedDomains,
                        desktopMode = tab.desktopMode,
                        zoomPercent = tab.zoomPercent,
                        shieldPausedForTab = tab.shieldPaused,
                        isGhost = tab.isGhost
                    )
                }
                val activeSso = callbacks.getSsoPayload()?.second
                if (activeSso != null && WannlabsWebViewSso.isEligibleSsoTarget(url) && !tab.isGhost) {
                    if (!WannlabsWebViewSso.isBootstrapUrl(url)) {
                        view?.evaluateJavascript(WannlabsWebViewSso.buildOriginSeedJs(activeSso), null)
                    }
                } else if (cfg.shieldEnabled && !tab.shieldPaused &&
                    !SecureBrowserPolicy.isTrustedFirstPartyUrl(url, trustedDomains)
                ) {
                    // Fallback injection for older WebViews without DOCUMENT_START_SCRIPT
                    val js = SecureBrowserPolicy.buildAntiFingerprintJs(
                        seed = tab.sessionSeed,
                        profile = cfg.fingerprintProfile,
                        desktopMode = tab.desktopMode,
                        antiFingerprinting = cfg.antiFingerprinting,
                        blockWebRtcLeaks = cfg.blockWebRtcLeaks,
                        spoofTimezoneUtc = cfg.spoofTimezoneUtc,
                        trustedDomains = trustedDomains
                    )
                    view?.evaluateJavascript(js, null)
                }
                if (tab.desktopMode) {
                    view?.evaluateJavascript(BrowserPageScripts.buildDesktopViewportJs(true), null)
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                tab.canGoBack = view?.canGoBack() == true
                tab.canGoForward = view?.canGoForward() == true
                if (!WannlabsWebViewSso.isBootstrapUrl(url)) {
                    tab.loading = false
                }
                if (url.isNullOrBlank() || isInternalBlank(url) || WannlabsWebViewSso.isBootstrapUrl(url)) return

                val redacted = SecureBrowserPolicy.redactSensitiveUrlFragment(url)
                tab.url = redacted
                tab.currentPageUrlRef.set(redacted)
                val pageTitle = view?.title?.trim().orEmpty().ifBlank { tab.title }
                if (pageTitle.isNotBlank() && !pageTitle.startsWith("about:")) {
                    tab.title = pageTitle
                }
                callbacks.onRecordHistory(tab, redacted, tab.title)

                val cfg = callbacks.getSettings()
                val trustedDomains = callbacks.getTrustedDomains()
                if (cfg.shieldEnabled && !tab.shieldPaused &&
                    !SecureBrowserPolicy.isTrustedFirstPartyUrl(url, trustedDomains)
                ) {
                    val js = SecureBrowserPolicy.buildAntiFingerprintJs(
                        seed = tab.sessionSeed,
                        profile = cfg.fingerprintProfile,
                        desktopMode = tab.desktopMode,
                        antiFingerprinting = cfg.antiFingerprinting,
                        blockWebRtcLeaks = cfg.blockWebRtcLeaks,
                        spoofTimezoneUtc = cfg.spoofTimezoneUtc,
                        trustedDomains = trustedDomains
                    )
                    view?.evaluateJavascript(js, null)
                }
                if (tab.desktopMode) {
                    view?.evaluateJavascript(BrowserPageScripts.buildDesktopViewportJs(true), null)
                }

                // Restore any saved highlights on this URL
                val savedHls = callbacks.getHighlightsForUrl(redacted)
                if (savedHls.isNotEmpty()) {
                    val restoreJs = BrowserPageScripts.buildRestoreHighlightsJs(savedHls)
                    if (restoreJs.isNotBlank()) {
                        view?.evaluateJavascript(restoreJs, null)
                    }
                }
                val scrollTarget = tab.pendingHighlightScrollId
                if (!scrollTarget.isNullOrBlank()) {
                    tab.pendingHighlightScrollId = null
                    view?.evaluateJavascript(BrowserPageScripts.buildScrollToHighlightJs(scrollTarget), null)
                }
            }

            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                val reqUrl = request?.url?.toString()
                val activeSso = callbacks.getSsoPayload()
                if (activeSso != null && !tab.isGhost && request?.isForMainFrame == true && reqUrl != null) {
                    val cleanReq = reqUrl.substringBefore('?').substringBefore('#')
                    if (cleanReq.equals(WannlabsWebViewSso.BOOTSTRAP_URL, ignoreCase = true)) {
                        val targetDest = tab.currentPageUrlRef.get().ifBlank { "https://wannlabs.com/app/" }
                        val nextUrl = WannlabsWebViewSso.resolvePostBootstrapTarget(
                            targetUrl = targetDest,
                            accessToken = activeSso.first,
                            nonce = tab.bootstrapNonceRef.get()
                        )
                        val html = WannlabsWebViewSso.buildBootstrapHtml(
                            sessionJson = activeSso.second,
                            targetUrl = nextUrl,
                            storageKey = WannlabsWebViewSso.SESSION_STORAGE_KEY,
                            setSignedInCookie = true
                        )
                        return syntheticHtmlResponse(html)
                    }
                    if (cleanReq.equals(WannlabsWebViewSso.BUILD_BOOTSTRAP_URL, ignoreCase = true)) {
                        val targetDest = tab.currentPageUrlRef.get().ifBlank { "https://build.wannlabs.com/" }
                        val html = WannlabsWebViewSso.buildBootstrapHtml(
                            sessionJson = activeSso.second,
                            targetUrl = targetDest,
                            storageKey = WannlabsWebViewSso.SUPABASE_AUTH_STORAGE_KEY,
                            setSignedInCookie = true
                        )
                        return syntheticHtmlResponse(html)
                    }
                }

                if (!reqUrl.isNullOrBlank()) {
                    val cfg = callbacks.getSettings()
                    val trustedDomains = callbacks.getTrustedDomains()
                    val host = runCatching { URI(reqUrl).host?.lowercase().orEmpty() }.getOrDefault("")
                    val blocked = cfg.shieldEnabled && !tab.shieldPaused && cfg.blockTrackers &&
                        SecureBrowserPolicy.isTrackerUrl(reqUrl, tab.currentPageUrlRef.get(), trustedDomains)
                    val entry = NetworkLogEntry(
                        id = nextLogId(),
                        url = reqUrl.take(220),
                        host = host,
                        method = request?.method ?: "GET",
                        blocked = blocked,
                        reason = if (blocked) "Tracker/Fingerprinter" else ""
                    )
                    wv.post { tab.appendNetwork(entry) }
                    if (blocked) {
                        NetGuardRuntimeBus.emit(
                            packageName = context.packageName,
                            appName = "Olvie Browser",
                            target = host.ifBlank { reqUrl.take(120) },
                            detail = "Blocked tracker/fingerprinter in browser",
                            blocked = true,
                            source = NetGuardEventSource.BROWSER
                        )
                        return WebResourceResponse(
                            "text/plain",
                            "utf-8",
                            ByteArrayInputStream(ByteArray(0))
                        )
                    }
                }
                return super.shouldInterceptRequest(view, request)
            }

            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {
                if (request?.isForMainFrame == false) return false
                val next = request?.url?.toString() ?: return true
                // Forward Olvie/Emma deep links (e.g. OAuth emma://auth-callback) back to Android
                if (next.startsWith("emma://", true) || next.startsWith("olvie://", true)) {
                    return callbacks.onDeepLinkIntent(next)
                }
                if (!SecureBrowserPolicy.isSafeNavigationUrl(next)) return true

                val cfg = callbacks.getSettings()
                val trustedDomains = callbacks.getTrustedDomains()
                val isTrusted = SecureBrowserPolicy.isTrustedFirstPartyUrl(next, trustedDomains)

                // Strip tracking query params on external link clicks if enabled
                if (!isTrusted && cfg.shieldEnabled && !tab.shieldPaused && cfg.stripTrackingParams) {
                    val cleaned = SecureBrowserPolicy.stripTrackingParams(next)
                    if (cleaned != next && view != null) {
                        val headers = SecureBrowserPolicy.privacyHeaders(cfg.fingerprintProfile, tab.desktopMode)
                        view.loadUrl(cleaned, headers)
                        return true
                    }
                }

                if (!WannlabsWebViewSso.isBootstrapUrl(next)) {
                    val redacted = SecureBrowserPolicy.redactSensitiveUrlFragment(next)
                    tab.url = redacted
                    tab.currentPageUrlRef.set(redacted)
                }
                view?.let {
                    BrowserWebViewEngine.applyUrlPolicy(
                        webView = it,
                        targetUrl = next,
                        defaultUserAgent = tab.defaultUserAgent,
                        config = cfg,
                        trustedDomains = trustedDomains,
                        desktopMode = tab.desktopMode,
                        zoomPercent = tab.zoomPercent,
                        shieldPausedForTab = tab.shieldPaused,
                        isGhost = tab.isGhost
                    )
                }
                return false
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                if (request?.isForMainFrame != true) return
                val failedUrl = request.url?.toString().orEmpty()
                if (WannlabsWebViewSso.isBootstrapUrl(failedUrl)) return
                val desc = error?.description?.toString()?.ifBlank { null } ?: "Couldn't load this page."
                if (desc.contains("ERR_ABORTED", ignoreCase = true)) return

                // Automatic fallback if an HTTPS-only auto-upgrade failed on an HTTP-only site
                val fallbackHttp = tab.lastHttpFallbackUrlRef.getAndSet(null)
                if (fallbackHttp != null && failedUrl.startsWith("https://", true)) {
                    wv.post { view?.loadUrl(fallbackHttp) }
                    return
                }

                wv.post {
                    tab.loading = false
                    tab.loadError = "$desc ($failedUrl)"
                    tab.appendConsole(
                        ConsoleLogEntry(
                            id = nextLogId(),
                            level = ConsoleLogLevel.ERROR,
                            message = "Navigation error: $desc",
                            source = failedUrl
                        )
                    )
                }
            }

            override fun onRenderProcessGone(
                view: WebView?,
                detail: RenderProcessGoneDetail?
            ): Boolean {
                wv.post {
                    tab.destroyWebView()
                    tab.loading = false
                    tab.loadError = "Browser renderer restarted. Tap Retry to reload."
                }
                return true
            }
        }

        tab.webView = wv
        refreshDocumentStartScripts(tab, callbacks)
        return wv
    }

    fun refreshDocumentStartScripts(
        tab: LiveBrowserTab,
        callbacks: BrowserTabHostCallbacks
    ) {
        val wv = tab.webView ?: return
        tab.docStartHandles = BrowserWebViewEngine.installDocumentStartScripts(
            webView = wv,
            previous = tab.docStartHandles,
            seed = tab.sessionSeed,
            config = callbacks.getSettings(),
            trustedDomains = callbacks.getTrustedDomains(),
            desktopMode = tab.desktopMode,
            shieldPausedForTab = tab.shieldPaused,
            installConsoleHook = true
        )
    }

    fun loadUrlInTab(
        context: Context,
        tab: LiveBrowserTab,
        rawInput: String,
        callbacks: BrowserTabHostCallbacks
    ) {
        val cfg = callbacks.getSettings()
        val normalized = SecureBrowserPolicy.normalizeBrowserInputUrl(rawInput, cfg.searchEngine) ?: return
        val trustedDomains = callbacks.getTrustedDomains()
        val isTrusted = SecureBrowserPolicy.isTrustedFirstPartyUrl(normalized, trustedDomains)

        var target = normalized
        if (!isTrusted && cfg.shieldEnabled && !tab.shieldPaused) {
            if (cfg.stripTrackingParams) {
                target = SecureBrowserPolicy.stripTrackingParams(target)
            }
            if (cfg.httpsOnlyUpgrade && target.startsWith("http://", true)) {
                val upgraded = SecureBrowserPolicy.upgradeToHttpsIfSafe(target)
                if (upgraded != target) {
                    tab.lastHttpFallbackUrlRef.set(target)
                    target = upgraded
                }
            }
        }

        val wv = tab.webView ?: createWebView(context, tab, callbacks)
        tab.loadError = null
        tab.loading = true
        tab.readerArticle = null
        tab.url = SecureBrowserPolicy.redactSensitiveUrlFragment(target)
        tab.currentPageUrlRef.set(target)

        refreshDocumentStartScripts(tab, callbacks)
        BrowserWebViewEngine.applyUrlPolicy(
            webView = wv,
            targetUrl = target,
            defaultUserAgent = tab.defaultUserAgent,
            config = cfg,
            trustedDomains = trustedDomains,
            desktopMode = tab.desktopMode,
            zoomPercent = tab.zoomPercent,
            shieldPausedForTab = tab.shieldPaused,
            isGhost = tab.isGhost
        )

        val activeSso = callbacks.getSsoPayload()
        if (activeSso != null && !tab.isGhost && WannlabsWebViewSso.isEligibleSsoTarget(target)) {
            val freshNonce = UUID.randomUUID().toString()
            tab.bootstrapNonceRef.set(freshNonce)
            wv.loadUrl(WannlabsWebViewSso.buildUniqueBootstrapUrl(WannlabsWebViewSso.BOOTSTRAP_URL, freshNonce))
        } else if (!isTrusted && cfg.shieldEnabled && !tab.shieldPaused) {
            wv.loadUrl(target, SecureBrowserPolicy.privacyHeaders(cfg.fingerprintProfile, tab.desktopMode))
        } else {
            wv.loadUrl(target)
        }
    }

    private fun isInternalBlank(url: String): Boolean {
        val low = url.trim().lowercase()
        return low == "about:blank" || low.startsWith("data:") || low.startsWith("javascript:")
    }

    private fun syntheticHtmlResponse(html: String): WebResourceResponse =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            WebResourceResponse(
                "text/html",
                "utf-8",
                200,
                "OK",
                mapOf(
                    "Cache-Control" to "no-store, no-cache, must-revalidate, max-age=0",
                    "Pragma" to "no-cache",
                    "Expires" to "0",
                    "Content-Type" to "text/html; charset=utf-8"
                ),
                ByteArrayInputStream(html.toByteArray(Charsets.UTF_8))
            )
        } else {
            WebResourceResponse("text/html", "utf-8", ByteArrayInputStream(html.toByteArray(Charsets.UTF_8)))
        }
}
