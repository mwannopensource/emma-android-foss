package com.wannlabs.emma.settings

import android.media.AudioManager
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AirplanemodeActive
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Nfc
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wannlabs.emma.ui.theme.EmmaColors
import kotlin.math.roundToInt

@Composable
fun SettingsSectionCard(
    title: String,
    accent: Color = EmmaColors.Amber,
    content: @Composable () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title.uppercase(),
            color = accent,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp,
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
        )
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = EmmaColors.Surface,
            border = BorderStroke(1.dp, EmmaColors.Border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                content()
            }
        }
    }
}

@Composable
fun QuickHardwareGrid(
    snap: PhoneSettingsSnapshot,
    flashlightOn: Boolean,
    onWifi: () -> Unit,
    onBluetooth: () -> Unit,
    onNfc: () -> Unit,
    onDnd: () -> Unit,
    onFlashlight: () -> Unit,
    onAutoRotate: () -> Unit,
    onLocation: () -> Unit,
    onAirplane: () -> Unit
) {
    val tiles = listOf(
        QuickTileSpec(Icons.Rounded.Wifi, "Wi-Fi", snap.wifiLabel, snap.wifiEnabled || snap.wifiConnected, Color(0xFF38BDF8), onWifi),
        QuickTileSpec(Icons.Rounded.Bluetooth, "Bluetooth", if (snap.bluetoothEnabled) "${snap.pairedBluetoothDevices.size} paired" else "Off", snap.bluetoothEnabled, Color(0xFF60A5FA), onBluetooth),
        QuickTileSpec(Icons.Rounded.Nfc, "NFC", if (!snap.nfcSupported) "N/A" else if (snap.nfcEnabled) "On" else "Off", snap.nfcEnabled, EmmaColors.Teal, onNfc),
        QuickTileSpec(Icons.Rounded.DoNotDisturbOn, "Do Not Disturb", if (snap.dndEnabled) "Active" else "Off", snap.dndEnabled, Color(0xFFA78BFA), onDnd),
        QuickTileSpec(Icons.Rounded.FlashlightOn, "Flashlight", if (flashlightOn) "On" else "Off", flashlightOn, EmmaColors.Amber, onFlashlight),
        QuickTileSpec(Icons.Rounded.ScreenRotation, "Auto-Rotate", if (snap.autoRotate) "On" else "Locked", snap.autoRotate, Color(0xFF34D399), onAutoRotate),
        QuickTileSpec(Icons.Rounded.LocationOn, "Location", if (snap.locationEnabled) "On" else "Off", snap.locationEnabled, Color(0xFFFB923C), onLocation),
        QuickTileSpec(Icons.Rounded.AirplanemodeActive, "Airplane", if (snap.airplaneModeOn) "On" else "Off", snap.airplaneModeOn, Color(0xFFF87171), onAirplane)
    )

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        tiles.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                pair.forEach { t ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (t.active) t.accent.copy(alpha = 0.2f) else EmmaColors.SurfaceElevated,
                        border = BorderStroke(1.dp, if (t.active) t.accent.copy(alpha = 0.6f) else EmmaColors.BorderSubtle),
                        onClick = t.onClick,
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (t.active) t.accent else EmmaColors.Surface),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    t.icon,
                                    contentDescription = t.title,
                                    tint = if (t.active) EmmaColors.OnAccent else EmmaColors.TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(t.title, color = EmmaColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                Text(
                                    t.subtitle,
                                    color = if (t.active) t.accent else EmmaColors.TextSecondary,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class QuickTileSpec(
    val icon: ImageVector,
    val title: String,
    val subtitle: String,
    val active: Boolean,
    val accent: Color,
    val onClick: () -> Unit
)

@Composable
fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tint: Color = EmmaColors.Amber,
    badge: String? = null,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = EmmaColors.SurfaceElevated,
        border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
        onClick = onClick,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(11.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, color = EmmaColors.TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text(subtitle, color = EmmaColors.TextSecondary, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (!badge.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = tint.copy(alpha = 0.18f),
                    modifier = Modifier.padding(end = 6.dp)
                ) {
                    Text(
                        text = badge,
                        color = tint,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            Icon(Icons.Rounded.ChevronRight, null, tint = EmmaColors.TextSecondary, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
fun NetworkSettingsCard(
    snap: PhoneSettingsSnapshot,
    repo: PhoneControlRepository
) {
    val wifiSub = buildString {
        append(snap.wifiLabel)
        if (snap.wifiBand.isNotBlank()) append(" · ${snap.wifiBand}")
        if (snap.wifiLinkMbps > 0) append(" · ${snap.wifiLinkMbps} Mbps")
    }
    SettingsSectionCard("Wi-Fi, Network & Internet", Color(0xFF38BDF8)) {
        SettingsActionRow(
            icon = Icons.Rounded.Wifi,
            title = "Wi-Fi & Choose Networks",
            subtitle = wifiSub,
            tint = Color(0xFF38BDF8),
            badge = if (snap.wifiConnected) "Connected" else "Pick",
            onClick = { repo.openWifiPanel() }
        )
        SettingsActionRow(
            icon = Icons.Rounded.SignalCellularAlt,
            title = "Mobile Network & SIM",
            subtitle = snap.mobileCarrier.ifBlank { "Carrier, 5G/LTE & mobile data" },
            tint = Color(0xFF34D399),
            badge = if (snap.mobileDataConnected) "Active" else null,
            onClick = {
                if (!repo.openSystemScreen(Settings.ACTION_NETWORK_OPERATOR_SETTINGS)) {
                    repo.openSystemScreen(Settings.ACTION_DATA_ROAMING_SETTINGS)
                }
            }
        )
        SettingsActionRow(
            icon = Icons.Rounded.WifiTethering,
            title = "Hotspot & Tethering",
            subtitle = "Share mobile connection over Wi-Fi, USB or Bluetooth",
            tint = EmmaColors.Amber,
            onClick = { repo.openHotspotSettings() }
        )
        SettingsActionRow(
            icon = Icons.Rounded.VpnKey,
            title = "VPN (Tailscale / WireGuard)",
            subtitle = if (snap.vpnActive) "VPN tunnel currently connected" else "Manage active VPN connections",
            tint = EmmaColors.Teal,
            badge = if (snap.vpnActive) "VPN On" else null,
            onClick = { repo.openSystemScreen(Settings.ACTION_VPN_SETTINGS) }
        )
        SettingsActionRow(
            icon = Icons.Rounded.AirplanemodeActive,
            title = "Airplane Mode & Wireless",
            subtitle = if (snap.airplaneModeOn) "Airplane Mode is ON" else "Manage radios and private DNS",
            tint = Color(0xFFF87171),
            onClick = { repo.openSystemScreen(Settings.ACTION_AIRPLANE_MODE_SETTINGS) }
        )
    }
}

@Composable
fun ConnectedDevicesCard(
    snap: PhoneSettingsSnapshot,
    repo: PhoneControlRepository,
    onRequestBtPermission: () -> Unit
) {
    SettingsSectionCard("Bluetooth, NFC & Connected Devices", Color(0xFF60A5FA)) {
        SettingsActionRow(
            icon = Icons.Rounded.Bluetooth,
            title = "Bluetooth & Pair New Device",
            subtitle = when {
                !snap.bluetoothSupported -> "Bluetooth not available on this device"
                !snap.hasBluetoothConnectPerm -> "Tap to grant Bluetooth permission or open settings"
                snap.bluetoothEnabled -> "On · ${snap.pairedBluetoothDevices.size} paired device(s)"
                else -> "Off · Tap to enable & connect devices"
            },
            tint = Color(0xFF60A5FA),
            badge = if (snap.bluetoothEnabled) "On" else "Off",
            onClick = {
                if (!snap.hasBluetoothConnectPerm) onRequestBtPermission()
                else repo.openBluetoothSettings()
            }
        )

        if (snap.bluetoothEnabled && snap.pairedBluetoothDevices.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("PAIRED BLUETOOTH DEVICES", color = EmmaColors.TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                snap.pairedBluetoothDevices.take(6).forEach { dev ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = EmmaColors.Background.copy(alpha = 0.7f),
                        onClick = { repo.openBluetoothSettings() },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Bluetooth, null, tint = Color(0xFF60A5FA), modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(dev.name, color = EmmaColors.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(dev.deviceClassLabel, color = EmmaColors.TextSecondary, fontSize = 11.sp)
                        }
                    }
                }
            }
        }

        SettingsActionRow(
            icon = Icons.Rounded.Nfc,
            title = "NFC (Near Field Communication)",
            subtitle = if (!snap.nfcSupported) "Hardware not present" else if (snap.nfcEnabled) "Enabled · Ready for tap & read" else "Off · Tap to toggle NFC panel",
            tint = EmmaColors.Teal,
            badge = if (snap.nfcEnabled) "On" else "Off",
            onClick = { repo.openNfcPanel() }
        )
        SettingsActionRow(
            icon = Icons.Rounded.CreditCard,
            title = "Contactless Payments (Tap to Pay)",
            subtitle = "Manage default NFC wallet & tap-to-pay app",
            tint = EmmaColors.Amber,
            onClick = {
                if (!repo.openSystemScreen(Settings.ACTION_NFC_PAYMENT_SETTINGS)) {
                    repo.openSystemScreen(Settings.ACTION_NFC_SETTINGS)
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SoundAndDisplayCards(
    snap: PhoneSettingsSnapshot,
    repo: PhoneControlRepository,
    showSound: Boolean = true,
    showDisplay: Boolean = true,
    onRefresh: () -> Unit,
    onOpenScreenSaver: () -> Unit,
    onOpenLockScreenCustomize: () -> Unit
) {
    if (showSound) {
    SettingsSectionCard("Sound, Volume & Do Not Disturb", Color(0xFFA78BFA)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            listOf(
                AudioManager.RINGER_MODE_NORMAL to "Sound",
                AudioManager.RINGER_MODE_VIBRATE to "Vibrate",
                AudioManager.RINGER_MODE_SILENT to "Silent"
            ).forEach { (mode, label) ->
                val sel = snap.ringerMode == mode
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (sel) EmmaColors.Orange.copy(alpha = 0.22f) else EmmaColors.SurfaceElevated,
                    border = BorderStroke(1.dp, if (sel) EmmaColors.Orange else EmmaColors.BorderSubtle),
                    onClick = {
                        repo.setRingerMode(mode)
                        onRefresh()
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Box(modifier = Modifier.padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                        Text(label, color = if (sel) EmmaColors.Amber else EmmaColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        VolumeSliderRow(Icons.Rounded.MusicNote, "Media", snap.mediaVol, snap.mediaMax, Color(0xFF38BDF8)) {
            repo.setStreamVolume(AudioManager.STREAM_MUSIC, it); onRefresh()
        }
        VolumeSliderRow(Icons.Rounded.NotificationsActive, "Ring & Notifications", snap.ringVol, snap.ringMax, EmmaColors.Amber) {
            repo.setStreamVolume(AudioManager.STREAM_RING, it); onRefresh()
        }
        VolumeSliderRow(Icons.Rounded.Alarm, "Alarm", snap.alarmVol, snap.alarmMax, EmmaColors.Teal) {
            repo.setStreamVolume(AudioManager.STREAM_ALARM, it); onRefresh()
        }
        VolumeSliderRow(Icons.Rounded.Call, "In-Call", snap.callVol, snap.callMax, Color(0xFF34D399)) {
            repo.setStreamVolume(AudioManager.STREAM_VOICE_CALL, it); onRefresh()
        }

        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Do Not Disturb", color = EmmaColors.TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    if (snap.dndPolicyGranted) "Silence interruptions directly from Olvie" else "Tap toggle once to allow DND control",
                    color = EmmaColors.TextSecondary,
                    fontSize = 11.5.sp
                )
            }
            Switch(
                checked = snap.dndEnabled,
                onCheckedChange = { next ->
                    repo.toggleDnd(next)
                    onRefresh()
                },
                colors = SwitchDefaults.colors(checkedThumbColor = EmmaColors.OnAccent, checkedTrackColor = EmmaColors.Orange)
            )
        }
    }
    }

    if (showSound && showDisplay) {
        Spacer(Modifier.height(14.dp))
    }

    if (showDisplay) {
    SettingsSectionCard("Display, Brightness & Screen Saver", EmmaColors.Amber) {
        if (!snap.canWriteSystemSettings) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = EmmaColors.Orange.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, EmmaColors.Orange.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Grant 'Modify system settings' once so Olvie can adjust brightness, timeout & rotation directly.",
                        color = EmmaColors.TextPrimary,
                        fontSize = 11.5.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = { repo.requestWriteSettingsPermission() },
                        colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Orange, contentColor = EmmaColors.OnAccent)
                    ) {
                        Text("Allow", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Brightness6, null, tint = EmmaColors.Amber, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Brightness (${snap.brightnessPercent}%)", color = EmmaColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        }
        Slider(
            value = snap.brightnessPercent.toFloat(),
            onValueChange = {
                repo.setBrightnessPercent(it.roundToInt())
                onRefresh()
            },
            valueRange = 1f..100f,
            colors = SliderDefaults.colors(thumbColor = EmmaColors.Amber, activeTrackColor = EmmaColors.Orange)
        )

        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("Adaptive brightness", color = EmmaColors.TextPrimary, fontSize = 13.5.sp, modifier = Modifier.weight(1f))
            Switch(
                checked = snap.adaptiveBrightness,
                onCheckedChange = { repo.setAdaptiveBrightness(it); onRefresh() },
                colors = SwitchDefaults.colors(checkedThumbColor = EmmaColors.OnAccent, checkedTrackColor = EmmaColors.Orange)
            )
        }

        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("Auto-rotate screen", color = EmmaColors.TextPrimary, fontSize = 13.5.sp, modifier = Modifier.weight(1f))
            Switch(
                checked = snap.autoRotate,
                onCheckedChange = { repo.setAutoRotate(it); onRefresh() },
                colors = SwitchDefaults.colors(checkedThumbColor = EmmaColors.OnAccent, checkedTrackColor = EmmaColors.Orange)
            )
        }

        Text("Screen Timeout", color = EmmaColors.TextSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(15_000, 30_000, 60_000, 120_000, 300_000, 600_000, 1_800_000).forEach { ms ->
                val sel = snap.screenTimeoutMs == ms
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (sel) EmmaColors.Orange.copy(alpha = 0.22f) else EmmaColors.SurfaceElevated,
                    border = BorderStroke(1.dp, if (sel) EmmaColors.Orange else EmmaColors.BorderSubtle),
                    onClick = { repo.setScreenTimeout(ms); onRefresh() }
                ) {
                    Text(
                        PhoneSettingsHelper.formatTimeoutLabel(ms),
                        color = if (sel) EmmaColors.Amber else EmmaColors.TextSecondary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }

        SettingsActionRow(
            icon = Icons.Rounded.Brightness6,
            title = "Olvie Screen Saver & Lock Screen",
            subtitle = "Customize OLED saver, Night Dim & swipe-to-dismiss notifications",
            tint = EmmaColors.Teal,
            onClick = onOpenLockScreenCustomize
        )
        SettingsActionRow(
            icon = Icons.Rounded.PhoneAndroid,
            title = "Android Screen Saver Settings",
            subtitle = "Select Olvie Screen Saver for charging & dock mode",
            tint = EmmaColors.Amber,
            onClick = onOpenScreenSaver
        )
    }
    }
}

@Composable
private fun VolumeSliderRow(
    icon: ImageVector,
    label: String,
    value: Int,
    max: Int,
    tint: Color,
    onChange: (Int) -> Unit
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(7.dp))
            Text(label, color = EmmaColors.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            Text("$value / $max", color = EmmaColors.TextSecondary, fontSize = 11.sp)
        }
        Slider(
            value = value.toFloat(),
            onValueChange = { onChange(it.roundToInt()) },
            valueRange = 0f..max.toFloat(),
            colors = SliderDefaults.colors(thumbColor = tint, activeTrackColor = tint)
        )
    }
}

@Composable
fun BatteryStorageSystemCards(
    snap: PhoneSettingsSnapshot,
    repo: PhoneControlRepository,
    showBattery: Boolean = true,
    showSystem: Boolean = true,
    onOpenEmmaFiles: () -> Unit
) {
    if (showBattery) {
    SettingsSectionCard("Battery, Storage & Apps", Color(0xFF34D399)) {
        val batReading = BatteryReading(
            percent = snap.batteryPercent,
            charging = snap.batteryCharging,
            temperatureC = snap.batteryTempC,
            present = snap.batteryKnown
        )
        val batSub = batReading.detailedLabel(snap.powerSaveMode)
        SettingsActionRow(
            icon = Icons.Rounded.BatteryChargingFull,
            title = "Battery & Power Saver",
            subtitle = batSub,
            tint = if (snap.batteryKnown && snap.batteryPercent <= 20) EmmaColors.Danger else Color(0xFF34D399),
            badge = batReading.shortLabel(),
            onClick = {
                if (!repo.openSystemScreen(android.content.Intent.ACTION_POWER_USAGE_SUMMARY)) {
                    repo.openSystemScreen(Settings.ACTION_BATTERY_SAVER_SETTINGS)
                }
            }
        )

        val storageFraction = if (snap.storageTotalBytes > 0L) {
            (snap.storageUsedBytes.toFloat() / snap.storageTotalBytes.toFloat()).coerceIn(0f, 1f)
        } else 0f
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Internal Storage", color = EmmaColors.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text(
                    "${PhoneSettingsHelper.formatGigabytes(snap.storageUsedBytes)} / ${PhoneSettingsHelper.formatGigabytes(snap.storageTotalBytes)}",
                    color = EmmaColors.TextSecondary,
                    fontSize = 11.5.sp
                )
            }
            LinearProgressIndicator(
                progress = { storageFraction },
                color = if (storageFraction > 0.88f) EmmaColors.Danger else EmmaColors.Teal,
                trackColor = EmmaColors.SurfaceElevated,
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(999.dp))
            )
        }

        SettingsActionRow(
            icon = Icons.Rounded.Folder,
            title = "Manage Files in Olvie Files",
            subtitle = "Full internal storage explorer, categories & Wannlabs Drive",
            tint = Color(0xFF38BDF8),
            onClick = onOpenEmmaFiles
        )
        SettingsActionRow(
            icon = Icons.Rounded.PhoneAndroid,
            title = "Apps & Default Apps (${snap.installedAppsCount} apps)",
            subtitle = "Manage default Home, Phone, SMS, Camera, Permissions & Storage",
            tint = EmmaColors.Amber,
            onClick = { repo.openSystemScreen(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS) }
        )
    }
    }

    if (showBattery && showSystem) {
        Spacer(Modifier.height(14.dp))
    }

    if (showSystem) {
    SettingsSectionCard("Security & About Phone", EmmaColors.Teal) {
        SettingsActionRow(
            icon = Icons.Rounded.Security,
            title = "Security, Biometrics & Privacy",
            subtitle = "Fingerprint, Face Unlock, PIN & Android privacy dashboard",
            tint = EmmaColors.Teal,
            onClick = { repo.openSystemScreen(Settings.ACTION_SECURITY_SETTINGS) }
        )
        SettingsActionRow(
            icon = Icons.Rounded.PhoneAndroid,
            title = snap.deviceModel.ifBlank { "This Device" },
            subtitle = "${snap.androidVersionLabel} · RAM ${PhoneSettingsHelper.formatGigabytes(snap.ramUsedBytes)}/${PhoneSettingsHelper.formatGigabytes(snap.ramTotalBytes)} · Up ${snap.uptimeLabel}",
            tint = EmmaColors.Amber,
            badge = snap.securityPatch.takeIf { it.isNotBlank() },
            onClick = { repo.openSystemScreen(Settings.ACTION_DEVICE_INFO_SETTINGS) }
        )
    }
    }
}
