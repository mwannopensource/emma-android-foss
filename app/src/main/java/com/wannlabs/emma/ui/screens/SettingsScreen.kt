package com.wannlabs.emma.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Assistant
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CurrencyBitcoin
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.wannlabs.emma.BuildConfig
import com.wannlabs.emma.core.CallScreeningMode
import com.wannlabs.emma.core.ContactAutoReplyRule
import com.wannlabs.emma.core.EmmaCrashGuard
import com.wannlabs.emma.core.EmmaSearchMode
import com.wannlabs.emma.core.RestrictedCapability
import com.wannlabs.emma.core.RestrictedSettingsHelper
import com.wannlabs.emma.core.VoiceEnginePreference
import com.wannlabs.emma.core.WebSearchEngine
import com.wannlabs.emma.ui.EmmaUiState
import com.wannlabs.emma.ui.components.AppUpdateCard
import com.wannlabs.emma.ui.components.DefaultAppsReplacementCard
import com.wannlabs.emma.ui.components.EmmaKeyboardAndHabitsSection
import com.wannlabs.emma.ui.components.RestrictedSettingsDialog
import com.wannlabs.emma.ui.components.RestrictedSettingsInlineBanner
import com.wannlabs.emma.ui.components.SecureBrowserSettingsCard
import com.wannlabs.emma.ui.theme.EmmaColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val SETTINGS_TABS = listOf("General", "Phone OS", "Keyboard", "Privacy")

