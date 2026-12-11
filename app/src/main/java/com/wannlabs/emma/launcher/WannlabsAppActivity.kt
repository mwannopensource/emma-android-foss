package com.wannlabs.emma.launcher

import android.annotation.SuppressLint
import android.app.Activity
import android.app.ActivityManager
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.wannlabs.emma.auth.WannlabsWebViewSso
import com.wannlabs.emma.core.EmmaApp
import com.wannlabs.emma.core.SecureBrowserPolicy
import com.wannlabs.emma.ui.components.SecureBrowserDialog
import com.wannlabs.emma.ui.theme.EmmaColors
import com.wannlabs.emma.ui.theme.EmmaTheme
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayInputStream
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference

/**
 * Standalone full-screen native App Window for all 18 Wannlabs apps (Drive, Docs, Sheets,
 * Slides, Image, Photo Lab, Vector, PDF, Builder, Design, Layout, Video, Effects, Audio,
 * CAD, Forms, Mail, Calendar).
 *
 * - Runs as its own Android Recents task card (documentLaunchMode="intoExisting" + FLAG_ACTIVITY_NEW_DOCUMENT)
 *   so users can keep multiple Wannlabs apps open simultaneously and switch via Android Recents.
 * - Zero browser toolbar / URL bar — pure edge-to-edge native app viewport with branded launch splash.
 * - Automatic real-origin zero-relogin Wannlabs SSO using unique per-launch nonces.
 * - Native Android DownloadManager downloads, file chooser uploads, camera/mic permissions,
 *   and automatic Anti-Fingerprinting Shield popup if the user taps an external third-party link.
 */
class WannlabsAppActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val appKey = intent?.getStringExtra(EXTRA_APP_KEY).orEmpty().ifBlank {
            intent?.data?.host.orEmpty().ifBlank { "wannlabs" }
        }
        val appName = intent?.getStringExtra(EXTRA_APP_NAME).orEmpty().ifBlank { "Wannlabs" }
        val appUrl = intent?.getStringExtra(EXTRA_APP_URL).orEmpty().ifBlank { "https://wannlabs.com/app/" }

        applyRecentsTaskBranding(appName)

        val container = EmmaApp.containerOf(this)

        setContent {
            EmmaTheme {
                StandaloneWannlabsAppScreen(
                    appKey = appKey,
                    appName = appName,
                    targetUrl = appUrl,
                    container = container,
                    onExitApp = { finish() }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val nextName = intent.getStringExtra(EXTRA_APP_NAME)
        if (!nextName.isNullOrBlank()) {
            applyRecentsTaskBranding(nextName)
        }
    }

    @Suppress("DEPRECATION")
    private fun applyRecentsTaskBranding(label: String) {
        runCatching {
            val bg = Color(0xFF0E0F13).toArgb()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                setTaskDescription(
                    ActivityManager.TaskDescription.Builder()
                        .setLabel(label)
                        .setPrimaryColor(bg)
                        .build()
                )
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                setTaskDescription(ActivityManager.TaskDescription(label, 0, bg))
            } else {
                setTaskDescription(ActivityManager.TaskDescription(label, null, bg))
            }
        }
    }

    companion object {
        const val EXTRA_APP_KEY = "extra_wl_app_key"
        const val EXTRA_APP_NAME = "extra_wl_app_name"
        const val EXTRA_APP_URL = "extra_wl_app_url"

        fun launch(context: Context, appKey: String, appName: String, url: String) {
            val cleanKey = appKey.trim().lowercase().ifBlank { "wannlabs" }
            val intent = Intent(context, WannlabsAppActivity::class.java).apply {
                // Unique document URI per Wannlabs app gives each app its own Recents card & resumes existing window
                data = Uri.parse("wannlabs-app://$cleanKey")
                putExtra(EXTRA_APP_KEY, cleanKey)
                putExtra(EXTRA_APP_NAME, appName)
                putExtra(EXTRA_APP_URL, url)
                addFlags(Intent.FLAG_ACTIVITY_NEW_DOCUMENT or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun StandaloneWannlabsAppScreen(
    appKey: String,
    appName: String,
    targetUrl: String,
    container: com.wannlabs.emma.core.AppContainer,
    onExitApp: () -> Unit
) {
    val context = LocalContext.current
    val visual = remember(appKey) { LauncherCatalog.visualForWannlabs(appKey) }
    val trustedDomains = remember { container.storage.getSecureBrowserTrustedDomains() }

    var ssoReady by remember(targetUrl) { mutableStateOf(!WannlabsWebViewSso.isEligibleSsoTarget(targetUrl)) }
    var showSplash by remember(targetUrl) { mutableStateOf(true) }
    var progressLoading by remember(targetUrl) { mutableStateOf(true) }
    var loadError by remember(targetUrl) { mutableStateOf<String?>(null) }
    var webViewRef by remember(targetUrl) { mutableStateOf<WebView?>(null) }
    var webViewNonce by remember(targetUrl) { mutableIntStateOf(0) }
    var externalLinkPopup by remember { mutableStateOf<String?>(null) }

    val ssoPayloadRef = remember(targetUrl) { AtomicReference<Pair<String, String>?>(null) }
    val bootstrapNonceRef = remember(targetUrl) { AtomicReference(UUID.randomUUID().toString()) }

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
                    clip != null && clip.itemCount > 0 -> Array(clip.itemCount) { i -> clip.getItemAt(i).uri }
                    data?.data != null -> arrayOf(data.data!!)
                    else -> WebChromeClient.FileChooserParams.parseResult(result.resultCode, data)
                }
            } else null
            cb.onReceiveValue(uris)
        }
    }

    // Prepare Emma's live Wannlabs SSO session before booting the standalone WebView
    LaunchedEffect(targetUrl) {
        try {
            if (WannlabsWebViewSso.isEligibleSsoTarget(targetUrl) && container.authRepository.isSignedIn()) {
                val freshToken = withTimeoutOrNull(4_000L) {
                    runCatching { container.authRepository.getValidAccessToken() }.getOrNull()
                } ?: container.storage.getAccessToken()
                val refresh = container.storage.getRefreshToken()
                val expMs = container.storage.getTokenExpiresAtMs()
                val user = container.storage.getUser()
                if (!freshToken.isNullOrBlank()) {
                    val json = WannlabsWebViewSso.buildSessionJson(freshToken, refresh, expMs, user)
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
        } finally {
            ssoReady = true
        }
    }

    // Never leave the branded splash stuck indefinitely if a background resource hangs
    LaunchedEffect(ssoReady, webViewNonce) {
        if (ssoReady && showSplash) {
            kotlinx.coroutines.delay(5_500L)
            showSplash = false
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            pendingFileCallback?.onReceiveValue(null)
            pendingFileCallback = null
            runCatching { webViewRef?.destroy() }
        }
    }

    BackHandler(enabled = true) {
        when {
            externalLinkPopup != null -> externalLinkPopup = null
            webViewRef?.canGoBack() == true -> webViewRef?.goBack()
            else -> onExitApp()
        }
    }

    fun retryLoad() {
        loadError = null
        progressLoading = true
        showSplash = true
        val wv = webViewRef
        if (wv == null) {
            webViewNonce += 1
            return
        }
        val activeSso = ssoPayloadRef.get()
        if (activeSso != null && WannlabsWebViewSso.isEligibleSsoTarget(targetUrl)) {
            val fresh = UUID.randomUUID().toString()
            bootstrapNonceRef.set(fresh)
            wv.loadUrl(WannlabsWebViewSso.buildUniqueBootstrapUrl(WannlabsWebViewSso.BOOTSTRAP_URL, fresh))
        } else {
            wv.loadUrl(targetUrl)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0E0F13))
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        if (ssoReady) {
            key(targetUrl, webViewNonce) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            setBackgroundColor(android.graphics.Color.parseColor("#0E0F13"))
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            @Suppress("DEPRECATION")
                            settings.databaseEnabled = true
                            settings.allowFileAccess = false
                            settings.allowContentAccess = true
                            settings.mediaPlaybackRequiresUserGesture = false
                            settings.javaScriptCanOpenWindowsAutomatically = true
                            settings.setSupportMultipleWindows(false)
                            settings.loadWithOverviewMode = true
                            settings.useWideViewPort = true
                            settings.cacheMode = WebSettings.LOAD_DEFAULT
                            settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                            @Suppress("DEPRECATION")
                            settings.saveFormData = false

                            val cm = CookieManager.getInstance()
                            cm.setAcceptCookie(true)
                            cm.setAcceptThirdPartyCookies(this, true)

                            // Native Android DownloadManager for exporting/downloading files from Drive, Docs, PDF, Image
                            setDownloadListener { dlUrl, userAgent, contentDisposition, mimeType, _ ->
                                runCatching {
                                    val fileName = URLUtil.guessFileName(dlUrl, contentDisposition, mimeType)
                                    val req = DownloadManager.Request(Uri.parse(dlUrl)).apply {
                                        setMimeType(mimeType)
                                        addRequestHeader("User-Agent", userAgent)
                                        CookieManager.getInstance().getCookie(dlUrl)?.let { addRequestHeader("Cookie", it) }
                                        setTitle(fileName)
                                        setDescription("Downloading from $appName")
                                        setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                                        setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
                                    }
                                    val dm = ctx.getSystemService(DownloadManager::class.java)
                                    dm?.enqueue(req)
                                    Toast.makeText(ctx, "Downloading $fileName…", Toast.LENGTH_SHORT).show()
                                }.onFailure {
                                    runCatching {
                                        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(dlUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                    }
                                }
                            }

                            webChromeClient = object : WebChromeClient() {
                                override fun onGeolocationPermissionsShowPrompt(
                                    origin: String?,
                                    callback: GeolocationPermissions.Callback?
                                ) {
                                    callback?.invoke(origin, SecureBrowserPolicy.isTrustedFirstPartyUrl(origin, trustedDomains), false)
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
                                    progressLoading = true
                                    if (!url.isNullOrBlank() && !WannlabsWebViewSso.isBootstrapUrl(url)) {
                                        loadError = null
                                        val activeSso = ssoPayloadRef.get()?.second
                                        if (activeSso != null && WannlabsWebViewSso.isEligibleSsoTarget(url)) {
                                            view?.evaluateJavascript(WannlabsWebViewSso.buildOriginSeedJs(activeSso), null)
                                        }
                                    }
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    if (!WannlabsWebViewSso.isBootstrapUrl(url)) {
                                        progressLoading = false
                                        showSplash = false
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
                                                targetUrl = targetUrl,
                                                accessToken = activeSso.first,
                                                nonce = bootstrapNonceRef.get()
                                            )
                                            val html = WannlabsWebViewSso.buildBootstrapHtml(
                                                sessionJson = activeSso.second,
                                                targetUrl = nextUrl,
                                                storageKey = WannlabsWebViewSso.SESSION_STORAGE_KEY,
                                                setSignedInCookie = true
                                            )
                                            return standaloneBootstrapResponse(html)
                                        }
                                        if (cleanReq.equals(WannlabsWebViewSso.BUILD_BOOTSTRAP_URL, ignoreCase = true)) {
                                            val html = WannlabsWebViewSso.buildBootstrapHtml(
                                                sessionJson = activeSso.second,
                                                targetUrl = targetUrl,
                                                storageKey = WannlabsWebViewSso.SUPABASE_AUTH_STORAGE_KEY,
                                                setSignedInCookie = true
                                            )
                                            return standaloneBootstrapResponse(html)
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
                                    if (!SecureBrowserPolicy.isSafeNavigationUrl(next)) return true
                                    // Keep all Wannlabs & OpenSign SSO traffic inside the standalone app;
                                    // open external third-party links in Emma's Anti-Fingerprinting Shield popup
                                    if (!SecureBrowserPolicy.isTrustedFirstPartyUrl(next, trustedDomains)) {
                                        post { externalLinkPopup = next }
                                        return true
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
                                    val desc = error?.description?.toString()?.ifBlank { null }
                                        ?: "Couldn't load $appName."
                                    if (desc.contains("ERR_ABORTED", ignoreCase = true)) return
                                    post {
                                        progressLoading = false
                                        showSplash = false
                                        loadError = desc
                                    }
                                }

                                override fun onRenderProcessGone(
                                    view: WebView?,
                                    detail: RenderProcessGoneDetail?
                                ): Boolean {
                                    post {
                                        webViewRef = null
                                        progressLoading = false
                                        showSplash = false
                                        loadError = "$appName restarted. Tap Retry to continue."
                                    }
                                    return true
                                }
                            }

                            webViewRef = this
                            val activeSso = ssoPayloadRef.get()
                            if (activeSso != null && WannlabsWebViewSso.isEligibleSsoTarget(targetUrl)) {
                                val fresh = UUID.randomUUID().toString()
                                bootstrapNonceRef.set(fresh)
                                loadUrl(WannlabsWebViewSso.buildUniqueBootstrapUrl(WannlabsWebViewSso.BOOTSTRAP_URL, fresh))
                            } else {
                                loadUrl(targetUrl)
                            }
                        }
                    }
                )
            }
        }

        // Ultra-thin loading bar at very top edge while navigating (disappears completely when idle)
        if (progressLoading && !showSplash) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .align(Alignment.TopCenter),
                color = visual.accent,
                trackColor = Color.Transparent
            )
        }

        // Native Branded Launch Splash (fades out cleanly as soon as the app loads)
        AnimatedVisibility(
            visible = showSplash && loadError == null,
            exit = fadeOut()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF0E0F13)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(76.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(visual.accent.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = visual.accent.copy(alpha = 0.18f),
                            border = BorderStroke(1.5.dp, visual.accent.copy(alpha = 0.6f)),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(visual.icon, null, tint = visual.accent, modifier = Modifier.size(38.dp))
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = appName,
                        color = EmmaColors.TextPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Spacer(Modifier.height(14.dp))
                    CircularProgressIndicator(
                        color = visual.accent,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }

        // Clean Offline / Retry Recovery Screen
        loadError?.let { err ->
            Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF0E0F13)) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(28.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(Icons.Rounded.WarningAmber, null, tint = EmmaColors.Amber, modifier = Modifier.size(42.dp))
                    Spacer(Modifier.height(12.dp))
                    Text("Couldn't open $appName", color = EmmaColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Text(err, color = EmmaColors.TextSecondary, fontSize = 13.sp, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(20.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { retryLoad() },
                            colors = ButtonDefaults.buttonColors(containerColor = visual.accent, contentColor = EmmaColors.OnAccent)
                        ) {
                            Text("Retry", fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = onExitApp,
                            border = BorderStroke(1.dp, EmmaColors.Border)
                        ) {
                            Text("Close", color = EmmaColors.TextPrimary)
                        }
                    }
                }
            }
        }

        // External third-party link clicked inside a Wannlabs app -> opens in Emma's Private Browser
        externalLinkPopup?.let { extUrl ->
            key(extUrl) {
                SecureBrowserDialog(
                    title = "External Link",
                    initialUrl = extUrl,
                    secureBrowserEnabled = container.storage.isSecureBrowserEnabled(),
                    antiFingerprinting = container.storage.isSecureBrowserAntiFingerprint(),
                    blockTrackers = container.storage.isSecureBrowserBlockTrackers(),
                    trustedDomains = trustedDomains,
                    appMode = false,
                    onDismiss = { externalLinkPopup = null }
                )
            }
        }
    }
}

private fun standaloneBootstrapResponse(html: String): WebResourceResponse =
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
