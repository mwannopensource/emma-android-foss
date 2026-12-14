package com.wannlabs.emma.ui.components

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Message
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Dock
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.NightlightRound
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wannlabs.emma.background.EmmaBackgroundService
import com.wannlabs.emma.camera.EmmaCameraActivity
import com.wannlabs.emma.core.CallScreeningMode
import com.wannlabs.emma.core.DefaultRoleHelper
import com.wannlabs.emma.core.DefaultSuiteActivator
import com.wannlabs.emma.core.EmmaApp
import com.wannlabs.emma.core.EmmaSearchMode
import com.wannlabs.emma.core.RestrictedCapability
import com.wannlabs.emma.core.RestrictedSettingsHelper
import com.wannlabs.emma.core.WebSearchEngine
import com.wannlabs.emma.dialer.EmmaDialerActivity
import com.wannlabs.emma.files.EmmaFilesActivity
import com.wannlabs.emma.launcher.EmmaLauncherActivity
import com.wannlabs.emma.launcher.EmmaScreenSaverActivity
import com.wannlabs.emma.launcher.EmmaTaskbarController
import com.wannlabs.emma.messaging.EmmaMessagesActivity
import com.wannlabs.emma.search.EmmaSearchActivity
import com.wannlabs.emma.settings.EmmaSettingsActivity
import com.wannlabs.emma.ui.theme.EmmaColors

