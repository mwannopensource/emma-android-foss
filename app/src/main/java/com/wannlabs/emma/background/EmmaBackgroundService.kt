package com.wannlabs.emma.background

import android.Manifest
import android.app.ActivityManager
import android.app.KeyguardManager
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Telephony
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.wannlabs.emma.MainActivity
import com.wannlabs.emma.R
import com.wannlabs.emma.assistant.AssistantOverlayActivity
import com.wannlabs.emma.core.EmmaApp
import com.wannlabs.emma.core.EmmaConfig
import com.wannlabs.emma.core.EmmaCrashGuard
import com.wannlabs.emma.core.OverlayWindowHelper
import com.wannlabs.emma.dialer.CallManager
import com.wannlabs.emma.launcher.EmmaLockScreenActivity
import com.wannlabs.emma.launcher.EmmaTaskbarController
import com.wannlabs.emma.launcher.EmmaTaskbarOverlay
import com.wannlabs.emma.settings.EmmaShadeController
import com.wannlabs.emma.settings.EmmaShadeEdgeOverlay
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Pure JVM-testable guard deciding whether calling startForegroundService() is allowed
 * under Android 12+ background FGS launch restrictions.
 */
object ForegroundServiceLaunchGuard {
    fun canStartForegroundService(
        sdkInt: Int,
        isAppInForeground: Boolean,
        isServiceAlreadyRunning: Boolean,
        processIsForeground: Boolean,
        isSafeMode: Boolean
    ): Boolean {
        if (isSafeMode) return false
        if (sdkInt < Build.VERSION_CODES.S) return true
        return isAppInForeground || isServiceAlreadyRunning || processIsForeground
    }
}

/**
 * Lightweight persistent Foreground Service that keeps Emma alive in the phone background
 * to run scheduled tasks, observe live SMS/MMS changes, keep taskbar/shade overlays updated
 * with visual WindowContexts, and display the optional Emma Lock Screen.
 */
class EmmaBackgroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var taskbarOverlay: EmmaTaskbarOverlay? = null
    private var shadeEdgeOverlay: EmmaShadeEdgeOverlay? = null
    private var mmsSmsObserver: ContentObserver? = null

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != Intent.ACTION_SCREEN_ON) return
            if (EmmaCrashGuard.isSafeModeActive(context)) return
            val container = runCatching { EmmaApp.containerOf(context.applicationContext) }.getOrNull() ?: return
            if (!container.storage.getLockScreenConfig().enabled) return
            if (CallManager.state.value.hasCall) return
            val km = context.getSystemService(KeyguardManager::class.java)
            if (km?.isKeyguardLocked == true) {
                val lockIntent = Intent(context, EmmaLockScreenActivity::class.java).apply {
                    addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP or
                            Intent.FLAG_ACTIVITY_NO_ANIMATION
                    )
                }
                runCatching { context.startActivity(lockIntent) }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        _running.value = true
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
        }
        runCatching {
            ContextCompat.registerReceiver(this, screenReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
        }

        registerMmsSmsObserver()

        val storage = EmmaApp.containerOf(applicationContext).storage
        val safeMode = EmmaCrashGuard.isSafeModeActive(applicationContext)
        EmmaShadeController.setSafeMode(safeMode)
        if (!safeMode) {
            val visualCtx = OverlayWindowHelper.createOverlayContext(this)
            EmmaTaskbarController.updateConfig(storage.getTaskbarConfig())
            val overlay = EmmaTaskbarOverlay(visualCtx, serviceScope)
            taskbarOverlay = overlay
            serviceScope.launch {
                EmmaTaskbarController.state.collect { st ->
                    runCatching { overlay.applyState(st) }
                }
            }

            EmmaShadeController.updateConfig(storage.getControlCenterConfig())
            val shadeOverlay = EmmaShadeEdgeOverlay(visualCtx)
            shadeEdgeOverlay = shadeOverlay
            serviceScope.launch {
                EmmaShadeController.state.collect { st ->
                    runCatching { shadeOverlay.applyState(st) }
                }
            }
            serviceScope.launch {
                EmmaApp.containerOf(applicationContext).notificationInbox.items.collect { items ->
                    runCatching { shadeOverlay.updateNotificationCount(items.count { !it.isSilent }) }
                }
            }
        }
    }

    private fun registerMmsSmsObserver() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) {
            return
        }
        val observer = object : ContentObserver(mainHandler) {
            private var lastNotifyMs = 0L
            override fun onChange(selfChange: Boolean, uri: Uri?) {
                val now = System.currentTimeMillis()
                if (now - lastNotifyMs < 400L) return
                lastNotifyMs = now
                runCatching {
                    EmmaApp.containerOf(applicationContext).smsMmsRepository.notifyChanged()
                }
            }
        }
        runCatching {
            contentResolver.registerContentObserver(Telephony.MmsSms.CONTENT_URI, true, observer)
            mmsSmsObserver = observer
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        runCatching { taskbarOverlay?.onConfigurationChanged() }
        runCatching { shadeEdgeOverlay?.onConfigurationChanged() }
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        // Defensive Android 15+ FGS timeout handler: never let Android crash the process
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        _running.value = false
        stopSelf(startId)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
            _running.value = false
            stopSelf()
            return START_NOT_STICKY
        }

        val statusLine = intent?.getStringExtra(EXTRA_STATUS_TEXT)
            ?: "Ready in background · Tap to ask"
        val notification = buildNotification(statusLine)

        val startedForeground = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            true
        }.getOrElse {
            // Fallback without explicit type so we fulfill Android's startForeground contract if possible
            runCatching {
                startForeground(NOTIFICATION_ID, notification)
                true
            }.getOrDefault(false)
        }

        if (!startedForeground) {
            _running.value = false
            stopSelf(startId)
            return START_NOT_STICKY
        }

        _running.value = true

        // Re-verify all scheduled alarms are registered
        runCatching { EmmaApp.containerOf(applicationContext).backgroundTaskManager.rescheduleAllAlarms() }
        return START_STICKY
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(screenReceiver) }
        mmsSmsObserver?.let { obs -> runCatching { contentResolver.unregisterContentObserver(obs) } }
        mmsSmsObserver = null
        runCatching { taskbarOverlay?.destroy() }
        taskbarOverlay = null
        runCatching { shadeEdgeOverlay?.destroy() }
        shadeEdgeOverlay = null
        runCatching { com.wannlabs.emma.core.WannamiaOsRuntime.setNativeStatusBarHidden(applicationContext, false) }
        serviceScope.cancel()
        _running.value = false
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun buildNotification(statusLine: String): Notification {
        val askIntent = Intent(this, AssistantOverlayActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val askPi = PendingIntent.getActivity(
            this,
            3001,
            askIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val liveIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(MainActivity.EXTRA_OPEN_LIVE_VOICE, true)
        }
        val livePi = PendingIntent.getActivity(
            this,
            3002,
            liveIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, EmmaConfig.NOTIFICATION_CHANNEL_AGENT)
            .setSmallIcon(R.drawable.ic_emma_tile)
            .setContentTitle("Olvie Assistant")
            .setContentText(statusLine)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(askPi)
            .addAction(R.drawable.ic_emma_tile, "Ask Olvie", askPi)
            .addAction(R.drawable.ic_mic, "Live Voice", livePi)
            .build()
    }

    companion object {
        private const val NOTIFICATION_ID = 4101
        private const val ACTION_STOP = "com.wannlabs.emma.STOP_BG"
        private const val EXTRA_STATUS_TEXT = "extra_status_text"

        private val _running = MutableStateFlow(false)
        val running: StateFlow<Boolean> = _running.asStateFlow()

        private fun isProcessForeground(context: Context): Boolean {
            return runCatching {
                val info = ActivityManager.RunningAppProcessInfo()
                ActivityManager.getMyMemoryState(info)
                info.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND ||
                    info.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE
            }.getOrDefault(false)
        }

        fun ensureRunning(context: Context, statusText: String? = null) {
            val appCtx = context.applicationContext
            val allowed = ForegroundServiceLaunchGuard.canStartForegroundService(
                sdkInt = Build.VERSION.SDK_INT,
                isAppInForeground = EmmaApp.isAppInForeground,
                isServiceAlreadyRunning = _running.value,
                processIsForeground = isProcessForeground(appCtx),
                isSafeMode = EmmaCrashGuard.isSafeModeActive(appCtx)
            )
            if (!allowed) return
            runCatching {
                val intent = Intent(appCtx, EmmaBackgroundService::class.java).apply {
                    if (!statusText.isNullOrBlank()) putExtra(EXTRA_STATUS_TEXT, statusText)
                }
                if (_running.value) {
                    appCtx.startService(intent)
                } else {
                    ContextCompat.startForegroundService(appCtx, intent)
                }
            }
        }

        fun stop(context: Context) {
            runCatching {
                val intent = Intent(context.applicationContext, EmmaBackgroundService::class.java).apply {
                    action = ACTION_STOP
                }
                context.applicationContext.startService(intent)
            }
        }
    }
}