@Composable
fun SettingsScreen(
    state: EmmaUiState,
    hasCorePermissions: Boolean,
    onRequestPermissions: () -> Unit,
    onSetVoiceEngine: (VoiceEnginePreference) -> Unit,
    onSetLanguage: (String) -> Unit,
    onSetAutoRunSafe: (Boolean) -> Unit,
    onSetSpeakOverlay: (Boolean) -> Unit,
    onSetShareLocation: (Boolean) -> Unit,
    onSetBackgroundMode: (Boolean) -> Unit,
    onAddDailyBriefing: () -> Unit,
    onRunTaskNow: (String) -> Unit,
    onCancelTask: (String) -> Unit,
    onSetWritingLearning: (Boolean) -> Unit,
    onSetWritingDefaultRegister: (String) -> Unit,
    onAddContactRule: (ContactAutoReplyRule) -> Unit,
    onRemoveContactRule: (String) -> Unit,
    onResetWritingHabits: () -> Unit,
    onSetSecureBrowserEnabled: (Boolean) -> Unit,
    onSetSecureBrowserAntiFingerprint: (Boolean) -> Unit,
    onSetSecureBrowserBlockTrackers: (Boolean) -> Unit,
    onAddSecureBrowserTrustedDomain: (String) -> Unit,
    onRemoveSecureBrowserTrustedDomain: (String) -> Unit,
    onSetCallScreeningMode: (CallScreeningMode) -> Unit,
    onSetDefaultSearchMode: (EmmaSearchMode) -> Unit,
    onSetWebSearchEngine: (WebSearchEngine) -> Unit,
    onOpenRemoteDesktop: () -> Unit,
    onOpenSubscription: () -> Unit = {},
    onOpenIntroTour: () -> Unit = {},
    onSignOut: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val pm = context.getSystemService(PowerManager::class.java)
    val batteryUnrestricted = pm?.isIgnoringBatteryOptimizations(context.packageName) == true
    val timeFmt = remember { SimpleDateFormat("MMM d, h:mm a", Locale.US) }
    var activeTab by remember { mutableIntStateOf(0) }
    var safeModeActive by remember { androidx.compose.runtime.mutableStateOf(EmmaCrashGuard.isSafeModeActive(context)) }
    val provenance = remember { RestrictedSettingsHelper.inspectProvenance(context) }
    var showRestrictedDialog by remember { androidx.compose.runtime.mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(EmmaColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Header Bar
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .background(EmmaColors.Surface)
                .padding(horizontal = 8.dp, vertical = 8.dp)
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = EmmaColors.TextPrimary)
            }
            Column(modifier = Modifier.weight(1f).padding(start = 4.dp)) {
                Text(
                    text = "Olvie Settings",
                    color = EmmaColors.TextPrimary,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1
                )
                Text(
                    text = "v${BuildConfig.VERSION_NAME} · ${if (BuildConfig.ENABLE_SELF_UPDATE) "Direct Release" else "F-Droid Open Build"}",
                    color = EmmaColors.TextSecondary,
                    fontSize = 11.5.sp,
                    maxLines = 1
                )
            }
        }

        // Clean 4-Tab Pill Bar (perfectly centered labels)
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .background(EmmaColors.Surface)
                .padding(start = 14.dp, end = 14.dp, bottom = 12.dp)
        ) {
            SETTINGS_TABS.forEachIndexed { idx, label ->
                val selected = activeTab == idx
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (selected) EmmaColors.Orange.copy(alpha = 0.22f) else EmmaColors.SurfaceElevated,
                    border = BorderStroke(1.dp, if (selected) EmmaColors.Orange else EmmaColors.BorderSubtle),
                    onClick = { activeTab = idx },
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 9.dp)
                    ) {
                        Text(
                            text = label,
                            color = if (selected) EmmaColors.Amber else EmmaColors.TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            when (activeTab) {
                0 -> {
                    // TAB 0: GENERAL (Subscription, Account, Voice & Language, Remote Desktop, Updates)
                    SectionHeader("PLAN & SUBSCRIPTION")
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = EmmaColors.Surface,
                        border = BorderStroke(1.dp, EmmaColors.Amber.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.CurrencyBitcoin, null, tint = EmmaColors.Amber, modifier = Modifier.size(22.dp))
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = state.user?.name.orEmpty().ifBlank { "Wannlabs Account" },
                                        color = EmmaColors.TextPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.5.sp
                                    )
                                    Text(state.user?.email.orEmpty(), color = EmmaColors.TextSecondary, fontSize = 12.5.sp)
                                }
                            }
                            val pointsText = when {
                                state.account.unlimited -> "Unlimited plan active · Fast AI lane"
                                state.account.points != null -> "${state.account.points} AI points remaining · ${state.account.emmaLane}"
                                else -> "Connected to Wannlabs"
                            }
                            Text(pointsText, color = EmmaColors.Teal, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Button(
                                onClick = onOpenSubscription,
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Orange, contentColor = EmmaColors.OnAccent),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Upgrade / Manage Plan (Stripe & Crypto)",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }

                    SectionHeader("VOICE & ASSISTANT")
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = EmmaColors.Surface,
                        border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Voice Engine", color = EmmaColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                ChoiceChip(
                                    label = "Wannlabs Cloud",
                                    selected = state.voiceEngine == VoiceEnginePreference.WANNLABS_CLOUD,
                                    modifier = Modifier.weight(1f),
                                    onClick = { onSetVoiceEngine(VoiceEnginePreference.WANNLABS_CLOUD) }
                                )
                                ChoiceChip(
                                    label = "On-Device",
                                    selected = state.voiceEngine == VoiceEnginePreference.ANDROID_ON_DEVICE,
                                    modifier = Modifier.weight(1f),
                                    onClick = { onSetVoiceEngine(VoiceEnginePreference.ANDROID_ON_DEVICE) }
                                )
                            }

                            Text("Language", color = EmmaColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                ChoiceChip("English", state.language == "en", Modifier.weight(1f)) { onSetLanguage("en") }
                                ChoiceChip("Français (CA)", state.language == "fr", Modifier.weight(1f)) { onSetLanguage("fr") }
                            }

                            ToggleRow(
                                title = "Auto-run safe actions",
                                subtitle = "Read texts, set timers, alarms & maps automatically. Calls, sending SMS, and UI actions still ask first.",
                                checked = state.autoRunSafeActions,
                                onCheckedChange = onSetAutoRunSafe
                            )
                            ToggleRow(
                                title = "Speak answers in Overlay",
                                subtitle = "Read Olvie's response aloud when summoned over another app.",
                                checked = state.speakOverlayReplies,
                                onCheckedChange = onSetSpeakOverlay
                            )
                            ToggleRow(
                                title = "Share GPS location",
                                subtitle = "Include your city & coordinates for nearby places and weather.",
                                checked = state.shareLocationEnabled,
                                onCheckedChange = onSetShareLocation
                            )
                        }
                    }

                    SectionHeader("DESKTOP REMOTE")
                    SetupCard(
                        icon = Icons.Rounded.QrCodeScanner,
                        title = "Olvie Desktop Remote",
                        description = if (state.remotePaired) {
                            "Paired with ${state.remoteDesktopName}. Manage Remote Mode or scan a new QR code."
                        } else {
                            "Scan the QR code in Olvie Desktop to control your computer over 5G or Wi-Fi."
                        },
                        badgeText = if (state.remotePaired) "Manage Connection" else "Scan QR Code",
                        active = state.remotePaired,
                        onClick = onOpenRemoteDesktop
                    )

                    if (BuildConfig.ENABLE_SELF_UPDATE) {
                        SectionHeader("APP UPDATES")
                        AppUpdateCard()
                    }

                    SectionHeader("ABOUT & SESSION")
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = EmmaColors.Surface,
                        border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = onOpenIntroTour,
                                border = BorderStroke(1.dp, EmmaColors.Teal.copy(alpha = 0.55f)),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 11.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Rounded.Info, contentDescription = null, tint = EmmaColors.Teal, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Replay 4-Slide Intro & Privacy Tour", color = EmmaColors.Teal, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = onSignOut,
                                border = BorderStroke(1.dp, EmmaColors.Danger.copy(alpha = 0.6f)),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 11.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, tint = EmmaColors.Danger, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Sign Out", color = EmmaColors.Danger, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
                            }
                        }
                    }
                }

                1 -> {
                    // TAB 1: PHONE OS REPLACEMENTS
                    SectionHeader("DEFAULT APPS & PHONE SUITE")
                    DefaultAppsReplacementCard(
                        callScreeningMode = state.callScreeningMode,
                        defaultSearchMode = state.defaultSearchMode,
                        webSearchEngine = state.webSearchEngine,
                        onSetCallScreeningMode = onSetCallScreeningMode,
                        onSetSearchMode = onSetDefaultSearchMode,
                        onSetWebSearchEngine = onSetWebSearchEngine
                    )
                }

                2 -> {
                    // TAB 2: KEYBOARD, WRITING HABITS & BACKGROUND ROUTINES
                    SectionHeader("KEYBOARD & WRITING STYLE")
                    EmmaKeyboardAndHabitsSection(
                        profile = state.writingProfile,
                        habitSummary = state.writingHabitSummary,
                        onSetLearningEnabled = onSetWritingLearning,
                        onSetDefaultRegister = onSetWritingDefaultRegister,
                        onAddContactRule = onAddContactRule,
                        onRemoveContactRule = onRemoveContactRule,
                        onResetHabits = onResetWritingHabits
                    )

                    SectionHeader("BACKGROUND ROUTINES")
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = EmmaColors.Surface,
                        border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            ToggleRow(
                                title = "Background Assistant",
                                subtitle = if (state.backgroundServiceRunning) {
                                    "Active · Keeps scheduled briefings and background SMS updates reliable."
                                } else {
                                    "Enable to keep Olvie active for routines and background messaging."
                                },
                                checked = state.backgroundModeEnabled,
                                onCheckedChange = onSetBackgroundMode
                            )

                            Button(
                                onClick = onAddDailyBriefing,
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 11.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = EmmaColors.Orange.copy(alpha = 0.2f),
                                    contentColor = EmmaColors.Amber
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Add 8:00 AM Daily Briefing", fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
                            }

                            if (state.scheduledTasks.isEmpty()) {
                                Text(
                                    text = "Tip: Ask Olvie \"Every morning at 8am summarize my texts and calendar\".",
                                    color = EmmaColors.TextSecondary,
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp
                                )
                            } else {
                                state.scheduledTasks.forEach { task ->
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = EmmaColors.SurfaceElevated,
                                        border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(Icons.Rounded.Schedule, contentDescription = null, tint = EmmaColors.Teal, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(8.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(task.label, color = EmmaColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                                val sub = when {
                                                    task.triggerKeyword.isNotBlank() -> "Watches messages for \"${task.triggerKeyword}\""
                                                    task.repeatDaily -> "Daily · Next: ${timeFmt.format(Date(task.nextRunAtMs))}"
                                                    else -> "Scheduled: ${timeFmt.format(Date(task.nextRunAtMs))}"
                                                }
                                                Text(sub, color = EmmaColors.TextSecondary, fontSize = 11.sp)
                                                if (task.lastResultPreview.isNotBlank()) {
                                                    Text(
                                                        text = "Last: ${task.lastResultPreview.take(90)}",
                                                        color = EmmaColors.Teal,
                                                        fontSize = 11.sp,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                            IconButton(onClick = { onRunTaskNow(task.id) }, modifier = Modifier.size(32.dp)) {
                                                Icon(Icons.Rounded.PlayArrow, contentDescription = "Run now", tint = EmmaColors.Amber, modifier = Modifier.size(18.dp))
                                            }
                                            IconButton(onClick = { onCancelTask(task.id) }, modifier = Modifier.size(32.dp)) {
                                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", tint = EmmaColors.TextSecondary, modifier = Modifier.size(18.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                else -> {
                    // TAB 3: PRIVACY, PERMISSIONS & STABILITY
                    if (safeModeActive) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = EmmaColors.Danger.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, EmmaColors.Danger.copy(alpha = 0.55f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Safe Mode Active", color = EmmaColors.Danger, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                Text(
                                    text = "Olvie paused floating overlays after a previous crash to protect your screen.",
                                    color = EmmaColors.TextSecondary,
                                    fontSize = 12.5.sp
                                )
                                Button(
                                    onClick = {
                                        EmmaCrashGuard.exitSafeMode(context)
                                        safeModeActive = false
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Orange, contentColor = EmmaColors.OnAccent),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Exit Safe Mode", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                }
                            }
                        }
                    }

                    SectionHeader("PRIVACY PROTECTION")
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = EmmaColors.Surface,
                        border = BorderStroke(1.dp, EmmaColors.Teal.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Shield, null, tint = EmmaColors.Teal, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Privacy-First Guarantees", color = EmmaColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            }
                            Text(
                                text = "• Zero Google Play Services, zero ad trackers, zero analytics beacons.\n• Local tokens, settings & message drafts encrypted with AES-256 Android Keystore.\n• Keyboard Privacy Shield pauses learning inside passwords & banking apps.",
                                color = EmmaColors.TextSecondary,
                                fontSize = 12.5.sp,
                                lineHeight = 18.sp
                            )
                        }
                    }

                    SectionHeader("SECURE BROWSER")
                    SecureBrowserSettingsCard(
                        enabled = state.secureBrowserEnabled,
                        antiFingerprinting = state.secureBrowserAntiFingerprint,
                        blockTrackers = state.secureBrowserBlockTrackers,
                        trustedDomains = state.secureBrowserTrustedDomains,
                        onSetEnabled = onSetSecureBrowserEnabled,
                        onSetAntiFingerprint = onSetSecureBrowserAntiFingerprint,
                        onSetBlockTrackers = onSetSecureBrowserBlockTrackers,
                        onAddTrustedDomain = onAddSecureBrowserTrustedDomain,
                        onRemoveTrustedDomain = onRemoveSecureBrowserTrustedDomain
                    )

                    SectionHeader("OPTIONAL ANDROID PERMISSIONS")
                    if (provenance.isRestrictedSettingsApplicable) {
                        RestrictedSettingsInlineBanner(
                            capability = RestrictedCapability.DEFAULT_SMS,
                            isGrapheneOs = provenance.isGrapheneOrHardenedOs,
                            onOpenAppInfo = { RestrictedSettingsHelper.openAppInfo(context) },
                            onShowGuide = { showRestrictedDialog = true }
                        )
                    }
                    SetupCard(
                        icon = Icons.Rounded.Security,
                        title = "SMS, Contacts, Phone, Mic & GPS",
                        description = "Core permissions so Olvie Messages, Phone, and Voice Assistant work seamlessly.",
                        badgeText = if (hasCorePermissions) "Granted" else "Grant Permissions",
                        active = hasCorePermissions,
                        onClick = onRequestPermissions
                    )
                    SetupCard(
                        icon = Icons.Rounded.NotificationsActive,
                        title = "Notification Access",
                        description = "Lets Olvie read incoming messages and display alerts on Control Center.",
                        badgeText = if (state.notificationListenerConnected) "Active" else "Enable Access",
                        active = state.notificationListenerConnected,
                        onClick = { runCatching { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) } }
                    )
                    SetupCard(
                        icon = Icons.Rounded.BatteryChargingFull,
                        title = "Unrestricted Background Battery",
                        description = "Keeps background SMS delivery and scheduled routines reliable when the screen is off.",
                        badgeText = if (batteryUnrestricted) "Unrestricted" else "Allow Background",
                        active = batteryUnrestricted,
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(
                                        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                        Uri.parse("package:${context.packageName}")
                                    )
                                )
                            }.onFailure {
                                runCatching { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
                            }
                        }
                    )
                    SetupCard(
                        icon = Icons.Rounded.Assistant,
                        title = "Default Digital Assistant",
                        description = "Long-press power button or corner swipe to summon Olvie over any app.",
                        badgeText = "Open System Setting",
                        active = false,
                        onClick = {
                            runCatching { context.startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)) }
                                .onFailure { runCatching { context.startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)) } }
                        }
                    )
                    SetupCard(
                        icon = Icons.Rounded.AccessibilityNew,
                        title = "UI Agent Accessibility (Optional)",
                        description = "Optional permission so Olvie can inspect screens and tap inside apps with a live Stop button.",
                        badgeText = if (state.accessibilityConnected) "Active" else "Enable",
                        active = state.accessibilityConnected,
                        onClick = { runCatching { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) } }
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    if (showRestrictedDialog) {
        RestrictedSettingsDialog(
            capability = RestrictedCapability.DEFAULT_SMS,
            isGrapheneOs = provenance.isGrapheneOrHardenedOs,
            onOpenAppInfo = { RestrictedSettingsHelper.openAppInfo(context) },
            onOpenDefaultApps = { RestrictedSettingsHelper.openDefaultAppsSettings(context) },
            onRetry = null,
            onDismiss = { showRestrictedDialog = false }
        )
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        color = EmmaColors.Amber,
        fontSize = 11.5.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.8.sp,
        modifier = Modifier.padding(start = 4.dp, top = 4.dp)
    )
}

