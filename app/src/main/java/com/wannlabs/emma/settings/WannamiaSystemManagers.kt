package com.wannlabs.emma.settings

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.provider.Settings
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import android.telephony.euicc.EuiccManager
import com.wannlabs.emma.core.WannamiaOsRuntime

data class SimSlotInfo(
    val subscriptionId: Int,
    val slotIndex: Int,
    val carrierName: String,
    val displayName: String,
    val isEmbedded: Boolean,
    val isDataRoaming: Boolean
)

data class LpaActivationData(
    val smdpAddress: String,
    val matchingId: String,
    val oid: String = "",
    val confirmationRequired: Boolean = false
)

data class SimEsimSnapshot(
    val esimHardwareSupported: Boolean,
    val esimEid: String,
    val simStateLabel: String,
    val activeCarrier: String,
    val activeSims: List<SimSlotInfo>
)

data class VpnPrivacySnapshot(
    val vpnActive: Boolean,
    val alwaysOnPackage: String,
    val lockdownEnabled: Boolean,
    val privateDnsMode: String,
    val privateDnsHost: String
)

data class DevModeSnapshot(
    val developerModeEnabled: Boolean,
    val usbDebuggingEnabled: Boolean,
    val wirelessDebuggingEnabled: Boolean,
    val stayAwakeEnabled: Boolean,
    val animationScale: Float,
    val canToggleDirectly: Boolean
)

/**
 * Wannamia OS system controllers for SIM/eSIM Transfer, VPN & Private DNS, and Developer Mode.
 * Uses privileged WRITE_SECURE_SETTINGS on Wannamia OS for instant direct toggles, with graceful
 * fallback to Android Settings panels on stock Android devices.
 */
object WannamiaSystemManagers {

