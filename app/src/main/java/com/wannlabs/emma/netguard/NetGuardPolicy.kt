package com.wannlabs.emma.netguard

import com.wannlabs.emma.core.SecureBrowserPolicy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

data class DomainDecision(
    val blocked: Boolean,
    val reason: String
)

/**
 * Pure domain & app firewall evaluation engine shared across Olvie NetGuard UI & VPN service.
 */
object NetGuardPolicy {

    const val TAILSCALE_PACKAGE = "com.tailscale.ipn"

    val PRIVATE_DNS_PRESETS: List<PrivateDnsPreset> = listOf(
        PrivateDnsPreset(
            name = "Mullvad Adblock + Trackers",
            host = "adblock.dns.mullvad.net",
            description = "No-log Mullvad DoT blocking ads & trackers — works WITH Tailscale!"
        ),
        PrivateDnsPreset(
            name = "AdGuard Privacy DNS",
            host = "dns.adguard-dns.com",
            description = "Blocks ads, mobile telemetry & tracker domains system-wide."
        ),
        PrivateDnsPreset(
            name = "Quad9 Malware + Privacy",
            host = "dns.quad9.net",
            description = "Swiss non-profit malware & phishing protection with zero logging."
        ),
        PrivateDnsPreset(
            name = "Cloudflare Malware Filter",
            host = "security.cloudflare-dns.com",
            description = "Fast malware & phishing filtering over TLS."
        )
    )

    val UPSTREAM_DNS_PRESETS: List<Pair<String, String>> = listOf(
        "9.9.9.9" to "Quad9 (9.9.9.9)",
        "1.1.1.1" to "Cloudflare (1.1.1.1)",
        "94.140.14.14" to "AdGuard (94.140.14.14)",
        "194.242.2.3" to "Mullvad Adblock (194.242.2.3)"
    )

    fun sanitizeDomain(raw: String): String? = SecureBrowserPolicy.sanitizeTrustedDomain(raw)

    private fun hostMatches(host: String, rule: String): Boolean {
        val h = host.lowercase().trimEnd('.')
        val r = rule.lowercase().removePrefix("*.").trim('.')
        if (h.isEmpty() || r.isEmpty()) return false
        return h == r || h.endsWith(".$r")
    }

    /**
     * Evaluates whether a DNS query for [domain] originating from [packageName] should be blocked.
     */
    fun evaluateDnsQuery(
        domain: String,
        packageName: String?,
        config: NetGuardConfig
    ): DomainDecision {
        val cleanHost = domain.trim().lowercase().trimEnd('.')
        if (cleanHost.isEmpty()) return DomainDecision(false, "")

        // Never break Tailscale control plane or Wannlabs core auth when user didn't explicitly block it
        if (!packageName.isNullOrBlank() && packageName in config.blockedPackages) {
            return DomainDecision(true, "App Blocked ($packageName)")
        }
        if (config.allowedDomains.any { hostMatches(cleanHost, it) }) {
            return DomainDecision(false, "Allowed override")
        }
        if (config.blockedDomains.any { hostMatches(cleanHost, it) }) {
            return DomainDecision(true, "Custom Domain Rule")
        }
        if (config.blockTrackers && SecureBrowserPolicy.TRACKER_DOMAINS.any { hostMatches(cleanHost, it) }) {
            return DomainDecision(true, "Tracker / Telemetry")
        }
        return DomainDecision(false, "")
    }

    fun formatBytes(bytes: Long): String {
        val b = bytes.coerceAtLeast(0L)
        return when {
            b >= 1_073_741_824L -> String.format(Locale.US, "%.2f GB", b / 1_073_741_824.0)
            b >= 1_048_576L -> String.format(Locale.US, "%.1f MB", b / 1_048_576.0)
            b >= 1024L -> String.format(Locale.US, "%.1f KB", b / 1024.0)
            else -> "$b B"
        }
    }
}

/**
 * Process-wide live event bus connecting [OlvieFirewallVpnService], [AppTrafficMonitor],
 * and [OlvieNetGuardActivity].
 */
object NetGuardRuntimeBus {
    private val seq = AtomicLong(1L)

    private val _events = MutableStateFlow<List<NetGuardEvent>>(emptyList())
    val events: StateFlow<List<NetGuardEvent>> = _events.asStateFlow()

    private val _vpnRunningMode = MutableStateFlow<NetGuardMode?>(null)
    val vpnRunningMode: StateFlow<NetGuardMode?> = _vpnRunningMode.asStateFlow()

    private val _blockedCount = MutableStateFlow(0L)
    val blockedCount: StateFlow<Long> = _blockedCount.asStateFlow()

    fun setVpnRunningMode(mode: NetGuardMode?) {
        _vpnRunningMode.value = mode
    }

    fun emit(
        packageName: String,
        appName: String,
        target: String,
        detail: String = "",
        bytesDelta: Long = 0L,
        blocked: Boolean = false,
        source: NetGuardEventSource = NetGuardEventSource.TRAFFIC
    ) {
        val ev = NetGuardEvent(
            id = seq.getAndIncrement(),
            packageName = packageName,
            appName = appName,
            target = target,
            detail = detail,
            bytesDelta = bytesDelta,
            blocked = blocked,
            source = source
        )
        if (blocked) _blockedCount.update { it + 1L }
        _events.update { prev -> (listOf(ev) + prev).take(350) }
    }

    fun clearEvents() {
        _events.value = emptyList()
    }
}