/**
 * Unified 1-tap system replacement hub inside SettingsScreen:
 * - Replace Pixel Launcher (Emma Home + all 18 Wannlabs Apps)
 * - Replace Phone Dialer (Emma Phone)
 * - Enable Emma AI Call Screening (ROLE_CALL_SCREENING)
 * - Replace Messenger (Emma Messages SMS & MMS)
 * - Replace Google Search Bar (Pin Emma Search Bar Widget + AI / Private Web engine)
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DefaultAppsReplacementCard(
    callScreeningMode: CallScreeningMode,
    defaultSearchMode: EmmaSearchMode,
    webSearchEngine: WebSearchEngine,
    onSetCallScreeningMode: (CallScreeningMode) -> Unit,
    onSetSearchMode: (EmmaSearchMode) -> Unit,
    onSetWebSearchEngine: (WebSearchEngine) -> Unit
) {
    val context = LocalContext.current
    var roleTick by remember { mutableIntStateOf(0) }
    val roles = remember(roleTick) { DefaultRoleHelper.snapshot(context) }
    val browserEligible = remember { DefaultSuiteActivator.isBrowserRoleEligible(context) }
    val suiteSummary = remember(roles, browserEligible) {
        DefaultSuiteActivator.summarize(
            snapshot = roles,
            includeHome = true,
            includeOverlay = true,
            includeBrowser = browserEligible
        )
    }
    val suiteController = rememberDefaultSuiteController { roleTick += 1 }
    val provenance = remember { RestrictedSettingsHelper.inspectProvenance(context) }
    var pendingCapability by remember { mutableStateOf<RestrictedCapability?>(null) }
    var restrictedDialogCap by remember { mutableStateOf<RestrictedCapability?>(null) }

    val roleLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        val cfg = EmmaApp.containerOf(context).storage.getTaskbarConfig()
        if (cfg.enabled && DefaultRoleHelper.canDrawOverlays(context)) {
            EmmaTaskbarController.updateConfig(cfg)
            EmmaBackgroundService.ensureRunning(context)
        }
        val cap = pendingCapability
        pendingCapability = null
        if (cap != null) {
            val granted = when (cap) {
                RestrictedCapability.DEFAULT_SMS -> DefaultRoleHelper.isDefaultSmsApp(context)
                RestrictedCapability.DEFAULT_DIALER -> DefaultRoleHelper.isDefaultDialer(context)
                RestrictedCapability.CALL_SCREENING -> DefaultRoleHelper.isDefaultCallScreener(context)
                RestrictedCapability.OVERLAY -> DefaultRoleHelper.canDrawOverlays(context)
                else -> true
            }
            if (RestrictedSettingsHelper.shouldShowUnlockDialogAfterDenial(
                    apiLevel = provenance.apiLevel,
                    capability = cap,
                    isGrantedNow = granted,
                    installerPackage = provenance.installerPackage,
                    packageSource = provenance.packageSource,
                    isGrapheneOs = provenance.isGrapheneOrHardenedOs
                )
            ) {
                restrictedDialogCap = cap
            }
        }
        roleTick += 1
    }

    fun launchRole(capability: RestrictedCapability?, intent: Intent) {
        pendingCapability = capability
        roleLauncher.launch(intent)
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // 0. 1-Tap Full Olvie Suite Activation (Launcher + Phone + Call Screener + Messages + Assistant + Browser + Taskbar)
        DefaultSuiteHeroCard(
            summary = suiteSummary,
            onActivateAll = { suiteController.startSuite(includeHome = true) }
        )

        // 1. Replace Pixel Launcher (Emma Home + Wannlabs Apps + Lock Screen)
        RoleReplacementRow(
            icon = Icons.Rounded.Home,
            title = "Home Launcher & Lock Screen (Replace Pixel Launcher)",
            description = "Replaces Pixel Launcher with Olvie Home and automatically steps through your remaining Olvie apps (Phone, Messages, Call Screener, Assistant, Browser & Taskbar).",
            active = roles.isDefaultLauncher,
            primaryLabel = if (roles.isDefaultLauncher) "Default Home ✓" else "Set Default Home",
            onPrimaryClick = {
                if (!roles.isDefaultLauncher || !suiteSummary.allGranted) {
                    suiteController.startSuite(includeHome = !roles.isDefaultLauncher)
                } else {
                    roleLauncher.launch(DefaultRoleHelper.createRequestHomeIntent(context))
                }
            },
            secondaryLabel = "Customize",
            onSecondaryClick = {
                context.startActivity(
                    Intent(context, EmmaLauncherActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        .putExtra(EmmaLauncherActivity.EXTRA_OPEN_CUSTOMIZE, true)
                )
            }
        )

        // 1b. Replace Google Floating Taskbar (Emma Floating Taskbar for Pixel Fold & Phones)
        val storage = remember { EmmaApp.containerOf(context).storage }
        val taskbarCfg = remember(roleTick) { storage.getTaskbarConfig() }
        val taskbarActive = taskbarCfg.enabled && roles.canDrawOverlays
        RoleReplacementRow(
            icon = Icons.Rounded.Dock,
            title = "Olvie Floating Taskbar (Replace Google Taskbar)",
            description = "Floating bottom pill bar over any app with Olvie All Apps & Search, Phone, Messages, Camera, Files, Wannlabs Mail & recents — auto-hides while typing so it never blocks your keyboard.",
            active = taskbarActive,
            primaryLabel = when {
                !roles.canDrawOverlays -> "Allow Overlay"
                taskbarCfg.enabled -> "Taskbar Active ✓"
                else -> "Enable Taskbar"
            },
            onPrimaryClick = {
                if (!roles.canDrawOverlays) {
                    val next = taskbarCfg.copy(enabled = true)
                    storage.setTaskbarConfig(next)
                    EmmaTaskbarController.updateConfig(next)
                    launchRole(
                        RestrictedCapability.OVERLAY,
                        DefaultRoleHelper.createRequestOverlayPermissionIntent(context)
                    )
                } else {
                    val next = taskbarCfg.copy(enabled = !taskbarCfg.enabled)
                    storage.setTaskbarConfig(next)
                    EmmaTaskbarController.updateConfig(next)
                    if (next.enabled) EmmaBackgroundService.ensureRunning(context)
                    roleTick += 1
                }
            },
            secondaryLabel = "Customize Bar",
            onSecondaryClick = {
                context.startActivity(
                    Intent(context, EmmaLauncherActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        .putExtra(EmmaLauncherActivity.EXTRA_OPEN_CUSTOMIZE, true)
                )
            }
        )

        // 1c. Replace Android Screen Saver (Emma Screen Saver + Swipe-to-Dismiss Notifications)
        RoleReplacementRow(
            icon = Icons.Rounded.NightlightRound,
            title = "Olvie Screen Saver (Charging & Bedside Ambient)",
            description = "Customizable Android DreamService screen saver with OLED burn-in shift, Night Dim mode, photo slideshow, Wannlabs Calendar, and interactive swipe-to-dismiss notifications.",
            active = true,
            primaryLabel = "Set Screen Saver",
            onPrimaryClick = {
                runCatching {
                    roleLauncher.launch(Intent(android.provider.Settings.ACTION_DREAM_SETTINGS))
                }.onFailure {
                    roleLauncher.launch(Intent(android.provider.Settings.ACTION_DISPLAY_SETTINGS))
                }
            },
            secondaryLabel = "Preview Saver",
            onSecondaryClick = {
                context.startActivity(
                    Intent(context, EmmaScreenSaverActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        .putExtra(EmmaScreenSaverActivity.EXTRA_PREVIEW_MODE, true)
                )
            }
        )

        // 1d. Full Phone Settings App (Wi-Fi, Bluetooth, NFC, Sound, Display, Battery, Apps)
        RoleReplacementRow(
            icon = Icons.Rounded.Settings,
            title = "Olvie Phone Settings",
            description = "Manage Wi-Fi, Bluetooth, NFC, sound volumes, brightness, display timeout, battery health, and storage.",
            active = true,
            primaryLabel = "Open Settings",
            onPrimaryClick = {
                context.startActivity(
                    Intent(context, EmmaSettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            },
            secondaryLabel = "Brightness Access",
            onSecondaryClick = {
                roleLauncher.launch(
                    Intent(android.provider.Settings.ACTION_MANAGE_WRITE_SETTINGS, android.net.Uri.parse("package:${context.packageName}"))
                )
            }
        )

        // 2. Replace Phone Dialer + Emma AI Call Screening
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = EmmaColors.Surface,
            border = BorderStroke(
                1.dp,
                if (roles.isDefaultDialer && roles.isDefaultCallScreener) EmmaColors.Teal.copy(alpha = 0.45f)
                else EmmaColors.Border
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.Call,
                        contentDescription = null,
                        tint = if (roles.isDefaultDialer) EmmaColors.Teal else EmmaColors.Amber
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "Phone Dialer & Olvie AI Call Screening",
                        color = EmmaColors.TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        modifier = Modifier.weight(1f)
                    )
                    if (roles.isDefaultDialer) {
                        Icon(Icons.Rounded.CheckCircle, "Active", tint = EmmaColors.Teal, modifier = Modifier.size(18.dp))
                    }
                }
                Text(
                    text = "Replaces your Phone app with Olvie Phone (T9 dialpad, recents, contacts, lock-screen in-call UI) and lets Olvie screen incoming calls with live transcripts & spam blocking.",
                    color = EmmaColors.TextSecondary,
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            launchRole(
                                RestrictedCapability.DEFAULT_DIALER,
                                DefaultRoleHelper.createRequestDialerIntent(context)
                            )
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (roles.isDefaultDialer) EmmaColors.SurfaceElevated else EmmaColors.Orange,
                            contentColor = if (roles.isDefaultDialer) EmmaColors.Teal else EmmaColors.OnAccent
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (roles.isDefaultDialer) "Default Phone ✓" else "Set Phone App", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = {
                            launchRole(
                                RestrictedCapability.CALL_SCREENING,
                                DefaultRoleHelper.createRequestCallScreeningIntent(context)
                            )
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (roles.isDefaultCallScreener) EmmaColors.SurfaceElevated else EmmaColors.Teal,
                            contentColor = if (roles.isDefaultCallScreener) EmmaColors.Teal else EmmaColors.OnAccent
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (roles.isDefaultCallScreener) "Call Screener ✓" else "Call Screener", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        CallScreeningMode.SPAM_ONLY to "Spam + Manual",
                        CallScreeningMode.AUTO_SCREEN_UNKNOWN to "Auto-Screen Unknown",
                        CallScreeningMode.AUTO_SCREEN_ALL to "Screen All",
                        CallScreeningMode.OFF to "Manual Only"
                    ).forEach { (mode, label) ->
                        val sel = callScreeningMode == mode
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (sel) EmmaColors.Orange.copy(alpha = 0.2f) else EmmaColors.SurfaceElevated,
                            border = BorderStroke(1.dp, if (sel) EmmaColors.Orange else EmmaColors.BorderSubtle),
                            onClick = { onSetCallScreeningMode(mode) }
                        ) {
                            Text(
                                text = label,
                                color = if (sel) EmmaColors.Amber else EmmaColors.TextSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
                OutlinedButton(
                    onClick = { context.startActivity(Intent(context, EmmaDialerActivity::class.java)) },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, EmmaColors.Border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Shield, null, tint = EmmaColors.Amber, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Open Olvie Phone & Call Screening", color = EmmaColors.Amber, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // 3. Replace Messenger (SMS & MMS)
        RoleReplacementRow(
            icon = Icons.AutoMirrored.Rounded.Message,
            title = "Messenger (Replace SMS & MMS)",
            description = "Replaces Google Messages for SMS, Photo MMS, and Group MMS with inline notification replies, smishing alerts, and Olvie style-matched smart replies.",
            active = roles.isDefaultSmsApp,
            primaryLabel = if (roles.isDefaultSmsApp) "Default SMS ✓" else "Set Default SMS",
            onPrimaryClick = {
                launchRole(
                    RestrictedCapability.DEFAULT_SMS,
                    DefaultRoleHelper.createRequestSmsIntent(context)
                )
            },
            secondaryLabel = "Open Messages",
            onSecondaryClick = {
                context.startActivity(Intent(context, EmmaMessagesActivity::class.java))
            }
        )

        // 4. Replace Camera App (Emma Camera)
        RoleReplacementRow(
            icon = Icons.Rounded.CameraAlt,
            title = "Olvie Camera (Replace Camera App)",
            description = "Full-resolution Photo, HD Video, live QR/Barcode Scanner & Ask Olvie Vision AI. Handles system camera & lock-screen camera intents (saves to Pictures/Movies › Olvie Camera).",
            active = true,
            primaryLabel = "Open Camera",
            onPrimaryClick = {
                context.startActivity(
                    Intent(context, EmmaCameraActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            },
            secondaryLabel = "Default Apps",
            onSecondaryClick = {
                roleLauncher.launch(Intent(android.provider.Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
            }
        )

        // 5. Replace Internal Files App (Emma Files)
        RoleReplacementRow(
            icon = Icons.Rounded.Folder,
            title = "Olvie Files (Replace Internal Files App)",
            description = "Full internal storage browser (/storage/emulated/0), categories, search, copy/move/rename/delete, SHA-256 details, built-in photo & code viewers, Ask Olvie AI & Wannlabs Drive.",
            active = roles.hasAllFilesAccess,
            primaryLabel = if (roles.hasAllFilesAccess) "All Files Access ✓" else "Grant Storage Access",
            onPrimaryClick = {
                roleLauncher.launch(DefaultRoleHelper.createRequestAllFilesAccessIntent(context))
            },
            secondaryLabel = "Open Files",
            onSecondaryClick = {
                context.startActivity(
                    Intent(context, EmmaFilesActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        )

        // 5b. Replace Browser App (Olvie Private Browser)
        RoleReplacementRow(
            icon = Icons.Rounded.Shield,
            title = "Olvie Browser (Replace Web Browser)",
            description = "Multi-tab private browser with Stealth anti-fingerprinting (hides device type, OS, WebView & Client Hints), encrypted local history, Ghost tabs, Desktop View, Zoom, Highlighting, Reading Mode & Web Console.",
            active = roles.isDefaultBrowser,
            primaryLabel = if (roles.isDefaultBrowser) "Default Browser ✓" else "Set Default Browser",
            onPrimaryClick = {
                roleLauncher.launch(DefaultRoleHelper.createRequestBrowserIntent(context))
            },
            secondaryLabel = "Open Browser",
            onSecondaryClick = {
                com.wannlabs.emma.browser.OlvieBrowserActivity.launch(context)
            }
        )

        // 5c. Olvie NetGuard (Tailscale-Safe Network Monitor & Blocker)
        RoleReplacementRow(
            icon = Icons.Rounded.Security,
            title = "Olvie NetGuard (Tailscale-Safe Firewall)",
            description = "Watch live network calls & per-app traffic while Tailscale stays connected, plus 1-tap GrapheneOS/OS app kill switches, Private DNS filtering, DNS Domain Watch & Strict Blackhole VPN modes.",
            active = true,
            primaryLabel = "Open NetGuard",
            onPrimaryClick = {
                com.wannlabs.emma.netguard.OlvieNetGuardActivity.launch(context)
            },
            secondaryLabel = "Browser Settings",
            onSecondaryClick = {
                com.wannlabs.emma.browser.OlvieBrowserActivity.launch(context, openSettings = true)
            }
        )

        // 4. Replace Google Search Bar (Emma Search + Home Screen Widget)
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = EmmaColors.Surface,
            border = BorderStroke(1.dp, EmmaColors.Border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Search, contentDescription = null, tint = EmmaColors.Amber)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "Olvie Search Bar (Replace Google Search)",
                        color = EmmaColors.TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        modifier = Modifier.weight(1f)
                    )
                }
                Text(
                    text = "Pin the Olvie Search Bar widget to any launcher, or get it built into Olvie Home. Searches Olvie AI, Private Anti-Fingerprinting Web, Wannlabs Apps, installed apps & contacts.",
                    color = EmmaColors.TextSecondary,
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            val ok = DefaultRoleHelper.requestPinSearchBarWidget(context)
                            if (!ok) {
                                Toast.makeText(
                                    context,
                                    "Long-press your home screen → Widgets → Olvie Search Bar to place it.",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Orange, contentColor = EmmaColors.OnAccent),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Pin Search Widget", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = { context.startActivity(Intent(context, EmmaSearchActivity::class.java)) },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, EmmaColors.Teal.copy(alpha = 0.5f)),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Open Search", color = EmmaColors.Teal, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }

                Text("Default Search Mode", color = EmmaColors.TextSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        EmmaSearchMode.EMMA_AI to "Olvie AI",
                        EmmaSearchMode.PRIVATE_WEB to "Private Web",
                        EmmaSearchMode.DEVICE to "On Device"
                    ).forEach { (m, label) ->
                        val sel = defaultSearchMode == m
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (sel) EmmaColors.Orange.copy(alpha = 0.2f) else EmmaColors.SurfaceElevated,
                            border = BorderStroke(1.dp, if (sel) EmmaColors.Orange else EmmaColors.BorderSubtle),
                            onClick = { onSetSearchMode(m) }
                        ) {
                            Text(
                                text = label,
                                color = if (sel) EmmaColors.Amber else EmmaColors.TextSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                Text("Private Web Search Engine", color = EmmaColors.TextSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    WebSearchEngine.entries.forEach { eng ->
                        val sel = webSearchEngine == eng
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (sel) EmmaColors.Teal.copy(alpha = 0.2f) else EmmaColors.SurfaceElevated,
                            border = BorderStroke(1.dp, if (sel) EmmaColors.Teal else EmmaColors.BorderSubtle),
                            onClick = { onSetWebSearchEngine(eng) }
                        ) {
                            Text(
                                text = eng.label,
                                color = if (sel) EmmaColors.Teal else EmmaColors.TextSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    restrictedDialogCap?.let { cap ->
        RestrictedSettingsDialog(
            capability = cap,
            isGrapheneOs = provenance.isGrapheneOrHardenedOs,
            onOpenAppInfo = { RestrictedSettingsHelper.openAppInfo(context) },
            onOpenDefaultApps = { RestrictedSettingsHelper.openDefaultAppsSettings(context) },
            onRetry = {
                restrictedDialogCap = null
                val retryIntent = when (cap) {
                    RestrictedCapability.DEFAULT_SMS -> DefaultRoleHelper.createRequestSmsIntent(context)
                    RestrictedCapability.DEFAULT_DIALER -> DefaultRoleHelper.createRequestDialerIntent(context)
                    RestrictedCapability.CALL_SCREENING -> DefaultRoleHelper.createRequestCallScreeningIntent(context)
                    RestrictedCapability.OVERLAY -> DefaultRoleHelper.createRequestOverlayPermissionIntent(context)
                    else -> RestrictedSettingsHelper.createDefaultAppsSettingsIntent()
                }
                launchRole(cap, retryIntent)
            },
            onDismiss = { restrictedDialogCap = null }
        )
    }
}

@Composable
private fun RoleReplacementRow(
    icon: ImageVector,
    title: String,
    description: String,
    active: Boolean,
    primaryLabel: String,
    onPrimaryClick: () -> Unit,
    secondaryLabel: String,
    onSecondaryClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = EmmaColors.Surface,
        border = BorderStroke(1.dp, if (active) EmmaColors.Teal.copy(alpha = 0.45f) else EmmaColors.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = if (active) EmmaColors.Teal else EmmaColors.Amber)
                Spacer(Modifier.width(10.dp))
                Text(title, color = EmmaColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f))
                if (active) {
                    Icon(Icons.Rounded.CheckCircle, "Active", tint = EmmaColors.Teal, modifier = Modifier.size(18.dp))
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(description, color = EmmaColors.TextSecondary, fontSize = 12.5.sp, lineHeight = 17.sp)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = onPrimaryClick,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (active) EmmaColors.SurfaceElevated else EmmaColors.Orange,
                        contentColor = if (active) EmmaColors.Teal else EmmaColors.OnAccent
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = primaryLabel,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                OutlinedButton(
                    onClick = onSecondaryClick,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    border = BorderStroke(1.dp, EmmaColors.Border),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = secondaryLabel,
                        color = EmmaColors.TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
