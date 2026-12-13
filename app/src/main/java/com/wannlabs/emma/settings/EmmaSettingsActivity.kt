package com.wannlabs.emma.settings

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Dock
import androidx.compose.material.icons.rounded.EnhancedEncryption
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SimCard
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wannlabs.emma.MainActivity
import com.wannlabs.emma.camera.EmmaCameraActivity
import com.wannlabs.emma.core.EmmaCrashGuard
import com.wannlabs.emma.core.PackageInstallEvent
import com.wannlabs.emma.core.UpdateInstallEvents
import com.wannlabs.emma.files.EmmaFilesActivity
import com.wannlabs.emma.launcher.EmmaLauncherActivity
import com.wannlabs.emma.launcher.EmmaScreenSaverActivity
import com.wannlabs.emma.passkeys.EmmaPasskeysActivity
import com.wannlabs.emma.search.EmmaCircleSearchActivity
import com.wannlabs.emma.ui.components.AppUpdateCard
import com.wannlabs.emma.ui.theme.EmmaColors
import com.wannlabs.emma.ui.theme.EmmaTheme
import kotlinx.coroutines.delay

/**
 * Full Phone Settings & Hardware Control Center powered by Emma ("Olvie Settings"):
 * Unified searchable hub managing Wi-Fi, Bluetooth, NFC, Mobile/VPN, Sound/Volumes/DND,
 * Display/Brightness/Timeout/Auto-Rotate, Battery, Storage, Apps, Emma OS Replacements,
 * Screen Saver, Floating Taskbar, OTA App Updates, Security, and About Phone.
 */
class EmmaSettingsActivity : ComponentActivity() {

    private var resumeTick = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val repo = PhoneControlRepository(this)

