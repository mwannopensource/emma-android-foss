package com.wannlabs.emma.launcher

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Message
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.ClearAll
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wannlabs.emma.assistant.AssistantOverlayActivity
import com.wannlabs.emma.comms.NotificationInboxStore
import com.wannlabs.emma.core.CalendarEventItem
import com.wannlabs.emma.core.EmmaApp
import com.wannlabs.emma.core.IncomingNotificationItem
import com.wannlabs.emma.core.LockScreenConfig
import com.wannlabs.emma.dialer.EmmaDialerActivity
import com.wannlabs.emma.messaging.EmmaMessagesActivity
import com.wannlabs.emma.ui.theme.EmmaColors
import com.wannlabs.emma.ui.theme.EmmaTheme
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.Date
import java.util.Locale

/**
 * Opt-in Customizable Emma Ambient Lock Screen.
 * Supports live incoming notifications with swipe-to-dismiss (synced with Android's system tray),
 * Clear All, per-app muting, detailed/compact/icons styles, calendar & battery glance, and secure unlock.
 */
class EmmaLockScreenActivity : ComponentActivity() {

    private var flashlightOn = mutableStateOf(false)

    private val userPresentReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_USER_PRESENT) {
                finish()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        }

        runCatching {
            androidx.core.content.ContextCompat.registerReceiver(
                this,
                userPresentReceiver,
                IntentFilter(Intent.ACTION_USER_PRESENT),
                androidx.core.content.ContextCompat.RECEIVER_EXPORTED
            )
        }

        val container = EmmaApp.containerOf(this)
        val isPreview = intent?.getBooleanExtra(EXTRA_PREVIEW_MODE, false) == true
        if (!isPreview) {
            val km = getSystemService(KeyguardManager::class.java)
            if (km != null && !km.isKeyguardLocked) {
                finish()
                return
            }
        }

        setContent {
            EmmaTheme {
                var cfg by remember { mutableStateOf(container.storage.getLockScreenConfig()) }
                var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }
                var batteryPct by remember { mutableIntStateOf(readBatteryPct()) }
                var batteryCharging by remember { mutableStateOf(isBatteryCharging()) }
                var nextEvent by remember { mutableStateOf<CalendarEventItem?>(null) }
                val rawNotifications by container.notificationInbox.items.collectAsState()
                val visibleNotifications = remember(rawNotifications, cfg.mutedPackages, cfg.maxNotifications) {
                    NotificationInboxStore.filterForDisplay(rawNotifications, cfg.mutedPackages, cfg.maxNotifications)
                }

                LaunchedEffect(Unit) {
                    if (cfg.showCalendarEvent && container.authRepository.isSignedIn()) {
                        val from = Instant.now().toString()
                        val to = Instant.now().plus(1, ChronoUnit.DAYS).toString()
                        nextEvent = container.calendarClient.listItems(from, to).getOrNull()?.firstOrNull()
                    }
                    while (true) {
                        nowMs = System.currentTimeMillis()
                        batteryPct = readBatteryPct()
                        batteryCharging = isBatteryCharging()
                        delay(15_000L)
                    }
                }

                EmmaLockScreenContent(
                    config = cfg,
                    nowMs = nowMs,
                    batteryPct = batteryPct,
                    batteryCharging = batteryCharging,
                    nextEvent = nextEvent,
                    notifications = visibleNotifications,
                    flashlightOn = flashlightOn.value,
                    isPreview = isPreview,
                    onQuickAction = { actionKey -> handleQuickAction(actionKey) },
                    onDismissNotification = { item ->
                        container.notificationInbox.dismiss(item.id)
                    },
                    onClearAllNotifications = {
                        container.notificationInbox.dismissAll()
                    },
                    onMuteApp = { item ->
                        val nextMuted = (cfg.mutedPackages + item.packageName).distinct()
                        val updated = cfg.copy(mutedPackages = nextMuted)
                        cfg = updated
                        container.storage.setLockScreenConfig(updated)
                        Toast.makeText(this, "Muted ${item.appName} on Lock Screen", Toast.LENGTH_SHORT).show()
                    },
                    onOpenNotification = { item ->
                        if (isPreview) {
                            container.notificationInbox.openNotification(this, item)
                            finish()
                        } else {
                            requestNativeUnlock {
                                container.notificationInbox.openNotification(this, item)
                            }
                        }
                    },
                    onRequestUnlock = {
                        if (isPreview) finish() else requestNativeUnlock()
                    }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val isPreview = intent?.getBooleanExtra(EXTRA_PREVIEW_MODE, false) == true
        if (!isPreview) {
            val km = getSystemService(KeyguardManager::class.java)
            if (km != null && !km.isKeyguardLocked) {
                finish()
            }
        }
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(userPresentReceiver) }
        super.onDestroy()
    }

    private fun requestNativeUnlock(onUnlocked: (() -> Unit)? = null) {
        val km = getSystemService(KeyguardManager::class.java)
        if (km != null && km.isKeyguardLocked) {
            km.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() {
                    onUnlocked?.invoke()
                    finish()
                }
            })
        } else {
            onUnlocked?.invoke()
            finish()
        }
    }

    private fun handleQuickAction(actionKey: String) {
        when (actionKey) {
            "flashlight" -> toggleFlashlight()
            "camera" -> {
                val intent = Intent(this, com.wannlabs.emma.camera.EmmaCameraActivity::class.java).apply {
                    action = MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runCatching { startActivity(intent) }
            }
            "emma" -> {
                startActivity(
                    Intent(this, AssistantOverlayActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        putExtra(AssistantOverlayActivity.EXTRA_AUTO_LISTEN, true)
                    }
                )
            }
            "phone" -> {
                requestNativeUnlock {
                    startActivity(Intent(this, EmmaDialerActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
            "messages" -> {
                requestNativeUnlock {
                    startActivity(Intent(this, EmmaMessagesActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
        }
    }

    private fun toggleFlashlight() {
        runCatching {
            val cm = getSystemService(CameraManager::class.java) ?: return
            val id = cm.cameraIdList.firstOrNull { cid ->
                val chars = cm.getCameraCharacteristics(cid)
                chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                    chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            } ?: return
            val next = !flashlightOn.value
            cm.setTorchMode(id, next)
            flashlightOn.value = next
        }
    }

    private fun readBatteryPct(): Int {
        return com.wannlabs.emma.settings.BatteryInfoReader.read(this).percent
    }

    private fun isBatteryCharging(): Boolean {
        return com.wannlabs.emma.settings.BatteryInfoReader.read(this).charging
    }

    companion object {
        const val EXTRA_PREVIEW_MODE = "extra_preview_mode"
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun EmmaLockScreenContent(
    config: LockScreenConfig,
    nowMs: Long,
    batteryPct: Int,
    batteryCharging: Boolean,
    nextEvent: CalendarEventItem?,
    notifications: List<IncomingNotificationItem>,
    flashlightOn: Boolean,
    isPreview: Boolean,
    onQuickAction: (String) -> Unit,
    onDismissNotification: (IncomingNotificationItem) -> Unit,
    onClearAllNotifications: () -> Unit,
    onMuteApp: (IncomingNotificationItem) -> Unit,
    onOpenNotification: (IncomingNotificationItem) -> Unit,
    onRequestUnlock: () -> Unit
) {
    val accent = remember(config.accentTheme) { LauncherCatalog.accentColorForTheme(config.accentTheme) }
    val dateFmt = remember { SimpleDateFormat("EEEE, MMMM d", Locale.US) }
    val hourFmt = remember(config.use24HourClock) { SimpleDateFormat(if (config.use24HourClock) "HH" else "h", Locale.US) }
    val minFmt = remember { SimpleDateFormat("mm", Locale.US) }
    val fullTimeFmt = remember(config.use24HourClock) { SimpleDateFormat(if (config.use24HourClock) "HH:mm" else "h:mm", Locale.US) }
    val alpha = config.wallpaperDimAlpha.coerceIn(0.1f, 0.9f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color.Black.copy(alpha = (alpha + 0.15f).coerceAtMost(0.92f)),
                        Color(0xFF140E0B).copy(alpha = alpha),
                        Color.Black.copy(alpha = (alpha + 0.2f).coerceAtMost(0.95f))
                    )
                )
            )
            .pointerInput(Unit) {
                detectVerticalDragGestures { _, dragAmount ->
                    if (dragAmount < -45f) onRequestUnlock()
                }
            }
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 22.dp, vertical = 18.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (isPreview) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = accent.copy(alpha = 0.22f),
                    border = BorderStroke(1.dp, accent),
                    onClick = onRequestUnlock
                ) {
                    Text(
                        text = "Lock Screen Preview · Swipe up or tap to close",
                        color = accent,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
                Spacer(Modifier.height(10.dp))
            }

            Spacer(Modifier.height(12.dp))

            // Customizable Clock Style
            when (config.clockStyle) {
                "stacked" -> {
                    Text(
                        text = hourFmt.format(Date(nowMs)),
                        color = accent,
                        fontSize = 76.sp,
                        fontWeight = FontWeight.ExtraBold,
                        lineHeight = 74.sp
                    )
                    Text(
                        text = minFmt.format(Date(nowMs)),
                        color = EmmaColors.TextPrimary,
                        fontSize = 76.sp,
                        fontWeight = FontWeight.Light,
                        lineHeight = 74.sp
                    )
                }
                "minimal" -> {
                    Text(
                        text = fullTimeFmt.format(Date(nowMs)),
                        color = EmmaColors.TextPrimary,
                        fontSize = 48.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                else -> {
                    Text(
                        text = fullTimeFmt.format(Date(nowMs)),
                        color = EmmaColors.TextPrimary,
                        fontSize = 66.sp,
                        fontWeight = FontWeight.Light,
                        letterSpacing = (-2).sp
                    )
                }
            }

            Spacer(Modifier.height(6.dp))
            Text(
                text = dateFmt.format(Date(nowMs)),
                color = EmmaColors.Peach,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium
            )

            if (config.customTagline.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = config.customTagline,
                    color = EmmaColors.TextSecondary,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center
                )
            }

            if (config.showBatteryStatus) {
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        if (batteryCharging) Icons.Rounded.BatteryChargingFull else Icons.Rounded.BatteryStd,
                        contentDescription = null,
                        tint = if (batteryCharging) EmmaColors.Teal else EmmaColors.TextSecondary,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    val pctText = if (batteryPct in 0..100) "$batteryPct%" else "--%"
                    Text(
                        text = if (batteryCharging) "Charging · $pctText" else pctText,
                        color = EmmaColors.TextSecondary,
                        fontSize = 12.sp
                    )
                }
            }

            // Next Wannlabs Calendar Event Pill
            if (config.showCalendarEvent && nextEvent != null) {
                Spacer(Modifier.height(12.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = EmmaColors.Surface.copy(alpha = 0.78f),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.CalendarMonth, null, tint = accent, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = nextEvent.title,
                            color = EmmaColors.TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // Interactive Lock Screen Notifications Feed (Swipe Left/Right to Dismiss + Clear All + Mute)
            if (config.showNotifications && notifications.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (config.allowSwipeDismiss) {
                            "${notifications.size} notifications · Swipe to dismiss"
                        } else {
                            "${notifications.size} notifications"
                        },
                        color = EmmaColors.TextSecondary,
                        fontSize = 11.5.sp,
                        modifier = Modifier.weight(1f)
                    )
                    if (config.showClearAllButton) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = EmmaColors.Surface.copy(alpha = 0.85f),
                            border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
                            onClick = onClearAllNotifications
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.ClearAll, null, tint = accent, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Clear all", color = accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                if (config.notificationStyle == "icons") {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            notifications.groupBy { it.appName }.forEach { (appName, group) ->
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = EmmaColors.Surface.copy(alpha = 0.85f),
                                    border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
                                    onClick = { onOpenNotification(group.first()) }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(appName, color = EmmaColors.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                                        Spacer(Modifier.width(6.dp))
                                        Box(
                                            modifier = Modifier.clip(CircleShape).background(accent).padding(horizontal = 6.dp, vertical = 1.dp)
                                        ) {
                                            Text(group.size.toString(), color = EmmaColors.OnAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                        }
                                        if (config.allowSwipeDismiss) {
                                            Spacer(Modifier.width(4.dp))
                                            Icon(
                                                Icons.Rounded.Close,
                                                "Dismiss",
                                                tint = EmmaColors.TextSecondary,
                                                modifier = Modifier
                                                    .size(15.dp)
                                                    .clickable { group.forEach(onDismissNotification) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    ) {
                        items(notifications, key = { it.id }) { item ->
                            val dismissState = rememberSwipeToDismissBoxState(
                                confirmValueChange = { value ->
                                    if (config.allowSwipeDismiss &&
                                        (value == SwipeToDismissBoxValue.StartToEnd || value == SwipeToDismissBoxValue.EndToStart)
                                    ) {
                                        onDismissNotification(item)
                                        true
                                    } else {
                                        false
                                    }
                                }
                            )
                            SwipeToDismissBox(
                                state = dismissState,
                                enableDismissFromStartToEnd = config.allowSwipeDismiss,
                                enableDismissFromEndToStart = config.allowSwipeDismiss,
                                backgroundContent = {
                                    Surface(
                                        shape = RoundedCornerShape(16.dp),
                                        color = EmmaColors.Danger.copy(alpha = 0.25f),
                                        border = BorderStroke(1.dp, EmmaColors.Danger.copy(alpha = 0.55f)),
                                        modifier = Modifier.fillMaxSize()
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Icon(Icons.Rounded.DeleteSweep, "Dismiss", tint = EmmaColors.Danger, modifier = Modifier.size(20.dp))
                                            Icon(Icons.Rounded.DeleteSweep, "Dismiss", tint = EmmaColors.Danger, modifier = Modifier.size(20.dp))
                                        }
                                    }
                                }
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = EmmaColors.Surface.copy(alpha = 0.86f),
                                    border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
                                    onClick = { onOpenNotification(item) },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(
                                            horizontal = 14.dp,
                                            vertical = if (config.notificationStyle == "compact") 8.dp else 10.dp
                                        ),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "${item.appName} · ${item.sender}",
                                                color = accent,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (config.notificationStyle != "compact") {
                                                Spacer(Modifier.height(2.dp))
                                                Text(
                                                    text = if (config.hideSensitiveNotifications) "New notification (unlock to view)" else item.text,
                                                    color = EmmaColors.TextPrimary,
                                                    fontSize = 13.sp,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        IconButton(onClick = { onMuteApp(item) }, modifier = Modifier.size(28.dp)) {
                                            Icon(
                                                Icons.Rounded.NotificationsOff,
                                                contentDescription = "Mute ${item.appName} on lock screen",
                                                tint = EmmaColors.TextSecondary,
                                                modifier = Modifier.size(15.dp)
                                            )
                                        }
                                        if (config.allowSwipeDismiss) {
                                            IconButton(onClick = { onDismissNotification(item) }, modifier = Modifier.size(28.dp)) {
                                                Icon(
                                                    Icons.Rounded.Close,
                                                    contentDescription = "Dismiss notification",
                                                    tint = EmmaColors.TextSecondary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                Spacer(Modifier.weight(1f))
            }

            // Bottom Quick Corners + Swipe Up Unlock Pill
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                LockQuickActionCircle(
                    actionKey = config.leftQuickAction,
                    flashlightOn = flashlightOn,
                    accent = accent,
                    onClick = { onQuickAction(config.leftQuickAction) }
                )

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.clickable(onClick = onRequestUnlock)
                ) {
                    Icon(Icons.Rounded.LockOpen, "Unlock", tint = accent, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.height(3.dp))
                    Text("Swipe up to unlock", color = EmmaColors.TextSecondary, fontSize = 12.sp)
                }

                LockQuickActionCircle(
                    actionKey = config.rightQuickAction,
                    flashlightOn = flashlightOn,
                    accent = accent,
                    onClick = { onQuickAction(config.rightQuickAction) }
                )
            }
        }
    }
}

@Composable
private fun LockQuickActionCircle(
    actionKey: String,
    flashlightOn: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    if (actionKey == "none") {
        Spacer(Modifier.size(50.dp))
        return
    }
    val icon: ImageVector = when (actionKey) {
        "flashlight" -> if (flashlightOn) Icons.Rounded.FlashlightOn else Icons.Rounded.FlashlightOff
        "camera" -> Icons.Rounded.CameraAlt
        "emma" -> Icons.Rounded.AutoAwesome
        "phone" -> Icons.Rounded.Call
        "messages" -> Icons.AutoMirrored.Rounded.Message
        else -> Icons.Rounded.AutoAwesome
    }
    val active = actionKey == "flashlight" && flashlightOn
    Surface(
        shape = CircleShape,
        color = if (active) accent else EmmaColors.Surface.copy(alpha = 0.84f),
        border = BorderStroke(1.dp, if (active) accent else EmmaColors.Border),
        onClick = onClick,
        modifier = Modifier.size(50.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                icon,
                contentDescription = actionKey,
                tint = if (active) EmmaColors.OnAccent else EmmaColors.TextPrimary,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}
