package com.wannlabs.emma.netguard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wannlabs.emma.ui.theme.EmmaColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun NetGuardLiveFeedTab(
    events: List<NetGuardEvent>,
    env: TailscaleEnvironmentStatus,
    config: NetGuardConfig,
    onGrantUsageAccess: () -> Unit,
    onBlockPackage: (String) -> Unit,
    onBlockDomain: (String) -> Unit,
    onOpenAppOsNetControl: (String) -> Unit,
    onClearEvents: () -> Unit
) {
    var blockedOnly by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }

    val filtered = remember(events, blockedOnly, search) {
        val q = search.trim().lowercase()
        events.filter { ev ->
            (!blockedOnly || ev.blocked) &&
                (q.isEmpty() ||
                    ev.appName.lowercase().contains(q) ||
                    ev.packageName.lowercase().contains(q) ||
                    ev.target.lowercase().contains(q))
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (!env.hasUsageStatsAccess) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = EmmaColors.Orange.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, EmmaColors.Orange.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Grant Usage Access for Tailscale-Safe Live App Monitoring",
                            color = EmmaColors.TextPrimary,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Android's official NetworkStatsManager watches live per-app Wi-Fi & Mobile calls while Tailscale stays 100% connected.",
                            color = EmmaColors.TextSecondary,
                            fontSize = 12.sp
                        )
                        Button(
                            onClick = onGrantUsageAccess,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Orange, contentColor = EmmaColors.OnAccent)
                        ) {
                            Text("Enable Usage Access", fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                        }
                    }
                }
            }
        }

        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    singleLine = true,
                    placeholder = { Text("Filter app or domain…", fontSize = 12.5.sp) },
                    leadingIcon = { Icon(Icons.Rounded.Search, null, tint = EmmaColors.TextSecondary, modifier = Modifier.size(18.dp)) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = EmmaColors.Teal,
                        unfocusedBorderColor = EmmaColors.BorderSubtle,
                        focusedContainerColor = EmmaColors.Surface,
                        unfocusedContainerColor = EmmaColors.Surface,
                        focusedTextColor = EmmaColors.TextPrimary,
                        unfocusedTextColor = EmmaColors.TextPrimary
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onClearEvents) {
                    Icon(Icons.Rounded.DeleteSweep, "Clear feed", tint = EmmaColors.TextSecondary)
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                NetFilterChip(
                    label = "All (${events.size})",
                    selected = !blockedOnly,
                    accent = EmmaColors.Teal,
                    onClick = { blockedOnly = false }
                )
                NetFilterChip(
                    label = "Blocked (${events.count { it.blocked }})",
                    selected = blockedOnly,
                    accent = EmmaColors.Danger,
                    onClick = { blockedOnly = true }
                )
            }
        }

        if (filtered.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = EmmaColors.Surface,
                    border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(Icons.Rounded.NetworkCheck, null, tint = EmmaColors.Teal, modifier = Modifier.size(34.dp))
                        Spacer(Modifier.height(8.dp))
                        Text("Watching Live Network Activity…", color = EmmaColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = if (config.mode == NetGuardMode.TAILSCALE_COEXIST) {
                                "Tailscale Coexist Mode active — per-app traffic spikes and Olvie Browser requests appear here automatically."
                            } else {
                                "DNS Firewall active — every app domain lookup appears here in real time."
                            },
                            color = EmmaColors.TextSecondary,
                            fontSize = 12.sp,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
            }
        } else {
            items(filtered, key = { it.id }) { ev ->
                val accent = if (ev.blocked) EmmaColors.Danger else EmmaColors.Teal
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = EmmaColors.Surface,
                    border = BorderStroke(1.dp, if (ev.blocked) EmmaColors.Danger.copy(alpha = 0.45f) else EmmaColors.BorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = accent.copy(alpha = 0.16f)
                            ) {
                                Text(
                                    text = if (ev.blocked) "BLOCKED" else ev.source.badge,
                                    color = accent,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            Text(
                                text = ev.appName,
                                color = EmmaColors.TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = formatNetTime(ev.timestampMs),
                                color = EmmaColors.TextSecondary,
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        Text(
                            text = ev.target,
                            color = if (ev.blocked) Color(0xFFFCA5A5) else EmmaColors.Amber,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = buildString {
                                    if (ev.detail.isNotBlank()) append(ev.detail)
                                    if (ev.bytesDelta > 0L) {
                                        if (isNotEmpty()) append(" · ")
                                        append(NetGuardPolicy.formatBytes(ev.bytesDelta))
                                    }
                                },
                                color = EmmaColors.TextSecondary,
                                fontSize = 11.sp,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (ev.source != NetGuardEventSource.TRAFFIC && !ev.blocked && NetGuardPolicy.sanitizeDomain(ev.target) != null) {
                                TinyNetButton("Block Domain", EmmaColors.Danger) { onBlockDomain(ev.target) }
                            }
                            if (ev.packageName.contains('.') && ev.packageName != "android.dns") {
                                if (config.mode == NetGuardMode.TAILSCALE_COEXIST) {
                                    TinyNetButton(if (env.isGrapheneOs) "OS Net Kill" else "App Net", EmmaColors.Amber) {
                                        onOpenAppOsNetControl(ev.packageName)
                                    }
                                }
                                if (ev.packageName !in config.blockedPackages) {
                                    TinyNetButton("Block App", EmmaColors.Danger) { onBlockPackage(ev.packageName) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun NetGuardAppsTab(
    apps: List<AppNetworkSnapshot>,
    env: TailscaleEnvironmentStatus,
    config: NetGuardConfig,
    onToggleBlockApp: (String, Boolean) -> Unit,
    onOpenOsNetworkControl: (String) -> Unit,
    onOpenAppInfo: (String) -> Unit
) {
    var search by remember { mutableStateOf("") }
    var filterMode by remember { mutableStateOf("all") } // all, active, blocked, user

    val filtered = remember(apps, search, filterMode) {
        val q = search.trim().lowercase()
        apps.filter { app ->
            val matchFilter = when (filterMode) {
                "active" -> app.totalBytes > 0L || app.liveDeltaBytes > 0L
                "blocked" -> app.isBlocked
                "user" -> !app.isSystemApp
                else -> true
            }
            val matchQuery = q.isEmpty() ||
                app.appName.lowercase().contains(q) ||
                app.packageName.lowercase().contains(q)
            matchFilter && matchQuery
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                singleLine = true,
                placeholder = { Text("Search ${apps.size} apps with network access…", fontSize = 12.5.sp) },
                leadingIcon = { Icon(Icons.Rounded.Search, null, tint = EmmaColors.TextSecondary, modifier = Modifier.size(18.dp)) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = EmmaColors.Orange,
                    unfocusedBorderColor = EmmaColors.BorderSubtle,
                    focusedContainerColor = EmmaColors.Surface,
                    unfocusedContainerColor = EmmaColors.Surface,
                    focusedTextColor = EmmaColors.TextPrimary,
                    unfocusedTextColor = EmmaColors.TextPrimary
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                NetFilterChip("All (${apps.size})", filterMode == "all", EmmaColors.Teal) { filterMode = "all" }
                NetFilterChip("Active", filterMode == "active", EmmaColors.Amber) { filterMode = "active" }
                NetFilterChip("Blocked (${apps.count { it.isBlocked }})", filterMode == "blocked", EmmaColors.Danger) { filterMode = "blocked" }
                NetFilterChip("User", filterMode == "user", EmmaColors.Orange) { filterMode = "user" }
            }
        }

        items(filtered, key = { it.packageName }) { app ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = EmmaColors.Surface,
                border = BorderStroke(
                    1.dp,
                    when {
                        app.isBlocked -> EmmaColors.Danger.copy(alpha = 0.5f)
                        app.liveDeltaBytes > 0L -> EmmaColors.Teal.copy(alpha = 0.5f)
                        else -> EmmaColors.BorderSubtle
                    }
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = app.appName,
                                    color = EmmaColors.TextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (app.liveDeltaBytes > 0L) {
                                    Surface(shape = RoundedCornerShape(6.dp), color = EmmaColors.Teal.copy(alpha = 0.18f)) {
                                        Text(
                                            text = "LIVE +${NetGuardPolicy.formatBytes(app.liveDeltaBytes)}",
                                            color = EmmaColors.Teal,
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                            }
                            Text(
                                text = app.packageName,
                                color = EmmaColors.TextSecondary,
                                fontSize = 10.5.sp,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "24h: ↓ ${NetGuardPolicy.formatBytes(app.totalRxBytes)} · ↑ ${NetGuardPolicy.formatBytes(app.totalTxBytes)}" +
                                    if (app.backgroundBytes > 0L) " · BG ${NetGuardPolicy.formatBytes(app.backgroundBytes)}" else "",
                                color = EmmaColors.TextSecondary,
                                fontSize = 11.sp
                            )
                        }
                        Switch(
                            checked = !app.isBlocked,
                            onCheckedChange = { allowed -> onToggleBlockApp(app.packageName, !allowed) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = EmmaColors.Teal,
                                uncheckedThumbColor = Color.White,
                                uncheckedTrackColor = EmmaColors.Danger
                            )
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (config.mode == NetGuardMode.TAILSCALE_COEXIST || env.isGrapheneOs) {
                            TinyNetButton(
                                label = if (env.isGrapheneOs) "GrapheneOS Network Toggle" else "Restrict Background Data",
                                accent = EmmaColors.Amber
                            ) { onOpenAppInfo(app.packageName) }
                            TinyNetButton("Data Usage", EmmaColors.TextSecondary) {
                                onOpenOsNetworkControl(app.packageName)
                            }
                        } else if (app.isBlocked) {
                            Text(
                                text = "Blocked by Olvie ${config.mode.shortLabel}",
                                color = EmmaColors.Danger,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NetGuardDomainsTab(
    config: NetGuardConfig,
    onSetBlockTrackers: (Boolean) -> Unit,
    onAddBlockedDomain: (String) -> Unit,
    onRemoveBlockedDomain: (String) -> Unit,
    onAddAllowedDomain: (String) -> Unit,
    onRemoveAllowedDomain: (String) -> Unit
) {
    var blockDraft by remember { mutableStateOf("") }
    var allowDraft by remember { mutableStateOf("") }

    LazyColumn(
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = EmmaColors.Surface,
                border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text("Built-In Tracker & Telemetry Blocklist", color = EmmaColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Text(
                            text = "Blocks 100+ analytics, ad-tech, session-replay & fingerprinting domains (GA, Meta, TikTok, FingerprintJS, Hotjar, Clarity, AppsFlyer, Adjust, etc.).",
                            color = EmmaColors.TextSecondary,
                            fontSize = 11.5.sp
                        )
                    }
                    Switch(
                        checked = config.blockTrackers,
                        onCheckedChange = onSetBlockTrackers,
                        colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = EmmaColors.Teal)
                    )
                }
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = EmmaColors.Surface,
                border = BorderStroke(1.dp, EmmaColors.Danger.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("CUSTOM BLOCKED DOMAINS (${config.blockedDomains.size})", color = EmmaColors.Danger, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = blockDraft,
                            onValueChange = { blockDraft = it },
                            singleLine = true,
                            placeholder = { Text("Block domain (e.g. graph.facebook.com)", fontSize = 12.sp) },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = EmmaColors.Danger,
                                unfocusedBorderColor = EmmaColors.Border,
                                focusedTextColor = EmmaColors.TextPrimary,
                                unfocusedTextColor = EmmaColors.TextPrimary
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                if (blockDraft.isNotBlank()) {
                                    onAddBlockedDomain(blockDraft)
                                    blockDraft = ""
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Danger, contentColor = Color.White),
                            shape = RoundedCornerShape(12.dp)
                        ) { Icon(Icons.Rounded.Add, "Block", modifier = Modifier.size(16.dp)) }
                    }
                    if (config.blockedDomains.isNotEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            config.blockedDomains.forEach { d ->
                                DomainRuleChip(d, EmmaColors.Danger) { onRemoveBlockedDomain(d) }
                            }
                        }
                    }
                }
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = EmmaColors.Surface,
                border = BorderStroke(1.dp, EmmaColors.Teal.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("ALLOWED OVERRIDE DOMAINS (${config.allowedDomains.size})", color = EmmaColors.Teal, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = allowDraft,
                            onValueChange = { allowDraft = it },
                            singleLine = true,
                            placeholder = { Text("Always allow domain…", fontSize = 12.sp) },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = EmmaColors.Teal,
                                unfocusedBorderColor = EmmaColors.Border,
                                focusedTextColor = EmmaColors.TextPrimary,
                                unfocusedTextColor = EmmaColors.TextPrimary
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                if (allowDraft.isNotBlank()) {
                                    onAddAllowedDomain(allowDraft)
                                    allowDraft = ""
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Teal, contentColor = EmmaColors.OnAccent),
                            shape = RoundedCornerShape(12.dp)
                        ) { Icon(Icons.Rounded.Add, "Allow", modifier = Modifier.size(16.dp)) }
                    }
                    if (config.allowedDomains.isNotEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            config.allowedDomains.forEach { d ->
                                DomainRuleChip(d, EmmaColors.Teal) { onRemoveAllowedDomain(d) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun NetGuardTailscaleAndModesTab(
    env: TailscaleEnvironmentStatus,
    config: NetGuardConfig,
    onSelectMode: (NetGuardMode) -> Unit,
    onSelectUpstreamDns: (String) -> Unit,
    onApplyPrivateDns: (String) -> Unit,
    onOpenTailscale: () -> Unit,
    onOpenPrivateDnsSettings: () -> Unit,
    onStopOlvieVpn: () -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Tailscale Status Card
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (env.externalVpnLikelyTailscale) EmmaColors.Teal.copy(alpha = 0.14f) else EmmaColors.Surface,
                border = BorderStroke(1.dp, if (env.externalVpnLikelyTailscale) EmmaColors.Teal else EmmaColors.Border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.VpnKey, null, tint = if (env.externalVpnLikelyTailscale) EmmaColors.Teal else EmmaColors.Amber)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = when {
                                    env.externalVpnLikelyTailscale && env.tailscaleInstalled -> "Tailscale / External VPN Active ✓"
                                    env.olvieVpnRunning -> "Olvie Local VPN Running (${env.olvieVpnMode?.shortLabel})"
                                    env.tailscaleInstalled -> "Tailscale Installed (Idle)"
                                    else -> "No External VPN Detected"
                                },
                                color = EmmaColors.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Private DNS: ${env.privateDnsHost.ifBlank { env.privateDnsMode }}",
                                color = EmmaColors.TextSecondary,
                                fontSize = 11.5.sp
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = onOpenTailscale,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, EmmaColors.Teal.copy(alpha = 0.5f)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, tint = EmmaColors.Teal, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(if (env.tailscaleInstalled) "Open Tailscale" else "VPN Settings", color = EmmaColors.Teal, fontSize = 12.sp)
                        }
                        if (env.olvieVpnRunning) {
                            Button(
                                onClick = onStopOlvieVpn,
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Danger, contentColor = Color.White),
                                modifier = Modifier.weight(1f)
                            ) { Text("Stop Olvie VPN", fontWeight = FontWeight.Bold, fontSize = 12.sp) }
                        }
                    }
                }
            }
        }

        // Firewall Operating Mode Selector
        item {
            Text("FIREWALL MODE", color = EmmaColors.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
        items(NetGuardMode.entries) { mode ->
            val sel = config.mode == mode
            Surface(
                onClick = { onSelectMode(mode) },
                shape = RoundedCornerShape(16.dp),
                color = if (sel) EmmaColors.Orange.copy(alpha = 0.14f) else EmmaColors.Surface,
                border = BorderStroke(if (sel) 1.5.dp else 1.dp, if (sel) EmmaColors.Orange else EmmaColors.BorderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(
                        imageVector = when (mode) {
                            NetGuardMode.TAILSCALE_COEXIST -> Icons.Rounded.Shield
                            NetGuardMode.DNS_WATCH_BLOCK -> Icons.Rounded.Dns
                            NetGuardMode.STRICT_BLACKHOLE -> Icons.Rounded.Block
                        },
                        contentDescription = null,
                        tint = if (sel) EmmaColors.Amber else EmmaColors.TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(mode.label, color = EmmaColors.TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(3.dp))
                        Text(mode.summary, color = EmmaColors.TextSecondary, fontSize = 11.5.sp, lineHeight = 16.sp)
                    }
                    if (sel) {
                        Icon(Icons.Rounded.CheckCircle, "Selected", tint = EmmaColors.Orange, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        // Private DNS Filtering (Works Simultaneously With Tailscale!)
        item {
            Text(
                text = "SYSTEM PRIVATE DNS FILTERING (WORKS WITH TAILSCALE)",
                color = EmmaColors.TextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        items(NetGuardPolicy.PRIVATE_DNS_PRESETS) { preset ->
            val active = env.privateDnsHost.equals(preset.host, ignoreCase = true)
            Surface(
                onClick = { onApplyPrivateDns(preset.host) },
                shape = RoundedCornerShape(14.dp),
                color = EmmaColors.Surface,
                border = BorderStroke(1.dp, if (active) EmmaColors.Teal else EmmaColors.BorderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Security, null, tint = if (active) EmmaColors.Teal else EmmaColors.TextSecondary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(preset.name, color = EmmaColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(preset.host, color = EmmaColors.Teal, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                        Text(preset.description, color = EmmaColors.TextSecondary, fontSize = 11.sp)
                    }
                }
            }
        }
        item {
            OutlinedButton(
                onClick = onOpenPrivateDnsSettings,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, EmmaColors.Border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Open Android Private DNS Settings", color = EmmaColors.TextPrimary, fontSize = 12.5.sp)
            }
        }

        // Upstream DNS for Local DNS Firewall mode
        if (config.mode == NetGuardMode.DNS_WATCH_BLOCK) {
            item {
                Text("LOCAL DNS FIREWALL UPSTREAM RESOLVER", color = EmmaColors.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    NetGuardPolicy.UPSTREAM_DNS_PRESETS.forEach { (ip, label) ->
                        val sel = config.upstreamDns == ip
                        Surface(
                            onClick = { onSelectUpstreamDns(ip) },
                            shape = RoundedCornerShape(12.dp),
                            color = if (sel) EmmaColors.Teal.copy(alpha = 0.16f) else EmmaColors.Surface,
                            border = BorderStroke(1.dp, if (sel) EmmaColors.Teal else EmmaColors.BorderSubtle),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = label,
                                color = if (sel) EmmaColors.Teal else EmmaColors.TextPrimary,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NetFilterChip(label: String, selected: Boolean, accent: Color, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = if (selected) accent.copy(alpha = 0.18f) else EmmaColors.Surface,
        border = BorderStroke(1.dp, if (selected) accent else EmmaColors.BorderSubtle)
    ) {
        Text(
            text = label,
            color = if (selected) accent else EmmaColors.TextSecondary,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun TinyNetButton(label: String, accent: Color, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = accent.copy(alpha = 0.15f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f))
    ) {
        Text(
            text = label,
            color = accent,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun DomainRuleChip(domain: String, accent: Color, onRemove: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = accent.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 3.dp, bottom = 3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(domain, color = EmmaColors.TextPrimary, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace)
            IconButton(onClick = onRemove, modifier = Modifier.size(20.dp)) {
                Icon(Icons.Rounded.Close, "Remove", tint = accent, modifier = Modifier.size(13.dp))
            }
        }
    }
}

private fun formatNetTime(tsMs: Long): String =
    runCatching { SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(tsMs)) }.getOrDefault("")
