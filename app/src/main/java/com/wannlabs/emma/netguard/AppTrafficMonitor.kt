package com.wannlabs.emma.netguard

import android.Manifest
import android.app.AppOpsManager
import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.Settings
import com.wannlabs.emma.core.RestrictedSettingsHelper
import com.wannlabs.emma.settings.WannamiaSystemManagers

/**
 * Tailscale-compatible live per-app network traffic inspector using official Android
 * `NetworkStatsManager` (`PACKAGE_USAGE_STATS`) and `ConnectivityManager`.
 *
 * Works simultaneously while Tailscale VPN is active without claiming Android's single VPN slot.
 */
object AppTrafficMonitor {

    fun hasUsageStatsPermission(context: Context): Boolean {
        val appOps = context.getSystemService(AppOpsManager::class.java) ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun inspectEnvironment(context: Context): TailscaleEnvironmentStatus {
        val pm = context.packageManager
        val tailscaleInstalled = runCatching {
            pm.getPackageInfo(NetGuardPolicy.TAILSCALE_PACKAGE, 0)
            true
        }.getOrDefault(false)

        val vpnSnap = WannamiaSystemManagers.inspectVpnAndDns(context)
        val provenance = RestrictedSettingsHelper.inspectProvenance(context)
        val olvieMode = NetGuardRuntimeBus.vpnRunningMode.value

        return TailscaleEnvironmentStatus(
            tailscaleInstalled = tailscaleInstalled,
            anyVpnActive = vpnSnap.vpnActive,
            olvieVpnRunning = olvieMode != null,
            olvieVpnMode = olvieMode,
            isGrapheneOs = provenance.isGrapheneOrHardenedOs,
            hasUsageStatsAccess = hasUsageStatsPermission(context),
            privateDnsMode = vpnSnap.privateDnsMode,
            privateDnsHost = vpnSnap.privateDnsHost
        )
    }

    /**
     * Queries installed apps holding `INTERNET` permission and enriches each with live 24h Wi-Fi &
     * Cellular RX/TX + background traffic totals from `NetworkStatsManager` (when Usage Access is granted).
     */
    fun loadAppSnapshots(
        context: Context,
        blockedPackages: Set<String>,
        previousTotalsByUid: Map<Int, Long> = emptyMap()
    ): List<AppNetworkSnapshot> {
        val pm = context.packageManager
        val installed = runCatching { pm.getInstalledApplications(PackageManager.GET_META_DATA) }
            .getOrDefault(emptyList())

        val wifiMap = HashMap<Int, TrafficBucketTotals>()
        val mobileMap = HashMap<Int, TrafficBucketTotals>()

        if (hasUsageStatsPermission(context)) {
            val nsm = context.getSystemService(NetworkStatsManager::class.java)
            if (nsm != null) {
                val now = System.currentTimeMillis()
                val start = now - 86_400_000L // last 24 hours
                @Suppress("DEPRECATION")
                collectNetworkStats(nsm, ConnectivityManager.TYPE_WIFI, start, now, wifiMap)
                @Suppress("DEPRECATION")
                collectNetworkStats(nsm, ConnectivityManager.TYPE_MOBILE, start, now, mobileMap)
            }
        }

        val now = System.currentTimeMillis()
        val result = mutableListOf<AppNetworkSnapshot>()
        val seenPkgs = HashSet<String>()

        for (appInfo in installed) {
            val pkg = appInfo.packageName ?: continue
            if (!seenPkgs.add(pkg)) continue
            val hasNet = pm.checkPermission(Manifest.permission.INTERNET, pkg) == PackageManager.PERMISSION_GRANTED
            val w = wifiMap[appInfo.uid]
            val m = mobileMap[appInfo.uid]
            if (!hasNet && w == null && m == null && pkg !in blockedPackages) continue

            val label = runCatching { pm.getApplicationLabel(appInfo).toString() }.getOrDefault(pkg).ifBlank { pkg }
            val isSys = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0

            val wRx = w?.rx ?: 0L
            val wTx = w?.tx ?: 0L
            val mRx = m?.rx ?: 0L
            val mTx = m?.tx ?: 0L
            val bg = (w?.bg ?: 0L) + (m?.bg ?: 0L)
            val totalNow = wRx + wTx + mRx + mTx
            val prevTotal = previousTotalsByUid[appInfo.uid]
            val delta = if (prevTotal != null && totalNow > prevTotal) totalNow - prevTotal else 0L

            result += AppNetworkSnapshot(
                packageName = pkg,
                appName = label,
                uid = appInfo.uid,
                isSystemApp = isSys,
                wifiRxBytes = wRx,
                wifiTxBytes = wTx,
                mobileRxBytes = mRx,
                mobileTxBytes = mTx,
                backgroundBytes = bg,
                liveDeltaBytes = delta,
                isBlocked = pkg in blockedPackages,
                lastActiveMs = if (delta > 0L) now else 0L
            )
        }

        return result.sortedWith(
            compareByDescending<AppNetworkSnapshot> { it.liveDeltaBytes > 0L }
                .thenByDescending { it.isBlocked }
                .thenByDescending { it.totalBytes }
                .thenBy { it.appName.lowercase() }
        )
    }

    private data class TrafficBucketTotals(
        var rx: Long = 0L,
        var tx: Long = 0L,
        var bg: Long = 0L
    )

    private fun collectNetworkStats(
        nsm: NetworkStatsManager,
        networkType: Int,
        startMs: Long,
        endMs: Long,
        out: MutableMap<Int, TrafficBucketTotals>
    ) {
        runCatching {
            val stats = nsm.querySummary(networkType, null, startMs, endMs) ?: return
            stats.use { cursor ->
                val bucket = NetworkStats.Bucket()
                while (cursor.hasNextBucket()) {
                    cursor.getNextBucket(bucket)
                    val uid = bucket.uid
                    if (uid < 0) continue
                    val entry = out.getOrPut(uid) { TrafficBucketTotals() }
                    entry.rx += bucket.rxBytes
                    entry.tx += bucket.txBytes
                    if (bucket.state == NetworkStats.Bucket.STATE_DEFAULT) {
                        entry.bg += bucket.rxBytes + bucket.txBytes
                    }
                }
            }
        }
    }

    fun openUsageAccessSettings(context: Context) {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    /**
     * Opens the app's Android App Info / Permissions screen.
     * On GrapheneOS, Permissions -> Network provides a kernel-level per-app network kill switch
     * that works simultaneously while Tailscale VPN remains active!
     */
    fun openAppNetworkPermissions(context: Context, packageName: String) {
        val intents = listOf(
            Intent("android.settings.APP_DATA_USAGE").apply {
                data = Uri.parse("package:$packageName")
            },
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:$packageName")
            }
        )
        for (intent in intents) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { context.startActivity(intent); true }.getOrDefault(false)) return
        }
    }

    fun openAppDetails(context: Context, packageName: String) {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    fun openPrivateDnsSettings(context: Context) {
        val candidates = listOf(
            Intent("android.settings.NETWORK_DASHBOARD_SETTINGS"),
            Intent(Settings.ACTION_WIRELESS_SETTINGS),
            Intent(Settings.ACTION_SETTINGS)
        )
        for (intent in candidates) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { context.startActivity(intent); true }.getOrDefault(false)) return
        }
    }

    fun openTailscaleApp(context: Context): Boolean {
        val launch = context.packageManager.getLaunchIntentForPackage(NetGuardPolicy.TAILSCALE_PACKAGE)
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return runCatching { context.startActivity(launch); true }.getOrDefault(false)
        }
        return WannamiaSystemManagers.openVpnSettings(context)
    }

    fun hasActiveTransportVpn(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        @Suppress("DEPRECATION")
        return runCatching {
            cm.allNetworks.any { n ->
                cm.getNetworkCapabilities(n)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
            }
        }.getOrDefault(false)
    }
}
