package com.wannlabs.emma.settings

import android.Manifest
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AirplanemodeActive
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.ClearAll
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.EnhancedEncryption
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Nfc
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.SimCard
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wannlabs.emma.R
import com.wannlabs.emma.accessibility.EmmaAccessibilityService
import com.wannlabs.emma.camera.EmmaCameraActivity
import com.wannlabs.emma.comms.EmmaNotificationListenerService
import com.wannlabs.emma.comms.NotificationInboxStore
import com.wannlabs.emma.core.CrashGuardHelper
import com.wannlabs.emma.core.EmmaApp
import com.wannlabs.emma.core.IncomingNotificationItem
import com.wannlabs.emma.core.WannamiaOsRuntime
import com.wannlabs.emma.passkeys.EmmaPasskeysActivity
import com.wannlabs.emma.search.EmmaCircleSearchActivity
import com.wannlabs.emma.ui.theme.EmmaColors
import com.wannlabs.emma.ui.theme.EmmaTheme
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Pull-Down Emma Control Center & Notification Shade replacing Android's Quick Settings &
 * Notification pull-down menu.
 * Summoned via top-edge swipe over ANY app, swipe-down on Emma Home, or the Floating Taskbar button.
 */
class EmmaControlCenterActivity : ComponentActivity() {

    private var resumeTick = mutableIntStateOf(0)
    private val shadeHandler = Handler(Looper.getMainLooper())
    private val collapseNativeShadeSweep = Runnable {
        WannamiaOsRuntime.collapseNativeStatusBar(applicationContext)
        EmmaAccessibilityService.dismissNativeShadeIfConnected()
    }