        setContent {
            EmmaTheme {
                EmmaSettingsScreen(
                    repo = repo,
                    externalTick = resumeTick.intValue,
                    onOpenLauncherCustomize = {
                        startActivity(
                            Intent(this, EmmaLauncherActivity::class.java)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                .putExtra(EmmaLauncherActivity.EXTRA_OPEN_CUSTOMIZE, true)
                        )
                    },
                    onOpenEmmaFiles = {
                        startActivity(Intent(this, EmmaFilesActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    },
                    onOpenEmmaCamera = {
                        startActivity(Intent(this, EmmaCameraActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    },
                    onOpenEmmaMain = {
                        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    },
                    onPreviewScreenSaver = {
                        startActivity(
                            Intent(this, EmmaScreenSaverActivity::class.java)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                .putExtra(EmmaScreenSaverActivity.EXTRA_PREVIEW_MODE, true)
                        )
                    },
                    onClose = { finish() }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        com.wannlabs.emma.core.EmmaApp.isAppInForeground = true
        UpdateInstallEvents.foregroundActivityConsuming = true
        com.wannlabs.emma.core.EmmaApp.startBackgroundServiceIfNeeded(this)
        resumeTick.intValue += 1
    }

    override fun onPause() {
        com.wannlabs.emma.core.EmmaApp.isAppInForeground = false
        UpdateInstallEvents.foregroundActivityConsuming = false
        super.onPause()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmmaSettingsScreen(
    repo: PhoneControlRepository,
    externalTick: Int,
    onOpenLauncherCustomize: () -> Unit,
    onOpenEmmaFiles: () -> Unit,
    onOpenEmmaCamera: () -> Unit,
    onOpenEmmaMain: () -> Unit,
    onPreviewScreenSaver: () -> Unit,
    onClose: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var query by remember { mutableStateOf("") }
    var localTick by remember { mutableIntStateOf(0) }
    var snap by remember { mutableStateOf(repo.captureSnapshot()) }
    var flashlightOn by remember { mutableStateOf(false) }

    val btPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        localTick += 1
    }

    LaunchedEffect(Unit) {
        UpdateInstallEvents.events.collect { ev ->
            if (ev is PackageInstallEvent.PendingUserAction) {
                runCatching { context.startActivity(ev.confirmIntent) }
            }
        }
    }

    LaunchedEffect(externalTick, localTick) {
        snap = repo.captureSnapshot()
    }

    LaunchedEffect(Unit) {
        while (true) {
            delay(5_000L)
            snap = repo.captureSnapshot()
        }
    }

    val visibleCategories = remember(query) { PhoneSettingsHelper.filterCategories(query) }

    Surface(modifier = Modifier.fillMaxSize(), color = EmmaColors.Background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(EmmaColors.Surface)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = EmmaColors.TextPrimary)
                }
                Icon(Icons.Rounded.Settings, null, tint = EmmaColors.Amber, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Olvie Settings", color = EmmaColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                    Text("Full Phone Control Center", color = EmmaColors.TextSecondary, fontSize = 11.sp)
                }
                IconButton(onClick = { localTick += 1 }) {
                    Icon(Icons.Rounded.Refresh, "Refresh", tint = EmmaColors.Teal)
                }
            }

            // Live Search Bar
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search Wi-Fi, Bluetooth, NFC, Volume, Brightness…", color = EmmaColors.TextSecondary, fontSize = 13.5.sp) },
                leadingIcon = { Icon(Icons.Rounded.Search, null, tint = EmmaColors.Amber) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Rounded.Close, "Clear", tint = EmmaColors.TextSecondary)
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = EmmaColors.Orange,
                    unfocusedBorderColor = EmmaColors.Border,
                    focusedContainerColor = EmmaColors.Surface,
                    unfocusedContainerColor = EmmaColors.Surface,
                    focusedTextColor = EmmaColors.TextPrimary,
                    unfocusedTextColor = EmmaColors.TextPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            )

            LazyColumn(
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.weight(1f)
            ) {
                if (PhoneSettingsCategory.QUICK in visibleCategories) {
                    item {
                        QuickHardwareGrid(
                            snap = snap,
                            flashlightOn = flashlightOn,
                            onWifi = { repo.openWifiPanel() },
                            onBluetooth = {
                                if (!snap.hasBluetoothConnectPerm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                    btPermLauncher.launch(arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN))
                                } else {
                                    repo.openBluetoothSettings()
                                }
                            },
                            onNfc = { repo.openNfcPanel() },
                            onDnd = {
                                repo.toggleDnd(!snap.dndEnabled)
                                localTick += 1
                            },
                            onFlashlight = {
                                val next = !flashlightOn
                                if (repo.setFlashlight(next)) {
                                    flashlightOn = next
                                } else {
                                    Toast.makeText(context, "Flashlight unavailable", Toast.LENGTH_SHORT).show()
                                }
                            },
                            onAutoRotate = {
                                repo.setAutoRotate(!snap.autoRotate)
                                localTick += 1
                            },
                            onLocation = { repo.openSystemScreen(Settings.ACTION_LOCATION_SOURCE_SETTINGS) },
                            onAirplane = {
                                if (com.wannlabs.emma.core.WannamiaOsRuntime.trySetAirplaneModePrivileged(context, !snap.airplaneModeOn)) {
                                    localTick += 1
                                } else {
                                    repo.openSystemScreen(Settings.ACTION_AIRPLANE_MODE_SETTINGS)
                                }
                            }
                        )
                    }
                }

                if (PhoneSettingsCategory.NETWORK in visibleCategories) {
                    item { NetworkSettingsCard(snap = snap, repo = repo) }
                }

                if (PhoneSettingsCategory.CONNECTED in visibleCategories) {
                    item {
                        ConnectedDevicesCard(
                            snap = snap,
                            repo = repo,
                            onRequestBtPermission = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                    btPermLauncher.launch(arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN))
                                } else {
                                    repo.openBluetoothSettings()
                                }
                            }
                        )
                    }
                }

                if (PhoneSettingsCategory.SOUND in visibleCategories || PhoneSettingsCategory.DISPLAY in visibleCategories) {
                    item {
                        SoundAndDisplayCards(
                            snap = snap,
                            repo = repo,
                            showSound = PhoneSettingsCategory.SOUND in visibleCategories,
                            showDisplay = PhoneSettingsCategory.DISPLAY in visibleCategories,
                            onRefresh = { localTick += 1 },
                            onOpenScreenSaver = {
                                if (!repo.openSystemScreen(Settings.ACTION_DREAM_SETTINGS)) {
                                    repo.openSystemScreen(Settings.ACTION_DISPLAY_SETTINGS)
                                }
                            },
                            onOpenLockScreenCustomize = onOpenLauncherCustomize
                        )
                    }
                }

                if (PhoneSettingsCategory.BATTERY in visibleCategories || PhoneSettingsCategory.SYSTEM in visibleCategories) {
                    item {
                        BatteryStorageSystemCards(
                            snap = snap,
                            repo = repo,
                            showBattery = PhoneSettingsCategory.BATTERY in visibleCategories,
                            showSystem = PhoneSettingsCategory.SYSTEM in visibleCategories,
                            onOpenEmmaFiles = onOpenEmmaFiles
                        )
                    }
                }

                if (PhoneSettingsCategory.EMMA in visibleCategories || PhoneSettingsCategory.SYSTEM in visibleCategories || PhoneSettingsCategory.NETWORK in visibleCategories) {
                    item {
                        SettingsSectionCard("Wannamia OS · SIM, VPN, Encryption, Transfer & Dev", EmmaColors.Amber) {
                            SettingsActionRow(
                                icon = Icons.Rounded.SimCard,
                                title = "SIM Cards & eSIM Transfer (GSMA LPA)",
                                subtitle = "Transfer carrier eSIM, scan QR / enter LPA code, dual-SIM & 5G roaming",
                                tint = Color(0xFF34D399),
                                badge = "eSIM",
                                onClick = { WannamiaSystemHubActivity.launch(context, WannamiaHubTab.ESIM) }
                            )
                            SettingsActionRow(
                                icon = Icons.Rounded.VpnKey,
                                title = "Wannamia VPN & Private DNS (DoT)",
                                subtitle = "WireGuard / IPSec VPN profiles, Always-On kill-switch & Quad9/Cloudflare DoT",
                                tint = Color(0xFF38BDF8),
                                badge = if (snap.vpnActive) "ON" else "DNS",
                                onClick = { WannamiaSystemHubActivity.launch(context, WannamiaHubTab.VPN) }
                            )
                            SettingsActionRow(
                                icon = Icons.Rounded.EnhancedEncryption,
                                title = "Device Storage Encryption (FBE v2) & Vault",
                                subtitle = "Hardware AES-256-XTS encryption audit, PIN key binding & AES-256-GCM file vault",
                                tint = Color(0xFF4ADE80),
                                badge = "AES-256",
                                onClick = { WannamiaSystemHubActivity.launch(context, WannamiaHubTab.ENCRYPTION) }
                            )
                            SettingsActionRow(
                                icon = Icons.Rounded.PhoneAndroid,
                                title = "Phone-to-Phone Encrypted Transfer",
                                subtitle = "Migrate account, stores & settings via E2E PIN-locked bundle (zero Google Cloud)",
                                tint = EmmaColors.Orange,
                                badge = "Transfer",
                                onClick = { WannamiaSystemHubActivity.launch(context, WannamiaHubTab.TRANSFER) }
                            )
                            SettingsActionRow(
                                icon = Icons.Rounded.Code,
                                title = "Wannamia Developer Mode & ADB",
                                subtitle = "1-tap Developer Mode, USB/Wireless ADB debugging, Stay Awake & animation speed",
                                tint = EmmaColors.Amber,
                                badge = "Dev",
                                onClick = { WannamiaSystemHubActivity.launch(context, WannamiaHubTab.DEV) }
                            )
                        }
                    }
                }

                if (PhoneSettingsCategory.EMMA in visibleCategories) {
                    item {
                        SettingsSectionCard("Olvie OS Hub", EmmaColors.Orange) {
                            if (com.wannlabs.emma.BuildConfig.ENABLE_SELF_UPDATE) {
                                AppUpdateCard()
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                listOf(
                                    Triple("Home & Taskbar", Icons.Rounded.Home, onOpenLauncherCustomize),
                                    Triple("Screen Saver", Icons.Rounded.Dock, onPreviewScreenSaver),
                                    Triple("Olvie Files", Icons.Rounded.Folder, onOpenEmmaFiles),
                                    Triple("Olvie Camera", Icons.Rounded.CameraAlt, onOpenEmmaCamera),
                                    Triple("Recorder", Icons.Rounded.Mic, { WannamiaRecorderActivity.launch(context) }),
                                    Triple("Olvie AI & Plans", Icons.Rounded.AutoAwesome, onOpenEmmaMain)
                                ).forEach { (label, icon, onClick) ->
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = EmmaColors.SurfaceElevated,
                                        border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
                                        onClick = onClick
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(icon, null, tint = EmmaColors.Amber, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text(label, color = EmmaColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }
                            SettingsActionRow(
                                icon = Icons.Rounded.Tune,
                                title = "Olvie Control Center & Pull-Down Shade",
                                subtitle = "Quick Settings tiles, live notifications, brightness & swipe-down handle",
                                tint = Color(0xFF38BDF8),
                                onClick = {
                                    runCatching {
                                        context.startActivity(Intent(context, EmmaControlCenterActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                    }
                                }
                            )
                            SettingsActionRow(
                                icon = Icons.Rounded.Key,
                                title = "Olvie Passkeys & Google Vault Transfer",
                                subtitle = "Use Google Passkeys side-by-side, import Google CSV, 2FA & Autofill",
                                tint = EmmaColors.Amber,
                                onClick = {
                                    runCatching {
                                        context.startActivity(Intent(context, EmmaPasskeysActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                    }
                                }
                            )
                            SettingsActionRow(
                                icon = Icons.Rounded.Search,
                                title = "Olvie Circle to Search & Copy",
                                subtitle = "Touch & hold bottom nav pill (or tap here) to circle, copy or ask Olvie",
                                tint = EmmaColors.Orange,
                                onClick = { EmmaCircleSearchActivity.launchFromLiveScreen(context) }
                            )
                            SettingsActionRow(
                                icon = Icons.Rounded.NotificationsActive,
                                title = "Notification Access & Channels",
                                subtitle = "Required for Shade, Lock Screen & Screen Saver swipe-to-dismiss",
                                tint = EmmaColors.Teal,
                                onClick = { repo.openSystemScreen(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS) }
                            )
                            val lastCrash = remember(localTick, externalTick) { EmmaCrashGuard.getLastCrashReport(context) }
                            val safeMode = remember(localTick, externalTick) { EmmaCrashGuard.isSafeModeActive(context) }
                            SettingsActionRow(
                                icon = Icons.Rounded.BugReport,
                                title = if (safeMode) "Crash Recovery · Safe Mode Active" else "Stability & Crash Diagnostics",
                                subtitle = lastCrash?.let {
                                    "Last crash ${EmmaCrashGuard.formatTimestamp(it.timestampMs)}: ${it.summary}"
                                } ?: "Healthy · Anti-black-screen protection & specialUse FGS active",
                                tint = if (safeMode || lastCrash != null) EmmaColors.Orange else Color(0xFF34D399),
                                badge = if (safeMode) "Safe Mode" else if (lastCrash == null) "Healthy" else "Log",
                                onClick = {
                                    if (safeMode) {
                                        EmmaCrashGuard.exitSafeMode(context)
                                        EmmaShadeController.setSafeMode(false)
                                        Toast.makeText(context, "Safe Mode cleared — overlays restored.", Toast.LENGTH_SHORT).show()
                                    } else if (lastCrash != null) {
                                        val cm = context.getSystemService(android.content.ClipboardManager::class.java)
                                        cm?.setPrimaryClip(android.content.ClipData.newPlainText("Olvie Crash Log", "${lastCrash.summary}\n\n${lastCrash.stackTrace}"))
                                        EmmaCrashGuard.clearCrashReport(context)
                                        Toast.makeText(context, "Crash details copied & log cleared.", Toast.LENGTH_LONG).show()
                                    } else {
                                        Toast.makeText(context, "No crashes recorded — Olvie OS is running cleanly.", Toast.LENGTH_SHORT).show()
                                    }
                                    localTick += 1
                                }
                            )
                        }
                    }
                }

                if (PhoneSettingsCategory.SYSTEM in visibleCategories) {
                    item {
                        SettingsSectionCard("System Shortcuts", EmmaColors.TextSecondary) {
                            SettingsActionRow(Icons.Rounded.Language, "Languages & Olvie Keyboard", "System languages, input methods & spell checker", EmmaColors.Amber) {
                                repo.openSystemScreen(Settings.ACTION_INPUT_METHOD_SETTINGS)
                            }
                            SettingsActionRow(Icons.Rounded.Schedule, "Date & Time", "Time zone & automatic network clock", Color(0xFF38BDF8)) {
                                repo.openSystemScreen(Settings.ACTION_DATE_SETTINGS)
                            }
                            SettingsActionRow(Icons.Rounded.AccessibilityNew, "Accessibility & Olvie UI Agent", "Screen reader, display size & Olvie automation", EmmaColors.Teal) {
                                repo.openSystemScreen(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                            }
                            SettingsActionRow(Icons.Rounded.Settings, "Android System Settings (Advanced)", "Open full underlying Android settings", EmmaColors.TextSecondary) {
                                repo.openSystemScreen(Settings.ACTION_SETTINGS)
                            }
                        }
                    }
                }

                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}
