package com.wannlabs.emma.browser

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.BorderColor
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.FindInPage
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.wannlabs.emma.core.SecureBrowserPolicy
import com.wannlabs.emma.core.WebSearchEngine
import com.wannlabs.emma.ui.theme.EmmaColors
import java.net.URI
import kotlin.math.roundToInt

/**
 * Browser Overflow Menu Dialog with 1-tap Desktop View, Zoom stepper, Reading Mode,
 * Highlighter, Web Console, Find in Page, History, Bookmarks, Highlights, Ghost Tab, and Settings.
 */
@Composable
fun BrowserMenuDialog(
    hasActivePage: Boolean,
    desktopMode: Boolean,
    zoomPercent: Int,
    readerActive: Boolean,
    highlightMode: Boolean,
    consoleOpen: Boolean,
    bookmarked: Boolean,
    onToggleDesktopMode: () -> Unit,
    onChangeZoom: (Int) -> Unit,
    onToggleZoomBar: () -> Unit,
    onToggleReaderMode: () -> Unit,
    onToggleHighlightMode: () -> Unit,
    onToggleConsole: () -> Unit,
    onOpenFindInPage: () -> Unit,
    onToggleBookmark: () -> Unit,
    onNewTab: () -> Unit,
    onNewGhostTab: () -> Unit,
    onOpenVault: (VaultTab) -> Unit,
    onShareCleanUrl: () -> Unit,
    onCopyCleanUrl: () -> Unit,
    onOpenExternalBrowser: () -> Unit,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = EmmaColors.Surface,
            border = BorderStroke(1.dp, EmmaColors.Border),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 24.dp)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Header
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Olvie Browser Menu",
                        color = EmmaColors.TextPrimary,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Rounded.Close, "Close", tint = EmmaColors.TextSecondary, modifier = Modifier.size(18.dp))
                    }
                }

                // Inline Zoom Stepper
                if (hasActivePage) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = EmmaColors.Background,
                        border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Rounded.ZoomIn, null, tint = EmmaColors.Amber, modifier = Modifier.size(18.dp))
                            Text("Zoom", color = EmmaColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            MenuMiniButton("−") { onChangeZoom((zoomPercent - 10).coerceAtLeast(50)) }
                            Surface(
                                onClick = { onChangeZoom(100) },
                                shape = RoundedCornerShape(8.dp),
                                color = EmmaColors.SurfaceElevated
                            ) {
                                Text(
                                    text = "$zoomPercent%",
                                    color = EmmaColors.Amber,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                            MenuMiniButton("+") { onChangeZoom((zoomPercent + 10).coerceAtMost(250)) }
                            MenuMiniButton("Bar") {
                                onDismiss()
                                onToggleZoomBar()
                            }
                        }
                    }
                }

                // Primary Tool Tiles (2 rows x 3 cols)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MenuToolTile(
                        icon = Icons.Rounded.DesktopWindows,
                        label = if (desktopMode) "Desktop ON" else "Desktop View",
                        active = desktopMode,
                        enabled = hasActivePage,
                        onClick = { onDismiss(); onToggleDesktopMode() },
                        modifier = Modifier.weight(1f)
                    )
                    MenuToolTile(
                        icon = Icons.AutoMirrored.Rounded.MenuBook,
                        label = if (readerActive) "Exit Reader" else "Reading Mode",
                        active = readerActive,
                        enabled = hasActivePage,
                        onClick = { onDismiss(); onToggleReaderMode() },
                        modifier = Modifier.weight(1f)
                    )
                    MenuToolTile(
                        icon = Icons.Rounded.BorderColor,
                        label = if (highlightMode) "Highlight ON" else "Highlight",
                        active = highlightMode,
                        enabled = hasActivePage,
                        onClick = { onDismiss(); onToggleHighlightMode() },
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MenuToolTile(
                        icon = Icons.Rounded.Terminal,
                        label = if (consoleOpen) "Console ON" else "Web Console",
                        active = consoleOpen,
                        enabled = hasActivePage,
                        onClick = { onDismiss(); onToggleConsole() },
                        modifier = Modifier.weight(1f)
                    )
                    MenuToolTile(
                        icon = Icons.Rounded.FindInPage,
                        label = "Find in Page",
                        active = false,
                        enabled = hasActivePage,
                        onClick = { onDismiss(); onOpenFindInPage() },
                        modifier = Modifier.weight(1f)
                    )
                    MenuToolTile(
                        icon = if (bookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                        label = if (bookmarked) "Bookmarked" else "Bookmark",
                        active = bookmarked,
                        enabled = hasActivePage,
                        onClick = { onDismiss(); onToggleBookmark() },
                        modifier = Modifier.weight(1f)
                    )
                }

                HorizontalDivider(color = EmmaColors.BorderSubtle)

                // Tabs & Vault Shortcuts
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MenuToolTile(
                        icon = Icons.Rounded.Add,
                        label = "New Tab",
                        active = false,
                        enabled = true,
                        onClick = { onDismiss(); onNewTab() },
                        modifier = Modifier.weight(1f)
                    )
                    MenuToolTile(
                        icon = Icons.Rounded.VisibilityOff,
                        label = "Ghost Tab",
                        active = false,
                        enabled = true,
                        tint = Color(0xFFA78BFA),
                        onClick = { onDismiss(); onNewGhostTab() },
                        modifier = Modifier.weight(1f)
                    )
                    MenuToolTile(
                        icon = Icons.Rounded.History,
                        label = "History",
                        active = false,
                        enabled = true,
                        onClick = { onDismiss(); onOpenVault(VaultTab.HISTORY) },
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MenuToolTile(
                        icon = Icons.Rounded.Bookmark,
                        label = "Bookmarks",
                        active = false,
                        enabled = true,
                        onClick = { onDismiss(); onOpenVault(VaultTab.BOOKMARKS) },
                        modifier = Modifier.weight(1f)
                    )
                    MenuToolTile(
                        icon = Icons.Rounded.BorderColor,
                        label = "Highlights",
                        active = false,
                        enabled = true,
                        onClick = { onDismiss(); onOpenVault(VaultTab.HIGHLIGHTS) },
                        modifier = Modifier.weight(1f)
                    )
                    MenuToolTile(
                        icon = Icons.Rounded.Settings,
                        label = "Settings",
                        active = false,
                        enabled = true,
                        tint = EmmaColors.Orange,
                        onClick = { onDismiss(); onOpenSettings() },
                        modifier = Modifier.weight(1f)
                    )
                }

                if (hasActivePage) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { onDismiss(); onCopyCleanUrl() },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(vertical = 8.dp)
                        ) {
                            Icon(Icons.Rounded.ContentCopy, null, tint = EmmaColors.TextSecondary, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Copy Link", color = EmmaColors.TextPrimary, fontSize = 11.5.sp)
                        }
                        OutlinedButton(
                            onClick = { onDismiss(); onShareCleanUrl() },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(vertical = 8.dp)
                        ) {
                            Icon(Icons.Rounded.Share, null, tint = EmmaColors.TextSecondary, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Share", color = EmmaColors.TextPrimary, fontSize = 11.5.sp)
                        }
                        OutlinedButton(
                            onClick = { onDismiss(); onOpenExternalBrowser() },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(vertical = 8.dp)
                        ) {
                            Icon(Icons.Rounded.OpenInBrowser, null, tint = EmmaColors.TextSecondary, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("External", color = EmmaColors.TextPrimary, fontSize = 11.5.sp)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Live Per-Site Privacy & Anti-Fingerprinting Shield Inspector Dialog.
 */
@Composable
fun BrowserShieldSheet(
    currentUrl: String,
    isTrusted: Boolean,
    shieldPausedForTab: Boolean,
    settings: BrowserSettingsConfig,
    blockedTrackers: Int,
    blockedHosts: List<String>,
    onTogglePauseTabShield: () -> Unit,
    onSelectProfile: (FingerprintProfile) -> Unit,
    onToggleTrustHost: (host: String, currentlyTrusted: Boolean) -> Unit,
    onRotateIdentity: () -> Unit,
    onBurnSiteData: () -> Unit,
    onOpenFingerprintAudit: () -> Unit,
    onDismiss: () -> Unit
) {
    val host = remember(currentUrl) {
        runCatching { URI(currentUrl).host?.lowercase().orEmpty() }.getOrDefault("")
    }
    val isBuiltInTrusted = host.isNotEmpty() && SecureBrowserPolicy.isTrustedFirstPartyUrl(currentUrl, emptyList())
    val shieldActive = !isTrusted && settings.shieldEnabled && !shieldPausedForTab

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = EmmaColors.Surface,
            border = BorderStroke(1.dp, if (shieldActive) EmmaColors.Teal.copy(alpha = 0.55f) else EmmaColors.Border),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 24.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (isTrusted) Icons.Rounded.VerifiedUser else Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = if (isTrusted) EmmaColors.Amber else if (shieldActive) EmmaColors.Teal else EmmaColors.TextSecondary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when {
                                isTrusted -> "Trusted First-Party Domain"
                                shieldActive -> "Anti-Fingerprint Shield Active"
                                else -> "Shield Paused on This Tab"
                            },
                            color = EmmaColors.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = host.ifBlank { "Private Start Page" },
                            color = EmmaColors.TextSecondary,
                            fontSize = 11.5.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Rounded.Close, "Close", tint = EmmaColors.TextSecondary, modifier = Modifier.size(18.dp))
                    }
                }

                // Active protections summary
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = EmmaColors.Background,
                    border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "• Device type & browser masked (${settings.fingerprintProfile.shortLabel})\n" +
                                "• X-Requested-With & Play Media Integrity stripped\n" +
                                "• HTTP Sec-CH-UA Client Hints spoofed at network layer\n" +
                                "• Document-start Canvas, WebGL, Audio, Sensors, WebRTC & TZ shield\n" +
                                "• Trackers blocked this tab: $blockedTrackers",
                            color = EmmaColors.TextSecondary,
                            fontSize = 11.5.sp,
                            lineHeight = 16.5.sp
                        )
                        if (blockedHosts.isNotEmpty()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Blocked: ${blockedHosts.distinct().take(6).joinToString(", ")}",
                                color = EmmaColors.Teal,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Fingerprint Profile Switcher
                Text("IDENTITY MASK PROFILE", color = EmmaColors.TextSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FingerprintProfile.entries.forEach { profile ->
                        val sel = settings.fingerprintProfile == profile
                        Surface(
                            onClick = { onSelectProfile(profile) },
                            shape = RoundedCornerShape(12.dp),
                            color = if (sel) EmmaColors.Teal.copy(alpha = 0.2f) else EmmaColors.Background,
                            border = BorderStroke(1.dp, if (sel) EmmaColors.Teal else EmmaColors.BorderSubtle),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = profile.shortLabel,
                                color = if (sel) EmmaColors.Teal else EmmaColors.TextSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                        }
                    }
                }

                // Actions
                if (host.isNotBlank() && !isBuiltInTrusted) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { onTogglePauseTabShield(); onDismiss() },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, EmmaColors.Border),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = if (shieldPausedForTab) "Resume Shield" else "Pause on Tab",
                                color = EmmaColors.TextPrimary,
                                fontSize = 12.sp
                            )
                        }
                        OutlinedButton(
                            onClick = { onToggleTrustHost(host, isTrusted); onDismiss() },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, EmmaColors.Amber.copy(alpha = 0.5f)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = if (isTrusted) "Remove Trust" else "Trust Domain",
                                color = EmmaColors.Amber,
                                fontSize = 12.sp
                            )
                        }
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { onRotateIdentity(); onDismiss() },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Teal, contentColor = EmmaColors.OnAccent),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.RestartAlt, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("New Identity", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                    Button(
                        onClick = { onBurnSiteData(); onDismiss() },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Danger, contentColor = Color.White),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.LocalFireDepartment, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Burn Data", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }

                if (currentUrl.isNotBlank()) {
                    OutlinedButton(
                        onClick = { onDismiss(); onOpenFingerprintAudit() },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, EmmaColors.Teal.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Terminal, null, tint = EmmaColors.Teal, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Inspect Live Fingerprint in Web Console", color = EmmaColors.Teal, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

/**
 * Full Dedicated Browser Settings Screen overlay covering anti-fingerprinting, privacy,
 * display defaults (desktop mode, zoom, tab strip, reader), history, trusted domains, and default browser role.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BrowserSettingsSheet(
    settings: BrowserSettingsConfig,
    trustedDomains: List<String>,
    isDefaultBrowser: Boolean,
    onUpdateSettings: (BrowserSettingsConfig) -> Unit,
    onAddTrustedDomain: (String) -> Unit,
    onRemoveTrustedDomain: (String) -> Unit,
    onRequestDefaultBrowser: () -> Unit,
    onClearAllHistory: () -> Unit,
    onBurnAllSiteData: () -> Unit,
    onDismiss: () -> Unit
) {
    var domainDraft by remember { mutableStateOf("") }

    Surface(modifier = Modifier.fillMaxSize(), color = EmmaColors.Background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(EmmaColors.Surface)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Olvie Browser Settings",
                    color = EmmaColors.TextPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onDismiss, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Rounded.Close, "Done", tint = EmmaColors.TextPrimary, modifier = Modifier.size(20.dp))
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Default Browser Role Banner
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = EmmaColors.Surface,
                        border = BorderStroke(1.dp, if (isDefaultBrowser) EmmaColors.Teal.copy(alpha = 0.5f) else EmmaColors.Border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Rounded.Shield, null, tint = if (isDefaultBrowser) EmmaColors.Teal else EmmaColors.Orange, modifier = Modifier.size(22.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isDefaultBrowser) "Olvie is Your Default Browser" else "Set as Default Android Browser",
                                    color = EmmaColors.TextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Open links from any app with anti-fingerprinting enabled.",
                                    color = EmmaColors.TextSecondary,
                                    fontSize = 11.5.sp
                                )
                            }
                            Button(
                                onClick = onRequestDefaultBrowser,
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isDefaultBrowser) EmmaColors.SurfaceElevated else EmmaColors.Orange,
                                    contentColor = if (isDefaultBrowser) EmmaColors.Teal else EmmaColors.OnAccent
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(if (isDefaultBrowser) "Default ✓" else "Set", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                // Anti-Fingerprinting & Privacy Section
                item { SettingsSectionHeader("PRIVACY & ANTI-FINGERPRINTING") }
                item {
                    SettingsCard {
                        BrowserSettingToggle(
                            title = "Anti-Fingerprinting Privacy Shield",
                            subtitle = "Runs before page scripts on external sites; strips X-Requested-With & spoofs Client Hints.",
                            checked = settings.shieldEnabled,
                            onCheckedChange = { onUpdateSettings(settings.copy(shieldEnabled = it)) }
                        )
                        if (settings.shieldEnabled) {
                            Spacer(Modifier.height(10.dp))
                            Text("Identity Mask Profile", color = EmmaColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(6.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                FingerprintProfile.entries.forEach { profile ->
                                    val sel = settings.fingerprintProfile == profile
                                    Surface(
                                        onClick = { onUpdateSettings(settings.copy(fingerprintProfile = profile)) },
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (sel) EmmaColors.Teal.copy(alpha = 0.16f) else EmmaColors.Background,
                                        border = BorderStroke(1.dp, if (sel) EmmaColors.Teal else EmmaColors.BorderSubtle),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(modifier = Modifier.padding(10.dp)) {
                                            Text(profile.label, color = if (sel) EmmaColors.Teal else EmmaColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                            Text(profile.summary, color = EmmaColors.TextSecondary, fontSize = 11.5.sp, lineHeight = 15.sp)
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            BrowserSettingToggle(
                                title = "Mask Device, GPU, Canvas, Audio & Sensors",
                                subtitle = "Hides device type, phone model, screen/DPR, WebGL renderer, Canvas, Audio & motion sensors.",
                                checked = settings.antiFingerprinting,
                                onCheckedChange = { onUpdateSettings(settings.copy(antiFingerprinting = it)) }
                            )
                            Spacer(Modifier.height(8.dp))
                            BrowserSettingToggle(
                                title = "Block Trackers & Fingerprinting Scripts",
                                subtitle = "Blocks 100+ analytics, ad-tech, session replay & fingerprinting domains/paths.",
                                checked = settings.blockTrackers,
                                onCheckedChange = { onUpdateSettings(settings.copy(blockTrackers = it)) }
                            )
                            Spacer(Modifier.height(8.dp))
                            BrowserSettingToggle(
                                title = "Block WebRTC Local IP Leaks",
                                subtitle = "Forces relay-only ICE & filters host/local candidates (fully disabled in Minimal mode).",
                                checked = settings.blockWebRtcLeaks,
                                onCheckedChange = { onUpdateSettings(settings.copy(blockWebRtcLeaks = it)) }
                            )
                            Spacer(Modifier.height(8.dp))
                            BrowserSettingToggle(
                                title = "Spoof Timezone to UTC",
                                subtitle = "Prevents sites from fingerprinting your local timezone & locale.",
                                checked = settings.spoofTimezoneUtc,
                                onCheckedChange = { onUpdateSettings(settings.copy(spoofTimezoneUtc = it)) }
                            )
                            Spacer(Modifier.height(8.dp))
                            BrowserSettingToggle(
                                title = "Strip URL Tracking Parameters",
                                subtitle = "Removes utm_*, fbclid, gclid, msclkid, ttclid & tracking tokens from links.",
                                checked = settings.stripTrackingParams,
                                onCheckedChange = { onUpdateSettings(settings.copy(stripTrackingParams = it)) }
                            )
                            Spacer(Modifier.height(8.dp))
                            BrowserSettingToggle(
                                title = "Upgrade HTTP to HTTPS Automatically",
                                subtitle = "Upgrades insecure external links to HTTPS (keeps localhost/LAN untouched).",
                                checked = settings.httpsOnlyUpgrade,
                                onCheckedChange = { onUpdateSettings(settings.copy(httpsOnlyUpgrade = it)) }
                            )
                            Spacer(Modifier.height(8.dp))
                            BrowserSettingToggle(
                                title = "Block Third-Party Cookies",
                                subtitle = "Prevents cross-site cookie tracking on external websites.",
                                checked = settings.blockThirdPartyCookies,
                                onCheckedChange = { onUpdateSettings(settings.copy(blockThirdPartyCookies = it)) }
                            )
                            Spacer(Modifier.height(8.dp))
                            BrowserSettingToggle(
                                title = "Block JavaScript on Untrusted Sites",
                                subtitle = "Maximum lockdown mode — disables JS on external sites (may break interactive apps).",
                                checked = settings.blockJavaScriptOnUntrusted,
                                onCheckedChange = { onUpdateSettings(settings.copy(blockJavaScriptOnUntrusted = it)) }
                            )
                        }
                    }
                }

                // Search, Display & Reading Defaults
                item { SettingsSectionHeader("SEARCH, DISPLAY & READING") }
                item {
                    SettingsCard {
                        Text("Private Search Engine", color = EmmaColors.TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(6.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            WebSearchEngine.entries.forEach { engine ->
                                val sel = settings.searchEngine == engine
                                Surface(
                                    onClick = { onUpdateSettings(settings.copy(searchEngine = engine)) },
                                    shape = RoundedCornerShape(999.dp),
                                    color = if (sel) EmmaColors.Orange.copy(alpha = 0.2f) else EmmaColors.Background,
                                    border = BorderStroke(1.dp, if (sel) EmmaColors.Orange else EmmaColors.BorderSubtle)
                                ) {
                                    Text(
                                        text = engine.label,
                                        color = if (sel) EmmaColors.Amber else EmmaColors.TextSecondary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(12.dp))
                        BrowserSettingToggle(
                            title = "Default to Desktop View",
                            subtitle = "Request wide 1280px desktop layout on new tabs automatically.",
                            checked = settings.defaultDesktopMode,
                            onCheckedChange = { onUpdateSettings(settings.copy(defaultDesktopMode = it)) }
                        )
                        Spacer(Modifier.height(8.dp))
                        BrowserSettingToggle(
                            title = "Show Top Tab Strip",
                            subtitle = "Display quick-switch tab pills above the address bar.",
                            checked = settings.showTabStrip,
                            onCheckedChange = { onUpdateSettings(settings.copy(showTabStrip = it)) }
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Default Page Zoom", color = EmmaColors.TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                            Text("${settings.defaultZoomPercent}%", color = EmmaColors.Amber, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                        Slider(
                            value = settings.defaultZoomPercent.toFloat(),
                            onValueChange = {
                                val snapped = (it / 10f).roundToInt() * 10
                                onUpdateSettings(settings.copy(defaultZoomPercent = snapped.coerceIn(50, 200)))
                            },
                            valueRange = 50f..200f,
                            steps = 14,
                            colors = SliderDefaults.colors(thumbColor = EmmaColors.Orange, activeTrackColor = EmmaColors.Orange)
                        )
                    }
                }

                // History & Session Privacy
                item { SettingsSectionHeader("HISTORY & TABS") }
                item {
                    SettingsCard {
                        BrowserSettingToggle(
                            title = "Save Local Encrypted History",
                            subtitle = "Stored locally with AES-256 Keystore encryption for regular tabs. Ghost tabs never save.",
                            checked = settings.saveHistory,
                            onCheckedChange = { onUpdateSettings(settings.copy(saveHistory = it)) }
                        )
                        Spacer(Modifier.height(8.dp))
                        BrowserSettingToggle(
                            title = "Restore Regular Tabs on Reopen",
                            subtitle = "Keep open non-Ghost tabs across app restarts.",
                            checked = settings.persistTabs,
                            onCheckedChange = { onUpdateSettings(settings.copy(persistTabs = it)) }
                        )
                        Spacer(Modifier.height(8.dp))
                        BrowserSettingToggle(
                            title = "Auto-Burn Cookies & Cache on Exit",
                            subtitle = "Automatically wipe private browser cookies & site storage when leaving Olvie Browser.",
                            checked = settings.clearCookiesOnExit,
                            onCheckedChange = { onUpdateSettings(settings.copy(clearCookiesOnExit = it)) }
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = onClearAllHistory,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, EmmaColors.Border),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Clear History", color = EmmaColors.TextPrimary, fontSize = 12.sp)
                            }
                            Button(
                                onClick = onBurnAllSiteData,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Danger, contentColor = Color.White),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Burn Site Data", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                    }
                }

                // Trusted Domains
                item { SettingsSectionHeader("TRUSTED DOMAINS (BYPASS SHIELD)") }
                item {
                    SettingsCard {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            SecureBrowserPolicy.DEFAULT_TRUSTED_DOMAINS
                                .filter { it != "127.0.0.1" }
                                .forEach { domain ->
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = EmmaColors.Teal.copy(alpha = 0.14f),
                                        border = BorderStroke(1.dp, EmmaColors.Teal.copy(alpha = 0.35f))
                                    ) {
                                        Text(
                                            text = domain,
                                            color = EmmaColors.Teal,
                                            fontSize = 11.5.sp,
                                            fontFamily = FontFamily.Monospace,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                        )
                                    }
                                }
                            trustedDomains.forEach { domain ->
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = EmmaColors.SurfaceElevated,
                                    border = BorderStroke(1.dp, EmmaColors.Border)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(domain, color = EmmaColors.TextPrimary, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace)
                                        IconButton(onClick = { onRemoveTrustedDomain(domain) }, modifier = Modifier.size(22.dp)) {
                                            Icon(Icons.Rounded.Close, "Remove", tint = EmmaColors.TextSecondary, modifier = Modifier.size(13.dp))
                                        }
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = domainDraft,
                                onValueChange = { domainDraft = it },
                                singleLine = true,
                                placeholder = { Text("Add domain (e.g. bank.com)", fontSize = 12.sp) },
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = EmmaColors.Orange,
                                    unfocusedBorderColor = EmmaColors.Border,
                                    focusedTextColor = EmmaColors.TextPrimary,
                                    unfocusedTextColor = EmmaColors.TextPrimary
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = {
                                    if (domainDraft.isNotBlank()) {
                                        onAddTrustedDomain(domainDraft)
                                        domainDraft = ""
                                    }
                                },
                                enabled = domainDraft.isNotBlank(),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Orange, contentColor = EmmaColors.OnAccent)
                            ) {
                                Icon(Icons.Rounded.Add, "Add", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionHeader(title: String) {
    Text(
        text = title,
        color = EmmaColors.TextSecondary,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = 4.dp, start = 2.dp)
    )
}

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = EmmaColors.Surface,
        border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            content()
        }
    }
}

@Composable
private fun BrowserSettingToggle(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, color = EmmaColors.TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = EmmaColors.TextSecondary, fontSize = 11.5.sp, lineHeight = 15.5.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = EmmaColors.Teal)
        )
    }
}

@Composable
private fun MenuToolTile(
    icon: ImageVector,
    label: String,
    active: Boolean,
    enabled: Boolean,
    tint: Color = if (active) EmmaColors.Teal else EmmaColors.TextPrimary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        color = if (active) EmmaColors.Teal.copy(alpha = 0.16f) else EmmaColors.Background,
        border = BorderStroke(1.dp, if (active) EmmaColors.Teal else EmmaColors.BorderSubtle),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                icon,
                contentDescription = label,
                tint = if (enabled) tint else EmmaColors.TextSecondary.copy(alpha = 0.35f),
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = label,
                color = if (enabled) {
                    if (active) EmmaColors.Teal else EmmaColors.TextPrimary
                } else {
                    EmmaColors.TextSecondary.copy(alpha = 0.4f)
                },
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun MenuMiniButton(label: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = EmmaColors.SurfaceElevated,
        border = BorderStroke(1.dp, EmmaColors.BorderSubtle)
    ) {
        Text(
            text = label,
            color = EmmaColors.TextPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}
