package com.wannlabs.emma.netguard

import kotlinx.serialization.Serializable

@Serializable
enum class NetGuardMode(val label: String, val shortLabel: String, val summary: String) {
    TAILSCALE_COEXIST(
        label = "Tailscale Coexist (Monitor + OS Block)",
        shortLabel = "Tailscale Safe",
        summary = "Keeps Tailscale VPN 100% connected. Watches real-time per-app Wi-Fi/Mobile traffic via NetworkStatsManager, uses Private DNS filtering, and provides 1-tap GrapheneOS/OS per-app network kill switches."
    ),
    DNS_WATCH_BLOCK(
        label = "DNS Watch & Blocker (Local VPN)",
        shortLabel = "DNS Firewall",
        summary = "Intercepts DNS queries locally at full wire speed (no TCP proxy slowdown), logs live domains per app, and blocks trackers, custom domains & blocked apps. Note: Android allows 1 VPN at a time (pauses Tailscale)."
    ),
    STRICT_BLACKHOLE(
        label = "Strict App Blackhole (Local VPN)",
        shortLabel = "Strict Drop",
        summary = "Routes ONLY blocked apps into a kernel packet-drop tunnel (blocks TCP, UDP, QUIC & hardcoded IPs) with zero overhead on allowed apps. Note: Android allows 1 VPN at a time (pauses Tailscale)."
    )
}

@Serializable
data class NetGuardConfig(
    val mode: NetGuardMode = NetGuardMode.TAILSCALE_COEXIST,
    val blockTrackers: Boolean = true,
    val blockedPackages: Set<String> = emptySet(),
    val blockedDomains: List<String> = emptyList(),
    val allowedDomains: List<String> = emptyList(),
    val upstreamDns: String = "9.9.9.9",
    val livePollingEnabled: Boolean = true
)

enum class NetGuardEventSource(val badge: String) {
    TRAFFIC("APP"),
    DNS("DNS"),
    BROWSER("WEB")
}

data class NetGuardEvent(
    val id: Long,
    val timestampMs: Long = System.currentTimeMillis(),
    val packageName: String,
    val appName: String,
    val target: String,
    val detail: String = "",
    val bytesDelta: Long = 0L,
    val blocked: Boolean = false,
    val source: NetGuardEventSource = NetGuardEventSource.TRAFFIC
)

data class AppNetworkSnapshot(
    val packageName: String,
    val appName: String,
    val uid: Int,
    val isSystemApp: Boolean,
    val wifiRxBytes: Long = 0L,
    val wifiTxBytes: Long = 0L,
    val mobileRxBytes: Long = 0L,
    val mobileTxBytes: Long = 0L,
    val backgroundBytes: Long = 0L,
    val liveDeltaBytes: Long = 0L,
    val isBlocked: Boolean = false,
    val lastActiveMs: Long = 0L
) {
    val totalBytes: Long get() = wifiRxBytes + wifiTxBytes + mobileRxBytes + mobileTxBytes
    val totalTxBytes: Long get() = wifiTxBytes + mobileTxBytes
    val totalRxBytes: Long get() = wifiRxBytes + mobileRxBytes
}

data class TailscaleEnvironmentStatus(
    val tailscaleInstalled: Boolean = false,
    val anyVpnActive: Boolean = false,
    val olvieVpnRunning: Boolean = false,
    val olvieVpnMode: NetGuardMode? = null,
    val isGrapheneOs: Boolean = false,
    val hasUsageStatsAccess: Boolean = false,
    val privateDnsMode: String = "opportunistic",
    val privateDnsHost: String = ""
) {
    val externalVpnLikelyTailscale: Boolean
        get() = anyVpnActive && !olvieVpnRunning
}

data class PrivateDnsPreset(
    val name: String,
    val host: String,
    val description: String
)