    private fun scheduleNativeShadeCollapse() {
        shadeHandler.removeCallbacks(collapseNativeShadeSweep)
        WannamiaOsRuntime.collapseNativeStatusBar(applicationContext)
        EmmaAccessibilityService.dismissNativeShadeIfConnected()
        shadeHandler.postDelayed(collapseNativeShadeSweep, 120L)
        shadeHandler.postDelayed(collapseNativeShadeSweep, 280L)
        shadeHandler.postDelayed(collapseNativeShadeSweep, 480L)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        scheduleNativeShadeCollapse()

        val container = EmmaApp.containerOf(this)
        val repo = PhoneControlRepository(this)

        setContent {
            EmmaTheme {
                EmmaControlCenterScreen(
                    repo = repo,
                    container = container,
                    resumeTick = resumeTick.intValue,
                    onOpenSettings = {
                        runCatching {
                            startActivity(Intent(this, EmmaSettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                        finish()
                    },
                    onOpenPasskeys = {
                        runCatching {
                            startActivity(Intent(this, EmmaPasskeysActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                        finish()
                    },
                    onOpenCircleSearch = {
                        finish()
                        EmmaCircleSearchActivity.launchFromLiveScreen(applicationContext)
                    },
                    onOpenCamera = {
                        runCatching {
                            startActivity(Intent(this, EmmaCameraActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                        finish()
                    },
                    onTakeScreenshot = {
                        finish()
                        EmmaScreenshotManager.captureAndSave(applicationContext, delayMs = 260L)
                    },
                    onDismiss = { finish() }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        EmmaShadeController.setShadeOpen(true)
        scheduleNativeShadeCollapse()
        resumeTick.intValue += 1
    }

    override fun onPause() {
        shadeHandler.removeCallbacks(collapseNativeShadeSweep)
        EmmaShadeController.setShadeOpen(false)
        super.onPause()
    }

    override fun onDestroy() {
        shadeHandler.removeCallbacks(collapseNativeShadeSweep)
        super.onDestroy()
    }

    override fun finish() {
        super.finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, android.R.anim.fade_out)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EmmaControlCenterScreen(
    repo: PhoneControlRepository,
    container: com.wannlabs.emma.core.AppContainer,
    resumeTick: Int,
    onOpenSettings: () -> Unit,
    onOpenPasskeys: () -> Unit,
    onOpenCircleSearch: () -> Unit,
    onOpenCamera: () -> Unit,
    onTakeScreenshot: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var localTick by remember { mutableIntStateOf(0) }
    var snap by remember { mutableStateOf(repo.captureSnapshot()) }
    var shadeCfg by remember { mutableStateOf(container.storage.getControlCenterConfig()) }
    var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }
    var tilesExpanded by remember { mutableStateOf(false) }
    var flashlightOn by remember { mutableStateOf(false) }
    var showHistoryDialog by remember { mutableStateOf(false) }
    var replyingTo by remember { mutableStateOf<IncomingNotificationItem?>(null) }
    var replyDraft by remember { mutableStateOf("") }

    val rawNotifications by container.notificationInbox.items.collectAsState()
    val ongoingNotifications by container.notificationInbox.ongoingItems.collectAsState()
    val dismissedHistory by container.notificationInbox.dismissedHistory.collectAsState()
    val listenerConnected by EmmaNotificationListenerService.connected.collectAsState()
    val accessibilityConnected by com.wannlabs.emma.accessibility.EmmaAccessibilityService.connected.collectAsState()

    val activeNotifications = remember(rawNotifications, shadeCfg.mutedPackages) {
        NotificationInboxStore.filterForDisplay(rawNotifications, shadeCfg.mutedPackages, 20)
            .filterNot { it.isSilent }
    }
    val silentNotifications = remember(rawNotifications, ongoingNotifications, shadeCfg.mutedPackages) {
        val muted = shadeCfg.mutedPackages.map { it.lowercase(Locale.US) }.toSet()
        val silentNormal = rawNotifications.asReversed().filter { it.isSilent && it.packageName.lowercase(Locale.US) !in muted }
        val ongoing = ongoingNotifications.asReversed().filter { it.packageName.lowercase(Locale.US) !in muted }
        (silentNormal + ongoing).distinctBy { it.id }.take(12)
    }

    val btPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { localTick += 1 }

    LaunchedEffect(resumeTick, localTick) {
        snap = repo.captureSnapshot()
        shadeCfg = container.storage.getControlCenterConfig()
        nowMs = System.currentTimeMillis()
    }

    LaunchedEffect(Unit) {
        while (true) {
            delay(4_000L)
            snap = repo.captureSnapshot()
            nowMs = System.currentTimeMillis()
        }
    }

    val timeFmt = remember { SimpleDateFormat("h:mm", Locale.US) }
    val dateFmt = remember { SimpleDateFormat("EEE, MMM d", Locale.US) }
    val osInfo = remember(context) { WannamiaOsRuntime.inspect(context) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(0xFC0B0C10),
                        Color(0xFA111218),
                        Color(0xF60B0C10)
                    )
                )
            )
            .pointerInput(Unit) {
                detectVerticalDragGestures { _, dragAmount ->
                    if (dragAmount < -55f) onDismiss()
                }
            }
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Wannamia Control Center Status Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_wannlabs_logo),
                    contentDescription = "Wannlabs",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(22.dp)
                        .clip(RoundedCornerShape(6.dp))
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = timeFmt.format(Date(nowMs)),
                    color = EmmaColors.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = dateFmt.format(Date(nowMs)),
                    color = EmmaColors.TextSecondary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f)
                )
                if (osInfo.isWannamiaOs) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = EmmaColors.Orange.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, EmmaColors.Orange.copy(alpha = 0.45f))
                    ) {
                        Text(
                            text = "Wannamia",
                            color = EmmaColors.Amber,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                }

                if (snap.vpnActive) {
                    Icon(Icons.Rounded.VpnKey, "VPN", tint = EmmaColors.Teal, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(6.dp))
                }
                if (snap.dndEnabled || snap.ringerMode != AudioManager.RINGER_MODE_NORMAL) {
                    Icon(Icons.Rounded.NotificationsOff, "Silent/DND", tint = EmmaColors.Amber, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(6.dp))
                }
                if (snap.mobileDataConnected || snap.mobileCarrier.isNotBlank()) {
                    Icon(Icons.Rounded.SignalCellularAlt, "Signal", tint = EmmaColors.TextPrimary, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                }
                if (snap.wifiConnected) {
                    Icon(Icons.Rounded.Wifi, "Wi-Fi", tint = Color(0xFF38BDF8), modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(6.dp))
                }

                // Battery Pill
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (snap.batteryCharging) Color(0xFF22C55E).copy(alpha = 0.25f) else EmmaColors.SurfaceElevated,
                    border = BorderStroke(1.dp, if (snap.batteryCharging) Color(0xFF22C55E) else EmmaColors.BorderSubtle)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (snap.batteryKnown) "${snap.batteryPercent}%" else "--%",
                            color = if (snap.batteryCharging) Color(0xFF4ADE80) else EmmaColors.TextPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Icon(
                            if (snap.batteryCharging) Icons.Rounded.BatteryChargingFull else Icons.Rounded.BatteryStd,
                            null,
                            tint = if (snap.batteryCharging) Color(0xFF4ADE80) else EmmaColors.TextSecondary,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
                Spacer(Modifier.width(6.dp))
                IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Rounded.Close, "Close Shade", tint = EmmaColors.TextSecondary, modifier = Modifier.size(18.dp))
                }
            }

            LazyColumn(
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                // Quick Settings Pill Grid (Matches user's screenshot!)
                item {
                    val mobileSub = buildString {
                        append(snap.mobileCarrier.ifBlank { if (snap.mobileDataConnected) "Connected" else "Mobile data" })
                        if (snap.mobileNetworkType.isNotBlank()) append(", ${snap.mobileNetworkType}")
                    }
                    val primaryTiles = listOf(
                        ShadeTileData(
                            icon = Icons.Rounded.Wifi,
                            title = "Wi-Fi",
                            subtitle = if (snap.wifiConnected) snap.wifiLabel else "Tap to choose network",
                            active = snap.wifiEnabled || snap.wifiConnected,
                            accent = Color(0xFF38BDF8),
                            onClick = {
                                repo.openWifiPanel()
                                onDismiss()
                            }
                        ),
                        ShadeTileData(
                            icon = Icons.Rounded.Bluetooth,
                            title = "Bluetooth",
                            subtitle = if (snap.bluetoothEnabled) {
                                if (snap.pairedBluetoothDevices.isNotEmpty()) "${snap.pairedBluetoothDevices.size} paired" else "On · Pair device"
                            } else "Off",
                            active = snap.bluetoothEnabled,
                            accent = Color(0xFF60A5FA),
                            onClick = {
                                if (!snap.hasBluetoothConnectPerm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                    btPermLauncher.launch(arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN))
                                } else {
                                    repo.openBluetoothSettings()
                                    onDismiss()
                                }
                            }
                        ),
                        ShadeTileData(
                            icon = Icons.Rounded.SignalCellularAlt,
                            title = "Mobile & SIM",
                            subtitle = mobileSub,
                            active = snap.mobileDataConnected || (!snap.airplaneModeOn && snap.mobileCarrier.isNotBlank()),
                            accent = Color(0xFF34D399),
                            onClick = {
                                WannamiaSystemHubActivity.launch(context, WannamiaHubTab.ESIM)
                                onDismiss()
                            }
                        ),
                        ShadeTileData(
                            icon = Icons.Rounded.AirplanemodeActive,
                            title = "Airplane Mode",
                            subtitle = if (snap.airplaneModeOn) "On" else "Off",
                            active = snap.airplaneModeOn,
                            accent = Color(0xFFF87171),
                            onClick = {
                                if (WannamiaOsRuntime.trySetAirplaneModePrivileged(context, !snap.airplaneModeOn)) {
                                    localTick += 1
                                } else {
                                    repo.openSystemScreen(Settings.ACTION_AIRPLANE_MODE_SETTINGS)
                                    onDismiss()
                                }
                            }
                        ),
                        ShadeTileData(
                            icon = Icons.Rounded.FlashlightOn,
                            title = "Flashlight",
                            subtitle = if (flashlightOn) "On" else "Off",
                            active = flashlightOn,
                            accent = EmmaColors.Amber,
                            onClick = {
                                val next = !flashlightOn
                                if (repo.setFlashlight(next)) flashlightOn = next
                                else Toast.makeText(context, "No camera flash LED on this device", Toast.LENGTH_SHORT).show()
                            }
                        ),
                        ShadeTileData(
                            icon = Icons.Rounded.Mic,
                            title = "Recorder",
                            subtitle = "Voice & audio",
                            active = false,
                            accent = EmmaColors.Orange,
                            onClick = {
                                WannamiaRecorderActivity.launch(context)
                                onDismiss()
                            }
                        ),
                        ShadeTileData(
                            icon = Icons.Rounded.Nfc,
                            title = "NFC",
                            subtitle = if (!snap.nfcSupported) "No NFC chip" else if (snap.nfcEnabled) "On · Tap ready" else "Off",
                            active = snap.nfcEnabled,
                            accent = EmmaColors.Teal,
                            onClick = {
                                repo.openNfcPanel()
                                onDismiss()
                            }
                        ),
                        ShadeTileData(
                            icon = Icons.Rounded.DoNotDisturbOn,
                            title = "Do Not Disturb",
                            subtitle = if (snap.dndEnabled) "Active" else "Off",
                            active = snap.dndEnabled,
                            accent = Color(0xFFA78BFA),
                            onClick = { repo.toggleDnd(!snap.dndEnabled); localTick += 1 }
                        )
                    )

                    val secondaryTiles = listOf(
                        ShadeTileData(
                            icon = Icons.Rounded.WifiTethering,
                            title = "Hotspot",
                            subtitle = "Wi-Fi, USB & BT tether",
                            active = false,
                            accent = EmmaColors.Amber,
                            onClick = {
                                repo.openHotspotSettings()
                                onDismiss()
                            }
                        ),
                        ShadeTileData(
                            icon = Icons.Rounded.VpnKey,
                            title = "VPN & DNS",
                            subtitle = if (snap.vpnActive) "Tunnel Active" else "VPN & Private DNS",
                            active = snap.vpnActive,
                            accent = Color(0xFF38BDF8),
                            onClick = {
                                WannamiaSystemHubActivity.launch(context, WannamiaHubTab.VPN)
                                onDismiss()
                            }
                        ),
                        ShadeTileData(
                            icon = Icons.Rounded.EnhancedEncryption,
                            title = "Encrypt Vault",
                            subtitle = "FBE & AES-256 Vault",
                            active = true,
                            accent = Color(0xFF4ADE80),
                            onClick = {
                                WannamiaSystemHubActivity.launch(context, WannamiaHubTab.ENCRYPTION)
                                onDismiss()
                            }
                        ),
                        ShadeTileData(
                            icon = Icons.Rounded.PhoneAndroid,
                            title = "Phone Transfer",
                            subtitle = "E2E phone migration",
                            active = false,
                            accent = EmmaColors.Orange,
                            onClick = {
                                WannamiaSystemHubActivity.launch(context, WannamiaHubTab.TRANSFER)
                                onDismiss()
                            }
                        ),
                        ShadeTileData(
                            icon = Icons.Rounded.Code,
                            title = "Dev Mode",
                            subtitle = "ADB & speed toggles",
                            active = false,
                            accent = EmmaColors.Amber,
                            onClick = {
                                WannamiaSystemHubActivity.launch(context, WannamiaHubTab.DEV)
                                onDismiss()
                            }
                        ),
                        ShadeTileData(
                            icon = Icons.Rounded.ScreenRotation,
                            title = "Auto-Rotate",
                            subtitle = if (snap.autoRotate) "On" else "Locked",
                            active = snap.autoRotate,
                            accent = Color(0xFF34D399),
                            onClick = { repo.setAutoRotate(!snap.autoRotate); localTick += 1 }
                        ),
                        ShadeTileData(
                            icon = Icons.Rounded.CameraAlt,
                            title = "Screenshot",
                            subtitle = "Capture & save (Olvie)",
                            active = false,
                            accent = EmmaColors.Teal,
                            onClick = onTakeScreenshot
                        ),
                        ShadeTileData(
                            icon = Icons.Rounded.Search,
                            title = "Circle Search",
                            subtitle = "Circle & copy screen",
                            active = true,
                            accent = EmmaColors.Orange,
                            onClick = onOpenCircleSearch
                        ),
                        ShadeTileData(
                            icon = Icons.Rounded.Key,
                            title = "Passkeys",
                            subtitle = "Wannlabs vault",
                            active = false,
                            accent = EmmaColors.Amber,
                            onClick = onOpenPasskeys
                        ),
                        ShadeTileData(
                            icon = Icons.Rounded.LocationOn,
                            title = "Location",
                            subtitle = if (snap.locationEnabled) "On" else "Off",
                            active = snap.locationEnabled,
                            accent = Color(0xFFFB923C),
                            onClick = {
                                repo.openSystemScreen(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
                                onDismiss()
                            }
                        ),
                        ShadeTileData(
                            icon = Icons.Rounded.Share,
                            title = "Quick Share",
                            subtitle = "Nearby & Cast",
                            active = false,
                            accent = Color(0xFF38BDF8),
                            onClick = {
                                repo.openQuickShare()
                                onDismiss()
                            }
                        )
                    )

                    val tilesToShow = if (tilesExpanded) primaryTiles + secondaryTiles else primaryTiles
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        tilesToShow.chunked(2).forEach { pair ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                pair.forEach { t ->
                                    ShadePillTile(tile = t, modifier = Modifier.weight(1f))
                                }
                            }
                        }

                        // Expand/Collapse quick controls + Brightness & Volume sliders
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = EmmaColors.Surface.copy(alpha = 0.9f),
                            border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                if (shadeCfg.showBrightnessSlider) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Rounded.Brightness6, null, tint = EmmaColors.Amber, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Slider(
                                            value = snap.brightnessPercent.toFloat(),
                                            onValueChange = {
                                                repo.setBrightnessPercent(it.roundToInt())
                                                localTick += 1
                                            },
                                            valueRange = 1f..100f,
                                            colors = SliderDefaults.colors(thumbColor = EmmaColors.Amber, activeTrackColor = EmmaColors.Orange),
                                            modifier = Modifier.weight(1f).height(32.dp)
                                        )
                                        Text("${snap.brightnessPercent}%", color = EmmaColors.TextSecondary, fontSize = 11.sp, modifier = Modifier.width(34.dp))
                                    }
                                }
                                if (shadeCfg.showVolumeSlider && tilesExpanded) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.AutoMirrored.Rounded.VolumeUp, null, tint = Color(0xFF38BDF8), modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Slider(
                                            value = snap.mediaVol.toFloat(),
                                            onValueChange = {
                                                repo.setStreamVolume(AudioManager.STREAM_MUSIC, it.roundToInt())
                                                localTick += 1
                                            },
                                            valueRange = 0f..snap.mediaMax.toFloat(),
                                            colors = SliderDefaults.colors(thumbColor = Color(0xFF38BDF8), activeTrackColor = Color(0xFF38BDF8)),
                                            modifier = Modifier.weight(1f).height(32.dp)
                                        )
                                        Text("${snap.mediaVol}/${snap.mediaMax}", color = EmmaColors.TextSecondary, fontSize = 11.sp, modifier = Modifier.width(34.dp))
                                    }
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { tilesExpanded = !tilesExpanded }
                                        .padding(top = 2.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        if (tilesExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                        null,
                                        tint = EmmaColors.TextSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        if (tilesExpanded) "Fewer controls" else "More controls (Flashlight, DND, Circle Search, Passkeys…)",
                                        color = EmmaColors.TextSecondary,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }
                    }
                }

                // Native Android Top Shade Suppression Prompt (1-tap Accessibility enable)
                if (shadeCfg.replaceNativeShade && !accessibilityConnected) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = EmmaColors.Teal.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, EmmaColors.Teal.copy(alpha = 0.55f)),
                            onClick = { repo.openSystemScreen(Settings.ACTION_ACCESSIBILITY_SETTINGS) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.AutoAwesome, null, tint = EmmaColors.Teal, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Deactivate Native Android Drop-Down Shade", color = EmmaColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    Text("Tap to enable 'Olvie UI Agent' in Accessibility so pulling down always opens Olvie instead of Android's shade (and enables global Circle to Search OCR).", color = EmmaColors.TextSecondary, fontSize = 11.5.sp)
                                }
                            }
                        }
                    }
                }

                // Notification Access Banner if not granted yet
                if (!listenerConnected) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = EmmaColors.Orange.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, EmmaColors.Orange.copy(alpha = 0.55f)),
                            onClick = { repo.openSystemScreen(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.NotificationsActive, null, tint = EmmaColors.Amber, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Enable Live Notifications in Olvie Shade", color = EmmaColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    Text("Tap to grant Notification Access so all app alerts & swipe-to-dismiss appear here.", color = EmmaColors.TextSecondary, fontSize = 11.5.sp)
                                }
                            }
                        }
                    }
                }

                // Active Notifications Header
                if (activeNotifications.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Notifications (${activeNotifications.size})",
                                color = EmmaColors.TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = EmmaColors.SurfaceElevated,
                                border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
                                onClick = { container.notificationInbox.dismissAll() }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Rounded.ClearAll, null, tint = EmmaColors.Amber, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Clear all", color = EmmaColors.Amber, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    items(activeNotifications, key = { it.id }) { item ->
                        ShadeNotificationCard(
                            item = item,
                            nowMs = nowMs,
                            dismissible = true,
                            onClick = {
                                container.notificationInbox.openNotification(context, item)
                                onDismiss()
                            },
                            onDismiss = { container.notificationInbox.dismiss(item.id) },
                            onMute = {
                                val next = shadeCfg.copy(mutedPackages = (shadeCfg.mutedPackages + item.packageName).distinct())
                                shadeCfg = next
                                container.storage.setControlCenterConfig(next)
                                Toast.makeText(context, "Muted ${item.appName} in Olvie Shade", Toast.LENGTH_SHORT).show()
                            },
                            onReply = if (item.canDirectReply) {
                                { replyingTo = item; replyDraft = "" }
                            } else null
                        )
                    }
                }

                // Silent / Ongoing Section (Matches "Silent" section in user's screenshot!)
                if (shadeCfg.showSilentNotifications && silentNotifications.isNotEmpty()) {
                    item {
                        Text(
                            "Silent",
                            color = EmmaColors.TextSecondary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(start = 6.dp, top = 4.dp)
                        )
                    }
                    items(silentNotifications, key = { "silent_${it.id}" }) { item ->
                        ShadeNotificationCard(
                            item = item,
                            nowMs = nowMs,
                            dismissible = !item.isOngoing,
                            onClick = {
                                container.notificationInbox.openNotification(context, item)
                                onDismiss()
                            },
                            onDismiss = { container.notificationInbox.dismiss(item.id) },
                            onMute = {
                                val next = shadeCfg.copy(mutedPackages = (shadeCfg.mutedPackages + item.packageName).distinct())
                                shadeCfg = next
                                container.storage.setControlCenterConfig(next)
                            },
                            onReply = null
                        )
                    }
                }

                if (activeNotifications.isEmpty() && silentNotifications.isEmpty() && listenerConnected) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = EmmaColors.Surface.copy(alpha = 0.65f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "All caught up · No active notifications",
                                color = EmmaColors.TextSecondary,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(20.dp)
                            )
                        }
                    }
                }

                item { Spacer(Modifier.height(10.dp)) }
            }

            // Bottom Footer Row matching user's screenshot (History | Quick Shortcuts | Settings)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    shape = CircleShape,
                    color = EmmaColors.SurfaceElevated,
                    border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
                    onClick = {
                        if (dismissedHistory.isNotEmpty()) showHistoryDialog = true
                        else repo.openNotificationHistory()
                    },
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.History, "Notification History", tint = EmmaColors.TextPrimary, modifier = Modifier.size(20.dp))
                    }
                }

                // Center pill: Quick launch Emma Camera / Circle Search / Swipe-up handle
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = EmmaColors.Orange.copy(alpha = 0.2f),
                        border = BorderStroke(1.dp, EmmaColors.Orange.copy(alpha = 0.55f)),
                        onClick = onOpenCircleSearch
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, null, tint = EmmaColors.Amber, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Circle Search", color = EmmaColors.Amber, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Surface(
                        shape = CircleShape,
                        color = EmmaColors.SurfaceElevated,
                        border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
                        onClick = onOpenCamera,
                        modifier = Modifier.size(38.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.CameraAlt, "Olvie Camera", tint = EmmaColors.TextPrimary, modifier = Modifier.size(18.dp))
                        }
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = EmmaColors.SurfaceElevated,
                    border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
                    onClick = onOpenSettings,
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Settings, "Olvie Settings", tint = EmmaColors.Amber, modifier = Modifier.size(20.dp))
                    }
                }
            }

            // Bottom drag handle bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onDismiss)
                    .padding(bottom = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .width(64.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(EmmaColors.TextSecondary.copy(alpha = 0.5f))
                )
            }
        }
    }

    // Inline Direct Reply dialog for messaging notifications
    replyingTo?.let { target ->
        AlertDialog(
            onDismissRequest = { replyingTo = null },
            containerColor = EmmaColors.Surface,
            title = { Text("Reply to ${target.sender}", color = EmmaColors.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = replyDraft,
                    onValueChange = { replyDraft = it },
                    placeholder = { Text("Type reply…") },
                    singleLine = false,
                    maxLines = 3,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = EmmaColors.Orange,
                        unfocusedBorderColor = EmmaColors.Border,
                        focusedTextColor = EmmaColors.TextPrimary,
                        unfocusedTextColor = EmmaColors.TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val msg = replyDraft.trim()
                        if (msg.isNotBlank()) {
                            val res = container.notificationInbox.replyDirect(context, target.id, msg)
                            Toast.makeText(context, res.getOrElse { it.message ?: "Reply failed" }, Toast.LENGTH_SHORT).show()
                        }
                        replyingTo = null
                    }
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Send, null, tint = EmmaColors.Amber, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Send", color = EmmaColors.Amber, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { replyingTo = null }) { Text("Cancel", color = EmmaColors.TextSecondary) }
            }
        )
    }

    // Dismissed Notification History Dialog
    if (showHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showHistoryDialog = false },
            containerColor = EmmaColors.Surface,
            title = { Text("Recent Dismissed Notifications", color = EmmaColors.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    dismissedHistory.take(8).forEach { h ->
                        Column {
                            Text("${h.appName} · ${h.sender}", color = EmmaColors.Amber, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Text(h.text, color = EmmaColors.TextPrimary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showHistoryDialog = false; repo.openNotificationHistory() }) {
                    Text("System History", color = EmmaColors.Teal)
                }
            },
            dismissButton = {
                TextButton(onClick = { showHistoryDialog = false }) { Text("Close", color = EmmaColors.TextSecondary) }
            }
        )
    }
}