@Composable
private fun SetupCard(
    icon: ImageVector,
    title: String,
    description: String,
    badgeText: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = EmmaColors.Surface,
        border = BorderStroke(1.dp, if (active) EmmaColors.Teal.copy(alpha = 0.45f) else EmmaColors.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = if (active) EmmaColors.Teal else EmmaColors.Amber, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(title, color = EmmaColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f))
                if (active) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = "Active", tint = EmmaColors.Teal, modifier = Modifier.size(18.dp))
                }
            }
            Text(description, color = EmmaColors.TextSecondary, fontSize = 12.5.sp, lineHeight = 18.sp)
            Button(
                onClick = onClick,
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (active) EmmaColors.SurfaceElevated else EmmaColors.Orange,
                    contentColor = if (active) EmmaColors.Teal else EmmaColors.OnAccent
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = badgeText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun ChoiceChip(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) EmmaColors.Orange.copy(alpha = 0.22f) else EmmaColors.SurfaceElevated,
        border = BorderStroke(1.dp, if (selected) EmmaColors.Orange else EmmaColors.BorderSubtle),
        onClick = onClick
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 11.dp)
        ) {
            Text(
                text = label,
                color = if (selected) EmmaColors.Amber else EmmaColors.TextSecondary,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, color = EmmaColors.TextPrimary, fontWeight = FontWeight.Medium, fontSize = 14.sp)
            Text(subtitle, color = EmmaColors.TextSecondary, fontSize = 12.sp, lineHeight = 16.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = EmmaColors.OnAccent,
                checkedTrackColor = EmmaColors.Orange
            )
        )
    }
}
