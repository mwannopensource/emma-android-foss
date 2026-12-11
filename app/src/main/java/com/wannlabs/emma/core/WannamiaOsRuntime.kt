package com.wannlabs.emma.core

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings

data class WannamiaOsInfo(
    val isWannamiaOs: Boolean,
    val version: String,
    val codename: String,
    val hasWriteSecureSettings: Boolean,
    val hasPrivilegedInstaller: Boolean,
    val nativeShadeEnabled: Boolean
)

/**
 * Runtime bridge detecting whether Emma is executing as a privileged system app inside
 * **Wannamia OS** (`/system_ext/priv-app/EmmaSystemApp`) vs. user-space stock Android.
 *
 * On Wannamia OS:
 *  - Direct hardware radio toggles (Wi-Fi, Bluetooth, Airplane) bypass stock Settings panels
 *  - Native SystemUI shade routing (`persist.sys.wannamia.native_shade`) disables overlay hacks
 *  - Launches the first-party Open Federated **Wannamia Store** (`com.wannlabs.wannamia.store`)
 */
object WannamiaOsRuntime {

    fun inspect(context: Context): WannamiaOsInfo {
        val version = getSystemProp("ro.wannamia.version")
        val codename = getSystemProp("ro.wannamia.codename").ifBlank { "Ember" }
        val nativeShade = getSystemProp("persist.sys.wannamia.native_shade")
            .equals("true", ignoreCase = true)
        val hasFeature = runCatching {
            context.packageManager.hasSystemFeature("com.wannlabs.wannamia.os")
        }.getOrDefault(false)
        val hasSecure = context.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") ==
            PackageManager.PERMISSION_GRANTED
        val hasInstall = context.checkSelfPermission("android.permission.INSTALL_PACKAGES") ==
            PackageManager.PERMISSION_GRANTED

        return WannamiaOsInfo(
            isWannamiaOs = version.isNotBlank() || hasFeature,
            version = version,
            codename = codename,
            hasWriteSecureSettings = hasSecure,
            hasPrivilegedInstaller = hasInstall,
            nativeShadeEnabled = nativeShade
        )
    }

    fun formatOsVersionLabel(info: WannamiaOsInfo, androidRelease: String, apiLevel: Int): String =
        if (info.isWannamiaOs) {
            val ver = info.version.ifBlank { "1.0 (${info.codename})" }
            "Wannamia OS $ver · Android $androidRelease (API $apiLevel)"
        } else {
            "Android $androidRelease (API $apiLevel)"
        }

