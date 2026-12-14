package com.wannlabs.emma.browser

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wannlabs.emma.ui.theme.EmmaColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class DevToolsSection(val label: String) {
    CONSOLE("Console"),
    NETWORK("Network"),
    AUDIT("Fingerprint & Storage")
}

private enum class ConsoleLevelFilter(val label: String) {
    ALL("All"),
    ERRORS("Errors"),
    WARNINGS("Warns"),
    LOGS("Logs")
}

/**
 * Live in-browser Web Console & DevTools drawer:
 * - Console tab: live console.log/info/warn/error + window.onerror + interactive JS REPL + quick snippets
 * - Network tab: live blocked tracker & allowed request monitor
 * - Audit tab: real-time in-page Fingerprint & Storage verification report
 */
@Composable
fun BrowserConsoleDrawer(
    logs: List<ConsoleLogEntry>,
    networkLogs: List<NetworkLogEntry>,
    auditReport: FingerprintAuditReport?,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onEvalExpression: (String) -> Unit,
    onClearConsole: () -> Unit,
    onClearNetwork: () -> Unit,
    onRefreshAudit: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    var section by remember { mutableStateOf(DevToolsSection.CONSOLE) }
    var filter by remember { mutableStateOf(ConsoleLevelFilter.ALL) }
    var searchQuery by remember { mutableStateOf("") }
    var replInput by remember { mutableStateOf("") }
    var showBlockedOnly by remember { mutableStateOf(false) }

    val errorCount = logs.count { it.level == ConsoleLogLevel.ERROR }
    val blockedCount = networkLogs.count { it.blocked }

    val filteredLogs = remember(logs, filter, searchQuery) {
        val q = searchQuery.trim().lowercase()
        logs.filter { entry ->
            val levelOk = when (filter) {
                ConsoleLevelFilter.ALL -> true
                ConsoleLevelFilter.ERRORS -> entry.level == ConsoleLogLevel.ERROR
                ConsoleLevelFilter.WARNINGS -> entry.level == ConsoleLogLevel.WARN
                ConsoleLevelFilter.LOGS -> entry.level == ConsoleLogLevel.LOG ||
                    entry.level == ConsoleLogLevel.INFO ||
                    entry.level == ConsoleLogLevel.CMD ||
                    entry.level == ConsoleLogLevel.RESULT
            }
            val queryOk = q.isEmpty() ||
                entry.message.lowercase().contains(q) ||
                entry.source.lowercase().contains(q)
            levelOk && queryOk
        }
    }

    val filteredNet = remember(networkLogs, showBlockedOnly) {
        if (showBlockedOnly) networkLogs.filter { it.blocked } else networkLogs
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = Color(0xFF0B0C10),
        border = BorderStroke(1.dp, EmmaColors.Border)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // DevTools Top Header Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF14161D))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                DevToolsSection.entries.forEach { s ->
                    val sel = section == s
                    val label = when (s) {
                        DevToolsSection.CONSOLE -> if (errorCount > 0) "Console ($errorCount!)" else "Console"
                        DevToolsSection.NETWORK -> if (blockedCount > 0) "Net ($blockedCount blk)" else "Network"
                        DevToolsSection.AUDIT -> "Fingerprint"
                    }
                    Surface(
                        onClick = {
                            section = s
                            if (s == DevToolsSection.AUDIT) onRefreshAudit()
                        },
                        shape = RoundedCornerShape(8.dp),
                        color = if (sel) EmmaColors.Orange.copy(alpha = 0.22f) else Color.Transparent
                    ) {
                        Text(
                            text = label,
                            color = if (sel) EmmaColors.Amber else EmmaColors.TextSecondary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                if (section == DevToolsSection.CONSOLE) {
                    IconButton(
                        onClick = {
                            val text = filteredLogs.joinToString("\n") { "[${it.level.badge}] ${it.message}" }
                            clipboard.setText(AnnotatedString(text))
                        },
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(Icons.Rounded.ContentCopy, "Copy logs", tint = EmmaColors.TextSecondary, modifier = Modifier.size(16.dp))
                    }
                    IconButton(onClick = onClearConsole, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Rounded.DeleteSweep, "Clear console", tint = EmmaColors.TextSecondary, modifier = Modifier.size(17.dp))
                    }
                } else if (section == DevToolsSection.NETWORK) {
                    IconButton(onClick = onClearNetwork, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Rounded.DeleteSweep, "Clear network", tint = EmmaColors.TextSecondary, modifier = Modifier.size(17.dp))
                    }
                } else {
                    IconButton(onClick = onRefreshAudit, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Rounded.Refresh, "Refresh audit", tint = EmmaColors.Teal, modifier = Modifier.size(17.dp))
                    }
                }
                IconButton(onClick = onToggleExpanded, modifier = Modifier.size(30.dp)) {
                    Icon(
                        if (expanded) Icons.Rounded.CloseFullscreen else Icons.Rounded.OpenInFull,
                        contentDescription = if (expanded) "Half screen" else "Expand console",
                        tint = EmmaColors.TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
                IconButton(onClick = onClose, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Rounded.Close, "Close console", tint = EmmaColors.TextPrimary, modifier = Modifier.size(17.dp))
                }
            }

            when (section) {
                DevToolsSection.CONSOLE -> {
                    // Filter chips + Quick Inspect Snippets
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ConsoleLevelFilter.entries.forEach { f ->
                            val sel = filter == f
                            Surface(
                                onClick = { filter = f },
                                shape = RoundedCornerShape(999.dp),
                                color = if (sel) EmmaColors.Teal.copy(alpha = 0.2f) else Color(0xFF1A1C24),
                                border = BorderStroke(1.dp, if (sel) EmmaColors.Teal else Color(0xFF2B2E3A))
                            ) {
                                Text(
                                    text = f.label,
                                    color = if (sel) EmmaColors.Teal else EmmaColors.TextSecondary,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                        QuickEvalChip("UA & Platform") {
                            onEvalExpression("({ ua: navigator.userAgent, platform: navigator.platform, mobile: navigator.userAgentData?.mobile, touch: navigator.maxTouchPoints, dpr: devicePixelRatio })")
                        }
                        QuickEvalChip("Cookies") { onEvalExpression("document.cookie || '(none)'") }
                        QuickEvalChip("Storage") { onEvalExpression("Object.keys(localStorage)") }
                        QuickEvalChip("Links") { onEvalExpression("document.querySelectorAll('a').length + ' links'") }
                    }

                    HorizontalDivider(color = Color(0xFF20222C))

                    // Log output list
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (filteredLogs.isEmpty()) {
                            item {
                                Text(
                                    text = "Web Console ready — console.log, warnings, uncaught errors, and JS expressions evaluated below will appear here.",
                                    color = EmmaColors.TextSecondary,
                                    fontSize = 11.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier.padding(8.dp)
                                )
                            }
                        } else {
                            items(filteredLogs, key = { it.id }) { entry ->
                                val lvlColor = when (entry.level) {
                                    ConsoleLogLevel.ERROR -> Color(0xFFF87171)
                                    ConsoleLogLevel.WARN -> Color(0xFFFBBF24)
                                    ConsoleLogLevel.INFO -> Color(0xFF38BDF8)
                                    ConsoleLogLevel.CMD -> EmmaColors.Amber
                                    ConsoleLogLevel.RESULT -> EmmaColors.Teal
                                    ConsoleLogLevel.LOG -> EmmaColors.TextPrimary
                                }
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(
                                            when (entry.level) {
                                                ConsoleLogLevel.ERROR -> Color(0x26EF4444)
                                                ConsoleLogLevel.WARN -> Color(0x1FFBBF24)
                                                else -> Color.Transparent
                                            },
                                            RoundedCornerShape(6.dp)
                                        )
                                        .padding(horizontal = 6.dp, vertical = 4.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(
                                            text = entry.level.badge,
                                            color = lvlColor,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = FontFamily.Monospace
                                        )
                                        Text(
                                            text = entry.message,
                                            color = lvlColor,
                                            fontSize = 11.5.sp,
                                            lineHeight = 15.sp,
                                            fontFamily = FontFamily.Monospace,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    if (entry.source.isNotBlank() || entry.lineNumber > 0) {
                                        Text(
                                            text = "${formatConsoleTime(entry.timestampMs)} · ${entry.source}" +
                                                if (entry.lineNumber > 0) ":${entry.lineNumber}" else "",
                                            color = EmmaColors.TextSecondary.copy(alpha = 0.7f),
                                            fontSize = 9.5.sp,
                                            fontFamily = FontFamily.Monospace
                                        )
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = Color(0xFF20222C))

                    // Interactive JS REPL Input
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF14161D))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = ">",
                            color = EmmaColors.Orange,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                        Spacer(Modifier.width(8.dp))
                        BasicTextField(
                            value = replInput,
                            onValueChange = { replInput = it },
                            singleLine = true,
                            textStyle = TextStyle(
                                color = EmmaColors.TextPrimary,
                                fontSize = 12.5.sp,
                                fontFamily = FontFamily.Monospace
                            ),
                            cursorBrush = SolidColor(EmmaColors.Amber),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(
                                onSend = {
                                    if (replInput.isNotBlank()) {
                                        onEvalExpression(replInput)
                                        replInput = ""
                                    }
                                }
                            ),
                            decorationBox = { inner ->
                                if (replInput.isEmpty()) {
                                    Text(
                                        "Evaluate JS (e.g. navigator.userAgent)",
                                        color = EmmaColors.TextSecondary.copy(alpha = 0.6f),
                                        fontSize = 12.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                                inner()
                            },
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = {
                                if (replInput.isNotBlank()) {
                                    onEvalExpression(replInput)
                                    replInput = ""
                                }
                            },
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Send, "Run JS", tint = EmmaColors.Teal, modifier = Modifier.size(16.dp))
                        }
                    }
                }

                DevToolsSection.NETWORK -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            onClick = { showBlockedOnly = !showBlockedOnly },
                            shape = RoundedCornerShape(999.dp),
                            color = if (showBlockedOnly) EmmaColors.Teal.copy(alpha = 0.2f) else Color(0xFF1A1C24),
                            border = BorderStroke(1.dp, if (showBlockedOnly) EmmaColors.Teal else Color(0xFF2B2E3A))
                        ) {
                            Text(
                                text = if (showBlockedOnly) "Showing Blocked Only ($blockedCount)" else "Filter Blocked ($blockedCount)",
                                color = if (showBlockedOnly) EmmaColors.Teal else EmmaColors.TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                        Text(
                            text = "${networkLogs.size} total requests",
                            color = EmmaColors.TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                    HorizontalDivider(color = Color(0xFF20222C))
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (filteredNet.isEmpty()) {
                            item {
                                Text(
                                    text = "No requests logged yet. Navigate or reload the page to inspect network traffic & blocked trackers.",
                                    color = EmmaColors.TextSecondary,
                                    fontSize = 11.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier.padding(8.dp)
                                )
                            }
                        } else {
                            items(filteredNet, key = { it.id }) { req ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(
                                            if (req.blocked) Color(0x1F2DD4BF) else Color.Transparent,
                                            RoundedCornerShape(6.dp)
                                        )
                                        .padding(horizontal = 6.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = if (req.blocked) "BLOCK" else req.method,
                                        color = if (req.blocked) EmmaColors.Teal else EmmaColors.TextSecondary,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = req.host.ifBlank { req.url },
                                            color = if (req.blocked) EmmaColors.Teal else EmmaColors.TextPrimary,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            fontFamily = FontFamily.Monospace,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = req.url,
                                            color = EmmaColors.TextSecondary,
                                            fontSize = 10.sp,
                                            fontFamily = FontFamily.Monospace,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                DevToolsSection.AUDIT -> {
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentPadding = PaddingValues(10.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        if (auditReport == null) {
                            item {
                                Text(
                                    text = "Tap refresh to inspect the live fingerprint surface exposed to this webpage.",
                                    color = EmmaColors.TextSecondary,
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        } else {
                            item {
                                Text(
                                    text = "LIVE IN-PAGE FINGERPRINT SURFACE (WHAT THIS SITE SEES)",
                                    color = EmmaColors.Teal,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                            val rows = listOf(
                                "User-Agent" to auditReport.userAgent,
                                "X-Requested-With" to "Stripped by WebKit",
                                "Platform" to auditReport.platform.ifBlank { "(hidden)" },
                                "UA-CH Platform / Mobile" to "${auditReport.uaDataPlatform} / mobile=${auditReport.uaDataMobile}",
                                "CPU / RAM / Touch" to "${auditReport.hardwareConcurrency} cores · ${auditReport.deviceMemory}GB · touch=${auditReport.maxTouchPoints}",
                                "Screen / DPR" to "${auditReport.screenSummary} · dpr=${auditReport.dpr}",
                                "WebGL GPU" to "${auditReport.webglVendor} · ${auditReport.webglRenderer}",
                                "Timezone / Lang" to "${auditReport.timezone} · ${auditReport.languages}",
                                "DNT / GPC" to "DNT=${auditReport.dnt} · GPC=${auditReport.gpc}",
                                "Battery / Net / Sensors" to "battery=${auditReport.hasBatteryApi} · net=${auditReport.hasConnectionApi} · sensors=${auditReport.hasSensors}",
                                "TTS Voices" to "${auditReport.voicesCount} exposed",
                                "Cookies / LS / SS" to "${auditReport.cookiesCount} cookies · ${auditReport.localStorageKeys} LS · ${auditReport.sessionStorageKeys} SS",
                                "Session Shield Seed" to auditReport.shieldSeed
                            )
                            items(rows) { (k, v) ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(Color(0xFF14161D), RoundedCornerShape(6.dp))
                                        .padding(horizontal = 8.dp, vertical = 5.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = k,
                                        color = EmmaColors.Amber,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace,
                                        modifier = Modifier.width(126.dp)
                                    )
                                    Text(
                                        text = v,
                                        color = EmmaColors.TextPrimary,
                                        fontSize = 10.5.sp,
                                        fontFamily = FontFamily.Monospace,
                                        modifier = Modifier.weight(1f)
                                    )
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
private fun QuickEvalChip(label: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = Color(0xFF1E1A16),
        border = BorderStroke(1.dp, EmmaColors.Orange.copy(alpha = 0.45f))
    ) {
        Text(
            text = label,
            color = EmmaColors.Amber,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

private fun formatConsoleTime(tsMs: Long): String =
    runCatching { SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(tsMs)) }.getOrDefault("")
