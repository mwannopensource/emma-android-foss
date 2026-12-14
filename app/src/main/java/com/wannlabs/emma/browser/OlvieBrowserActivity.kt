package com.wannlabs.emma.browser

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BorderColor
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.wannlabs.emma.auth.WannlabsWebViewSso
import com.wannlabs.emma.core.DefaultRoleHelper
import com.wannlabs.emma.core.EmmaApp
import com.wannlabs.emma.core.SecureBrowserPolicy
import com.wannlabs.emma.ui.theme.EmmaColors
import com.wannlabs.emma.ui.theme.EmmaTheme
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.net.URI
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference
import kotlin.random.Random

/**
 * Full-featured standalone Olvie Private Browser Activity:
 * - Multi-tab browsing (Regular tabs + ephemeral isolated Ghost tabs)
 * - AES-256 local encrypted History, Bookmarks, and Saved Text Highlights
 * - Hardened Anti-Fingerprinting (WebKit X-Requested-With strip, HTTP Sec-CH-UA Client Hint spoofing,
 *   document-start Canvas/WebGL/Audio/Sensors/Screen/Timezone/WebRTC masking)
 * - Desktop View, Pinch + Stepper Zoom, Text Highlighting, Reading Mode, Find in Page,
 *   Live Web Console + JS REPL + Network/Blocked Monitor + Fingerprint Audit, and Full Browser Settings.
 */
class OlvieBrowserActivity : ComponentActivity() {

    private val incomingUrlSignal = mutableStateOf<IncomingBrowserRequest?>(null)

