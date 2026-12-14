package com.wannlabs.emma.launcher

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Message
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.wannlabs.emma.MainActivity
import com.wannlabs.emma.R
import com.wannlabs.emma.auth.WannlabsWebViewSso
import com.wannlabs.emma.background.EmmaBackgroundService
import com.wannlabs.emma.camera.EmmaCameraActivity
import com.wannlabs.emma.core.AppUpdater
import com.wannlabs.emma.core.CalendarEventItem
import com.wannlabs.emma.core.ControlCenterConfig
import com.wannlabs.emma.core.DefaultRoleHelper
import com.wannlabs.emma.core.DefaultSuiteActivator
import com.wannlabs.emma.core.EmmaApp
import com.wannlabs.emma.core.EmmaConfig
import com.wannlabs.emma.core.EmmaCrashGuard
import com.wannlabs.emma.core.LauncherConfig
import com.wannlabs.emma.core.ManagedAppUpdate
import com.wannlabs.emma.core.PackageInstallEvent
import com.wannlabs.emma.core.RestrictedSettingsHelper
import com.wannlabs.emma.core.TaskbarConfig
import com.wannlabs.emma.core.UpdateDownloadResult
import com.wannlabs.emma.core.UpdateInstallEvents
import com.wannlabs.emma.core.UpdateInstallResult
import com.wannlabs.emma.dialer.EmmaDialerActivity
import com.wannlabs.emma.files.EmmaFilesActivity
import com.wannlabs.emma.messaging.EmmaMessagesActivity
import com.wannlabs.emma.search.EmmaSearchActivity
import com.wannlabs.emma.settings.EmmaControlCenterActivity
import com.wannlabs.emma.settings.EmmaSettingsActivity
import com.wannlabs.emma.settings.EmmaShadeController
import com.wannlabs.emma.ui.components.LauncherDefaultSuiteBanner
import com.wannlabs.emma.ui.components.LauncherDefaultSuiteModal
import com.wannlabs.emma.ui.components.SecureBrowserDialog
import com.wannlabs.emma.ui.components.WannlabsAppInfo
import com.wannlabs.emma.ui.components.WannlabsAppsCatalog
import com.wannlabs.emma.ui.components.rememberDefaultSuiteController
import com.wannlabs.emma.ui.theme.EmmaColors
import com.wannlabs.emma.ui.theme.EmmaTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.Date
import java.util.Locale

/**
 * Fully Customizable Android Home Screen & App Launcher ("Olvie Home") replacing Pixel Launcher (ROLE_HOME).
 * Features:
 * - Zero-relogin Wannlabs SSO into all 18 Wannlabs apps (shared with Emma's active session)
 * - Live Customization Studio (grid columns, icon size/shape, labels, wallpaper dim, accent theme,
 *   clock style, search bar placement, customizable 5-slot dock, and Emma Ambient Lock Screen!)
 */
class EmmaLauncherActivity : ComponentActivity() {

