package com.wannlabs.emma.core

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import com.wannlabs.emma.actions.PhoneActionExecutor
import com.wannlabs.emma.actions.UiAgentController
import com.wannlabs.emma.api.EmmaChatClient
import com.wannlabs.emma.api.EmmaVoiceClient
import com.wannlabs.emma.api.EmmaWritingStyleClient
import com.wannlabs.emma.api.RemoteDesktopClient
import com.wannlabs.emma.api.WannlabsBillingClient
import com.wannlabs.emma.api.WannlabsCalendarClient
import com.wannlabs.emma.auth.AuthRepository
import com.wannlabs.emma.background.BackgroundTaskManager
import com.wannlabs.emma.background.EmmaBackgroundService
import com.wannlabs.emma.comms.DeviceLocationProvider
import com.wannlabs.emma.comms.NotificationInboxStore
import com.wannlabs.emma.comms.PhoneCommsReader
import com.wannlabs.emma.comms.WritingHabitLearner
import com.wannlabs.emma.dialer.CallScreeningStore
import com.wannlabs.emma.dialer.DialerRepository
import com.wannlabs.emma.keyboard.ClipboardHistoryEngine
import com.wannlabs.emma.keyboard.WordEngine
import com.wannlabs.emma.launcher.EmmaTaskbarController
import com.wannlabs.emma.messaging.LinkPreviewEngine
import com.wannlabs.emma.messaging.SmsMmsRepository
import com.wannlabs.emma.settings.EmmaShadeController
import com.wannlabs.emma.voice.VoiceController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * Dependency container shared across MainActivity, AssistantOverlayActivity,
 * BackgroundService, NotificationListenerService, SmsMonitorReceiver, and AccessibilityService.
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    val storage = SecureStorage(appContext)
    val authRepository = AuthRepository(storage, httpClient)
    val chatClient = EmmaChatClient(authRepository, httpClient)
    val voiceClient = EmmaVoiceClient(authRepository, httpClient)
    val remoteDesktopClient = RemoteDesktopClient(storage, httpClient)
    val billingClient = WannlabsBillingClient(authRepository, httpClient)
    val calendarClient = WannlabsCalendarClient(authRepository, httpClient)
    val commsReader = PhoneCommsReader(appContext)
    val callScreeningStore = CallScreeningStore(appContext, storage)
    val dialerRepository = DialerRepository(appContext, commsReader)
    val smsMmsRepository = SmsMmsRepository(appContext, commsReader)
    val linkPreviewEngine = LinkPreviewEngine(httpClient)
    val locationProvider = DeviceLocationProvider(appContext)
    val notificationInbox = NotificationInboxStore(storage)
    val writingHabitLearner = WritingHabitLearner(storage)
    val writingStyleClient = EmmaWritingStyleClient(authRepository, httpClient, writingHabitLearner)
    val wordEngine = WordEngine()
    val clipboardHistory = ClipboardHistoryEngine(storage.getClipboardHistory())
    val appUpdater = AppUpdater(httpClient)
    val backgroundTaskManager = BackgroundTaskManager(
        context = appContext,
        storage = storage,
        chatClient = chatClient,
        commsReader = commsReader,
        notificationInbox = notificationInbox,
        calendarClient = calendarClient,
        writingHabitLearner = writingHabitLearner,
        writingStyleClient = writingStyleClient,
        scope = appScope
    )
    val phoneActionExecutor = PhoneActionExecutor(
        context = appContext,
        calendarClient = calendarClient,
        commsReader = commsReader,
        locationProvider = locationProvider,
        notificationInbox = notificationInbox,
        backgroundTaskManager = backgroundTaskManager
    )
    val uiAgentController = UiAgentController(chatClient, phoneActionExecutor, appScope)
    val voiceController = VoiceController(appContext, voiceClient, appScope)
}

class EmmaApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        EmmaCrashGuard.install(this)
        val safeMode = EmmaCrashGuard.isSafeModeActive(this)
        EmmaShadeController.setSafeMode(safeMode)

        container = AppContainer(this)
        container.appScope.launch(Dispatchers.IO) {
            runCatching { container.wordEngine.ensureLoaded(this@EmmaApp) }
        }
        runCatching { createNotificationChannels() }

        val taskbarCfg = container.storage.getTaskbarConfig()
        val shadeCfg = container.storage.getControlCenterConfig()
        EmmaTaskbarController.updateConfig(if (safeMode) taskbarCfg.copy(enabled = false) else taskbarCfg)
        EmmaShadeController.updateConfig(shadeCfg)

        // Note: Do NOT call ContextCompat.startForegroundService() from Application.onCreate().
        // Android 12–16 wakes EmmaApp in the background for IME, NotificationListener, Accessibility,
        // and SMS receivers; launching a Foreground Service from a cold background process triggers
        // ForegroundServiceStartNotAllowedException / ForegroundServiceDidNotStartInTimeException crashes.
        // Foreground Activities safely invoke startBackgroundServiceIfNeeded() in onResume().
    }

    private fun createNotificationChannels() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val statusChannel = NotificationChannel(
            EmmaConfig.NOTIFICATION_CHANNEL_AGENT,
            "Olvie Background Service",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Keeps Olvie active in the background for quick voice/assistant tasks"
            setShowBadge(false)
        }
        val resultsChannel = NotificationChannel(
            EmmaConfig.NOTIFICATION_CHANNEL_RESULTS,
            "Olvie Task Results & Alerts",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Deliveries from Olvie background tasks, summaries, and watched texts"
        }
        val callsChannel = NotificationChannel(
            EmmaConfig.NOTIFICATION_CHANNEL_CALLS,
            "Olvie Phone Incoming & Active Calls",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Incoming call heads-up, lock-screen call UI, and Olvie Call Screening"
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
        }
        val messagesChannel = NotificationChannel(
            EmmaConfig.NOTIFICATION_CHANNEL_MESSAGES,
            "Olvie Messages (SMS & MMS)",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Incoming SMS and MMS texts with inline direct reply"
            enableVibration(true)
            setShowBadge(true)
        }
        nm.createNotificationChannel(statusChannel)
        nm.createNotificationChannel(resultsChannel)
        nm.createNotificationChannel(callsChannel)
        nm.createNotificationChannel(messagesChannel)
    }

    companion object {
        @Volatile
        var isAppInForeground: Boolean = false

        fun containerOf(context: Context): AppContainer =
            (context.applicationContext as EmmaApp).container

        fun startBackgroundServiceIfNeeded(context: Context) {
            val appCtx = context.applicationContext
            if (EmmaCrashGuard.isSafeModeActive(appCtx)) return
            val c = runCatching { containerOf(appCtx) }.getOrNull() ?: return
            val taskbarCfg = c.storage.getTaskbarConfig()
            val shadeCfg = c.storage.getControlCenterConfig()
            val shouldRun = (c.storage.isBackgroundModeEnabled() && c.authRepository.isSignedIn()) ||
                taskbarCfg.enabled ||
                (shadeCfg.enabled && shadeCfg.edgeSwipeEnabled) ||
                c.storage.getLockScreenConfig().enabled ||
                c.storage.getMessagesConfig().backgroundSyncEnabled
            if (shouldRun) {
                EmmaBackgroundService.ensureRunning(appCtx)
            }
        }
    }
}