    private data class IncomingBrowserRequest(
        val id: Long,
        val url: String?,
        val ghost: Boolean,
        val openSettings: Boolean
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        consumeIntent(intent)

        val container = EmmaApp.containerOf(this)
        setContent {
            EmmaTheme {
                OlvieBrowserScreen(
                    activity = this@OlvieBrowserActivity,
                    container = container,
                    incomingRequest = incomingUrlSignal.value,
                    onConsumeIncoming = { incomingUrlSignal.value = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeIntent(intent)
    }

    private fun consumeIntent(intent: Intent?) {
        if (intent == null) return
        val extraUrl = intent.getStringExtra(EXTRA_URL)?.trim()?.takeIf { it.isNotBlank() }
        val dataUrl = intent.dataString?.trim()?.takeIf {
            it.startsWith("http://", true) || it.startsWith("https://", true)
        }
        val url = extraUrl ?: dataUrl
        val ghost = intent.getBooleanExtra(EXTRA_GHOST_TAB, false)
        val openSettings = intent.getBooleanExtra(EXTRA_OPEN_SETTINGS, false)
        if (url != null || ghost || openSettings) {
            incomingUrlSignal.value = IncomingBrowserRequest(
                id = System.nanoTime(),
                url = url,
                ghost = ghost,
                openSettings = openSettings
            )
        }
    }

    companion object {
        const val EXTRA_URL = "extra_olvie_browser_url"
        const val EXTRA_GHOST_TAB = "extra_olvie_browser_ghost"
        const val EXTRA_OPEN_SETTINGS = "extra_olvie_browser_open_settings"

        fun launch(
            context: Context,
            url: String? = null,
            ghost: Boolean = false,
            openSettings: Boolean = false
        ) {
            val intent = Intent(context, OlvieBrowserActivity::class.java).apply {
                if (!url.isNullOrBlank()) putExtra(EXTRA_URL, url)
                if (ghost) putExtra(EXTRA_GHOST_TAB, true)
                if (openSettings) putExtra(EXTRA_OPEN_SETTINGS, true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(intent) }
        }
    }

    @Composable
    private fun OlvieBrowserScreen(
        activity: ComponentActivity,
        container: com.wannlabs.emma.core.AppContainer,
        incomingRequest: IncomingBrowserRequest?,
        onConsumeIncoming: () -> Unit
    ) {
        val storage = container.storage
        val clipboard = LocalClipboardManager.current
        val focusManager = LocalFocusManager.current

        var settings by remember { mutableStateOf(storage.getBrowserSettings()) }
        var trustedDomains by remember { mutableStateOf(storage.getSecureBrowserTrustedDomains()) }
        var history by remember { mutableStateOf(storage.getBrowserHistory()) }
        var bookmarks by remember { mutableStateOf(storage.getBrowserBookmarks()) }
        var highlights by remember { mutableStateOf(storage.getBrowserHighlights()) }

        val tabs = remember {
            mutableStateListOf<LiveBrowserTab>().apply {
                val restored = if (settings.persistTabs) storage.getBrowserTabs() else emptyList()
                if (restored.isNotEmpty()) {
                    restored.forEach { rec ->
                        add(
                            LiveBrowserTab(
                                id = rec.id,
                                initialUrl = rec.url,
                                initialTitle = rec.title,
                                isGhost = false,
                                initialDesktopMode = rec.desktopMode,
                                initialZoomPercent = rec.zoomPercent,
                                initialShieldPaused = rec.shieldPaused
                            )
                        )
                    }
                } else {
                    add(
                        LiveBrowserTab(
                            initialUrl = settings.homepageUrl.trim(),
                            initialTitle = "New Tab",
                            isGhost = false,
                            initialDesktopMode = settings.defaultDesktopMode,
                            initialZoomPercent = settings.defaultZoomPercent
                        )
                    )
                }
            }
        }
        var activeTabId by remember {
            mutableStateOf(
                storage.getBrowserActiveTabId()?.takeIf { saved -> tabs.any { it.id == saved } }
                    ?: tabs.first().id
            )
        }

        // UI Overlay states
        var showTabsSheet by remember { mutableStateOf(false) }
        var vaultTabOpen by remember { mutableStateOf<VaultTab?>(null) }
        var showMenuDialog by remember { mutableStateOf(false) }
        var showShieldSheet by remember { mutableStateOf(false) }
        var showSettingsSheet by remember { mutableStateOf(false) }
        var showZoomBar by remember { mutableStateOf(false) }
        var showFindBar by remember { mutableStateOf(false) }
        var findQuery by remember { mutableStateOf("") }
        var findMatchSummary by remember { mutableStateOf("") }
        var highlightMode by remember { mutableStateOf(false) }
        var tapParagraphHighlight by remember { mutableStateOf(false) }
        var activeHighlightColor by remember { mutableStateOf(HighlightColors.ALL.first()) }
        var consoleOpen by remember { mutableStateOf(false) }
        var consoleExpanded by remember { mutableStateOf(false) }
        var longPressLinkUrl by remember { mutableStateOf<String?>(null) }
        var roleTick by remember { mutableIntStateOf(0) }
        val isDefaultBrowser = remember(roleTick) { DefaultRoleHelper.isDefaultBrowser(activity) }

        val ssoPayloadRef = remember { AtomicReference<Pair<String, String>?>(null) }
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

        val defaultBrowserLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.StartActivityForResult()
        ) { roleTick += 1 }

        // Prepare optional Wannlabs SSO session in background without ever stalling browser startup
        LaunchedEffect(Unit) {
            if (container.authRepository.isSignedIn()) {
                val freshToken = withTimeoutOrNull(3_500L) {
                    runCatching { container.authRepository.getValidAccessToken() }.getOrNull()
                } ?: storage.getAccessToken()
                if (!freshToken.isNullOrBlank()) {
                    val json = WannlabsWebViewSso.buildSessionJson(
                        freshToken,
                        storage.getRefreshToken(),
                        storage.getTokenExpiresAtMs(),
                        storage.getUser()
                    )
                    ssoPayloadRef.set(freshToken to json)
                }
            }
        }

        fun persistTabsNow() {
            if (settings.persistTabs) {
                storage.setBrowserTabs(tabs.map { it.toRecord() }, activeTabId)
            } else {
                storage.setBrowserTabs(emptyList(), null)
            }
        }

        val activeTab = tabs.firstOrNull { it.id == activeTabId } ?: tabs.first()
        var urlDraft by remember(activeTab.id) { mutableStateOf(activeTab.url) }
        var urlBarFocused by remember { mutableStateOf(false) }

        LaunchedEffect(activeTab.url, urlBarFocused) {
            if (!urlBarFocused) {
                urlDraft = activeTab.url
            }
        }

        val hostCallbacks = remember {
            object : BrowserTabHostCallbacks {
                override fun getSettings(): BrowserSettingsConfig = settings
                override fun getTrustedDomains(): List<String> = trustedDomains
                override fun getSsoPayload(): Pair<String, String>? = ssoPayloadRef.get()
                override fun getHighlightsForUrl(url: String): List<BrowserHighlightItem> =
                    BrowserDataEngine.highlightsForUrl(highlights, url)

                override fun onRecordHistory(tab: LiveBrowserTab, url: String, title: String) {
                    val updated = BrowserDataEngine.recordHistoryVisit(
                        existing = history,
                        rawUrl = url,
                        rawTitle = title,
                        saveHistory = settings.saveHistory,
                        isGhost = tab.isGhost,
                        stripTracking = settings.stripTrackingParams
                    )
                    if (updated !== history) {
                        history = updated
                        storage.setBrowserHistory(updated)
                    }
                    persistTabsNow()
                }

                override fun onOpenUrlInNewTab(url: String, ghost: Boolean) {
                    val newTab = LiveBrowserTab(
                        initialUrl = url,
                        initialTitle = "Loading…",
                        isGhost = ghost,
                        initialDesktopMode = settings.defaultDesktopMode,
                        initialZoomPercent = settings.defaultZoomPercent
                    )
                    tabs.add(newTab)
                    activeTabId = newTab.id
                    BrowserWebViewFactory.loadUrlInTab(activity, newTab, url, this)
                    persistTabsNow()
                }

                override fun onTapHighlightCaptured(tab: LiveBrowserTab, id: String, text: String, colorHex: String) {
                    val updated = BrowserDataEngine.addHighlight(
                        existing = highlights,
                        rawUrl = tab.url,
                        pageTitle = tab.title,
                        quoteText = text,
                        colorHex = colorHex,
                        id = id
                    )
                    highlights = updated
                    storage.setBrowserHighlights(updated)
                    Toast.makeText(activity, "Highlight saved locally", Toast.LENGTH_SHORT).show()
                }

                override fun onLongPressLink(url: String) {
                    longPressLinkUrl = url
                }

                override fun onLaunchFileChooser(
                    callback: ValueCallback<Array<Uri>>,
                    params: WebChromeClient.FileChooserParams?
                ): Boolean {
                    pendingFileCallback?.onReceiveValue(null)
                    pendingFileCallback = callback
                    val intent = runCatching { params?.createIntent() }.getOrNull()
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

                override fun onDeepLinkIntent(url: String): Boolean {
                    return runCatching {
                        activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        true
                    }.getOrDefault(false)
                }
            }
        }

        fun openNewTab(url: String? = null, ghost: Boolean = false, highlightId: String? = null) {
            val targetUrl = url?.trim().orEmpty().ifBlank { if (!ghost) settings.homepageUrl.trim() else "" }
            val newTab = LiveBrowserTab(
                initialUrl = targetUrl,
                initialTitle = if (targetUrl.isBlank()) (if (ghost) "Ghost Tab" else "New Tab") else "Loading…",
                isGhost = ghost,
                initialDesktopMode = settings.defaultDesktopMode,
                initialZoomPercent = settings.defaultZoomPercent
            ).apply {
                pendingHighlightScrollId = highlightId
            }
            tabs.add(newTab)
            activeTabId = newTab.id
            if (targetUrl.isNotBlank()) {
                BrowserWebViewFactory.loadUrlInTab(activity, newTab, targetUrl, hostCallbacks)
            }
            persistTabsNow()
        }

        fun closeTab(tabId: String) {
            val idx = tabs.indexOfFirst { it.id == tabId }
            if (idx < 0) return
            val removed = tabs.removeAt(idx)
            removed.destroyWebView()
            if (removed.isGhost && tabs.none { it.isGhost }) {
                BrowserWebViewEngine.burnProfileData(null, BrowserWebViewEngine.PROFILE_GHOST_EPHEMERAL)
            }
            if (tabs.isEmpty()) {
                openNewTab(url = null, ghost = false)
            } else if (activeTabId == tabId) {
                activeTabId = tabs[idx.coerceAtMost(tabs.lastIndex)].id
            }
            persistTabsNow()
        }

        fun closeAllTabs(ghostOnly: Boolean) {
            val toClose = if (ghostOnly) tabs.filter { it.isGhost } else tabs.toList()
            toClose.forEach { it.destroyWebView() }
            tabs.removeAll(toClose)
            if (toClose.any { it.isGhost }) {
                BrowserWebViewEngine.burnProfileData(null, BrowserWebViewEngine.PROFILE_GHOST_EPHEMERAL)
            }
            if (tabs.isEmpty()) {
                openNewTab(url = null, ghost = false)
            } else if (tabs.none { it.id == activeTabId }) {
                activeTabId = tabs.first().id
            }
            persistTabsNow()
        }

        fun navigateActive(raw: String, highlightId: String? = null) {
            focusManager.clearFocus()
            activeTab.pendingHighlightScrollId = highlightId
            BrowserWebViewFactory.loadUrlInTab(activity, activeTab, raw, hostCallbacks)
            persistTabsNow()
        }

        fun reloadActive() {
            val wv = activeTab.webView
            if (wv == null && activeTab.url.isNotBlank()) {
                BrowserWebViewFactory.loadUrlInTab(activity, activeTab, activeTab.url, hostCallbacks)
            } else if (wv != null && activeTab.url.isNotBlank()) {
                BrowserWebViewFactory.refreshDocumentStartScripts(activeTab, hostCallbacks)
                BrowserWebViewEngine.applyUrlPolicy(
                    webView = wv,
                    targetUrl = activeTab.url,
                    defaultUserAgent = activeTab.defaultUserAgent,
                    config = settings,
                    trustedDomains = trustedDomains,
                    desktopMode = activeTab.desktopMode,
                    zoomPercent = activeTab.zoomPercent,
                    shieldPausedForTab = activeTab.shieldPaused,
                    isGhost = activeTab.isGhost
                )
                activeTab.loadError = null
                wv.reload()
            }
        }

        fun updateSettingsAndApply(next: BrowserSettingsConfig) {
            settings = next
            storage.setBrowserSettings(next)
            tabs.forEach { tab ->
                if (tab.webView != null) {
                    BrowserWebViewFactory.refreshDocumentStartScripts(tab, hostCallbacks)
                    if (tab.url.isNotBlank()) {
                        BrowserWebViewEngine.applyUrlPolicy(
                            webView = tab.webView!!,
                            targetUrl = tab.url,
                            defaultUserAgent = tab.defaultUserAgent,
                            config = next,
                            trustedDomains = trustedDomains,
                            desktopMode = tab.desktopMode,
                            zoomPercent = tab.zoomPercent,
                            shieldPausedForTab = tab.shieldPaused,
                            isGhost = tab.isGhost
                        )
                    }
                }
            }
            persistTabsNow()
        }

        fun toggleDesktopMode() {
            activeTab.desktopMode = !activeTab.desktopMode
            if (activeTab.url.isNotBlank()) {
                BrowserWebViewFactory.loadUrlInTab(activity, activeTab, activeTab.url, hostCallbacks)
            }
            persistTabsNow()
            Toast.makeText(
                activity,
                if (activeTab.desktopMode) "Desktop View enabled" else "Mobile View restored",
                Toast.LENGTH_SHORT
            ).show()
        }

        fun setTabZoom(nextZoom: Int) {
            val clamped = nextZoom.coerceIn(50, 250)
            activeTab.zoomPercent = clamped
            activeTab.webView?.settings?.textZoom = clamped
            persistTabsNow()
        }

        fun toggleReaderMode() {
            if (activeTab.readerArticle != null) {
                activeTab.readerArticle = null
                return
            }
            val wv = activeTab.webView
            if (wv == null || activeTab.url.isBlank()) {
                Toast.makeText(activity, "Open an article page first.", Toast.LENGTH_SHORT).show()
                return
            }
            wv.evaluateJavascript(BrowserPageScripts.buildReaderExtractJs()) { raw ->
                val parsed = BrowserPageScripts.parseReaderArticleJson(raw, activeTab.url)
                if (parsed != null) {
                    activeTab.readerArticle = parsed
                } else {
                    Toast.makeText(activity, "No readable article text found on this page.", Toast.LENGTH_SHORT).show()
                }
            }
        }

        fun toggleTapParagraphHighlight(enabled: Boolean) {
            tapParagraphHighlight = enabled
            activeTab.webView?.evaluateJavascript(
                BrowserPageScripts.buildTapToHighlightModeJs(enabled, activeHighlightColor.hex),
                null
            )
        }

        fun highlightCurrentSelection() {
            val wv = activeTab.webView ?: return
            val hlId = UUID.randomUUID().toString()
            wv.evaluateJavascript(BrowserPageScripts.buildHighlightSelectionJs(hlId, activeHighlightColor.hex)) { raw ->
                val unwrapped = BrowserPageScripts.unwrapEvalJsString(raw)
                val obj = runCatching { JSONObject(unwrapped.orEmpty()) }.getOrNull()
                if (obj?.optBoolean("ok") == true) {
                    val txt = obj.optString("text").trim()
                    if (txt.isNotEmpty()) {
                        val updated = BrowserDataEngine.addHighlight(
                            existing = highlights,
                            rawUrl = activeTab.url,
                            pageTitle = activeTab.title,
                            quoteText = txt,
                            colorHex = activeHighlightColor.hex,
                            id = hlId
                        )
                        highlights = updated
                        storage.setBrowserHighlights(updated)
                        Toast.makeText(activity, "Highlighted & saved locally", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    val err = obj?.optString("error").orEmpty().ifBlank {
                        "Select text first or turn on Tap Paragraph."
                    }
                    Toast.makeText(activity, err, Toast.LENGTH_SHORT).show()
                }
            }
        }

        fun runFingerprintAudit() {
            val wv = activeTab.webView ?: return
            wv.evaluateJavascript(BrowserPageScripts.buildFingerprintAuditJs()) { raw ->
                activeTab.auditReport = BrowserPageScripts.parseFingerprintAuditJson(raw)
            }
        }

        fun evalConsoleExpression(expr: String) {
            val clean = expr.trim()
            if (clean.isEmpty()) return
            activeTab.appendConsole(
                ConsoleLogEntry(
                    id = BrowserWebViewFactory.nextLogId(),
                    level = ConsoleLogLevel.CMD,
                    message = clean
                )
            )
            val wv = activeTab.webView
            if (wv == null) {
                activeTab.appendConsole(
                    ConsoleLogEntry(
                        id = BrowserWebViewFactory.nextLogId(),
                        level = ConsoleLogLevel.ERROR,
                        message = "No active webpage loaded in this tab."
                    )
                )
                return
            }
            wv.evaluateJavascript(BrowserPageScripts.buildEvalReplJs(clean)) { raw ->
                val (ok, output) = BrowserPageScripts.parseReplEvalResult(raw)
                activeTab.appendConsole(
                    ConsoleLogEntry(
                        id = BrowserWebViewFactory.nextLogId(),
                        level = if (ok) ConsoleLogLevel.RESULT else ConsoleLogLevel.ERROR,
                        message = output
                    )
                )
            }
        }

        fun openInOtherBrowser(rawUrl: String) {
            val clean = SecureBrowserPolicy.stripTrackingParams(SecureBrowserPolicy.redactSensitiveUrlFragment(rawUrl))
            val baseIntent = Intent(Intent.ACTION_VIEW, Uri.parse(clean))
            val others = activity.packageManager.queryIntentActivities(baseIntent, 0)
                .mapNotNull { it.activityInfo?.packageName }
                .distinct()
                .filterNot { it == activity.packageName }
            if (others.isEmpty()) {
                Toast.makeText(activity, "No other external browser installed.", Toast.LENGTH_SHORT).show()
                return
            }
            val targetIntent = Intent(Intent.ACTION_VIEW, Uri.parse(clean)).apply {
                setPackage(others.first())
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { activity.startActivity(targetIntent) }
        }

        // Handle incoming URL / Ghost / Settings intents
        LaunchedEffect(incomingRequest?.id) {
            val req = incomingRequest ?: return@LaunchedEffect
            onConsumeIncoming()
            if (req.openSettings) {
                showSettingsSheet = true
            }
            if (!req.url.isNullOrBlank()) {
                // Reuse active tab if it's currently blank and matches ghost mode; else open a new tab
                if (activeTab.url.isBlank() && activeTab.isGhost == req.ghost) {
                    navigateActive(req.url)
                } else {
                    openNewTab(url = req.url, ghost = req.ghost)
                }
            } else if (req.ghost) {
                openNewTab(url = null, ghost = true)
            }
        }

        // Lazily hydrate restored tab WebView when switching to a tab that already has a URL
        LaunchedEffect(activeTab.id) {
            if (activeTab.url.isNotBlank() && activeTab.webView == null) {
                BrowserWebViewFactory.loadUrlInTab(activity, activeTab, activeTab.url, hostCallbacks)
            }
            if (highlightMode) {
                activeTab.webView?.evaluateJavascript(
                    BrowserPageScripts.buildTapToHighlightModeJs(tapParagraphHighlight, activeHighlightColor.hex),
                    null
                )
            }
        }

        DisposableEffect(Unit) {
            onDispose {
                pendingFileCallback?.onReceiveValue(null)
                pendingFileCallback = null
                persistTabsNow()
                if (tabs.any { it.isGhost }) {
                    BrowserWebViewEngine.burnProfileData(null, BrowserWebViewEngine.PROFILE_GHOST_EPHEMERAL)
                }
                if (settings.clearCookiesOnExit) {
                    BrowserWebViewEngine.burnProfileData(null, BrowserWebViewEngine.PROFILE_PRIVATE_BROWSER)
                }
                tabs.forEach { it.destroyWebView() }
            }
        }

        BackHandler(enabled = true) {
            when {
                showSettingsSheet -> showSettingsSheet = false
                vaultTabOpen != null -> vaultTabOpen = null
                showTabsSheet -> showTabsSheet = false
                activeTab.readerArticle != null -> activeTab.readerArticle = null
                consoleOpen -> consoleOpen = false
                showFindBar -> {
                    activeTab.webView?.clearMatches()
                    showFindBar = false
                    findQuery = ""
                    findMatchSummary = ""
                }
                highlightMode -> {
                    toggleTapParagraphHighlight(false)
                    highlightMode = false
                }
                activeTab.webView?.canGoBack() == true -> activeTab.webView?.goBack()
                else -> activity.finish()
            }
        }

        val isTrusted = SecureBrowserPolicy.isTrustedFirstPartyUrl(activeTab.url, trustedDomains)
        val shieldActive = !isTrusted && settings.shieldEnabled && !activeTab.shieldPaused
        val hasPage = activeTab.url.isNotBlank()
        val pageHighlights = remember(highlights, activeTab.url) {
            BrowserDataEngine.highlightsForUrl(highlights, activeTab.url)
        }
        val totalBlocked = tabs.sumOf { it.blockedTrackers }
        val consoleErrors = activeTab.consoleLogs.count { it.level == ConsoleLogLevel.ERROR }

        Surface(modifier = Modifier.fillMaxSize(), color = EmmaColors.Background) {
            Box(modifier = Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .imePadding()
                ) {
                    // Optional Compact Top Tab Strip
                    if (settings.showTabStrip && tabs.size > 1) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0xFF101116))
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            tabs.forEach { tab ->
                                val sel = tab.id == activeTab.id
                                val pillAccent = if (tab.isGhost) Color(0xFFA78BFA) else EmmaColors.Orange
                                Surface(
                                    onClick = { activeTabId = tab.id; persistTabsNow() },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (sel) pillAccent.copy(alpha = 0.22f) else EmmaColors.Surface,
                                    border = BorderStroke(1.dp, if (sel) pillAccent else EmmaColors.BorderSubtle)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (tab.isGhost) {
                                            Icon(Icons.Rounded.VisibilityOff, null, tint = Color(0xFFA78BFA), modifier = Modifier.size(12.dp))
                                            Spacer(Modifier.width(4.dp))
                                        }
                                        Text(
                                            text = tab.title.ifBlank { "New Tab" }.take(16),
                                            color = if (sel) EmmaColors.TextPrimary else EmmaColors.TextSecondary,
                                            fontSize = 11.sp,
                                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1
                                        )
                                        IconButton(onClick = { closeTab(tab.id) }, modifier = Modifier.size(18.dp)) {
                                            Icon(Icons.Rounded.Close, "Close", tint = EmmaColors.TextSecondary, modifier = Modifier.size(12.dp))
                                        }
                                    }
                                }
                            }
                            IconButton(onClick = { openNewTab() }, modifier = Modifier.size(26.dp)) {
                                Icon(Icons.Rounded.Add, "New Tab", tint = EmmaColors.Amber, modifier = Modifier.size(16.dp))
                            }
                        }
                    }

                    // Top Address Bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(if (activeTab.isGhost) Color(0xFF181326) else EmmaColors.Surface)
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        // Shield / Trust Pill
                        Surface(
                            onClick = { showShieldSheet = true },
                            shape = RoundedCornerShape(10.dp),
                            color = when {
                                activeTab.isGhost -> Color(0xFFA78BFA).copy(alpha = 0.18f)
                                isTrusted -> EmmaColors.Amber.copy(alpha = 0.16f)
                                shieldActive -> EmmaColors.Teal.copy(alpha = 0.16f)
                                else -> EmmaColors.SurfaceElevated
                            },
                            modifier = Modifier.height(36.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = when {
                                        activeTab.isGhost -> Icons.Rounded.VisibilityOff
                                        isTrusted -> Icons.Rounded.VerifiedUser
                                        else -> Icons.Rounded.Shield
                                    },
                                    contentDescription = "Privacy Shield",
                                    tint = when {
                                        activeTab.isGhost -> Color(0xFFA78BFA)
                                        isTrusted -> EmmaColors.Amber
                                        shieldActive -> EmmaColors.Teal
                                        else -> EmmaColors.TextSecondary
                                    },
                                    modifier = Modifier.size(16.dp)
                                )
                                if (activeTab.blockedTrackers > 0) {
                                    Text(
                                        text = "${activeTab.blockedTrackers}",
                                        color = EmmaColors.Teal,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }
                        }

                        // Editable URL / Search Bar
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = EmmaColors.Background,
                            border = BorderStroke(
                                1.dp,
                                when {
                                    urlBarFocused -> EmmaColors.Orange
                                    activeTab.isGhost -> Color(0xFFA78BFA).copy(alpha = 0.45f)
                                    shieldActive -> EmmaColors.Teal.copy(alpha = 0.4f)
                                    else -> EmmaColors.BorderSubtle
                                }
                            ),
                            modifier = Modifier.weight(1f).height(36.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                BasicTextField(
                                    value = if (urlBarFocused) urlDraft else compactDisplayAddress(activeTab.url),
                                    onValueChange = { urlDraft = it },
                                    singleLine = true,
                                    textStyle = TextStyle(
                                        color = EmmaColors.TextPrimary,
                                        fontSize = 12.5.sp,
                                        fontFamily = FontFamily.Monospace
                                    ),
                                    cursorBrush = SolidColor(EmmaColors.Amber),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                                    keyboardActions = KeyboardActions(
                                        onGo = { if (urlDraft.isNotBlank()) navigateActive(urlDraft) }
                                    ),
                                    decorationBox = { inner ->
                                        if ((if (urlBarFocused) urlDraft else activeTab.url).isEmpty()) {
                                            Text(
                                                text = "Search or enter address…",
                                                color = EmmaColors.TextSecondary.copy(alpha = 0.7f),
                                                fontSize = 12.sp
                                            )
                                        }
                                        inner()
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .onFocusChanged { st ->
                                            urlBarFocused = st.isFocused
                                            if (st.isFocused) urlDraft = activeTab.url
                                        }
                                )
                                if (urlBarFocused && urlDraft.isNotEmpty()) {
                                    IconButton(onClick = { urlDraft = "" }, modifier = Modifier.size(22.dp)) {
                                        Icon(Icons.Rounded.Close, "Clear", tint = EmmaColors.TextSecondary, modifier = Modifier.size(14.dp))
                                    }
                                } else if (!urlBarFocused && activeTab.desktopMode) {
                                    Icon(Icons.Rounded.DesktopWindows, "Desktop View", tint = EmmaColors.Amber, modifier = Modifier.size(14.dp))
                                }
                            }
                        }

                        // Reload / Stop
                        IconButton(
                            onClick = {
                                if (activeTab.loading) activeTab.webView?.stopLoading() else reloadActive()
                            },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                if (activeTab.loading) Icons.Rounded.Close else Icons.Rounded.Refresh,
                                contentDescription = if (activeTab.loading) "Stop" else "Reload",
                                tint = EmmaColors.TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        // Tab Counter Pill
                        Surface(
                            onClick = { showTabsSheet = true },
                            shape = RoundedCornerShape(9.dp),
                            color = EmmaColors.Background,
                            border = BorderStroke(
                                1.5.dp,
                                if (activeTab.isGhost) Color(0xFFA78BFA) else EmmaColors.TextSecondary
                            ),
                            modifier = Modifier.size(width = 30.dp, height = 28.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = if (tabs.size > 99) "∞" else "${tabs.size}",
                                    color = if (activeTab.isGhost) Color(0xFFA78BFA) else EmmaColors.TextPrimary,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }

                        // Overflow Menu
                        IconButton(onClick = { showMenuDialog = true }, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Rounded.MoreVert, "Browser Menu", tint = EmmaColors.TextPrimary, modifier = Modifier.size(20.dp))
                        }
                    }

                    // Progress indicator
                    if (activeTab.loading) {
                        LinearProgressIndicator(
                            progress = { (activeTab.loadProgress / 100f).coerceIn(0.08f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(2.dp),
                            color = if (activeTab.isGhost) Color(0xFFA78BFA) else if (shieldActive) EmmaColors.Teal else EmmaColors.Orange,
                            trackColor = EmmaColors.Surface
                        )
                    }

                    // Contextual Zoom Bar
                    if (showZoomBar && hasPage) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(EmmaColors.SurfaceElevated)
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Zoom", color = EmmaColors.TextSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                            SmallActionChip("−") { setTabZoom(activeTab.zoomPercent - 10) }
                            Text("${activeTab.zoomPercent}%", color = EmmaColors.Amber, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                            SmallActionChip("+") { setTabZoom(activeTab.zoomPercent + 10) }
                            SmallActionChip("Reset") { setTabZoom(100) }
                            Spacer(Modifier.weight(1f))
                            IconButton(onClick = { showZoomBar = false }, modifier = Modifier.size(26.dp)) {
                                Icon(Icons.Rounded.Close, "Close zoom", tint = EmmaColors.TextSecondary, modifier = Modifier.size(16.dp))
                            }
                        }
                    }

                    // Contextual Find-in-Page Bar
                    if (showFindBar && hasPage) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(EmmaColors.SurfaceElevated)
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            BasicTextField(
                                value = findQuery,
                                onValueChange = { next ->
                                    findQuery = next
                                    val wv = activeTab.webView
                                    if (wv != null) {
                                        wv.setFindListener { activeOrd, total, _ ->
                                            findMatchSummary = if (total > 0) "${activeOrd + 1}/$total" else "0/0"
                                        }
                                        if (next.isBlank()) {
                                            wv.clearMatches()
                                            findMatchSummary = ""
                                        } else {
                                            wv.findAllAsync(next)
                                        }
                                    }
                                },
                                singleLine = true,
                                textStyle = TextStyle(color = EmmaColors.TextPrimary, fontSize = 13.sp),
                                cursorBrush = SolidColor(EmmaColors.Amber),
                                decorationBox = { inner ->
                                    if (findQuery.isEmpty()) Text("Find in page…", color = EmmaColors.TextSecondary, fontSize = 12.5.sp)
                                    inner()
                                },
                                modifier = Modifier.weight(1f)
                            )
                            if (findMatchSummary.isNotBlank()) {
                                Text(findMatchSummary, color = EmmaColors.Amber, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                            IconButton(onClick = { activeTab.webView?.findNext(false) }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Rounded.KeyboardArrowUp, "Prev", tint = EmmaColors.TextPrimary, modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { activeTab.webView?.findNext(true) }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Rounded.KeyboardArrowDown, "Next", tint = EmmaColors.TextPrimary, modifier = Modifier.size(18.dp))
                            }
                            IconButton(
                                onClick = {
                                    activeTab.webView?.clearMatches()
                                    showFindBar = false
                                    findQuery = ""
                                    findMatchSummary = ""
                                },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(Icons.Rounded.Close, "Close find", tint = EmmaColors.TextSecondary, modifier = Modifier.size(16.dp))
                            }
                        }
                    }

                    // Contextual Highlighter Bar
                    if (highlightMode && hasPage && activeTab.readerArticle == null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0xFF241B12))
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            HighlightColors.ALL.forEach { preset ->
                                val sel = preset.hex == activeHighlightColor.hex
                                Box(
                                    modifier = Modifier
                                        .size(if (sel) 24.dp else 19.dp)
                                        .clip(CircleShape)
                                        .background(Color(preset.argb))
                                        .clickable {
                                            activeHighlightColor = preset
                                            if (tapParagraphHighlight) toggleTapParagraphHighlight(true)
                                        }
                                )
                            }
                            SmallActionChip("Highlight Selection", accent = EmmaColors.Orange) {
                                highlightCurrentSelection()
                            }
                            SmallActionChip(
                                label = if (tapParagraphHighlight) "Tap Paragraph: ON" else "Tap Paragraph",
                                accent = if (tapParagraphHighlight) EmmaColors.Teal else EmmaColors.TextSecondary
                            ) {
                                toggleTapParagraphHighlight(!tapParagraphHighlight)
                            }
                            if (pageHighlights.isNotEmpty()) {
                                SmallActionChip("Notes (${pageHighlights.size})", accent = EmmaColors.Amber) {
                                    vaultTabOpen = VaultTab.HIGHLIGHTS
                                }
                            }
                            IconButton(
                                onClick = {
                                    toggleTapParagraphHighlight(false)
                                    highlightMode = false
                                },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(Icons.Rounded.Close, "Exit Highlight", tint = EmmaColors.TextSecondary, modifier = Modifier.size(15.dp))
                            }
                        }
                    }

                    // Main Content Area (WebView / Start Page / Reader View)
                    val webWeight = when {
                        consoleOpen && consoleExpanded -> 0.01f
                        consoleOpen -> 0.52f
                        else -> 1f
                    }
                    Box(
                        modifier = Modifier
                            .weight(webWeight)
                            .fillMaxWidth()
                    ) {
                        if (!hasPage) {
                            BrowserStartPage(
                                isGhost = activeTab.isGhost,
                                settings = settings,
                                totalTrackersBlocked = totalBlocked,
                                bookmarks = bookmarks,
                                recentHistory = history,
                                highlightsCount = highlights.size,
                                onNavigate = { navigateActive(it) },
                                onNewGhostTab = { openNewTab(url = null, ghost = true) },
                                onOpenHistory = { vaultTabOpen = VaultTab.HISTORY },
                                onOpenHighlights = { vaultTabOpen = VaultTab.HIGHLIGHTS },
                                onOpenSettings = { showSettingsSheet = true },
                                onOpenShieldInfo = { showShieldSheet = true }
                            )
                        } else {
                            // Live WebView Host — attaches only the active tab's WebView without destroying background tabs!
                            AndroidView(
                                modifier = Modifier.fillMaxSize(),
                                factory = { ctx ->
                                    FrameLayout(ctx).apply {
                                        layoutParams = ViewGroup.LayoutParams(
                                            ViewGroup.LayoutParams.MATCH_PARENT,
                                            ViewGroup.LayoutParams.MATCH_PARENT
                                        )
                                        setBackgroundColor(android.graphics.Color.parseColor("#0E0F13"))
                                    }
                                },
                                update = { containerFrame ->
                                    val wv = activeTab.webView ?: BrowserWebViewFactory.createWebView(
                                        activity,
                                        activeTab,
                                        hostCallbacks
                                    )
                                    if (containerFrame.childCount != 1 || containerFrame.getChildAt(0) !== wv) {
                                        containerFrame.removeAllViews()
                                        (wv.parent as? ViewGroup)?.removeView(wv)
                                        containerFrame.addView(
                                            wv,
                                            FrameLayout.LayoutParams(
                                                ViewGroup.LayoutParams.MATCH_PARENT,
                                                ViewGroup.LayoutParams.MATCH_PARENT
                                            )
                                        )
                                    }
                                }
                            )

                            // Friendly Error Recovery Screen
                            activeTab.loadError?.let { err ->
                                Surface(modifier = Modifier.fillMaxSize(), color = EmmaColors.Background.copy(alpha = 0.96f)) {
                                    Column(
                                        modifier = Modifier.fillMaxSize().padding(28.dp),
                                        verticalArrangement = Arrangement.Center,
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Icon(Icons.Rounded.WarningAmber, null, tint = EmmaColors.Amber, modifier = Modifier.size(40.dp))
                                        Spacer(Modifier.height(10.dp))
                                        Text("Page Couldn't Load", color = EmmaColors.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                                        Spacer(Modifier.height(6.dp))
                                        Text(err, color = EmmaColors.TextSecondary, fontSize = 12.sp, textAlign = TextAlign.Center)
                                        Spacer(Modifier.height(18.dp))
                                        Button(
                                            onClick = { reloadActive() },
                                            colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Orange, contentColor = EmmaColors.OnAccent)
                                        ) { Text("Retry", fontWeight = FontWeight.Bold) }
                                    }
                                }
                            }

                            // Reading Mode Overlay
                            activeTab.readerArticle?.let { article ->
                                BrowserReaderView(
                                    article = article,
                                    fontSizeSp = settings.readerFontSizeSp,
                                    theme = settings.readerTheme,
                                    fontFamily = settings.readerFontFamily,
                                    savedHighlightsForPage = pageHighlights,
                                    onChangeFontSize = { sz -> updateSettingsAndApply(settings.copy(readerFontSizeSp = sz)) },
                                    onChangeTheme = { th -> updateSettingsAndApply(settings.copy(readerTheme = th)) },
                                    onChangeFontFamily = { ff -> updateSettingsAndApply(settings.copy(readerFontFamily = ff)) },
                                    onHighlightParagraph = { txt, colorHex ->
                                        val updated = BrowserDataEngine.addHighlight(
                                            existing = highlights,
                                            rawUrl = activeTab.url,
                                            pageTitle = article.title,
                                            quoteText = txt,
                                            colorHex = colorHex
                                        )
                                        highlights = updated
                                        storage.setBrowserHighlights(updated)
                                        Toast.makeText(activity, "Highlight saved", Toast.LENGTH_SHORT).show()
                                    },
                                    onClose = { activeTab.readerArticle = null }
                                )
                            }
                        }
                    }

                    // Docked Live Web Console Drawer
                    if (consoleOpen) {
                        BrowserConsoleDrawer(
                            logs = activeTab.consoleLogs,
                            networkLogs = activeTab.networkLogs,
                            auditReport = activeTab.auditReport,
                            expanded = consoleExpanded,
                            onToggleExpanded = { consoleExpanded = !consoleExpanded },
                            onEvalExpression = { evalConsoleExpression(it) },
                            onClearConsole = { activeTab.consoleLogs.clear() },
                            onClearNetwork = { activeTab.networkLogs.clear() },
                            onRefreshAudit = { runFingerprintAudit() },
                            onClose = { consoleOpen = false },
                            modifier = Modifier.weight(if (consoleExpanded) 0.99f else 0.48f)
                        )
                    }

                    // Bottom Browser Navigation & Quick Tools Bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(if (activeTab.isGhost) Color(0xFF181326) else EmmaColors.Surface)
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        IconButton(
                            onClick = { activeTab.webView?.goBack() },
                            enabled = activeTab.canGoBack,
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back",
                                tint = if (activeTab.canGoBack) EmmaColors.TextPrimary else EmmaColors.TextSecondary.copy(alpha = 0.35f),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            onClick = { activeTab.webView?.goForward() },
                            enabled = activeTab.canGoForward,
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowForward,
                                contentDescription = "Forward",
                                tint = if (activeTab.canGoForward) EmmaColors.TextPrimary else EmmaColors.TextSecondary.copy(alpha = 0.35f),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            onClick = { toggleReaderMode() },
                            enabled = hasPage,
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.MenuBook,
                                contentDescription = "Reading Mode",
                                tint = when {
                                    activeTab.readerArticle != null -> EmmaColors.Teal
                                    hasPage -> EmmaColors.TextSecondary
                                    else -> EmmaColors.TextSecondary.copy(alpha = 0.3f)
                                },
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            onClick = {
                                if (highlightMode) {
                                    toggleTapParagraphHighlight(false)
                                    highlightMode = false
                                } else {
                                    highlightMode = true
                                }
                            },
                            enabled = hasPage,
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(
                                Icons.Rounded.BorderColor,
                                contentDescription = "Highlight",
                                tint = when {
                                    highlightMode -> EmmaColors.Amber
                                    hasPage -> EmmaColors.TextSecondary
                                    else -> EmmaColors.TextSecondary.copy(alpha = 0.3f)
                                },
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        IconButton(
                            onClick = {
                                consoleOpen = !consoleOpen
                                if (consoleOpen) runFingerprintAudit()
                            },
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Terminal,
                                contentDescription = "Web Console",
                                tint = when {
                                    consoleOpen -> EmmaColors.Teal
                                    consoleErrors > 0 -> EmmaColors.Danger
                                    else -> EmmaColors.TextSecondary
                                },
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        IconButton(onClick = { openNewTab() }, modifier = Modifier.size(38.dp)) {
                            Icon(Icons.Rounded.Add, contentDescription = "New Tab", tint = EmmaColors.Orange, modifier = Modifier.size(22.dp))
                        }
                    }
                }

                // Full-screen Overlays
                if (showTabsSheet) {
                    BrowserTabsSheet(
                        tabs = tabs.map { it.toCardItem() },
                        activeTabId = activeTab.id,
                        onSelectTab = { id ->
                            activeTabId = id
                            showTabsSheet = false
                            persistTabsNow()
                        },
                        onCloseTab = { closeTab(it) },
                        onDuplicateTab = { id ->
                            val src = tabs.firstOrNull { it.id == id }
                            if (src != null) {
                                openNewTab(url = src.url, ghost = src.isGhost)
                                showTabsSheet = false
                            }
                        },
                        onNewTab = {
                            openNewTab(url = null, ghost = false)
                            showTabsSheet = false
                        },
                        onNewGhostTab = {
                            openNewTab(url = null, ghost = true)
                            showTabsSheet = false
                        },
                        onCloseAllTabs = { ghostOnly -> closeAllTabs(ghostOnly) },
                        onDismiss = { showTabsSheet = false }
                    )
                }

                vaultTabOpen?.let { initialVaultTab ->
                    BrowserVaultSheet(
                        initialTab = initialVaultTab,
                        history = history,
                        bookmarks = bookmarks,
                        highlights = highlights,
                        saveHistoryEnabled = settings.saveHistory,
                        onSetSaveHistory = { on -> updateSettingsAndApply(settings.copy(saveHistory = on)) },
                        onOpenUrl = { url, inNewTab, hlId ->
                            vaultTabOpen = null
                            if (inNewTab) openNewTab(url = url, ghost = false, highlightId = hlId)
                            else navigateActive(url, highlightId = hlId)
                        },
                        onDeleteHistoryItem = { id ->
                            history = BrowserDataEngine.removeHistoryItem(history, id)
                            storage.setBrowserHistory(history)
                        },
                        onClearHistorySince = { cutoff ->
                            history = BrowserDataEngine.clearHistorySince(history, cutoff)
                            storage.setBrowserHistory(history)
                        },
                        onDeleteBookmark = { id ->
                            bookmarks = bookmarks.filterNot { it.id == id }
                            storage.setBrowserBookmarks(bookmarks)
                        },
                        onDeleteHighlight = { id ->
                            highlights = BrowserDataEngine.removeHighlight(highlights, id)
                            storage.setBrowserHighlights(highlights)
                        },
                        onUpdateHighlightNote = { id, note ->
                            highlights = BrowserDataEngine.updateHighlightNote(highlights, id, note)
                            storage.setBrowserHighlights(highlights)
                        },
                        onDismiss = { vaultTabOpen = null }
                    )
                }

                if (showSettingsSheet) {
                    BrowserSettingsSheet(
                        settings = settings,
                        trustedDomains = trustedDomains,
                        isDefaultBrowser = isDefaultBrowser,
                        onUpdateSettings = { updateSettingsAndApply(it) },
                        onAddTrustedDomain = { raw ->
                            val clean = SecureBrowserPolicy.sanitizeTrustedDomain(raw)
                            if (clean != null) {
                                val next = (trustedDomains + clean).distinct().take(40)
                                trustedDomains = next
                                storage.setSecureBrowserTrustedDomains(next)
                                updateSettingsAndApply(settings)
                            }
                        },
                        onRemoveTrustedDomain = { domain ->
                            val next = trustedDomains.filterNot { it.equals(domain, ignoreCase = true) }
                            trustedDomains = next
                            storage.setSecureBrowserTrustedDomains(next)
                            updateSettingsAndApply(settings)
                        },
                        onRequestDefaultBrowser = {
                            defaultBrowserLauncher.launch(DefaultRoleHelper.createRequestBrowserIntent(activity))
                        },
                        onClearAllHistory = {
                            history = emptyList()
                            storage.setBrowserHistory(emptyList())
                            Toast.makeText(activity, "Private history cleared", Toast.LENGTH_SHORT).show()
                        },
                        onBurnAllSiteData = {
                            BrowserWebViewEngine.burnProfileData(activeTab.webView, BrowserWebViewEngine.PROFILE_PRIVATE_BROWSER)
                            BrowserWebViewEngine.burnProfileData(null, BrowserWebViewEngine.PROFILE_GHOST_EPHEMERAL)
                            Toast.makeText(activity, "Cookies, cache & site storage burned", Toast.LENGTH_SHORT).show()
                        },
                        onDismiss = { showSettingsSheet = false }
                    )
                }

                if (showMenuDialog) {
                    BrowserMenuDialog(
                        hasActivePage = hasPage,
                        desktopMode = activeTab.desktopMode,
                        zoomPercent = activeTab.zoomPercent,
                        readerActive = activeTab.readerArticle != null,
                        highlightMode = highlightMode,
                        consoleOpen = consoleOpen,
                        bookmarked = BrowserDataEngine.isBookmarked(bookmarks, activeTab.url),
                        onToggleDesktopMode = { toggleDesktopMode() },
                        onChangeZoom = { setTabZoom(it) },
                        onToggleZoomBar = { showZoomBar = !showZoomBar },
                        onToggleReaderMode = { toggleReaderMode() },
                        onToggleHighlightMode = {
                            if (highlightMode) {
                                toggleTapParagraphHighlight(false)
                                highlightMode = false
                            } else {
                                highlightMode = true
                            }
                        },
                        onToggleConsole = {
                            consoleOpen = !consoleOpen
                            if (consoleOpen) runFingerprintAudit()
                        },
                        onOpenFindInPage = { showFindBar = true },
                        onToggleBookmark = {
                            val (next, added) = BrowserDataEngine.toggleBookmark(bookmarks, activeTab.url, activeTab.title)
                            bookmarks = next
                            storage.setBrowserBookmarks(next)
                            Toast.makeText(activity, if (added) "Bookmarked" else "Bookmark removed", Toast.LENGTH_SHORT).show()
                        },
                        onNewTab = { openNewTab(url = null, ghost = false) },
                        onNewGhostTab = { openNewTab(url = null, ghost = true) },
                        onOpenVault = { vaultTabOpen = it },
                        onShareCleanUrl = {
                            val clean = SecureBrowserPolicy.stripTrackingParams(SecureBrowserPolicy.redactSensitiveUrlFragment(activeTab.url))
                            runCatching {
                                activity.startActivity(
                                    Intent.createChooser(
                                        Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_SUBJECT, activeTab.title)
                                            putExtra(Intent.EXTRA_TEXT, clean)
                                        },
                                        "Share Clean Link"
                                    )
                                )
                            }
                        },
                        onCopyCleanUrl = {
                            val clean = SecureBrowserPolicy.stripTrackingParams(SecureBrowserPolicy.redactSensitiveUrlFragment(activeTab.url))
                            clipboard.setText(AnnotatedString(clean))
                            Toast.makeText(activity, "Clean link copied", Toast.LENGTH_SHORT).show()
                        },
                        onOpenExternalBrowser = { openInOtherBrowser(activeTab.url) },
                        onOpenSettings = { showSettingsSheet = true },
                        onDismiss = { showMenuDialog = false }
                    )
                }

                if (showShieldSheet) {
                    BrowserShieldSheet(
                        currentUrl = activeTab.url,
                        isTrusted = isTrusted,
                        shieldPausedForTab = activeTab.shieldPaused,
                        settings = settings,
                        blockedTrackers = activeTab.blockedTrackers,
                        blockedHosts = activeTab.blockedHosts,
                        onTogglePauseTabShield = {
                            activeTab.shieldPaused = !activeTab.shieldPaused
                            reloadActive()
                        },
                        onSelectProfile = { profile ->
                            updateSettingsAndApply(settings.copy(fingerprintProfile = profile))
                            if (activeTab.url.isNotBlank()) reloadActive()
                        },
                        onToggleTrustHost = { host, currentlyTrusted ->
                            val next = if (currentlyTrusted) {
                                trustedDomains.filterNot { it.equals(host, ignoreCase = true) }
                            } else {
                                (trustedDomains + host).distinct().take(40)
                            }
                            trustedDomains = next
                            storage.setSecureBrowserTrustedDomains(next)
                            updateSettingsAndApply(settings)
                            if (activeTab.url.isNotBlank()) reloadActive()
                        },
                        onRotateIdentity = {
                            activeTab.sessionSeed = Random.nextInt(100, 9900)
                            activeTab.blockedTrackers = 0
                            activeTab.blockedHosts.clear()
                            activeTab.webView?.clearCache(true)
                            activeTab.webView?.clearFormData()
                            if (activeTab.url.isNotBlank()) reloadActive()
                            Toast.makeText(activity, "Rotated tab fingerprint identity", Toast.LENGTH_SHORT).show()
                        },
                        onBurnSiteData = {
                            val targetProfile = if (activeTab.isGhost) {
                                BrowserWebViewEngine.PROFILE_GHOST_EPHEMERAL
                            } else {
                                BrowserWebViewEngine.PROFILE_PRIVATE_BROWSER
                            }
                            BrowserWebViewEngine.burnProfileData(activeTab.webView, targetProfile)
                            activeTab.sessionSeed = Random.nextInt(100, 9900)
                            if (activeTab.url.isNotBlank()) reloadActive()
                            Toast.makeText(activity, "Site cookies & storage burned", Toast.LENGTH_SHORT).show()
                        },
                        onOpenFingerprintAudit = {
                            consoleOpen = true
                            runFingerprintAudit()
                        },
                        onDismiss = { showShieldSheet = false }
                    )
                }

                // Long-Press Link Context Dialog
                longPressLinkUrl?.let { link ->
                    val clean = SecureBrowserPolicy.stripTrackingParams(link)
                    AlertDialog(
                        onDismissRequest = { longPressLinkUrl = null },
                        containerColor = EmmaColors.Surface,
                        title = {
                            Text(
                                text = clean,
                                color = EmmaColors.TextSecondary,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { openNewTab(url = clean, ghost = false); longPressLinkUrl = null },
                                    colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Orange, contentColor = EmmaColors.OnAccent),
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("Open in New Tab", fontWeight = FontWeight.Bold) }
                                OutlinedButton(
                                    onClick = { openNewTab(url = clean, ghost = true); longPressLinkUrl = null },
                                    border = BorderStroke(1.dp, Color(0xFFA78BFA).copy(alpha = 0.6f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("Open in Ghost Tab", color = Color(0xFFA78BFA), fontWeight = FontWeight.Bold) }
                                OutlinedButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(clean))
                                        Toast.makeText(activity, "Clean link copied", Toast.LENGTH_SHORT).show()
                                        longPressLinkUrl = null
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("Copy Clean Link", color = EmmaColors.TextPrimary) }
                            }
                        },
                        confirmButton = {
                            TextButton(onClick = { longPressLinkUrl = null }) { Text("Cancel", color = EmmaColors.TextSecondary) }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun SmallActionChip(
    label: String,
    accent: Color = EmmaColors.TextPrimary,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = accent.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f))
    ) {
        Text(
            text = label,
            color = accent,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

private fun compactDisplayAddress(rawUrl: String): String {
    if (rawUrl.isBlank()) return ""
    val host = runCatching { URI(rawUrl).host?.removePrefix("www.") }.getOrNull()
    return if (!host.isNullOrBlank()) host else rawUrl
}