    private var packageRefreshNonce = mutableIntStateOf(0)
    private var resumeConfigNonce = mutableIntStateOf(0)
    private var openCustomizeOnStart = mutableStateOf(false)
    private var openDrawerOnStart = mutableStateOf(false)

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            LauncherAppCache.markDirty()
            packageRefreshNonce.intValue += 1
        }
    }

    @OptIn(ExperimentalFoundationApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (intent?.getBooleanExtra(EXTRA_OPEN_CUSTOMIZE, false) == true) {
            openCustomizeOnStart.value = true
        }
        if (intent?.getBooleanExtra(EXTRA_OPEN_DRAWER, false) == true) {
            openDrawerOnStart.value = true
        }

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        runCatching {
            androidx.core.content.ContextCompat.registerReceiver(
                this,
                packageReceiver,
                filter,
                androidx.core.content.ContextCompat.RECEIVER_EXPORTED
            )
        }

        val container = EmmaApp.containerOf(this)
        val storage = container.storage

        // On first boot of Wannamia OS (freshly flashed via bootloader), launch the full-screen
        // Wannamia OS Setup Wizard (Wi-Fi -> Free Wannlabs Account & Email -> Wannamia Store -> Home).
        if (!storage.hasCompletedIntro() && com.wannlabs.emma.core.WannamiaOsRuntime.inspect(this).isWannamiaOs) {
            runCatching {
                startActivity(
                    Intent(this, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                )
            }
        }

        setContent {
            EmmaTheme {
                val scope = rememberCoroutineScope()
                var launcherCfg by remember { mutableStateOf(storage.getLauncherConfig()) }
                var lockCfg by remember { mutableStateOf(storage.getLockScreenConfig()) }
                var taskbarCfg by remember { mutableStateOf(storage.getTaskbarConfig()) }
                var screenSaverCfg by remember { mutableStateOf(storage.getScreenSaverConfig()) }
                var shadeCfg by remember { mutableStateOf(storage.getControlCenterConfig()) }
                var safeModeActive by remember { mutableStateOf(EmmaCrashGuard.isSafeModeActive(this@EmmaLauncherActivity)) }
                var customizeOpen by remember { mutableStateOf(openCustomizeOnStart.value) }
                val pageCount = if (launcherCfg.showWannlabsPage) 2 else 1
                val pagerState = rememberPagerState(initialPage = 0, pageCount = { pageCount })
                var drawerOpen by remember { mutableStateOf(openDrawerOnStart.value) }
                var installedApps by remember { mutableStateOf(LauncherAppCache.peek()) }
                var pinnedKeys by remember { mutableStateOf(storage.getLauncherPinnedShortcuts().distinct()) }
                var nextEvent by remember { mutableStateOf<CalendarEventItem?>(null) }
                var unreadSmsCount by remember { mutableIntStateOf(0) }
                var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }
                var openBrowser by remember { mutableStateOf<Triple<String, String, Boolean>?>(null) }
                var updateState by remember { mutableStateOf(LauncherUpdateUiState()) }
                var dismissedUpdateKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
                var resumeInstallAfterPerm by remember { mutableStateOf<ManagedAppUpdate?>(null) }
                var updateJobRunning by remember { mutableStateOf(false) }

                val updater = container.appUpdater
                val screenedCalls by container.callScreeningStore.screenedCalls.collectAsState()
                val pkgNonce = packageRefreshNonce.intValue
                val cfgNonce = resumeConfigNonce.intValue
                val accent = remember(launcherCfg.accentTheme) { LauncherCatalog.accentColorForTheme(launcherCfg.accentTheme) }

                var suiteRefreshTick by remember { mutableIntStateOf(0) }
                var suiteBannerDismissed by remember {
                    mutableStateOf(DefaultSuiteActivator.isHomeSuitePromptDismissed(this@EmmaLauncherActivity))
                }
                var showAutoSuiteModal by remember { mutableStateOf(false) }
                val provenance = remember { RestrictedSettingsHelper.inspectProvenance(this@EmmaLauncherActivity) }
                val browserEligible = remember { DefaultSuiteActivator.isBrowserRoleEligible(this@EmmaLauncherActivity) }
                val roleSnapshot = remember(cfgNonce, suiteRefreshTick) {
                    DefaultRoleHelper.snapshot(this@EmmaLauncherActivity)
                }
                val suiteSummary = remember(roleSnapshot, browserEligible) {
                    DefaultSuiteActivator.summarize(
                        snapshot = roleSnapshot,
                        includeHome = false,
                        includeOverlay = true,
                        includeBrowser = browserEligible
                    )
                }
                val suiteController = rememberDefaultSuiteController {
                    suiteRefreshTick += 1
                    resumeConfigNonce.intValue += 1
                }

                LaunchedEffect(roleSnapshot.isDefaultLauncher, suiteSummary.pendingSteps.size, suiteBannerDismissed) {
                    if (roleSnapshot.isDefaultLauncher) {
                        val wasDefault = DefaultSuiteActivator.wasLauncherDefaultBefore(this@EmmaLauncherActivity)
                        if (DefaultSuiteActivator.shouldAutoOpenSuiteModalOnHomeBecomeDefault(
                                snapshot = roleSnapshot,
                                wasLauncherDefaultBefore = wasDefault,
                                bannerDismissed = suiteBannerDismissed,
                                includeBrowser = browserEligible
                            )
                        ) {
                            showAutoSuiteModal = true
                        }
                        if (!wasDefault) {
                            DefaultSuiteActivator.recordLauncherIsDefault(this@EmmaLauncherActivity)
                        }
                    }
                }

                fun triggerUpdateInstall(target: ManagedAppUpdate, autoTriggered: Boolean) {
                    if (updateJobRunning) return
                    updateJobRunning = true
                    scope.launch {
                        try {
                            updateState = updateState.copy(
                                downloading = true,
                                downloadProgress = 0f,
                                needsUnknownSources = false,
                                statusText = "Downloading ${target.app.displayName} v${target.release.versionName}…"
                            )
                            when (val dl = updater.downloadVerifiedApk(
                                context = this@EmmaLauncherActivity,
                                release = target.release,
                                appKey = target.app.key,
                                onProgress = { pct ->
                                    updateState = updateState.copy(
                                        downloading = true,
                                        downloadProgress = pct,
                                        statusText = "Downloading & verifying SHA-256… ${(pct * 100).toInt()}%"
                                    )
                                }
                            )) {
                                is UpdateDownloadResult.Error -> {
                                    updateState = updateState.copy(
                                        downloading = false,
                                        statusText = dl.message
                                    )
                                }
                                is UpdateDownloadResult.Ready -> {
                                    val canInstall = updater.canRequestPackageInstalls(this@EmmaLauncherActivity)
                                    val installRes = updater.installVerifiedApk(
                                        context = this@EmmaLauncherActivity,
                                        apkFile = dl.apkFile,
                                        appLabel = target.app.displayName,
                                        targetPackageName = target.app.packageName,
                                        promptUnknownSourcesSettings = !autoTriggered
                                    )
                                    when (installRes) {
                                        UpdateInstallResult.LaunchedInstaller -> {
                                            storage.markUpdateAutoPrompted(target.uniqueVersionKey())
                                            resumeInstallAfterPerm = null
                                            updateState = updateState.copy(
                                                downloading = false,
                                                downloadProgress = 1f,
                                                readyToInstall = true,
                                                needsUnknownSources = false,
                                                statusText = "Installer opened — tap Update to finish."
                                            )
                                        }
                                        UpdateInstallResult.NeedsUnknownSourcesPermission -> {
                                            if (!autoTriggered || !canInstall) {
                                                if (!autoTriggered) resumeInstallAfterPerm = target
                                            }
                                            updateState = updateState.copy(
                                                downloading = false,
                                                downloadProgress = 1f,
                                                readyToInstall = true,
                                                needsUnknownSources = true,
                                                statusText = "Downloaded & SHA-256 verified · Tap Allow & Install once."
                                            )
                                        }
                                        is UpdateInstallResult.Error -> {
                                            updateState = updateState.copy(
                                                downloading = false,
                                                readyToInstall = true,
                                                statusText = installRes.message
                                            )
                                        }
                                    }
                                }
                            }
                        } finally {
                            updateJobRunning = false
                        }
                    }
                }

                fun checkLauncherUpdates(force: Boolean, notifyIfCurrent: Boolean = false) {
                    if (!com.wannlabs.emma.BuildConfig.ENABLE_SELF_UPDATE) return
                    if (updateState.checking || updateJobRunning) return
                    val now = System.currentTimeMillis()
                    if (!force && !launcherCfg.autoCheckUpdates) return
                    if (!AppUpdater.shouldCheckForUpdates(now, storage.getLastAutoUpdateCheckMs(), force = force)) return
                    updateState = updateState.copy(checking = true)
                    scope.launch {
                        storage.setLastAutoUpdateCheckMs(System.currentTimeMillis())
                        val updates = runCatching {
                            updater.checkAllManagedUpdates(this@EmmaLauncherActivity)
                        }.getOrDefault(emptyList())
                        if (force) dismissedUpdateKeys = emptySet()
                        val visible = updates.filterNot { it.uniqueVersionKey() in dismissedUpdateKeys }
                        updateState = updateState.copy(
                            pendingUpdates = visible,
                            checking = false,
                            readyToInstall = if (visible.isEmpty()) false else updateState.readyToInstall,
                            needsUnknownSources = if (visible.isEmpty()) false else updateState.needsUnknownSources,
                            statusText = if (visible.isEmpty()) "" else updateState.statusText
                        )
                        if (visible.isEmpty()) {
                            if (notifyIfCurrent) {
                                Toast.makeText(this@EmmaLauncherActivity, "All Wannlabs apps are up to date", Toast.LENGTH_SHORT).show()
                            }
                            return@launch
                        }
                        val first = visible.first()
                        if (launcherCfg.autoDownloadAndInstallUpdates || force) {
                            val alreadyPrompted = first.uniqueVersionKey() in storage.getAutoPromptedUpdateKeys()
                            if (!alreadyPrompted || force) {
                                triggerUpdateInstall(first, autoTriggered = !force)
                            } else {
                                // Silently keep verified APK cached in background for instant 1-tap install
                                val dl = updater.downloadVerifiedApk(this@EmmaLauncherActivity, first.release, first.app.key)
                                if (dl is UpdateDownloadResult.Ready) {
                                    updateState = updateState.copy(
                                        readyToInstall = true,
                                        needsUnknownSources = !updater.canRequestPackageInstalls(this@EmmaLauncherActivity),
                                        statusText = "Downloaded & SHA-256 verified · Tap Install."
                                    )
                                }
                            }
                        }
                    }
                }

                LaunchedEffect(openCustomizeOnStart.value) {
                    if (openCustomizeOnStart.value) {
                        customizeOpen = true
                        openCustomizeOnStart.value = false
                    }
                }

                LaunchedEffect(openDrawerOnStart.value) {
                    if (openDrawerOnStart.value) {
                        drawerOpen = true
                        openDrawerOnStart.value = false
                    }
                }

                LaunchedEffect(Unit) {
                    UpdateInstallEvents.events.collect { ev ->
                        when (ev) {
                            is PackageInstallEvent.PendingUserAction -> {
                                updateState = updateState.copy(
                                    downloading = false,
                                    readyToInstall = true,
                                    statusText = "Tap Update in Android's installer prompt to finish."
                                )
                                runCatching { startActivity(ev.confirmIntent) }
                            }
                            is PackageInstallEvent.Success -> {
                                updateState = updateState.copy(
                                    downloading = false,
                                    statusText = "${ev.appLabel} updated!"
                                )
                                packageRefreshNonce.intValue += 1
                            }
                            is PackageInstallEvent.Failure -> {
                                updateState = updateState.copy(
                                    downloading = false,
                                    readyToInstall = true,
                                    statusText = ev.message
                                )
                            }
                        }
                    }
                }

                BackHandler(enabled = true) {
                    when {
                        customizeOpen -> customizeOpen = false
                        openBrowser != null -> openBrowser = null
                        drawerOpen -> drawerOpen = false
                        pagerState.currentPage != 0 -> scope.launch { pagerState.animateScrollToPage(0) }
                    }
                }

                LaunchedEffect(Unit) {
                    while (true) {
                        nowMs = System.currentTimeMillis()
                        delay(15_000L)
                    }
                }

                // Reload installed apps ONLY once per process or when packages actually change (prevents 200-bitmap OOM on every Home press!)
                LaunchedEffect(pkgNonce) {
                    installedApps = LauncherAppCache.getOrLoad(this@EmmaLauncherActivity, forceReload = pkgNonce > 0)
                }

                LaunchedEffect(cfgNonce, pkgNonce) {
                    launcherCfg = storage.getLauncherConfig()
                    lockCfg = storage.getLockScreenConfig()
                    taskbarCfg = storage.getTaskbarConfig()
                    screenSaverCfg = storage.getScreenSaverConfig()
                    shadeCfg = storage.getControlCenterConfig()
                    safeModeActive = EmmaCrashGuard.isSafeModeActive(this@EmmaLauncherActivity)
                    if (!safeModeActive) {
                        EmmaTaskbarController.updateConfig(taskbarCfg)
                        EmmaShadeController.updateConfig(shadeCfg)
                        if (taskbarCfg.enabled || (shadeCfg.enabled && shadeCfg.edgeSwipeEnabled) || lockCfg.enabled) {
                            EmmaBackgroundService.ensureRunning(this@EmmaLauncherActivity)
                        }
                    }
                    pinnedKeys = storage.getLauncherPinnedShortcuts().distinct()
                    val pendingPermTarget = resumeInstallAfterPerm
                    if (pendingPermTarget != null && updater.canRequestPackageInstalls(this@EmmaLauncherActivity)) {
                        resumeInstallAfterPerm = null
                        triggerUpdateInstall(pendingPermTarget, autoTriggered = false)
                    } else if (launcherCfg.autoCheckUpdates) {
                        checkLauncherUpdates(force = updateState.pendingUpdates.isNotEmpty())
                    }
                }

                // Periodic background update poll every 30 minutes while Home Launcher is alive
                LaunchedEffect(launcherCfg.autoCheckUpdates, launcherCfg.autoDownloadAndInstallUpdates) {
                    if (!launcherCfg.autoCheckUpdates) return@LaunchedEffect
                    while (true) {
                        delay(30L * 60L * 1000L)
                        checkLauncherUpdates(force = false)
                    }
                }

                LaunchedEffect(pkgNonce) {
                    if (container.smsMmsRepository.hasReadSmsPermission()) {
                        val threads = container.smsMmsRepository.loadThreads(40)
                        unreadSmsCount = threads.sumOf { it.unreadCount }
                    }
                    if (container.authRepository.isSignedIn()) {
                        val from = Instant.now().toString()
                        val to = Instant.now().plus(2, ChronoUnit.DAYS).toString()
                        nextEvent = container.calendarClient.listItems(from, to).getOrNull()?.firstOrNull()
                    }
                }

                LaunchedEffect(Unit) {
                    container.smsMmsRepository.changes.collect {
                        if (container.smsMmsRepository.hasReadSmsPermission()) {
                            unreadSmsCount = container.smsMmsRepository.loadThreads(40).sumOf { it.unreadCount }
                        }
                    }
                }

                fun openWannlabsApp(app: WannlabsAppInfo) {
                    EmmaTaskbarController.recordRecentSlot("wl:${app.key}")
                    val nativePkg = when (app.key) {
                        "mail" -> EmmaConfig.WANNLABS_MAIL_PACKAGE
                        "calendar" -> EmmaConfig.WANNLABS_CALENDAR_PACKAGE
                        else -> null
                    }
                    val nativeIntent = nativePkg?.let { packageManager.getLaunchIntentForPackage(it) }
                    if (nativePkg != null && nativeIntent != null) {
                        if (app.key == "calendar" && container.authRepository.isSignedIn()) {
                            scope.launch {
                                val token = withTimeoutOrNull(2_000L) {
                                    runCatching { container.authRepository.getValidAccessToken() }.getOrNull()
                                } ?: storage.getAccessToken()
                                val launchedWithSso = if (!token.isNullOrBlank()) {
                                    val ssoUri = WannlabsWebViewSso.buildNativeAppSsoUri(
                                        scheme = "wannlabs-calendar",
                                        accessToken = token,
                                        refreshToken = storage.getRefreshToken(),
                                        expiresAtMs = storage.getTokenExpiresAtMs(),
                                        user = storage.getUser()
                                    )
                                    val ssoIntent = Intent(Intent.ACTION_VIEW, Uri.parse(ssoUri)).apply {
                                        setPackage(nativePkg)
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                    runCatching { startActivity(ssoIntent); true }.getOrDefault(false)
                                } else {
                                    false
                                }
                                if (!launchedWithSso) {
                                    nativeIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    runCatching { startActivity(nativeIntent) }
                                }
                            }
                            return
                        }
                        nativeIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        startActivity(nativeIntent)
                    } else {
                        // Launch as a true standalone Android app (zero browser chrome, own Recents card)
                        WannlabsAppActivity.launch(this@EmmaLauncherActivity, app.key, app.name, app.url)
                    }
                }

                fun launchAndroidApp(app: InstalledLauncherApp) {
                    EmmaTaskbarController.recordRecentSlot(app.componentPinKey())
                    val mainIntent = Intent(Intent.ACTION_MAIN).apply {
                        addCategory(Intent.CATEGORY_LAUNCHER)
                        component = ComponentName(app.packageName, app.activityName)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                    }
                    val ok = runCatching { startActivity(mainIntent); true }.getOrDefault(false)
                    if (!ok) {
                        val directIntent = Intent().apply {
                            component = ComponentName(app.packageName, app.activityName)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        val directOk = runCatching { startActivity(directIntent); true }.getOrDefault(false)
                        if (!directOk) {
                            packageManager.getLaunchIntentForPackage(app.packageName)?.let {
                                it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                runCatching { startActivity(it) }
                            }
                        }
                    }
                }

                fun launchBuiltinActivity(cls: Class<*>) {
                    runCatching {
                        startActivity(
                            Intent(this@EmmaLauncherActivity, cls).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                        )
                    }.onFailure {
                        Toast.makeText(this@EmmaLauncherActivity, "Could not open ${cls.simpleName}", Toast.LENGTH_SHORT).show()
                    }
                }

                fun openControlCenterShade() {
                    runCatching {
                        startActivity(
                            Intent(this@EmmaLauncherActivity, EmmaControlCenterActivity::class.java).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                            }
                        )
                    }
                }

                fun launchDockSlot(slotKey: String) {
                    if (slotKey != "builtin:apps") EmmaTaskbarController.recordRecentSlot(slotKey)
                    when {
                        slotKey == "builtin:phone" -> launchBuiltinActivity(EmmaDialerActivity::class.java)
                        slotKey == "builtin:messages" -> launchBuiltinActivity(EmmaMessagesActivity::class.java)
                        slotKey == "builtin:emma" -> launchBuiltinActivity(MainActivity::class.java)
                        slotKey == "builtin:browser" -> com.wannlabs.emma.browser.OlvieBrowserActivity.launch(this@EmmaLauncherActivity)
                        slotKey == "builtin:netguard" -> com.wannlabs.emma.netguard.OlvieNetGuardActivity.launch(this@EmmaLauncherActivity)
                        slotKey == "builtin:apps" -> drawerOpen = true
                        slotKey == "builtin:search" -> launchBuiltinActivity(EmmaSearchActivity::class.java)
                        slotKey == "builtin:camera" -> launchBuiltinActivity(EmmaCameraActivity::class.java)
                        slotKey == "builtin:files" -> launchBuiltinActivity(EmmaFilesActivity::class.java)
                        slotKey == "builtin:settings" -> launchBuiltinActivity(EmmaSettingsActivity::class.java)
                        slotKey == "builtin:store" -> com.wannlabs.emma.core.WannamiaOsRuntime.openWannamiaStore(this@EmmaLauncherActivity)
                        slotKey.startsWith("wl:") -> LauncherCatalog.findWannlabsApp(slotKey.removePrefix("wl:"))?.let(::openWannlabsApp)
                        slotKey.startsWith("cmp:") || slotKey.startsWith("pkg:") -> {
                            LauncherCatalog.findInstalledApp(installedApps, slotKey)?.let(::launchAndroidApp)
                        }
                    }
                }

                fun togglePin(key: String) {
                    val updated = LauncherCatalog.togglePinnedKey(pinnedKeys, key)
                    pinnedKeys = updated
                    storage.setLauncherPinnedShortcuts(updated)
                }

                val dim = launcherCfg.wallpaperDimAlpha.coerceIn(0f, 0.85f)

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color(0xFF0E0F13).copy(alpha = (dim + 0.15f).coerceAtMost(0.92f)),
                                    Color(0xFF140E0B).copy(alpha = dim),
                                    Color(0xFF0E0F13).copy(alpha = (dim + 0.22f).coerceAtMost(0.95f))
                                )
                            )
                        )
                        .combinedClickable(
                            onClick = {},
                            onDoubleClick = {
                                if (shadeCfg.doubleTapScreenshotEnabled) {
                                    com.wannlabs.emma.settings.EmmaScreenshotManager.captureFromActivity(this@EmmaLauncherActivity)
                                }
                            },
                            onLongClick = {
                                com.wannlabs.emma.search.EmmaCircleSearchActivity.launchFromActivity(this@EmmaLauncherActivity)
                            }
                        )
                        .pointerInput(drawerOpen, shadeCfg.enabled) {
                            if (!drawerOpen) {
                                detectVerticalDragGestures { _, dragAmount ->
                                    if (dragAmount < -35f) drawerOpen = true
                                    else if (dragAmount > 35f && shadeCfg.enabled) openControlCenterShade()
                                }
                            }
                        }
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                    ) {
                        // Top Emma Search Bar option (if user puts search bar at Top!)
                        if (launcherCfg.searchBarPosition == "top") {
                            Spacer(Modifier.height(6.dp))
                            EmmaHomeSearchPill(
                                accent = accent,
                                onSearch = { startActivity(Intent(this@EmmaLauncherActivity, EmmaSearchActivity::class.java)) },
                                onVoice = {
                                    startActivity(
                                        Intent(this@EmmaLauncherActivity, EmmaSearchActivity::class.java)
                                            .putExtra(EmmaSearchActivity.EXTRA_VOICE_SEARCH, true)
                                    )
                                },
                                onVisual = {
                                    startActivity(
                                        Intent(this@EmmaLauncherActivity, EmmaSearchActivity::class.java)
                                            .putExtra(EmmaSearchActivity.EXTRA_VISUAL_SEARCH, true)
                                    )
                                }
                            )
                        }

                        // Safe Mode anti-black-screen recovery banner (only appears if rapid crash loop was caught)
                        if (safeModeActive) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = EmmaColors.Orange.copy(alpha = 0.22f),
                                border = BorderStroke(1.dp, EmmaColors.Orange),
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Olvie Safe Mode Active", color = EmmaColors.Amber, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                        Text("Overlays paused to prevent black screen. Tap Restore when ready.", color = EmmaColors.TextPrimary, fontSize = 11.sp)
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = EmmaColors.Orange,
                                        onClick = {
                                            EmmaCrashGuard.exitSafeMode(this@EmmaLauncherActivity)
                                            EmmaShadeController.setSafeMode(false)
                                            safeModeActive = false
                                            resumeConfigNonce.intValue += 1
                                        }
                                    ) {
                                        Text("Restore", color = EmmaColors.OnAccent, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp))
                                    }
                                }
                            }
                        }

                        // Post-launcher 1-tap default suite banner (Phone, Call Screener, Messages, Assistant, Browser, Taskbar)
                        if (DefaultSuiteActivator.shouldShowHomeSuiteBanner(
                                snapshot = roleSnapshot,
                                bannerDismissed = suiteBannerDismissed,
                                includeBrowser = browserEligible
                            )
                        ) {
                            LauncherDefaultSuiteBanner(
                                pendingSteps = suiteSummary.pendingSteps,
                                onActivateAll = { suiteController.startSuite(includeHome = false) },
                                onDismiss = {
                                    suiteBannerDismissed = true
                                    DefaultSuiteActivator.setHomeSuitePromptDismissed(this@EmmaLauncherActivity, true)
                                }
                            )
                        }

                        // Auto-detected Wannlabs App Update Banner (Emma, Mail, Calendar)
                        if (updateState.pendingUpdates.isNotEmpty()) {
                            LauncherUpdateBanner(
                                state = updateState,
                                onActionClick = { target -> triggerUpdateInstall(target, autoTriggered = false) },
                                onDismiss = { target ->
                                    dismissedUpdateKeys = dismissedUpdateKeys + target.uniqueVersionKey()
                                    updateState = updateState.copy(
                                        pendingUpdates = updateState.pendingUpdates.filterNot {
                                            it.uniqueVersionKey() == target.uniqueVersionKey()
                                        }
                                    )
                                }
                            )
                        }

                        // Swipeable Home Pages
                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier.weight(1f)
                        ) { page ->
                            if (page == 0) {
                                LauncherMainHomePage(
                                    config = launcherCfg,
                                    accent = accent,
                                    nowMs = nowMs,
                                    nextEvent = nextEvent,
                                    unreadSmsCount = unreadSmsCount,
                                    screenedCallsCount = screenedCalls.size,
                                    pinnedKeys = pinnedKeys,
                                    installedApps = installedApps,
                                    onOpenCustomize = { customizeOpen = true },
                                    onOpenCalendar = {
                                        LauncherCatalog.findWannlabsApp("calendar")?.let(::openWannlabsApp)
                                    },
                                    onOpenMessages = {
                                        startActivity(Intent(this@EmmaLauncherActivity, EmmaMessagesActivity::class.java))
                                    },
                                    onOpenPhoneScreening = {
                                        startActivity(
                                            Intent(this@EmmaLauncherActivity, EmmaDialerActivity::class.java)
                                                .putExtra(EmmaDialerActivity.EXTRA_OPEN_SCREENING, true)
                                        )
                                    },
                                    onLaunchBuiltin = ::launchDockSlot,
                                    onLaunchWannlabs = ::openWannlabsApp,
                                    onLaunchAndroid = ::launchAndroidApp,
                                    onUnpin = ::togglePin,
                                    onOpenWannlabsPage = {
                                        if (launcherCfg.showWannlabsPage) {
                                            scope.launch { pagerState.animateScrollToPage(1) }
                                        }
                                    }
                                )
                            } else {
                                LauncherWannlabsWorkspacePage(
                                    config = launcherCfg,
                                    accent = accent,
                                    pinnedKeys = pinnedKeys,
                                    onLaunchBuiltin = ::launchDockSlot,
                                    onLaunchWannlabs = ::openWannlabsApp,
                                    onOpenPrivateBrowser = {
                                        openBrowser = Triple("Private Browser", "https://duckduckgo.com/", false)
                                    },
                                    onTogglePin = ::togglePin
                                )
                            }
                        }

                        // Page Indicator + Swipe-Up Drawer Handle
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { drawerOpen = true }
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            repeat(pageCount) { idx ->
                                Box(
                                    modifier = Modifier
                                        .padding(horizontal = 3.dp)
                                        .size(if (pagerState.currentPage == idx) 8.dp else 6.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (pagerState.currentPage == idx) accent
                                            else EmmaColors.TextSecondary.copy(alpha = 0.4f)
                                        )
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Icon(Icons.Rounded.KeyboardArrowUp, "All Apps", tint = EmmaColors.TextSecondary, modifier = Modifier.size(16.dp))
                            Text("All Apps", color = EmmaColors.TextSecondary, fontSize = 11.sp)
                        }

                        // Customizable Bottom Dock Bar
                        if (launcherCfg.showDock) {
                            val slots = launcherCfg.dockSlots.take(5).ifEmpty { LauncherConfig.DEFAULT_DOCK_SLOTS }
                            Surface(
                                shape = RoundedCornerShape(24.dp),
                                color = EmmaColors.Surface.copy(alpha = 0.78f),
                                border = BorderStroke(1.dp, EmmaColors.Border.copy(alpha = 0.55f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 6.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceEvenly,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    slots.forEach { slotKey ->
                                        CustomizableDockSlot(
                                            slotKey = slotKey,
                                            accent = accent,
                                            iconShapeKey = launcherCfg.iconShape,
                                            showLabel = launcherCfg.showLabels,
                                            unreadSmsCount = unreadSmsCount,
                                            installedApps = installedApps,
                                            onClick = { launchDockSlot(slotKey) },
                                            onLongClick = { customizeOpen = true },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }

                        // Bottom Emma Search Bar (Default Pixel-style position)
                        if (launcherCfg.searchBarPosition == "bottom") {
                            EmmaHomeSearchPill(
                                accent = accent,
                                onSearch = { startActivity(Intent(this@EmmaLauncherActivity, EmmaSearchActivity::class.java)) },
                                onVoice = {
                                    startActivity(
                                        Intent(this@EmmaLauncherActivity, EmmaSearchActivity::class.java)
                                            .putExtra(EmmaSearchActivity.EXTRA_VOICE_SEARCH, true)
                                    )
                                },
                                onVisual = {
                                    startActivity(
                                        Intent(this@EmmaLauncherActivity, EmmaSearchActivity::class.java)
                                            .putExtra(EmmaSearchActivity.EXTRA_VISUAL_SEARCH, true)
                                    )
                                }
                            )
                        }
                    }

                    // Unified App Drawer Overlay
                    if (drawerOpen) {
                        LauncherAppDrawer(
                            installedApps = installedApps,
                            pinnedKeys = pinnedKeys,
                            onLaunchBuiltin = { key ->
                                drawerOpen = false
                                launchDockSlot(key)
                            },
                            onLaunchWannlabs = { app ->
                                drawerOpen = false
                                openWannlabsApp(app)
                            },
                            onLaunchAndroid = { app ->
                                drawerOpen = false
                                launchAndroidApp(app)
                            },
                            onTogglePin = ::togglePin,
                            onOpenAppInfo = { pkg ->
                                runCatching {
                                    startActivity(
                                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                            },
                            onUninstallApp = { pkg ->
                                runCatching {
                                    startActivity(
                                        Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg"))
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                            },
                            onClose = { drawerOpen = false }
                        )
                    }

                    // Live Customization Studio
                    if (customizeOpen) {
                        LauncherCustomizeSheet(
                            launcherConfig = launcherCfg,
                            lockConfig = lockCfg,
                            taskbarConfig = taskbarCfg,
                            screenSaverConfig = screenSaverCfg,
                            controlCenterConfig = shadeCfg,
                            installedApps = installedApps,
                            onUpdateLauncher = { next ->
                                launcherCfg = next
                                storage.setLauncherConfig(next)
                            },
                            onUpdateLock = { next ->
                                lockCfg = next
                                storage.setLockScreenConfig(next)
                                if (next.enabled) {
                                    EmmaBackgroundService.ensureRunning(this@EmmaLauncherActivity)
                                }
                            },
                            onUpdateTaskbar = { next ->
                                taskbarCfg = next
                                storage.setTaskbarConfig(next)
                                EmmaTaskbarController.updateConfig(next)
                                if (next.enabled) {
                                    EmmaBackgroundService.ensureRunning(this@EmmaLauncherActivity)
                                }
                            },
                            onUpdateScreenSaver = { next ->
                                screenSaverCfg = next
                                storage.setScreenSaverConfig(next)
                            },
                            onUpdateControlCenter = { next ->
                                shadeCfg = next
                                storage.setControlCenterConfig(next)
                                EmmaShadeController.updateConfig(next)
                                if (next.enabled && next.edgeSwipeEnabled) {
                                    EmmaBackgroundService.ensureRunning(this@EmmaLauncherActivity)
                                }
                            },
                            onOpenControlCenter = {
                                customizeOpen = false
                                openControlCenterShade()
                            },
                            onResetPinnedDefaults = {
                                val defaults = LauncherCatalog.DEFAULT_PINNED_SHORTCUTS
                                pinnedKeys = defaults
                                storage.setLauncherPinnedShortcuts(defaults)
                            },
                            onPreviewLockScreen = {
                                customizeOpen = false
                                startActivity(
                                    Intent(this@EmmaLauncherActivity, EmmaLockScreenActivity::class.java)
                                        .putExtra(EmmaLockScreenActivity.EXTRA_PREVIEW_MODE, true)
                                )
                            },
                            onPreviewScreenSaver = {
                                customizeOpen = false
                                startActivity(
                                    Intent(this@EmmaLauncherActivity, EmmaScreenSaverActivity::class.java)
                                        .putExtra(EmmaScreenSaverActivity.EXTRA_PREVIEW_MODE, true)
                                )
                            },
                            onCheckUpdatesNow = {
                                customizeOpen = false
                                checkLauncherUpdates(force = true, notifyIfCurrent = true)
                            },
                            onDismiss = { customizeOpen = false }
                        )
                    }

                    // Auto-opened 1-tap activation modal when Olvie Home first becomes default launcher
                    if (showAutoSuiteModal && !suiteSummary.allGranted) {
                        LauncherDefaultSuiteModal(
                            summary = suiteSummary,
                            isRestrictedSideload = provenance.isRestrictedSettingsApplicable,
                            isGrapheneOs = provenance.isGrapheneOrHardenedOs,
                            onOpenAppInfo = { RestrictedSettingsHelper.openAppInfo(this@EmmaLauncherActivity) },
                            onActivateAll = {
                                showAutoSuiteModal = false
                                suiteController.startSuite(includeHome = false)
                            },
                            onDismiss = {
                                showAutoSuiteModal = false
                            }
                        )
                    }

                    // Built-in Trusted SSO App Window & Anti-Fingerprinting Browser
                    openBrowser?.let { (title, url, appMode) ->
                        key(title, url) {
                            SecureBrowserDialog(
                                title = title,
                                initialUrl = url,
                                secureBrowserEnabled = storage.isSecureBrowserEnabled(),
                                antiFingerprinting = storage.isSecureBrowserAntiFingerprint(),
                                blockTrackers = storage.isSecureBrowserBlockTrackers(),
                                trustedDomains = storage.getSecureBrowserTrustedDomains(),
                                appMode = appMode,
                                onDismiss = { openBrowser = null }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(EXTRA_OPEN_CUSTOMIZE, false)) {
            openCustomizeOnStart.value = true
        }
        if (intent.getBooleanExtra(EXTRA_OPEN_DRAWER, false)) {
            openDrawerOnStart.value = true
        }
    }

    override fun onResume() {
        super.onResume()
        EmmaApp.isAppInForeground = true
        EmmaTaskbarController.setEmmaHomeVisible(true)
        UpdateInstallEvents.foregroundActivityConsuming = true
        EmmaApp.startBackgroundServiceIfNeeded(this)
        resumeConfigNonce.intValue += 1
    }

    override fun onPause() {
        EmmaApp.isAppInForeground = false
        EmmaTaskbarController.setEmmaHomeVisible(false)
        UpdateInstallEvents.foregroundActivityConsuming = false
        super.onPause()
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(packageReceiver) }
        super.onDestroy()
    }

    companion object {
        const val EXTRA_OPEN_CUSTOMIZE = "extra_open_customize"
        const val EXTRA_OPEN_DRAWER = "extra_open_drawer"
    }
}

@Composable
private fun EmmaHomeSearchPill(
    accent: Color,
    onSearch: () -> Unit,
    onVoice: () -> Unit,
    onVisual: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = EmmaColors.Surface.copy(alpha = 0.94f),
        border = BorderStroke(1.2.dp, accent.copy(alpha = 0.55f)),
        onClick = onSearch,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 12.dp)
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                painter = androidx.compose.ui.res.painterResource(id = R.drawable.ic_wannlabs_logo),
                contentDescription = "Wannlabs Olvie",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(22.dp)
                    .clip(RoundedCornerShape(6.dp))
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = "Search with Olvie…",
                color = EmmaColors.TextSecondary,
                fontSize = 14.5.sp,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onVoice, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Rounded.Mic, "Voice search", tint = accent, modifier = Modifier.size(20.dp))
            }
            IconButton(onClick = onVisual, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Rounded.CameraAlt, "Visual search", tint = EmmaColors.Teal, modifier = Modifier.size(19.dp))
            }
        }
    }
}

@Composable
private fun LauncherMainHomePage(
    config: LauncherConfig,
    accent: Color,
    nowMs: Long,
    nextEvent: CalendarEventItem?,
    unreadSmsCount: Int,
    screenedCallsCount: Int,
    pinnedKeys: List<String>,
    installedApps: List<InstalledLauncherApp>,
    onOpenCustomize: () -> Unit,
    onOpenCalendar: () -> Unit,
    onOpenMessages: () -> Unit,
    onOpenPhoneScreening: () -> Unit,
    onLaunchBuiltin: (String) -> Unit,
    onLaunchWannlabs: (WannlabsAppInfo) -> Unit,
    onLaunchAndroid: (InstalledLauncherApp) -> Unit,
    onUnpin: (String) -> Unit,
    onOpenWannlabsPage: () -> Unit
) {
    val timeFmt = remember(config.use24HourClock) {
        SimpleDateFormat(if (config.use24HourClock) "HH:mm" else "h:mm", Locale.US)
    }
    val dateFmt = remember { SimpleDateFormat("EEEE, MMM d", Locale.US) }
    val cols = config.gridColumns.coerceIn(3, 5)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp, vertical = 12.dp)
    ) {
        // Header Row: Customizable Clock + Customize Studio icon
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                when (config.clockStyle) {
                    "hidden" -> Unit
                    "minimal" -> {
                        Text(
                            text = "${timeFmt.format(Date(nowMs))} · ${dateFmt.format(Date(nowMs))}",
                            color = EmmaColors.TextPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    "compact" -> {
                        Text(
                            text = timeFmt.format(Date(nowMs)),
                            color = EmmaColors.TextPrimary,
                            fontSize = 32.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = dateFmt.format(Date(nowMs)),
                            color = EmmaColors.Peach,
                            fontSize = 13.5.sp
                        )
                    }
                    else -> {
                        Text(
                            text = timeFmt.format(Date(nowMs)),
                            color = EmmaColors.TextPrimary,
                            fontSize = 46.sp,
                            fontWeight = FontWeight.Light,
                            letterSpacing = (-1).sp
                        )
                        Text(
                            text = dateFmt.format(Date(nowMs)),
                            color = EmmaColors.Peach,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
            IconButton(onClick = onOpenCustomize) {
                Icon(Icons.Rounded.Tune, "Customize Home & Lock Screen", tint = accent)
            }
        }

        if (config.showAtAGlance) {
            Spacer(Modifier.height(10.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (nextEvent != null) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = EmmaColors.Surface.copy(alpha = 0.85f),
                        border = BorderStroke(1.dp, EmmaColors.Teal.copy(alpha = 0.4f)),
                        onClick = onOpenCalendar,
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.CalendarMonth, null, tint = EmmaColors.Teal, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = nextEvent.title,
                                color = EmmaColors.TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                if (unreadSmsCount > 0) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = accent.copy(alpha = 0.22f),
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.55f)),
                        onClick = onOpenMessages
                    ) {
                        Text(
                            text = "$unreadSmsCount unread",
                            color = accent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }
                if (screenedCallsCount > 0) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = EmmaColors.Surface.copy(alpha = 0.85f),
                        border = BorderStroke(1.dp, EmmaColors.Border),
                        onClick = onOpenPhoneScreening
                    ) {
                        Text(
                            text = "$screenedCallsCount screened",
                            color = EmmaColors.Teal,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "WANNLABS & PINNED APPS",
                color = accent,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.7.sp,
                modifier = Modifier.weight(1f)
            )
            if (config.showWannlabsPage) {
                Text(
                    text = "All 18 Wannlabs →",
                    color = EmmaColors.Teal,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable(onClick = onOpenWannlabsPage)
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        LazyVerticalGrid(
            columns = GridCells.Fixed(cols),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.weight(1f)
        ) {
            items(pinnedKeys, key = { it }) { key ->
                when {
                    key.startsWith("builtin:") -> {
                        val bi = LauncherCatalog.findBuiltinApp(key)
                        if (bi != null) {
                            BuiltinAppTile(
                                app = bi,
                                pinned = true,
                                iconSizeDp = config.iconSizeDp,
                                iconShapeKey = config.iconShape,
                                showLabel = config.showLabels,
                                onClick = { onLaunchBuiltin(bi.key) },
                                onLongClick = { onUnpin(key) }
                            )
                        }
                    }
                    key.startsWith("wl:") -> {
                        val wl = LauncherCatalog.findWannlabsApp(key.removePrefix("wl:"))
                        if (wl != null) {
                            WannlabsAppTile(
                                app = wl,
                                pinned = true,
                                iconSizeDp = config.iconSizeDp,
                                iconShapeKey = config.iconShape,
                                showLabel = config.showLabels,
                                onClick = { onLaunchWannlabs(wl) },
                                onLongClick = { onUnpin(key) }
                            )
                        }
                    }
                    key.startsWith("cmp:") || key.startsWith("pkg:") -> {
                        val app = LauncherCatalog.findInstalledApp(installedApps, key)
                        if (app != null) {
                            AndroidAppTile(
                                app = app,
                                iconSizeDp = config.iconSizeDp,
                                iconShapeKey = config.iconShape,
                                showLabel = config.showLabels,
                                onClick = { onLaunchAndroid(app) },
                                onLongClick = { onUnpin(key) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LauncherWannlabsWorkspacePage(
    config: LauncherConfig,
    accent: Color,
    pinnedKeys: List<String>,
    onLaunchBuiltin: (String) -> Unit,
    onLaunchWannlabs: (WannlabsAppInfo) -> Unit,
    onOpenPrivateBrowser: () -> Unit,
    onTogglePin: (String) -> Unit
) {
    val grouped = remember { WannlabsAppsCatalog.ALL_APPS.groupBy { it.category } }
    val cols = config.gridColumns.coerceIn(3, 5)

    LazyVerticalGrid(
        columns = GridCells.Fixed(cols),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item(span = { GridItemSpan(cols) }) {
            Column {
                Text(
                    text = "Wannlabs Workspace",
                    color = EmmaColors.TextPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = "Auto-signed in with Olvie SSO · Long-press to pin to Home",
                    color = EmmaColors.TextSecondary,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = EmmaColors.Teal.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, EmmaColors.Teal.copy(alpha = 0.45f)),
                    onClick = onOpenPrivateBrowser,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Shield, null, tint = EmmaColors.Teal, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Private Anti-Fingerprinting Browser", color = EmmaColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
            }
        }

        item(span = { GridItemSpan(cols) }) {
            Text(
                text = "EMMA DEVICE APPS",
                color = EmmaColors.Teal,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
                modifier = Modifier.padding(top = 6.dp)
            )
        }
        items(LauncherCatalog.BUILTIN_HOME_APPS.filterNot { it.key == "builtin:browser" }, key = { "page_bi_${it.key}" }) { app ->
            BuiltinAppTile(
                app = app,
                pinned = pinnedKeys.contains(app.key),
                iconSizeDp = config.iconSizeDp,
                iconShapeKey = config.iconShape,
                showLabel = config.showLabels,
                onClick = { onLaunchBuiltin(app.key) },
                onLongClick = { onTogglePin(app.key) }
            )
        }

        grouped.forEach { (category, apps) ->
            item(span = { GridItemSpan(cols) }) {
                Text(
                    text = category.uppercase(),
                    color = accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
            items(apps, key = { "page_wl_${it.key}" }) { app ->
                WannlabsAppTile(
                    app = app,
                    pinned = pinnedKeys.contains("wl:${app.key}"),
                    iconSizeDp = config.iconSizeDp,
                    iconShapeKey = config.iconShape,
                    showLabel = config.showLabels,
                    onClick = { onLaunchWannlabs(app) },
                    onLongClick = { onTogglePin("wl:${app.key}") }
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CustomizableDockSlot(
    slotKey: String,
    accent: Color,
    iconShapeKey: String,
    showLabel: Boolean,
    unreadSmsCount: Int,
    installedApps: List<InstalledLauncherApp>,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = remember(iconShapeKey) { LauncherCatalog.iconShapeForKey(iconShapeKey) }

    if (slotKey == "builtin:emma") {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color(0xFF141110),
                border = BorderStroke(1.5.dp, EmmaColors.Orange.copy(alpha = 0.75f)),
                modifier = Modifier.size(52.dp)
            ) {
                Image(
                    painter = androidx.compose.ui.res.painterResource(id = R.drawable.ic_wannlabs_logo),
                    contentDescription = "Olvie AI",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            if (showLabel) {
                Spacer(Modifier.height(3.dp))
                Text("Olvie", color = accent, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
        return
    }

    if (slotKey.startsWith("cmp:") || slotKey.startsWith("pkg:")) {
        val app = LauncherCatalog.findInstalledApp(installedApps, slotKey)
        val fallbackName = slotKey.substringAfter(':').substringBefore('/').substringAfterLast('.')
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)
        ) {
            if (app?.icon != null) {
                Image(
                    bitmap = app.icon,
                    contentDescription = app.label,
                    modifier = Modifier.size(48.dp).clip(shape)
                )
            } else {
                Surface(shape = shape, color = EmmaColors.SurfaceElevated, modifier = Modifier.size(48.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Text((app?.label ?: fallbackName).take(1).uppercase(), color = accent, fontWeight = FontWeight.Bold)
                    }
                }
            }
            if (showLabel) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = (app?.label ?: fallbackName).take(9),
                    color = EmmaColors.TextSecondary,
                    fontSize = 10.5.sp,
                    maxLines = 1
                )
            }
        }
        return
    }

    val (icon, label, tint, badge) = when {
        slotKey == "builtin:phone" -> DockSpec(Icons.Rounded.Call, "Phone", Color(0xFF34D399), 0)
        slotKey == "builtin:messages" -> DockSpec(Icons.AutoMirrored.Rounded.Message, "Messages", EmmaColors.Teal, unreadSmsCount)
        slotKey == "builtin:browser" -> DockSpec(Icons.Rounded.Shield, "Browser", Color(0xFF38BDF8), 0)
        slotKey == "builtin:netguard" -> DockSpec(Icons.Rounded.Security, "NetGuard", EmmaColors.Teal, 0)
        slotKey == "builtin:apps" -> DockSpec(Icons.Rounded.Apps, "Apps", accent, 0)
        slotKey == "builtin:search" -> DockSpec(Icons.Rounded.Search, "Search", accent, 0)
        slotKey == "builtin:camera" -> DockSpec(Icons.Rounded.CameraAlt, "Camera", EmmaColors.Peach, 0)
        slotKey == "builtin:files" -> DockSpec(Icons.Rounded.Folder, "Files", Color(0xFF38BDF8), 0)
        slotKey == "builtin:settings" -> DockSpec(Icons.Rounded.Settings, "Settings", Color(0xFF94A3B8), 0)
        slotKey == "builtin:store" -> DockSpec(Icons.Rounded.Storefront, "Store", EmmaColors.Peach, 0)
        slotKey.startsWith("wl:") -> {
            val k = slotKey.removePrefix("wl:")
            val vis = LauncherCatalog.visualForWannlabs(k)
            val wlName = LauncherCatalog.findWannlabsApp(k)?.name?.removePrefix("Wannlabs ") ?: "Wannlabs"
            DockSpec(vis.icon, wlName.take(9), vis.accent, 0)
        }
        else -> DockSpec(Icons.Rounded.Apps, "Apps", accent, 0)
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        Box {
            Surface(
                shape = shape,
                color = EmmaColors.Surface.copy(alpha = 0.92f),
                border = BorderStroke(1.dp, tint.copy(alpha = 0.45f)),
                modifier = Modifier.size(48.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(24.dp))
                }
            }
            if (badge > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .clip(CircleShape)
                        .background(EmmaColors.Danger)
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = if (badge > 99) "99+" else badge.toString(),
                        color = Color.White,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
        if (showLabel) {
            Spacer(Modifier.height(3.dp))
            Text(label, color = EmmaColors.TextSecondary, fontSize = 10.5.sp, maxLines = 1)
        }
    }
}

private data class DockSpec(val icon: ImageVector, val label: String, val tint: Color, val badge: Int)
