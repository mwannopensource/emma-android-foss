package com.wannlabs.emma.ui.components

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.wannlabs.emma.auth.WannlabsWebViewSso
import com.wannlabs.emma.browser.BrowserWebViewEngine
import com.wannlabs.emma.browser.OlvieBrowserActivity
import com.wannlabs.emma.core.EmmaApp
import com.wannlabs.emma.core.SecureBrowserPolicy
import com.wannlabs.emma.ui.theme.EmmaColors
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayInputStream
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference
import kotlin.random.Random

/**
 * Dual-mode in-app browser for Emma Android:
 * - Trusted Wannlabs origins (`*.wannlabs.com`, `*.getopensign.com`, user-approved domains)
 *   bypass anti-fingerprinting, keep third-party bridge cookies enabled, and receive automatic
 *   real-origin Wannlabs SSO via shouldInterceptRequest bootstrap (never loadDataWithBaseURL).
 * - External third-party sites automatically run with Anti-Fingerprinting Shield,
 *   tracker/fingerprinter blocking, generic Chrome UA, stripped permissions, and New Identity wipe.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun SecureBrowserDialog(
    title: String,
    initialUrl: String,
    secureBrowserEnabled: Boolean = true,
    antiFingerprinting: Boolean = true,
    blockTrackers: Boolean = true,
    trustedDomains: List<String> = emptyList(),
    appMode: Boolean = false,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val container = remember(context) { EmmaApp.containerOf(context) }
    var currentUrl by remember(initialUrl) { mutableStateOf(initialUrl) }
    var urlDraft by remember(initialUrl) { mutableStateOf(redactUrlToken(initialUrl)) }
    var loading by remember(initialUrl) { mutableStateOf(true) }
    var loadError by remember(initialUrl) { mutableStateOf<String?>(null) }
    var blockedTrackers by remember(initialUrl) { mutableIntStateOf(0) }
    var sessionSeed by remember(initialUrl) { mutableIntStateOf(Random.nextInt(100, 9900)) }
    var visitedUntrusted by remember(initialUrl) {
        mutableStateOf(!SecureBrowserPolicy.isTrustedFirstPartyUrl(initialUrl, trustedDomains))
    }
    var webViewRef by remember(initialUrl) { mutableStateOf<WebView?>(null) }
    var webViewNonce by remember(initialUrl) { mutableIntStateOf(0) }
    var canGoBackState by remember(initialUrl) { mutableStateOf(false) }
    var showFullBrowserBar by remember(initialUrl, appMode) { mutableStateOf(!appMode) }
    var defaultUserAgent by remember { mutableStateOf<String?>(null) }
    var ssoSessionJson by remember(initialUrl) { mutableStateOf<String?>(null) }
    var ssoReady by remember(initialUrl) { mutableStateOf(!WannlabsWebViewSso.isEligibleSsoTarget(initialUrl)) }
    var ssoUserEmail by remember { mutableStateOf(container.storage.getUser()?.email.orEmpty()) }
    val bootstrapNonceRef = remember(initialUrl) { AtomicReference(UUID.randomUUID().toString()) }

    // Thread-safe mirrors read from Chromium IO thread inside shouldInterceptRequest
    val currentPageUrlRef = remember(initialUrl) { AtomicReference(initialUrl) }
    val ssoPayloadRef = remember(initialUrl) { AtomicReference<Pair<String, String>?>(null) }

    // File upload support for Wannlabs Drive, Docs, Image, PDF, Forms, etc.
    var pendingFileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    val fileChooserLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val cb = pendingFileCallback
        pendingFileCallback = null
        if (cb != null) {
            val uris = if (result.resultCode == Activity.RESULT_OK) {
                val data = result.data
                val clip = data?.clipData
                when {
                    clip != null && clip.itemCount > 0 ->
                        Array(clip.itemCount) { idx -> clip.getItemAt(idx).uri }
                    data?.data != null -> arrayOf(data.data!!)
                    else -> WebChromeClient.FileChooserParams.parseResult(result.resultCode, data)
                }
            } else null
            cb.onReceiveValue(uris)
        }
    }

    // Refresh & prepare Emma's Wannlabs SSO session with strict timeout safety so WebView NEVER stalls
    LaunchedEffect(initialUrl) {
        try {
            if (WannlabsWebViewSso.isEligibleSsoTarget(initialUrl) && container.authRepository.isSignedIn()) {
                val freshToken = withTimeoutOrNull(4_000L) {
                    runCatching { container.authRepository.getValidAccessToken() }.getOrNull()
                } ?: container.storage.getAccessToken()
                val refresh = container.storage.getRefreshToken()
                val expMs = container.storage.getTokenExpiresAtMs()
                val user = container.storage.getUser()
                ssoUserEmail = user?.email.orEmpty()
                if (!freshToken.isNullOrBlank()) {
                    val json = WannlabsWebViewSso.buildSessionJson(freshToken, refresh, expMs, user)
                    ssoSessionJson = json
                    ssoPayloadRef.set(freshToken to json)
                    runCatching {
                        val cm = CookieManager.getInstance()
                        cm.setAcceptCookie(true)
                        cm.setCookie("https://wannlabs.com", WannlabsWebViewSso.SIGNED_IN_COOKIE)
                        cm.flush()
                    }
                }
            }
        } catch (_: Throwable) {
            // Never block WebView launch if token refresh throws
        } finally {
            ssoReady = true
        }
    }

    val isTrusted = SecureBrowserPolicy.isTrustedFirstPartyUrl(currentUrl, trustedDomains)
    val shieldActive = !isTrusted && secureBrowserEnabled

    fun configureWebViewForUrl(wv: WebView, targetUrl: String) {
        // Ignore synthetic / blank navigations so we never accidentally downgrade a trusted session
        if (isInternalBlankUrl(targetUrl)) return
        val trusted = SecureBrowserPolicy.isTrustedFirstPartyUrl(targetUrl, trustedDomains)
        if (!trusted) visitedUntrusted = true
        val browserCfg = container.storage.getBrowserSettings().copy(
            shieldEnabled = secureBrowserEnabled,
            antiFingerprinting = antiFingerprinting,
            blockTrackers = blockTrackers
        )
        BrowserWebViewEngine.applyUrlPolicy(
            webView = wv,
            targetUrl = targetUrl,
            defaultUserAgent = defaultUserAgent,
            config = browserCfg,
            trustedDomains = trustedDomains,
            desktopMode = browserCfg.defaultDesktopMode,
            zoomPercent = browserCfg.defaultZoomPercent,
            shieldPausedForTab = false,
            isGhost = false
        )
    }

    fun navigateTo(raw: String) {
        val normalized = SecureBrowserPolicy.normalizeBrowserInputUrl(raw) ?: return
        val wv = webViewRef ?: return
        loadError = null
        loading = true
        currentUrl = normalized
        currentPageUrlRef.set(normalized)
        urlDraft = redactUrlToken(normalized)
        configureWebViewForUrl(wv, normalized)
        val trusted = SecureBrowserPolicy.isTrustedFirstPartyUrl(normalized, trustedDomains)
        if (!trusted && secureBrowserEnabled) {
            wv.loadUrl(normalized, SecureBrowserPolicy.privacyHeaders())
        } else {
            wv.loadUrl(normalized)
        }
    }

    fun reloadCurrent() {
        loadError = null
        loading = true
        val wv = webViewRef
        if (wv == null) {
            webViewNonce += 1
            return
        }
        val target = if (WannlabsWebViewSso.isBootstrapUrl(currentUrl) || isInternalBlankUrl(currentUrl)) {
            initialUrl
        } else {
            currentUrl
        }
        val activeSso = ssoPayloadRef.get()
        if (activeSso != null && WannlabsWebViewSso.isEligibleSsoTarget(target) && target == initialUrl) {
            val freshNonce = UUID.randomUUID().toString()
            bootstrapNonceRef.set(freshNonce)
            wv.loadUrl(WannlabsWebViewSso.buildUniqueBootstrapUrl(WannlabsWebViewSso.BOOTSTRAP_URL, freshNonce))
        } else {
            wv.loadUrl(target)
        }
    }

    fun resetPrivateIdentity() {
        val wv = webViewRef ?: return
        sessionSeed = Random.nextInt(100, 9900)
        blockedTrackers = 0
        wv.clearCache(true)
        wv.clearHistory()
        wv.clearFormData()
        navigateTo(currentUrl)
    }

    DisposableEffect(Unit) {
        onDispose {
            pendingFileCallback?.onReceiveValue(null)
            pendingFileCallback = null
            val wv = webViewRef
            if (wv != null && visitedUntrusted && secureBrowserEnabled) {
                runCatching {
                    wv.clearCache(true)
                    wv.clearHistory()
                    wv.clearFormData()
                }
            }
            runCatching { wv?.destroy() }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        BackHandler(enabled = true) {
            val wv = webViewRef
            if (wv != null && wv.canGoBack()) {
                wv.goBack()
            } else {
                onDismiss()
            }
        }
        val immersiveAppBar = appMode && isTrusted && !showFullBrowserBar
        Surface(modifier = Modifier.fillMaxSize(), color = EmmaColors.Background) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                if (immersiveAppBar) {
                    // Clean native-style Wannlabs App bar (no browser URL/chrome!)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(EmmaColors.Surface)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (canGoBackState) {
                            IconButton(
                                onClick = { webViewRef?.goBack() },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = "Back",
                                    tint = EmmaColors.TextPrimary,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.Rounded.VerifiedUser,
                            contentDescription = null,
                            tint = EmmaColors.Amber,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = title,
                            color = EmmaColors.TextPrimary,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            modifier = Modifier.weight(1f).padding(start = 4.dp)
                        )
                        if (ssoSessionJson != null) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = EmmaColors.Teal.copy(alpha = 0.16f)
                            ) {
                                Text(
                                    text = "SSO",
                                    color = EmmaColors.Teal,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                        IconButton(
                            onClick = { reloadCurrent() },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Refresh,
                                contentDescription = "Reload",
                                tint = EmmaColors.TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(onClick = onDismiss, modifier = Modifier.size(34.dp)) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Home",
                                tint = EmmaColors.TextPrimary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                } else {
                // Header: Back / Forward + Shield Pill + Editable URL bar + New Identity / Reload / Close
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(EmmaColors.Surface)
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    IconButton(
                        onClick = { if (webViewRef?.canGoBack() == true) webViewRef?.goBack() },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = EmmaColors.TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = { if (webViewRef?.canGoForward() == true) webViewRef?.goForward() },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = "Forward",
                            tint = EmmaColors.TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = EmmaColors.Background,
                        border = BorderStroke(
                            1.dp,
                            if (shieldActive) EmmaColors.Teal.copy(alpha = 0.45f) else EmmaColors.Border
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (isTrusted) Icons.Rounded.VerifiedUser else Icons.Rounded.Shield,
                                contentDescription = if (isTrusted) "Trusted App" else "Secure Browser",
                                tint = if (isTrusted) EmmaColors.Amber else EmmaColors.Teal,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            BasicTextField(
                                value = urlDraft,
                                onValueChange = { urlDraft = it },
                                singleLine = true,
                                textStyle = TextStyle(
                                    color = EmmaColors.TextPrimary,
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace
                                ),
                                cursorBrush = SolidColor(EmmaColors.Amber),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                                keyboardActions = KeyboardActions(onGo = { navigateTo(urlDraft) }),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    if (!isTrusted) {
                        IconButton(
                            onClick = { resetPrivateIdentity() },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                Icons.Rounded.RestartAlt,
                                contentDescription = "New Private Identity",
                                tint = EmmaColors.Teal,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                    IconButton(
                        onClick = { reloadCurrent() },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Refresh,
                            contentDescription = "Reload",
                            tint = EmmaColors.Amber,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = {
                            val targetUrl = if (WannlabsWebViewSso.isBootstrapUrl(currentUrl)) initialUrl else currentUrl
                            OlvieBrowserActivity.launch(context, redactUrlToken(targetUrl))
                            onDismiss()
                        },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            Icons.Rounded.OpenInBrowser,
                            contentDescription = "Open in full Olvie Browser",
                            tint = EmmaColors.Teal,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(34.dp)) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Close",
                            tint = EmmaColors.TextPrimary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }

                // Compact Trust / Anti-Fingerprint Status Strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            if (shieldActive) EmmaColors.Teal.copy(alpha = 0.12f)
                            else EmmaColors.SurfaceElevated
                        )
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = when {
                            isTrusted && ssoSessionJson != null ->
                                "$title · Wannlabs SSO (${ssoUserEmail.ifBlank { "Signed in" }})"
                            isTrusted -> "$title · Trusted First-Party App"
                            shieldActive -> "Private Browser · Anti-Fingerprinting ON" +
                                if (blockedTrackers > 0) " · $blockedTrackers blocked" else ""
                            else -> "External Site · Anti-Fingerprinting paused"
                        },
                        color = if (shieldActive) EmmaColors.Teal else EmmaColors.TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
                }

                if (loading) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().height(2.dp),
                        color = if (shieldActive) EmmaColors.Teal else EmmaColors.Orange,
                        trackColor = EmmaColors.Surface
                    )
                }

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    if (ssoReady) {
                        androidx.compose.runtime.key(webViewNonce) {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                WebView(ctx).apply {
                                    layoutParams = ViewGroup.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT
                                    )
                                    setBackgroundColor(android.graphics.Color.parseColor("#0E0F13"))
                                    defaultUserAgent = settings.userAgentString
                                    BrowserWebViewEngine.applyBaseSettings(this)
                                    settings.setSupportMultipleWindows(false)
                                    val dialogCfg = container.storage.getBrowserSettings().copy(
                                        shieldEnabled = secureBrowserEnabled,
                                        antiFingerprinting = antiFingerprinting,
                                        blockTrackers = blockTrackers
                                    )
                                    BrowserWebViewEngine.installDocumentStartScripts(
                                        webView = this,
                                        previous = null,
                                        seed = sessionSeed,
                                        config = dialogCfg,
                                        trustedDomains = trustedDomains,
                                        desktopMode = dialogCfg.defaultDesktopMode,
                                        shieldPausedForTab = false,
                                        installConsoleHook = false
                                    )

                                    webChromeClient = object : WebChromeClient() {
                                        override fun onGeolocationPermissionsShowPrompt(
                                            origin: String?,
                                            callback: GeolocationPermissions.Callback?
                                        ) {
                                            val allow = SecureBrowserPolicy.isTrustedFirstPartyUrl(origin, trustedDomains)
                                            callback?.invoke(origin, allow, false)
                                        }

                                        override fun onPermissionRequest(request: PermissionRequest?) {
                                            val origin = request?.origin?.toString()
                                            if (SecureBrowserPolicy.isTrustedFirstPartyUrl(origin, trustedDomains)) {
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
                                            pendingFileCallback?.onReceiveValue(null)
                                            pendingFileCallback = filePathCallback
                                            val intent = runCatching { fileChooserParams?.createIntent() }.getOrNull()
                                                ?: Intent(Intent.ACTION_GET_CONTENT).apply {
                                                    addCategory(Intent.CATEGORY_OPENABLE)
                                                    type = "*/*"
                                                }
                                            return runCatching {
                                                fileChooserLauncher.launch(intent)
                                                true
                                            }.getOrElse {
                                                pendingFileCallback?.onReceiveValue(null)
                                                pendingFileCallback = null
                                                false
                                            }
                                        }
                                    }

                                    webViewClient = object : WebViewClient() {
                                        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                            loading = true
                                            if (url.isNullOrBlank() || isInternalBlankUrl(url)) return
                                            if (!WannlabsWebViewSso.isBootstrapUrl(url)) {
                                                loadError = null
                                                currentUrl = url
                                                currentPageUrlRef.set(url)
                                                urlDraft = redactUrlToken(url)
                                            }
                                            view?.let { configureWebViewForUrl(it, url) }
                                            val activeSso = ssoPayloadRef.get()?.second
                                            if (activeSso != null && WannlabsWebViewSso.isEligibleSsoTarget(url)) {
                                                if (!WannlabsWebViewSso.isBootstrapUrl(url)) {
                                                    view?.evaluateJavascript(WannlabsWebViewSso.buildOriginSeedJs(activeSso), null)
                                                }
                                            } else if (secureBrowserEnabled && !SecureBrowserPolicy.isTrustedFirstPartyUrl(url, trustedDomains)) {
                                                val js = SecureBrowserPolicy.buildAntiFingerprintJs(
                                                    seed = sessionSeed,
                                                    antiFingerprinting = antiFingerprinting,
                                                    blockWebRtcLeaks = true
                                                )
                                                view?.evaluateJavascript(js, null)
                                            }
                                        }

                                        override fun onPageFinished(view: WebView?, url: String?) {
                                            canGoBackState = view?.canGoBack() == true
                                            if (!WannlabsWebViewSso.isBootstrapUrl(url)) {
                                                loading = false
                                            }
                                            if (!url.isNullOrBlank() && !isInternalBlankUrl(url) &&
                                                secureBrowserEnabled &&
                                                !SecureBrowserPolicy.isTrustedFirstPartyUrl(url, trustedDomains)
                                            ) {
                                                val js = SecureBrowserPolicy.buildAntiFingerprintJs(
                                                    seed = sessionSeed,
                                                    antiFingerprinting = antiFingerprinting,
                                                    blockWebRtcLeaks = true
                                                )
                                                view?.evaluateJavascript(js, null)
                                            }
                                        }

                                        override fun shouldInterceptRequest(
                                            view: WebView?,
                                            request: WebResourceRequest?
                                        ): WebResourceResponse? {
                                            val reqUrl = request?.url?.toString()
                                            val activeSso = ssoPayloadRef.get()
                                            if (activeSso != null && request?.isForMainFrame == true && reqUrl != null) {
                                                val cleanReq = reqUrl.substringBefore('?').substringBefore('#')
                                                if (cleanReq.equals(WannlabsWebViewSso.BOOTSTRAP_URL, ignoreCase = true)) {
                                                    val nextUrl = WannlabsWebViewSso.resolvePostBootstrapTarget(
                                                        targetUrl = initialUrl,
                                                        accessToken = activeSso.first,
                                                        nonce = bootstrapNonceRef.get()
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
                                                    val html = WannlabsWebViewSso.buildBootstrapHtml(
                                                        sessionJson = activeSso.second,
                                                        targetUrl = initialUrl,
                                                        storageKey = WannlabsWebViewSso.SUPABASE_AUTH_STORAGE_KEY,
                                                        setSignedInCookie = true
                                                    )
                                                    return syntheticHtmlResponse(html)
                                                }
                                            }

                                            if (secureBrowserEnabled && blockTrackers &&
                                                SecureBrowserPolicy.isTrackerUrl(reqUrl, currentPageUrlRef.get(), trustedDomains)
                                            ) {
                                                post { blockedTrackers += 1 }
                                                return WebResourceResponse(
                                                    "text/plain",
                                                    "utf-8",
                                                    ByteArrayInputStream(ByteArray(0))
                                                )
                                            }
                                            return super.shouldInterceptRequest(view, request)
                                        }

                                        override fun shouldOverrideUrlLoading(
                                            view: WebView?,
                                            request: WebResourceRequest?
                                        ): Boolean {
                                            // Always allow embedded subframes (drive-bridge.html, editor /app/index.html, blob:, about:blank)
                                            if (request?.isForMainFrame == false) return false
                                            val next = request?.url?.toString() ?: return true
                                            if (!SecureBrowserPolicy.isSafeNavigationUrl(next)) return true
                                            if (!WannlabsWebViewSso.isBootstrapUrl(next)) {
                                                currentUrl = next
                                                currentPageUrlRef.set(next)
                                                urlDraft = redactUrlToken(next)
                                            }
                                            view?.let { configureWebViewForUrl(it, next) }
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
                                            val desc = error?.description?.toString()?.ifBlank { null }
                                                ?: "Couldn't load this page."
                                            // Ignore normal redirect cancellations from location.replace
                                            if (desc.contains("ERR_ABORTED", ignoreCase = true)) return
                                            post {
                                                loading = false
                                                loadError = "$desc ($failedUrl)"
                                            }
                                        }

                                        override fun onRenderProcessGone(
                                            view: WebView?,
                                            detail: RenderProcessGoneDetail?
                                        ): Boolean {
                                            post {
                                                webViewRef = null
                                                loading = false
                                                loadError = "Browser process restarted. Tap Retry to reload $title."
                                            }
                                            return true
                                        }
                                    }

                                    webViewRef = this
                                    configureWebViewForUrl(this, initialUrl)
                                    val activeSso = ssoPayloadRef.get()
                                    if (activeSso != null && WannlabsWebViewSso.isEligibleSsoTarget(initialUrl)) {
                                        // Unique per-launch real https://wannlabs.com origin URL so Chromium never serves a cached redirect!
                                        val freshNonce = UUID.randomUUID().toString()
                                        bootstrapNonceRef.set(freshNonce)
                                        loadUrl(WannlabsWebViewSso.buildUniqueBootstrapUrl(WannlabsWebViewSso.BOOTSTRAP_URL, freshNonce))
                                    } else if (secureBrowserEnabled && !SecureBrowserPolicy.isTrustedFirstPartyUrl(initialUrl, trustedDomains)) {
                                        loadUrl(initialUrl, SecureBrowserPolicy.privacyHeaders())
                                    } else {
                                        loadUrl(initialUrl)
                                    }
                                }
                            }
                        )
                        }
                    } else {
                        Box(
                            modifier = Modifier.fillMaxSize().background(EmmaColors.Background),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator(
                                    color = EmmaColors.Orange,
                                    strokeWidth = 2.5.dp,
                                    modifier = Modifier.size(28.dp)
                                )
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = "Connecting to $title…",
                                    color = EmmaColors.TextSecondary,
                                    fontSize = 13.sp
                                )
                            }
                        }
                    }

                    // Friendly error overlay if DNS/network fails so users never see a dead blank screen
                    loadError?.let { err ->
                        Surface(
                            modifier = Modifier.fillMaxSize(),
                            color = EmmaColors.Background.copy(alpha = 0.96f)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(28.dp),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    Icons.Rounded.WarningAmber,
                                    contentDescription = null,
                                    tint = EmmaColors.Amber,
                                    modifier = Modifier.size(40.dp)
                                )
                                Spacer(Modifier.height(12.dp))
                                Text(
                                    text = "Couldn't load $title",
                                    color = EmmaColors.TextPrimary,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = err,
                                    color = EmmaColors.TextSecondary,
                                    fontSize = 12.5.sp,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.height(18.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Button(
                                        onClick = { reloadCurrent() },
                                        colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Orange)
                                    ) {
                                        Text("Retry", color = EmmaColors.OnAccent, fontWeight = FontWeight.Bold)
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            runCatching {
                                                context.startActivity(
                                                    Intent(Intent.ACTION_VIEW, Uri.parse(redactUrlToken(initialUrl)))
                                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                )
                                            }
                                        },
                                        border = BorderStroke(1.dp, EmmaColors.Border)
                                    ) {
                                        Text("Open in Browser", color = EmmaColors.TextPrimary)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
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
        WebResourceResponse(
            "text/html",
            "utf-8",
            ByteArrayInputStream(html.toByteArray(Charsets.UTF_8))
        )
    }

private fun isInternalBlankUrl(url: String): Boolean {
    val low = url.trim().lowercase()
    return low == "about:blank" || low.startsWith("data:") || low.startsWith("javascript:")
}

private fun redactUrlToken(url: String): String {
    val idx = url.indexOf("#wl_at=")
    return if (idx >= 0) url.substring(0, idx) else url
}