    fun openWannamiaStore(context: Context): Boolean {
        val launch = context.packageManager.getLaunchIntentForPackage(EmmaConfig.WANNAMIA_STORE_PACKAGE)
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return runCatching { context.startActivity(launch); true }.getOrDefault(false)
        }
        val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse(EmmaConfig.WANNAMIA_STORE_URL)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(webIntent); true }.getOrDefault(false)
    }

    /**
     * Attempts a direct privileged Wi-Fi toggle on Wannamia OS. Returns false on stock Android
     * (API 29+) so caller gracefully falls back to the Android Settings Internet Panel.
     */
    @Suppress("DEPRECATION")
    fun tryToggleWifiPrivileged(context: Context): Boolean {
        if (!inspect(context).hasWriteSecureSettings) return false
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            ?: return false
        return runCatching { wm.setWifiEnabled(!wm.isWifiEnabled) }.getOrDefault(false)
    }

    /**
     * Attempts a direct privileged Bluetooth toggle on Wannamia OS.
     */
    @Suppress("DEPRECATION", "MissingPermission")
    fun tryToggleBluetoothPrivileged(context: Context): Boolean {
        if (!inspect(context).hasWriteSecureSettings) return false
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return false
        return runCatching {
            if (adapter.isEnabled) adapter.disable() else adapter.enable()
        }.getOrDefault(false)
    }

    /**
     * Attempts a direct privileged Airplane Mode toggle on Wannamia OS via ConnectivityManager.setAirplaneMode.
     * Returns false if NETWORK_SETTINGS privilege is unavailable so caller opens Android Airplane settings.
     */
    fun trySetAirplaneModePrivileged(context: Context, enabled: Boolean): Boolean {
        val hasNetSettings = context.checkSelfPermission("android.permission.NETWORK_SETTINGS") ==
            PackageManager.PERMISSION_GRANTED
        if (!hasNetSettings) return false
        return runCatching {
            val cm = context.getSystemService(android.net.ConnectivityManager::class.java) ?: return false
            val method = cm.javaClass.getMethod("setAirplaneMode", Boolean::class.javaPrimitiveType)
            method.invoke(cm, enabled)
            true
        }.getOrDefault(false)
    }

    private const val STATUS_BAR_DISABLE_EXPAND = 0x00010000
    private const val STATUS_BAR_DISABLE_NOTIFICATION_ICONS = 0x00020000
    private const val STATUS_BAR_DISABLE_SYSTEM_INFO = 0x00100000
    private const val STATUS_BAR_DISABLE_CLOCK = 0x00800000
    private const val STATUS_BAR_DISABLE2_QUICK_SETTINGS = 0x00000001
    private const val STATUS_BAR_DISABLE2_NOTIFICATION_SHADE = 0x00000004

    /**
     * Hides Android's stock SystemUI top status bar & disables stock pull-down shade at the OS level
     * (via privileged STATUS_BAR permission on Wannamia OS) so Wannamia's own custom top status bar
     * and Wannamia Control Center take 100% ownership.
     */
    @SuppressLint("WrongConstant", "PrivateApi")
    fun setNativeStatusBarHidden(context: Context, hidden: Boolean): Boolean = runCatching {
        val sbService = context.applicationContext.getSystemService("statusbar") ?: return false
        val statusBarManager = Class.forName("android.app.StatusBarManager")
        val disable1 = statusBarManager.getMethod("disable", Int::class.javaPrimitiveType)
        val disable2 = runCatching {
            statusBarManager.getMethod("disable2", Int::class.javaPrimitiveType)
        }.getOrNull()
        val mask1 = if (hidden) {
            STATUS_BAR_DISABLE_EXPAND or
                STATUS_BAR_DISABLE_NOTIFICATION_ICONS or
                STATUS_BAR_DISABLE_SYSTEM_INFO or
                STATUS_BAR_DISABLE_CLOCK
        } else {
            0
        }
        val mask2 = if (hidden) {
            STATUS_BAR_DISABLE2_QUICK_SETTINGS or STATUS_BAR_DISABLE2_NOTIFICATION_SHADE
        } else {
            0
        }
        disable1.invoke(sbService, mask1)
        disable2?.invoke(sbService, mask2)
        true
    }.getOrDefault(false)

    /**
     * Collapses Android's native SystemUI notification shade via privileged StatusBarManager.
     * Works natively on Wannamia OS via STATUS_BAR / EXPAND_STATUS_BAR privapp permissions.
     */
    @SuppressLint("WrongConstant", "PrivateApi")
    fun collapseNativeStatusBar(context: Context): Boolean = runCatching {
        val sbService = context.applicationContext.getSystemService("statusbar") ?: return false
        val statusBarManager = Class.forName("android.app.StatusBarManager")
        val collapse = runCatching { statusBarManager.getMethod("collapsePanels") }.getOrNull()
            ?: runCatching { statusBarManager.getMethod("collapse") }.getOrNull()
            ?: return false
        collapse.invoke(sbService)
        true
    }.getOrDefault(false)

    private fun getSystemProp(key: String): String = runCatching {
        val cls = Class.forName("android.os.SystemProperties")
        val method = cls.getMethod("get", String::class.java, String::class.java)
        (method.invoke(null, key, "") as? String).orEmpty().trim()
    }.getOrDefault("")
}
