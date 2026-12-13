package com.wannlabs.emma.settings

import android.Manifest
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.NotificationManager
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.location.LocationManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.net.wifi.WifiManager
import android.nfc.NfcAdapter
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import android.os.SystemClock
import android.provider.Settings
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.wannlabs.emma.core.WannamiaOsRuntime
import java.util.Locale

data class PairedBluetoothItem(
    val name: String,
    val address: String,
    val deviceClassLabel: String
)

data class PhoneSettingsSnapshot(
    // Connectivity
    val wifiEnabled: Boolean = false,
    val wifiConnected: Boolean = false,
    val wifiLabel: String = "Off",
    val wifiLinkMbps: Int = 0,
    val wifiBand: String = "",
    val bluetoothSupported: Boolean = false,
    val bluetoothEnabled: Boolean = false,
    val hasBluetoothConnectPerm: Boolean = false,
    val pairedBluetoothDevices: List<PairedBluetoothItem> = emptyList(),
    val nfcSupported: Boolean = false,
    val nfcEnabled: Boolean = false,
    val airplaneModeOn: Boolean = false,
    val mobileCarrier: String = "",
    val mobileNetworkType: String = "",
    val mobileDataConnected: Boolean = false,
    val vpnActive: Boolean = false,
    val locationEnabled: Boolean = false,

    // Sound & Do Not Disturb
    val ringerMode: Int = AudioManager.RINGER_MODE_NORMAL,
    val mediaVol: Int = 0,
    val mediaMax: Int = 15,
    val ringVol: Int = 0,
    val ringMax: Int = 7,
    val alarmVol: Int = 0,
    val alarmMax: Int = 7,
    val callVol: Int = 0,
    val callMax: Int = 7,
    val dndPolicyGranted: Boolean = false,
    val dndEnabled: Boolean = false,

    // Display & Quick Hardware
    val canWriteSystemSettings: Boolean = false,
    val brightnessPercent: Int = 50,
    val adaptiveBrightness: Boolean = true,
    val screenTimeoutMs: Int = 60_000,
    val autoRotate: Boolean = true,

    // Battery, Storage & Device Health
    val batteryPercent: Int = -1,
    val batteryKnown: Boolean = false,
    val batteryCharging: Boolean = false,
    val batteryTempC: Float = 0f,
    val powerSaveMode: Boolean = false,
    val storageUsedBytes: Long = 0L,
    val storageTotalBytes: Long = 0L,
    val ramUsedBytes: Long = 0L,
    val ramTotalBytes: Long = 0L,
    val installedAppsCount: Int = 0,
    val deviceModel: String = "",
    val androidVersionLabel: String = "",
    val securityPatch: String = "",
    val uptimeLabel: String = ""
)

enum class PhoneSettingsCategory(val key: String, val label: String, val keywords: String) {
    QUICK("quick", "Quick Controls", "quick toggles wifi bluetooth nfc flashlight recorder audio mic dnd airplane hotspot"),
    NETWORK("network", "Wi-Fi, Network & Internet", "wifi wi-fi internet hotspot tethering vpn dns private sim esim transfer cellular mobile data 5g airplane"),
    CONNECTED("connected", "Bluetooth & NFC", "bluetooth bt headphones earbuds watch pair nfc tap pay contactless cast nearby"),
    SOUND("sound", "Sound, Volume & DND", "sound volume ring media alarm call vibrate silent do not disturb dnd audio"),
    DISPLAY("display", "Display, Brightness & Saver", "display brightness auto rotate timeout dark screen saver lock screen oled"),
    BATTERY("battery", "Battery, Storage & Apps", "battery charging power saver storage files space ram apps permissions defaults encrypt encryption vault fbe"),
    EMMA("emma", "Olvie OS & Updates", "emma wannamia launcher taskbar shade control center circle search copy passkey passkeys vault autofill lock screen saver camera files phone messages keyboard update ota crash esim sim vpn dns encrypt encryption transfer migrate dev developer adb"),
    SYSTEM("system", "Security & About Phone", "security encrypt encryption fbe vault strongbox biometric fingerprint pin privacy accounts time language accessibility developer dev adb usb debugging transfer migrate about")
}