private data class ShadeTileData(
    val icon: ImageVector,
    val title: String,
    val subtitle: String,
    val active: Boolean,
    val accent: Color,
    val onClick: () -> Unit
)

@Composable
private fun ShadePillTile(tile: ShadeTileData, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = if (tile.active) tile.accent.copy(alpha = 0.22f) else EmmaColors.Surface.copy(alpha = 0.92f),
        border = BorderStroke(1.dp, if (tile.active) tile.accent.copy(alpha = 0.6f) else EmmaColors.BorderSubtle),
        onClick = tile.onClick,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(if (tile.active) tile.accent else EmmaColors.SurfaceElevated),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    tile.icon,
                    contentDescription = tile.title,
                    tint = if (tile.active) EmmaColors.OnAccent else EmmaColors.TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    tile.title,
                    color = EmmaColors.TextPrimary,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    tile.subtitle,
                    color = if (tile.active) tile.accent else EmmaColors.TextSecondary,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ShadeNotificationCard(
    item: IncomingNotificationItem,
    nowMs: Long,
    dismissible: Boolean,
    onClick: () -> Unit,
    onDismiss: () -> Unit,
    onMute: () -> Unit,
    onReply: (() -> Unit)?
) {
    var expanded by remember(item.id) { mutableStateOf(false) }
    val ageLabel = CrashGuardHelper.formatRelativeAge(item.timestampMs, nowMs)

    val cardContent: @Composable () -> Unit = {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = EmmaColors.Surface.copy(alpha = 0.92f),
            border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
            onClick = onClick,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(EmmaColors.Orange.copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            item.appName.take(1).uppercase(),
                            color = EmmaColors.Amber,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${item.appName} · $ageLabel",
                            color = EmmaColors.TextSecondary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = item.sender,
                            color = EmmaColors.TextPrimary,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (item.text.isNotBlank()) {
                            Text(
                                text = item.text,
                                color = EmmaColors.TextSecondary,
                                fontSize = 12.5.sp,
                                maxLines = if (expanded) 8 else 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    IconButton(onClick = { expanded = !expanded }, modifier = Modifier.size(28.dp)) {
                        Icon(
                            if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            "Expand",
                            tint = EmmaColors.TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                if (expanded) {
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (onReply != null) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = EmmaColors.Orange.copy(alpha = 0.2f),
                                onClick = onReply
                            ) {
                                Text("Reply", color = EmmaColors.Amber, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp))
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = EmmaColors.SurfaceElevated,
                            onClick = onMute
                        ) {
                            Text("Mute app", color = EmmaColors.TextSecondary, fontSize = 11.5.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp))
                        }
                        if (dismissible) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = EmmaColors.Danger.copy(alpha = 0.18f),
                                onClick = onDismiss
                            ) {
                                Text("Dismiss", color = EmmaColors.Danger, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    if (!dismissible) {
        cardContent()
        return
    }

    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { v ->
            if (v == SwipeToDismissBoxValue.StartToEnd || v == SwipeToDismissBoxValue.EndToStart) {
                onDismiss()
                true
            } else false
        }
    )
    SwipeToDismissBox(
        state = dismissState,
        backgroundContent = {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = EmmaColors.Danger.copy(alpha = 0.22f),
                modifier = Modifier.fillMaxSize()
            ) {
                Row(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Icon(Icons.Rounded.DeleteSweep, "Dismiss", tint = EmmaColors.Danger)
                    Icon(Icons.Rounded.DeleteSweep, "Dismiss", tint = EmmaColors.Danger)
                }
            }
        },
        content = { cardContent() }
    )
}
