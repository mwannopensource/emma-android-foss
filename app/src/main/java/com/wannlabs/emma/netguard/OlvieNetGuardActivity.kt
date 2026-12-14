package com.wannlabs.emma.netguard

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Bundle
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wannlabs.emma.core.EmmaApp
import com.wannlabs.emma.settings.WannamiaSystemManagers
import com.wannlabs.emma.ui.theme.EmmaColors
import com.wannlabs.emma.ui.theme.EmmaTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private enum class NetGuardScreenTab(val label: String) {
    LIVE("Live Calls"),
    APPS("Apps"),
    DOMAINS("Domains"),
    MODES("Tailscale & Mode")
}

/**
 * Olvie NetGuard — Tailscale-compatible Live Network Monitor & Per-App / Domain Firewall.
 */
class OlvieNetGuardActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val container = EmmaApp.containerOf(this)
        setContent {
            EmmaTheme {
                OlvieNetGuardScreen(
                    activity = this@OlvieNetGuardActivity,
                    storage = container.storage
                )
            }
        }
    }

    companion object {
        fun launch(context: Context) {
            runCatching {
                context.startActivity(
                    Intent(context, OlvieNetGuardActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }

    @Composable
    private fun OlvieNetGuardScreen(
        activity: ComponentActivity,
        storage: com.wannlabs.emma.core.SecureStorage
    ) {
        val clipboard = LocalClipboardManager.current
        var activeTab by remember { mutableStateOf(NetGuardScreenTab.LIVE) }
        var config by remember { mutableStateOf(storage.getNetGuardConfig()) }
        var env by remember { mutableStateOf(AppTrafficMonitor.inspectEnvironment(activity)) }
        var apps by remember { mutableStateOf<List<AppNetworkSnapshot>>(emptyList()) }
        var prevTotals by remember { mutableStateOf<Map<Int, Long>>(emptyMap()) }
        var refreshTick by remember { mutableIntStateOf(0) }
        var pendingVpnSwitchMode by remember { mutableStateOf<NetGuardMode?>(null) }

        val events by NetGuardRuntimeBus.events.collectAsState()
        val vpnRunningMode by NetGuardRuntimeBus.vpnRunningMode.collectAsState()
        val blockedCount by NetGuardRuntimeBus.blockedCount.collectAsState()

        val vpnConsentLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.StartActivityForResult()
        ) { result ->
            if (result.resultCode == Activity.RESULT_OK) {
                OlvieFirewallVpnService.start(activity)
            } else {
                Toast.makeText(activity, "VPN permission denied — staying in Tailscale Coexist mode.", Toast.LENGTH_LONG).show()
                val reverted = config.copy(mode = NetGuardMode.TAILSCALE_COEXIST)
                config = reverted
                storage.setNetGuardConfig(reverted)
            }
            refreshTick += 1
        }

        fun persistConfig(next: NetGuardConfig) {
            config = next
            storage.setNetGuardConfig(next)
            if (vpnRunningMode != null && next.mode != NetGuardMode.TAILSCALE_COEXIST) {
                OlvieFirewallVpnService.reload(activity)
            }
        }

        fun activateVpnModeNow(targetMode: NetGuardMode) {
            val next = config.copy(mode = targetMode)
            config = next
            storage.setNetGuardConfig(next)
            if (targetMode == NetGuardMode.STRICT_BLACKHOLE && next.blockedPackages.isEmpty()) {
                Toast.makeText(activity, "Block at least one app in the Apps tab first.", Toast.LENGTH_LONG).show()
                return
            }
            val prep = VpnService.prepare(activity)
            if (prep != null) {
                vpnConsentLauncher.launch(prep)
            } else {
                OlvieFirewallVpnService.start(activity)
            }
            refreshTick += 1
        }

        fun requestModeChange(mode: NetGuardMode) {
            if (mode == NetGuardMode.TAILSCALE_COEXIST) {
                val next = config.copy(mode = mode)
                config = next
                storage.setNetGuardConfig(next)
                OlvieFirewallVpnService.stop(activity)
                refreshTick += 1
                Toast.makeText(activity, "Switched to Tailscale Coexist Mode", Toast.LENGTH_SHORT).show()
                return
            }
            val latestEnv = AppTrafficMonitor.inspectEnvironment(activity)
            env = latestEnv
            if (latestEnv.externalVpnLikelyTailscale) {
                // Always warn before replacing an active Tailscale VPN!
                pendingVpnSwitchMode = mode
            } else {
                activateVpnModeNow(mode)
            }
        }

        // Poll live per-app network stats every 3 seconds (works 100% simultaneously WITH Tailscale!)
        LaunchedEffect(refreshTick, config.blockedPackages, vpnRunningMode) {
            while (true) {
                val nextEnv = withContext(Dispatchers.IO) { AppTrafficMonitor.inspectEnvironment(activity) }
                val snapshots = withContext(Dispatchers.IO) {
                    AppTrafficMonitor.loadAppSnapshots(activity, config.blockedPackages, prevTotals)
                }
                if (prevTotals.isNotEmpty()) {
                    snapshots.filter { it.liveDeltaBytes > 512L }.take(8).forEach { activeApp ->
                        NetGuardRuntimeBus.emit(
                            packageName = activeApp.packageName,
                            appName = activeApp.appName,
                            target = if (activeApp.backgroundBytes > 0L) "Active / Background Network Traffic" else "Active Network Traffic",
                            detail = "↑ ${NetGuardPolicy.formatBytes(activeApp.totalTxBytes)} · ↓ ${NetGuardPolicy.formatBytes(activeApp.totalRxBytes)}",
                            bytesDelta = activeApp.liveDeltaBytes,
                            blocked = activeApp.isBlocked,
                            source = NetGuardEventSource.TRAFFIC
                        )
                    }
                }
                prevTotals = snapshots.associate { it.uid to it.totalBytes }
                env = nextEnv
                apps = snapshots
                delay(3_000L)
            }
        }

        Surface(modifier = Modifier.fillMaxSize(), color = EmmaColors.Background) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(EmmaColors.Surface)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = if (env.externalVpnLikelyTailscale || env.olvieVpnRunning) EmmaColors.Teal else EmmaColors.Amber,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Olvie NetGuard",
                            color = EmmaColors.TextPrimary,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = buildString {
                                append(config.mode.shortLabel)
                                if (env.externalVpnLikelyTailscale) append(" · Tailscale ON")
                                else if (env.olvieVpnRunning) append(" · Firewall Active")
                                if (blockedCount > 0L) append(" · $blockedCount blocked")
                            },
                            color = if (env.externalVpnLikelyTailscale || env.olvieVpnRunning) EmmaColors.Teal else EmmaColors.TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    IconButton(onClick = { refreshTick += 1 }, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Rounded.Refresh, "Refresh", tint = EmmaColors.TextSecondary, modifier = Modifier.size(19.dp))
                    }
                    IconButton(onClick = { activity.finish() }, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Rounded.Close, "Close", tint = EmmaColors.TextPrimary, modifier = Modifier.size(20.dp))
                    }
                }

                // Tab Strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(EmmaColors.Background)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    NetGuardScreenTab.entries.forEach { tab ->
                        val sel = activeTab == tab
                        Surface(
                            onClick = { activeTab = tab },
                            shape = RoundedCornerShape(999.dp),
                            color = if (sel) EmmaColors.Orange.copy(alpha = 0.2f) else EmmaColors.Surface,
                            border = BorderStroke(1.dp, if (sel) EmmaColors.Orange else EmmaColors.BorderSubtle),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = tab.label,
                                color = if (sel) EmmaColors.Amber else EmmaColors.TextSecondary,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                modifier = Modifier.padding(vertical = 7.dp, horizontal = 4.dp),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                        }
                    }
                }

                // Active Tab Body
                Column(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when (activeTab) {
                        NetGuardScreenTab.LIVE -> NetGuardLiveFeedTab(
                            events = events,
                            env = env,
                            config = config,
                            onGrantUsageAccess = { AppTrafficMonitor.openUsageAccessSettings(activity) },
                            onBlockPackage = { pkg ->
                                persistConfig(config.copy(blockedPackages = config.blockedPackages + pkg))
                                if (config.mode == NetGuardMode.TAILSCALE_COEXIST) {
                                    Toast.makeText(
                                        activity,
                                        "Added to blocklist — tap OS Net Kill to sever network while keeping Tailscale ON.",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            },
                            onBlockDomain = { dom ->
                                val clean = NetGuardPolicy.sanitizeDomain(dom) ?: return@NetGuardLiveFeedTab
                                persistConfig(config.copy(blockedDomains = (config.blockedDomains + clean).distinct().take(200)))
                                Toast.makeText(activity, "Blocked $clean", Toast.LENGTH_SHORT).show()
                            },
                            onOpenAppOsNetControl = { pkg -> AppTrafficMonitor.openAppDetails(activity, pkg) },
                            onClearEvents = { NetGuardRuntimeBus.clearEvents() }
                        )

                        NetGuardScreenTab.APPS -> NetGuardAppsTab(
                            apps = apps,
                            env = env,
                            config = config,
                            onToggleBlockApp = { pkg, block ->
                                val nextPkgs = if (block) config.blockedPackages + pkg else config.blockedPackages - pkg
                                persistConfig(config.copy(blockedPackages = nextPkgs))
                                if (block && config.mode == NetGuardMode.TAILSCALE_COEXIST) {
                                    Toast.makeText(
                                        activity,
                                        if (env.isGrapheneOs) {
                                            "Marked blocked — tap 'GrapheneOS Network Toggle' to disable its kernel Network permission while Tailscale stays ON."
                                        } else {
                                            "Marked blocked — switch to Strict Drop VPN mode or tap Restrict Background Data."
                                        },
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            },
                            onOpenOsNetworkControl = { pkg -> AppTrafficMonitor.openAppNetworkPermissions(activity, pkg) },
                            onOpenAppInfo = { pkg -> AppTrafficMonitor.openAppDetails(activity, pkg) }
                        )

                        NetGuardScreenTab.DOMAINS -> NetGuardDomainsTab(
                            config = config,
                            onSetBlockTrackers = { on -> persistConfig(config.copy(blockTrackers = on)) },
                            onAddBlockedDomain = { raw ->
                                val clean = NetGuardPolicy.sanitizeDomain(raw) ?: return@NetGuardDomainsTab
                                persistConfig(config.copy(blockedDomains = (config.blockedDomains + clean).distinct().take(200)))
                            },
                            onRemoveBlockedDomain = { dom ->
                                persistConfig(config.copy(blockedDomains = config.blockedDomains.filterNot { it.equals(dom, true) }))
                            },
                            onAddAllowedDomain = { raw ->
                                val clean = NetGuardPolicy.sanitizeDomain(raw) ?: return@NetGuardDomainsTab
                                persistConfig(config.copy(allowedDomains = (config.allowedDomains + clean).distinct().take(100)))
                            },
                            onRemoveAllowedDomain = { dom ->
                                persistConfig(config.copy(allowedDomains = config.allowedDomains.filterNot { it.equals(dom, true) }))
                            }
                        )

                        NetGuardScreenTab.MODES -> NetGuardTailscaleAndModesTab(
                            env = env,
                            config = config,
                            onSelectMode = { requestModeChange(it) },
                            onSelectUpstreamDns = { ip -> persistConfig(config.copy(upstreamDns = ip)) },
                            onApplyPrivateDns = { host ->
                                val directOk = WannamiaSystemManagers.setPrivateDnsHostname(activity, host)
                                if (directOk) {
                                    Toast.makeText(activity, "Private DNS set to $host", Toast.LENGTH_SHORT).show()
                                    refreshTick += 1
                                } else {
                                    clipboard.setText(AnnotatedString(host))
                                    Toast.makeText(
                                        activity,
                                        "Copied $host — paste into Private DNS hostname in Android Settings (works with Tailscale!).",
                                        Toast.LENGTH_LONG
                                    ).show()
                                    AppTrafficMonitor.openPrivateDnsSettings(activity)
                                }
                            },
                            onOpenTailscale = { AppTrafficMonitor.openTailscaleApp(activity) },
                            onOpenPrivateDnsSettings = { AppTrafficMonitor.openPrivateDnsSettings(activity) },
                            onStopOlvieVpn = {
                                OlvieFirewallVpnService.stop(activity)
                                persistConfig(config.copy(mode = NetGuardMode.TAILSCALE_COEXIST))
                                refreshTick += 1
                            }
                        )
                    }
                }
            }

            // Smart Tailscale Safety Warning before replacing Android's single VPN slot
            pendingVpnSwitchMode?.let { target ->
                AlertDialog(
                    onDismissRequest = { pendingVpnSwitchMode = null },
                    containerColor = EmmaColors.Surface,
                    title = {
                        Text("Tailscale VPN Is Currently Connected", color = EmmaColors.TextPrimary, fontWeight = FontWeight.Bold)
                    },
                    text = {
                        Text(
                            text = "Android only allows one active VpnService at a time. Starting Olvie's ${target.shortLabel} VPN will disconnect Tailscale.\n\n" +
                                "To keep Tailscale running while watching apps and blocking trackers/apps, stay in Tailscale Coexist Mode (live NetworkStats + Private DNS + GrapheneOS per-app Network permission).",
                            color = EmmaColors.TextSecondary,
                            fontSize = 13.sp,
                            lineHeight = 18.sp
                        )
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                val modeToStart = target
                                pendingVpnSwitchMode = null
                                activateVpnModeNow(modeToStart)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Orange, contentColor = EmmaColors.OnAccent)
                        ) { Text("Switch to Olvie VPN", fontWeight = FontWeight.Bold) }
                    },
                    dismissButton = {
                        TextButton(onClick = { pendingVpnSwitchMode = null }) {
                            Text("Keep Tailscale ON", color = EmmaColors.Teal, fontWeight = FontWeight.Bold)
                        }
                    }
                )
            }
        }
    }
}