object PhoneSettingsHelper {
    fun filterCategories(query: String): List<PhoneSettingsCategory> {
        val q = query.trim().lowercase(Locale.US)
        if (q.isBlank()) return PhoneSettingsCategory.entries
        return PhoneSettingsCategory.entries.filter {
            it.label.lowercase(Locale.US).contains(q) || it.keywords.contains(q)
        }
    }

    fun formatTimeoutLabel(ms: Int): String = when {
        ms < 60_000 -> "${ms / 1000}s"
        else -> "${ms / 60_000}m"
    }

    fun formatWifiBand(freqMhz: Int): String = when {
        freqMhz in 2400..2500 -> "2.4 GHz"
        freqMhz in 4900..5900 -> "5 GHz"
        freqMhz in 5925..7125 -> "6 GHz"
        else -> ""
    }

    fun formatUptime(uptimeMs: Long): String {
        val totalMin = (uptimeMs / 60_000L).coerceAtLeast(0L)
        val days = totalMin / (60L * 24L)
        val hours = (totalMin % (60L * 24L)) / 60L
        val mins = totalMin % 60L
        return when {
            days > 0 -> "${days}d ${hours}h"
            hours > 0 -> "${hours}h ${mins}m"
            else -> "${mins}m"
        }
    }

    fun formatGigabytes(bytes: Long): String {
        val gb = bytes.coerceAtLeast(0L) / 1_073_741_824.0
        return String.format(Locale.US, "%.1f GB", gb)
    }

    fun brightnessIntToPercent(raw0To255: Int): Int =
        ((raw0To255.coerceIn(0, 255) * 100f) / 255f).toInt().coerceIn(1, 100)

    fun percentToBrightnessInt(percent: Int): Int =
        ((percent.coerceIn(1, 100) * 255f) / 100f).toInt().coerceIn(5, 255)
}

/**
 * Full-device Android hardware & system settings controller powering Emma Settings.
 * Directly manages every setting Android exposes to apps (volumes, ringer, DND,
 * brightness, adaptive brightness, timeout, auto-rotate, torch) and opens native inline
 * Android Settings Panels (Wi-Fi / Internet / Volume / NFC) for system-protected radios.
 */
class PhoneControlRepository(private val context: Context) {