    /**
     * Parses a GSMA SGP.22 eSIM activation string (`LPA:1$<SM-DP+>$<MatchingID>[$<OID>[$<Confirm>]]`).
     */
    fun parseLpaActivationCode(raw: String): LpaActivationData? {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("LPA:1$", ignoreCase = true)) return null
        val parts = trimmed.split('$')
        if (parts.size < 3) return null
        val smdp = parts[1].trim()
        val matchingId = parts[2].trim()
        if (smdp.isBlank() || !smdp.contains('.') || matchingId.isBlank()) return null
        val oid = parts.getOrNull(3)?.trim().orEmpty()
        val confirm = parts.getOrNull(4)?.trim() == "1"
        return LpaActivationData(
            smdpAddress = smdp,
            matchingId = matchingId,
            oid = oid,
            confirmationRequired = confirm
        )
    }

    @SuppressLint("MissingPermission")
    fun inspectSimAndEsim(context: Context): SimEsimSnapshot {
        val tm = context.getSystemService(TelephonyManager::class.java)
        val simStateLabel = when (runCatching { tm?.simState }.getOrNull()) {
            TelephonyManager.SIM_STATE_READY -> "Ready"
            TelephonyManager.SIM_STATE_ABSENT -> "No Physical SIM"
            TelephonyManager.SIM_STATE_PIN_REQUIRED -> "PIN Locked"
            TelephonyManager.SIM_STATE_PUK_REQUIRED -> "PUK Locked"
            TelephonyManager.SIM_STATE_NOT_READY -> "Initializing"
            else -> "Unknown"
        }
        val carrier = runCatching {
            tm?.networkOperatorName?.takeIf { it.isNotBlank() } ?: tm?.simOperatorName.orEmpty()
        }.getOrDefault("")

        val euicc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { context.getSystemService(EuiccManager::class.java) }.getOrNull()
        } else null
        val esimSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            runCatching { euicc?.isEnabled == true }.getOrDefault(false)
        val eid = if (esimSupported && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { euicc?.eid.orEmpty() }.getOrDefault("")
        } else ""

        val subMgr = context.getSystemService(SubscriptionManager::class.java)
        val sims = runCatching {
            subMgr?.activeSubscriptionInfoList.orEmpty().map { info ->
                SimSlotInfo(
                    subscriptionId = info.subscriptionId,
                    slotIndex = info.simSlotIndex,
                    carrierName = info.carrierName?.toString().orEmpty(),
                    displayName = info.displayName?.toString().orEmpty().ifBlank { "SIM ${info.simSlotIndex + 1}" },
                    isEmbedded = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && info.isEmbedded,
                    isDataRoaming = info.dataRoaming == SubscriptionManager.DATA_ROAMING_ENABLE
                )
            }
        }.getOrDefault(emptyList())

        return SimEsimSnapshot(
            esimHardwareSupported = esimSupported,
            esimEid = eid,
            simStateLabel = simStateLabel,
            activeCarrier = carrier,
            activeSims = sims
        )
    }

    fun launchEsimTransferOrAdd(context: Context, lpaCode: String = ""): Boolean {
        val candidates = mutableListOf<Intent>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            candidates += Intent(EuiccManager.ACTION_START_EUICC_ACTIVATION).apply {
                putExtra(EuiccManager.EXTRA_USE_QR_SCANNER, lpaCode.isBlank())
                if (lpaCode.isNotBlank()) {
                    putExtra("android.telephony.euicc.extra.ACTIVATION_CODE", lpaCode.trim())
                }
            }
            candidates += Intent(EuiccManager.ACTION_MANAGE_EMBEDDED_SUBSCRIPTIONS)
        }
        candidates += Intent(Settings.ACTION_NETWORK_OPERATOR_SETTINGS)
        candidates += Intent(Settings.ACTION_DATA_ROAMING_SETTINGS)
        candidates += Intent(Settings.ACTION_WIRELESS_SETTINGS)

        for (intent in candidates) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { context.startActivity(intent); true }.getOrDefault(false)) return true
        }
        return false
    }

    fun openSimManager(context: Context): Boolean {
        val intents = listOf(
            Intent("android.settings.MANAGE_ALL_SIM_PROFILES_SETTINGS"),
            Intent(Settings.ACTION_NETWORK_OPERATOR_SETTINGS),
            Intent(Settings.ACTION_DATA_ROAMING_SETTINGS),
            Intent(Settings.ACTION_WIRELESS_SETTINGS)
        )
        for (intent in intents) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { context.startActivity(intent); true }.getOrDefault(false)) return true
        }
        return false
    }

    fun inspectVpnAndDns(context: Context): VpnPrivacySnapshot {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        @Suppress("DEPRECATION")
        val vpnActive = runCatching {
            cm?.allNetworks?.any { n ->
                cm.getNetworkCapabilities(n)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
            } == true
        }.getOrDefault(false)
        val alwaysOn = runCatching {
            Settings.Secure.getString(context.contentResolver, "always_on_vpn_app").orEmpty()
        }.getOrDefault("")
        val lockdown = runCatching {
            Settings.Secure.getInt(context.contentResolver, "always_on_vpn_lockdown", 0) == 1
        }.getOrDefault(false)
        val dnsMode = runCatching {
            Settings.Global.getString(context.contentResolver, "private_dns_mode").orEmpty().ifBlank { "opportunistic" }
        }.getOrDefault("opportunistic")
        val dnsHost = runCatching {
            Settings.Global.getString(context.contentResolver, "private_dns_specifier").orEmpty()
        }.getOrDefault("")

        return VpnPrivacySnapshot(
            vpnActive = vpnActive,
            alwaysOnPackage = alwaysOn,
            lockdownEnabled = lockdown,
            privateDnsMode = dnsMode,
            privateDnsHost = dnsHost
        )
    }

    fun setPrivateDnsHostname(context: Context, hostname: String?): Boolean {
        if (!WannamiaOsRuntime.inspect(context).hasWriteSecureSettings) return false
        return runCatching {
            if (hostname.isNullOrBlank()) {
                Settings.Global.putString(context.contentResolver, "private_dns_mode", "opportunistic")
            } else {
                Settings.Global.putString(context.contentResolver, "private_dns_mode", "hostname")
                Settings.Global.putString(context.contentResolver, "private_dns_specifier", hostname.trim())
            }
            true
        }.getOrDefault(false)
    }

    fun openVpnSettings(context: Context): Boolean = runCatching {
        context.startActivity(Intent(Settings.ACTION_VPN_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    }.getOrDefault(false)

    fun inspectDevMode(context: Context): DevModeSnapshot {
        val cr = context.contentResolver
        val devOn = runCatching {
            Settings.Global.getInt(cr, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1
        }.getOrDefault(false)
        val adbOn = runCatching {
            Settings.Global.getInt(cr, Settings.Global.ADB_ENABLED, 0) == 1
        }.getOrDefault(false)
        val wifiAdbOn = runCatching {
            Settings.Global.getInt(cr, "adb_wifi_enabled", 0) == 1
        }.getOrDefault(false)
        val stayAwake = runCatching {
            Settings.Global.getInt(cr, Settings.Global.STAY_ON_WHILE_PLUGGED_IN, 0) != 0
        }.getOrDefault(false)
        val animScale = runCatching {
            Settings.Global.getFloat(cr, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }.getOrDefault(1f)
        val canDirect = WannamiaOsRuntime.inspect(context).hasWriteSecureSettings
        return DevModeSnapshot(
            developerModeEnabled = devOn,
            usbDebuggingEnabled = adbOn,
            wirelessDebuggingEnabled = wifiAdbOn,
            stayAwakeEnabled = stayAwake,
            animationScale = animScale,
            canToggleDirectly = canDirect
        )
    }

    fun setDeveloperMode(context: Context, enabled: Boolean): Boolean =
        writeGlobalInt(context, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, if (enabled) 1 else 0)

    fun setUsbDebugging(context: Context, enabled: Boolean): Boolean {
        if (enabled) setDeveloperMode(context, true)
        return writeGlobalInt(context, Settings.Global.ADB_ENABLED, if (enabled) 1 else 0)
    }

    fun setWirelessDebugging(context: Context, enabled: Boolean): Boolean {
        if (enabled) setDeveloperMode(context, true)
        return writeGlobalInt(context, "adb_wifi_enabled", if (enabled) 1 else 0)
    }

    fun setStayAwake(context: Context, enabled: Boolean): Boolean =
        writeGlobalInt(context, Settings.Global.STAY_ON_WHILE_PLUGGED_IN, if (enabled) 7 else 0)

    fun setAnimationScale(context: Context, scale: Float): Boolean {
        if (!WannamiaOsRuntime.inspect(context).hasWriteSecureSettings) return false
        return runCatching {
            val cr = context.contentResolver
            Settings.Global.putFloat(cr, Settings.Global.WINDOW_ANIMATION_SCALE, scale)
            Settings.Global.putFloat(cr, Settings.Global.TRANSITION_ANIMATION_SCALE, scale)
            Settings.Global.putFloat(cr, Settings.Global.ANIMATOR_DURATION_SCALE, scale)
            true
        }.getOrDefault(false)
    }

    fun openDeveloperOptions(context: Context): Boolean = runCatching {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        true
    }.getOrDefault(false)

    private fun writeGlobalInt(context: Context, key: String, value: Int): Boolean {
        if (!WannamiaOsRuntime.inspect(context).hasWriteSecureSettings) return false
        return runCatching { Settings.Global.putInt(context.contentResolver, key, value) }.getOrDefault(false)
    }
}