    @SuppressLint("MissingPermission")
    fun captureSnapshot(): PhoneSettingsSnapshot {
        val wifiMgr = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val connMgr = context.getSystemService(ConnectivityManager::class.java)
        val activeNet = connMgr?.activeNetwork
        val caps = activeNet?.let { connMgr.getNetworkCapabilities(it) }
        val wifiEnabled = runCatching { wifiMgr?.isWifiEnabled == true }.getOrDefault(false)
        val wifiConnected = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val mobileConnected = caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
        val vpnActive = caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true

        var wifiLinkMbps = 0
        var wifiBand = ""
        var wifiSsid = ""
        if (wifiConnected) {
            runCatching {
                @Suppress("DEPRECATION")
                val info = wifiMgr?.connectionInfo
                if (info != null) {
                    wifiLinkMbps = info.linkSpeed.coerceAtLeast(0)
                    wifiBand = PhoneSettingsHelper.formatWifiBand(info.frequency)
                    val rawSsid = info.ssid?.trim('"').orEmpty()
                    if (rawSsid.isNotBlank() && rawSsid != "<unknown ssid>") {
                        wifiSsid = rawSsid
                    }
                }
            }
        }
        val wifiLabel = when {
            wifiConnected && wifiSsid.isNotBlank() -> wifiSsid
            wifiConnected -> "Connected"
            wifiEnabled -> "On · Not connected"
            else -> "Off"
        }

        val btMgr = context.getSystemService(BluetoothManager::class.java)
        val btAdapter = btMgr?.adapter
        val btSupported = btAdapter != null
        val hasBtPerm = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        val btEnabled = runCatching { btAdapter?.isEnabled == true }.getOrDefault(false)
        val pairedList = if (btSupported && btEnabled && hasBtPerm) {
            runCatching {
                btAdapter?.bondedDevices.orEmpty().map { dev ->
                    val major = dev.bluetoothClass?.majorDeviceClass ?: 0
                    val clsLabel = when (major) {
                        0x0400 -> "Audio"
                        0x0700 -> "Wearable"
                        0x0200 -> "Phone"
                        0x0100 -> "Computer"
                        0x0500 -> "Peripheral"
                        else -> "Device"
                    }
                    PairedBluetoothItem(
                        name = dev.name?.takeIf { it.isNotBlank() } ?: dev.address,
                        address = dev.address.orEmpty(),
                        deviceClassLabel = clsLabel
                    )
                }.sortedBy { it.name.lowercase(Locale.US) }
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }

        val nfcAdapter = runCatching { NfcAdapter.getDefaultAdapter(context) }.getOrNull()
        val nfcSupported = nfcAdapter != null
        val nfcEnabled = runCatching { nfcAdapter?.isEnabled == true }.getOrDefault(false)

        val airplane = runCatching {
            Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0
        }.getOrDefault(false)

        val tel = context.getSystemService(TelephonyManager::class.java)
        val carrier = runCatching { tel?.networkOperatorName?.trim().orEmpty() }.getOrDefault("")
        val hasPhoneState = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
        val netTypeLabel = if (hasPhoneState && tel != null) {
            runCatching {
                @Suppress("DEPRECATION")
                val nt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) tel.dataNetworkType else tel.networkType
                when (nt) {
                    TelephonyManager.NETWORK_TYPE_NR -> "5G"
                    TelephonyManager.NETWORK_TYPE_LTE -> "LTE"
                    TelephonyManager.NETWORK_TYPE_HSPAP,
                    TelephonyManager.NETWORK_TYPE_HSPA,
                    TelephonyManager.NETWORK_TYPE_HSDPA,
                    TelephonyManager.NETWORK_TYPE_UMTS -> "3G"
                    TelephonyManager.NETWORK_TYPE_EDGE,
                    TelephonyManager.NETWORK_TYPE_GPRS -> "2G"
                    else -> ""
                }
            }.getOrDefault("")
        } else ""

        val locMgr = context.getSystemService(LocationManager::class.java)
        val locationOn = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { locMgr?.isLocationEnabled == true }.getOrDefault(false)
        } else {
            true
        }

        val audio = context.getSystemService(AudioManager::class.java)
        val nm = context.getSystemService(NotificationManager::class.java)
        val dndGranted = nm?.isNotificationPolicyAccessGranted == true
        val dndOn = nm?.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL

        val canWrite = Settings.System.canWrite(context)
        val rawBright = runCatching {
            Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
        }.getOrDefault(128)
        val autoBright = runCatching {
            Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, 0) ==
                Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
        }.getOrDefault(false)
        val timeoutMs = runCatching {
            Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, 60_000)
        }.getOrDefault(60_000)
        val autoRotate = runCatching {
            Settings.System.getInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 1) == 1
        }.getOrDefault(true)

        val bat = BatteryInfoReader.read(context)
        val pm = context.getSystemService(PowerManager::class.java)
        val powerSave = pm?.isPowerSaveMode == true

        var storageUsed = 0L
        var storageTotal = 0L
        runCatching {
            val st = StatFs(Environment.getExternalStorageDirectory().absolutePath)
            storageTotal = st.totalBytes
            storageUsed = (st.totalBytes - st.availableBytes).coerceAtLeast(0L)
        }

        var ramUsed = 0L
        var ramTotal = 0L
        runCatching {
            val am = context.getSystemService(ActivityManager::class.java)
            val mem = ActivityManager.MemoryInfo()
            am?.getMemoryInfo(mem)
            ramTotal = mem.totalMem
            ramUsed = (mem.totalMem - mem.availMem).coerceAtLeast(0L)
        }

        val appsCount = runCatching {
            val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            context.packageManager.queryIntentActivities(main, 0).size
        }.getOrDefault(0)

        val mfg = Build.MANUFACTURER.replaceFirstChar { it.uppercase() }
        val model = if (Build.MODEL.startsWith(mfg, ignoreCase = true)) Build.MODEL else "$mfg ${Build.MODEL}"

        return PhoneSettingsSnapshot(
            wifiEnabled = wifiEnabled,
            wifiConnected = wifiConnected,
            wifiLabel = wifiLabel,
            wifiLinkMbps = wifiLinkMbps,
            wifiBand = wifiBand,
            bluetoothSupported = btSupported,
            bluetoothEnabled = btEnabled,
            hasBluetoothConnectPerm = hasBtPerm,
            pairedBluetoothDevices = pairedList,
            nfcSupported = nfcSupported,
            nfcEnabled = nfcEnabled,
            airplaneModeOn = airplane,
            mobileCarrier = carrier,
            mobileNetworkType = netTypeLabel,
            mobileDataConnected = mobileConnected,
            vpnActive = vpnActive,
            locationEnabled = locationOn,
            ringerMode = audio?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL,
            mediaVol = audio?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0,
            mediaMax = (audio?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15).coerceAtLeast(1),
            ringVol = audio?.getStreamVolume(AudioManager.STREAM_RING) ?: 0,
            ringMax = (audio?.getStreamMaxVolume(AudioManager.STREAM_RING) ?: 7).coerceAtLeast(1),
            alarmVol = audio?.getStreamVolume(AudioManager.STREAM_ALARM) ?: 0,
            alarmMax = (audio?.getStreamMaxVolume(AudioManager.STREAM_ALARM) ?: 7).coerceAtLeast(1),
            callVol = audio?.getStreamVolume(AudioManager.STREAM_VOICE_CALL) ?: 0,
            callMax = (audio?.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL) ?: 7).coerceAtLeast(1),
            dndPolicyGranted = dndGranted,
            dndEnabled = dndOn,
            canWriteSystemSettings = canWrite,
            brightnessPercent = PhoneSettingsHelper.brightnessIntToPercent(rawBright),
            adaptiveBrightness = autoBright,
            screenTimeoutMs = timeoutMs,
            autoRotate = autoRotate,
            batteryPercent = bat.percent,
            batteryKnown = bat.isKnown,
            batteryCharging = bat.charging,
            batteryTempC = bat.temperatureC,
            powerSaveMode = powerSave,
            storageUsedBytes = storageUsed,
            storageTotalBytes = storageTotal,
            ramUsedBytes = ramUsed,
            ramTotalBytes = ramTotal,
            installedAppsCount = appsCount,
            deviceModel = model,
            androidVersionLabel = WannamiaOsRuntime.formatOsVersionLabel(
                WannamiaOsRuntime.inspect(context),
                Build.VERSION.RELEASE,
                Build.VERSION.SDK_INT
            ),
            securityPatch = Build.VERSION.SECURITY_PATCH.orEmpty(),
            uptimeLabel = PhoneSettingsHelper.formatUptime(SystemClock.elapsedRealtime())
        )
    }

    // --- Direct In-App Controls ---

    fun setStreamVolume(streamType: Int, value: Int) {
        val audio = context.getSystemService(AudioManager::class.java) ?: return
        val max = audio.getStreamMaxVolume(streamType)
        runCatching { audio.setStreamVolume(streamType, value.coerceIn(0, max), 0) }
    }

    fun setRingerMode(mode: Int): Boolean {
        val audio = context.getSystemService(AudioManager::class.java) ?: return false
        return runCatching {
            audio.ringerMode = mode
            true
        }.getOrDefault(false)
    }

    fun toggleDnd(enable: Boolean): Boolean {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return false
        if (!nm.isNotificationPolicyAccessGranted) {
            openSystemScreen(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
            return false
        }
        return runCatching {
            nm.setInterruptionFilter(
                if (enable) NotificationManager.INTERRUPTION_FILTER_PRIORITY
                else NotificationManager.INTERRUPTION_FILTER_ALL
            )
            true
        }.getOrDefault(false)
    }

    fun setBrightnessPercent(percent: Int): Boolean {
        if (!Settings.System.canWrite(context)) {
            requestWriteSettingsPermission()
            return false
        }
        return runCatching {
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            )
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS,
                PhoneSettingsHelper.percentToBrightnessInt(percent)
            )
            true
        }.getOrDefault(false)
    }

    fun setAdaptiveBrightness(enabled: Boolean): Boolean {
        if (!Settings.System.canWrite(context)) {
            requestWriteSettingsPermission()
            return false
        }
        return runCatching {
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                if (enabled) Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
                else Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            )
            true
        }.getOrDefault(false)
    }

    fun setScreenTimeout(ms: Int): Boolean {
        if (!Settings.System.canWrite(context)) {
            requestWriteSettingsPermission()
            return false
        }
        return runCatching {
            Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, ms)
            true
        }.getOrDefault(false)
    }

    fun setAutoRotate(enabled: Boolean): Boolean {
        if (!Settings.System.canWrite(context)) {
            requestWriteSettingsPermission()
            return false
        }
        return runCatching {
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.ACCELEROMETER_ROTATION,
                if (enabled) 1 else 0
            )
            true
        }.getOrDefault(false)
    }

    fun setFlashlight(on: Boolean): Boolean = runCatching {
        val cm = context.getSystemService(CameraManager::class.java) ?: return false
        val id = cm.cameraIdList.firstOrNull { cid ->
            val chars = cm.getCameraCharacteristics(cid)
            chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
        } ?: return false
        cm.setTorchMode(id, on)
        true
    }.getOrDefault(false)

    // --- Native Inline Settings Panels & Hardware Radio Controls ---

    fun openWifiPanel(): Boolean {
        // Always open the full Wi-Fi network chooser so users can scan, pick new networks,
        // enter passwords, scan QR codes, and toggle Wi-Fi on/off.
        if (openSystemScreen(Settings.ACTION_WIFI_SETTINGS)) return true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            if (openSystemScreen(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)) return true
            if (openSystemScreen(Settings.Panel.ACTION_WIFI)) return true
        }
        return openSystemScreen(Settings.ACTION_WIRELESS_SETTINGS)
    }

    fun openHotspotSettings(): Boolean =
        openSystemScreen("android.settings.TETHER_SETTINGS") ||
            openSystemScreen(Settings.ACTION_WIRELESS_SETTINGS)

    fun openNfcPanel(): Boolean {
        if (openSystemScreen(Settings.ACTION_NFC_SETTINGS)) return true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && openSystemScreen(Settings.Panel.ACTION_NFC)) {
            return true
        }
        return openSystemScreen(Settings.ACTION_WIRELESS_SETTINGS)
    }

    fun openBluetoothSettings(): Boolean =
        openSystemScreen(Settings.ACTION_BLUETOOTH_SETTINGS) ||
            openSystemScreen(Settings.ACTION_SETTINGS)

    fun openQuickShare() {
        val launched = runCatching {
            val intent = Intent("com.google.android.gms.nearby.sharing.SETTINGS").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
        if (!launched) {
            if (!openSystemScreen(Settings.ACTION_CAST_SETTINGS)) {
                openSystemScreen(Settings.ACTION_BLUETOOTH_SETTINGS)
            }
        }
    }

    fun openNotificationHistory() {
        val launched = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            openSystemScreen("android.settings.NOTIFICATION_HISTORY")
        } else false
        if (!launched) {
            openSystemScreen(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        }
    }

    fun requestWriteSettingsPermission() {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    fun openSystemScreen(action: String): Boolean = runCatching {
        context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    }.getOrDefault(false)
}
