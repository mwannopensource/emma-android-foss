package com.wannlabs.emma.launcher

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.wannlabs.emma.core.ControlCenterConfig
import com.wannlabs.emma.core.DefaultRoleHelper
import com.wannlabs.emma.core.LauncherConfig
import com.wannlabs.emma.core.LockScreenConfig
import com.wannlabs.emma.core.ScreenSaverConfig
import com.wannlabs.emma.core.TaskbarConfig
import com.wannlabs.emma.ui.components.WannlabsAppsCatalog
import com.wannlabs.emma.ui.theme.EmmaColors

/**
 * Full Live Customization Studio for Emma Home Launcher & Emma Lock Screen.
 * Lets users customize grid columns, icon size/shape, labels, wallpaper dim, accent theme,
 * clock style, At-a-Glance, search bar placement, all 5 dock slots, wallpaper, and Lock Screen.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LauncherCustomizeSheet(
    launcherConfig: LauncherConfig,
    lockConfig: LockScreenConfig,
    taskbarConfig: TaskbarConfig = TaskbarConfig(),
    screenSaverConfig: ScreenSaverConfig = ScreenSaverConfig(),
    controlCenterConfig: ControlCenterConfig = ControlCenterConfig(),
    installedApps: List<InstalledLauncherApp>,
    onUpdateLauncher: (LauncherConfig) -> Unit,
    onUpdateLock: (LockScreenConfig) -> Unit,
    onUpdateTaskbar: (TaskbarConfig) -> Unit = {},
    onUpdateScreenSaver: (ScreenSaverConfig) -> Unit = {},
    onUpdateControlCenter: (ControlCenterConfig) -> Unit = {},
    onOpenControlCenter: () -> Unit = {},
    onResetPinnedDefaults: () -> Unit,
    onPreviewLockScreen: () -> Unit,
    onPreviewScreenSaver: () -> Unit = {},
    onCheckUpdatesNow: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var tab by remember { mutableIntStateOf(0) } // 0=Home, 1=Dock, 2=Bar, 3=Lock, 4=Saver
    var editingDockSlot by remember { mutableStateOf<Int?>(null) }
    var editingTaskbarSlot by remember { mutableStateOf<Int?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = EmmaColors.Surface,
            border = BorderStroke(1.dp, EmmaColors.Border),
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
                .heightIn(max = 680.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Tune, null, tint = EmmaColors.Amber)
                    Spacer(Modifier.width(8.dp))
                    Text("Customize Olvie Home & Lock", color = EmmaColors.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, "Close", tint = EmmaColors.TextSecondary)
                    }
                }

                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf(0 to "Home", 1 to "Dock", 2 to "Bar", 3 to "Lock", 4 to "Saver").forEach { (idx, label) ->
                        val sel = tab == idx
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (sel) EmmaColors.Orange.copy(alpha = 0.22f) else EmmaColors.SurfaceElevated,
                            border = BorderStroke(1.dp, if (sel) EmmaColors.Orange else EmmaColors.BorderSubtle),
                            onClick = { tab = idx },
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 9.dp, horizontal = 4.dp)
                            ) {
                                Text(
                                    text = label,
                                    color = if (sel) EmmaColors.Amber else EmmaColors.TextSecondary,
                                    fontSize = 11.5.sp,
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

                Spacer(Modifier.height(12.dp))

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    when (tab) {
                        0 -> {
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        context.startActivity(Intent(Intent.ACTION_SET_WALLPAPER))
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, EmmaColors.Teal.copy(alpha = 0.5f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Rounded.Wallpaper, null, tint = EmmaColors.Teal, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Change Wallpaper", color = EmmaColors.Teal, fontWeight = FontWeight.Bold)
                            }

                            CustomSectionLabel("Accent Color")
                            ChoicePillRow(
                                options = listOf("ember" to "Ember", "teal" to "Teal", "gold" to "Gold", "coral" to "Coral", "violet" to "Violet"),
                                selected = launcherConfig.accentTheme,
                                onSelect = { onUpdateLauncher(launcherConfig.copy(accentTheme = it)) }
                            )

                            CustomSectionLabel("Home Clock Style")
                            ChoicePillRow(
                                options = listOf("large" to "Large", "compact" to "Compact", "minimal" to "Minimal", "hidden" to "Hidden"),
                                selected = launcherConfig.clockStyle,
                                onSelect = { onUpdateLauncher(launcherConfig.copy(clockStyle = it)) }
                            )

                            CustomSectionLabel("Olvie Search Bar Position")
                            ChoicePillRow(
                                options = listOf("bottom" to "Bottom", "top" to "Top", "hidden" to "Hidden"),
                                selected = launcherConfig.searchBarPosition,
                                onSelect = { onUpdateLauncher(launcherConfig.copy(searchBarPosition = it)) }
                            )

                            CustomSectionLabel("Wallpaper Dim (${(launcherConfig.wallpaperDimAlpha * 100).toInt()}%)")
                            Slider(
                                value = launcherConfig.wallpaperDimAlpha,
                                onValueChange = { onUpdateLauncher(launcherConfig.copy(wallpaperDimAlpha = it)) },
                                valueRange = 0f..0.85f,
                                colors = SliderDefaults.colors(thumbColor = EmmaColors.Amber, activeTrackColor = EmmaColors.Orange)
                            )

                            CustomSwitch("24-hour clock", launcherConfig.use24HourClock) {
                                onUpdateLauncher(launcherConfig.copy(use24HourClock = it))
                            }
                            CustomSwitch("Show At-a-Glance (Calendar, Unread, Screened)", launcherConfig.showAtAGlance) {
                                onUpdateLauncher(launcherConfig.copy(showAtAGlance = it))
                            }
                            CustomSwitch("Show Wannlabs Workspace page (swipe right)", launcherConfig.showWannlabsPage) {
                                onUpdateLauncher(launcherConfig.copy(showWannlabsPage = it))
                            }
                            CustomSwitch("Show Bottom Dock", launcherConfig.showDock) {
                                onUpdateLauncher(launcherConfig.copy(showDock = it))
                            }
                            CustomSwitch("Auto-detect Wannlabs app updates", launcherConfig.autoCheckUpdates) {
                                onUpdateLauncher(launcherConfig.copy(autoCheckUpdates = it))
                            }
                            CustomSwitch("Auto-download & launch installer", launcherConfig.autoDownloadAndInstallUpdates) {
                                onUpdateLauncher(launcherConfig.copy(autoDownloadAndInstallUpdates = it))
                            }
                            OutlinedButton(
                                onClick = onCheckUpdatesNow,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, EmmaColors.Orange.copy(alpha = 0.55f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Rounded.SystemUpdate, null, tint = EmmaColors.Amber, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Check & Install App Updates Now", color = EmmaColors.Amber, fontWeight = FontWeight.Bold)
                            }
                        }

                        1 -> {
                            CustomSectionLabel("Home Grid Columns")
                            ChoicePillRow(
                                options = listOf("3" to "3 Columns", "4" to "4 Columns", "5" to "5 Columns"),
                                selected = launcherConfig.gridColumns.toString(),
                                onSelect = { onUpdateLauncher(launcherConfig.copy(gridColumns = it.toIntOrNull() ?: 4)) }
                            )

                            CustomSectionLabel("Icon Size")
                            ChoicePillRow(
                                options = listOf("46" to "Compact", "54" to "Standard", "62" to "Large"),
                                selected = launcherConfig.iconSizeDp.toString(),
                                onSelect = { onUpdateLauncher(launcherConfig.copy(iconSizeDp = it.toIntOrNull() ?: 54)) }
                            )

                            CustomSectionLabel("Icon Shape")
                            ChoicePillRow(
                                options = listOf("rounded" to "Rounded", "circle" to "Circle", "squircle" to "Squircle"),
                                selected = launcherConfig.iconShape,
                                onSelect = { onUpdateLauncher(launcherConfig.copy(iconShape = it)) }
                            )

                            CustomSwitch("Show app labels under icons", launcherConfig.showLabels) {
                                onUpdateLauncher(launcherConfig.copy(showLabels = it))
                            }

                            CustomSectionLabel("Customize Dock Slots (Tap a slot to swap)")
                            val slots = launcherConfig.dockSlots.take(5).ifEmpty { LauncherConfig.DEFAULT_DOCK_SLOTS }
                            slots.forEachIndexed { idx, slotKey ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = EmmaColors.SurfaceElevated,
                                    border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
                                    onClick = { editingDockSlot = idx },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("Slot ${idx + 1}", color = EmmaColors.Amber, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        Spacer(Modifier.width(12.dp))
                                        Text(
                                            text = LauncherCatalog.labelForDockSlot(slotKey, installedApps),
                                            color = EmmaColors.TextPrimary,
                                            fontSize = 13.5.sp,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text("Change →", color = EmmaColors.Teal, fontSize = 12.sp)
                                    }
                                }
                            }

                            OutlinedButton(
                                onClick = {
                                    onUpdateLauncher(LauncherConfig())
                                    onResetPinnedDefaults()
                                },
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, EmmaColors.Border),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Rounded.RestartAlt, null, tint = EmmaColors.TextSecondary, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Reset Home & Dock to Defaults", color = EmmaColors.TextSecondary, fontSize = 12.5.sp)
                            }
                        }

                        2 -> {
                            val hasOverlayPerm = DefaultRoleHelper.canDrawOverlays(context)
                            CustomSwitch("Enable Olvie Floating Taskbar", taskbarConfig.enabled) { enable ->
                                if (enable && !DefaultRoleHelper.canDrawOverlays(context)) {
                                    runCatching {
                                        context.startActivity(DefaultRoleHelper.createRequestOverlayPermissionIntent(context))
                                    }
                                }
                                onUpdateTaskbar(taskbarConfig.copy(enabled = enable))
                            }
                            Text(
                                text = if (hasOverlayPerm) {
                                    "Floats over all apps with Olvie All Apps, Phone, Messages, Camera, Files, Wannlabs Mail & recents. Tap or swipe up the bottom pill handle to expand."
                                } else {
                                    "Grant 'Display over other apps' permission once so Olvie Floating Taskbar can replace Google's bottom taskbar over any app."
                                },
                                color = EmmaColors.TextSecondary,
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp
                            )
                            if (!hasOverlayPerm) {
                                Button(
                                    onClick = {
                                        runCatching {
                                            context.startActivity(DefaultRoleHelper.createRequestOverlayPermissionIntent(context))
                                        }
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Orange, contentColor = EmmaColors.OnAccent),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Grant Overlay Permission", fontWeight = FontWeight.Bold)
                                }
                            }

                            CustomSectionLabel("Auto-Collapse Behavior")
                            ChoicePillRow(
                                options = listOf("0" to "Always Open", "4" to "4s", "5" to "5s", "8" to "8s"),
                                selected = taskbarConfig.autoCollapseSeconds.toString(),
                                onSelect = { onUpdateTaskbar(taskbarConfig.copy(autoCollapseSeconds = it.toIntOrNull() ?: 5)) }
                            )

                            CustomSwitch("Auto-hide while Olvie Keyboard is open", taskbarConfig.hideWhenKeyboardOpen) {
                                onUpdateTaskbar(taskbarConfig.copy(hideWhenKeyboardOpen = it))
                            }
                            CustomSwitch("Hide on Olvie Home Screen (avoid double dock)", taskbarConfig.hideOnHomeScreen) {
                                onUpdateTaskbar(taskbarConfig.copy(hideOnHomeScreen = it))
                            }
                            CustomSwitch("Show Olvie All Apps & Search button", taskbarConfig.showAllAppsButton) {
                                onUpdateTaskbar(taskbarConfig.copy(showAllAppsButton = it))
                            }
                            CustomSwitch("Show dynamic Recent Apps section", taskbarConfig.showRecentApps) {
                                onUpdateTaskbar(taskbarConfig.copy(showRecentApps = it))
                            }
                            CustomSwitch("Show Control Center button on Taskbar (long-press = Circle Search)", taskbarConfig.showControlCenterButton) {
                                onUpdateTaskbar(taskbarConfig.copy(showControlCenterButton = it))
                            }

                            CustomSectionLabel("Olvie Pull-Down Shade & Control Center")
                            CustomSwitch("Enable Olvie Control Center (swipe down on Home & top edge)", controlCenterConfig.enabled) {
                                onUpdateControlCenter(controlCenterConfig.copy(enabled = it))
                            }
                            CustomSwitch("Swipe down from top edge over ANY app", controlCenterConfig.edgeSwipeEnabled) { enable ->
                                if (enable && !DefaultRoleHelper.canDrawOverlays(context)) {
                                    runCatching {
                                        context.startActivity(DefaultRoleHelper.createRequestOverlayPermissionIntent(context))
                                    }
                                }
                                onUpdateControlCenter(controlCenterConfig.copy(edgeSwipeEnabled = enable))
                            }
                            CustomSwitch("Auto-deactivate native Android top drop-down", controlCenterConfig.replaceNativeShade) { enable ->
                                onUpdateControlCenter(controlCenterConfig.copy(replaceNativeShade = enable))
                                if (enable && com.wannlabs.emma.accessibility.EmmaAccessibilityService.instance == null) {
                                    runCatching {
                                        context.startActivity(
                                            Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)
                                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        )
                                    }
                                }
                            }
                            Text(
                                text = "When Olvie UI Agent is enabled in Accessibility, pulling down Android's native notification shade immediately dismisses it and opens Olvie Control Center instead.",
                                color = EmmaColors.TextSecondary,
                                fontSize = 11.sp,
                                lineHeight = 15.5.sp
                            )
                            CustomSectionLabel("Top-Edge Pull-Down Zone")
                            ChoicePillRow(
                                options = listOf("full" to "Full Top Edge", "right" to "Top Right", "center" to "Top Center"),
                                selected = controlCenterConfig.edgeZone,
                                onSelect = { onUpdateControlCenter(controlCenterConfig.copy(edgeZone = it)) }
                            )
                            CustomSwitch("Double-tap screen / top bar to screenshot & save", controlCenterConfig.doubleTapScreenshotEnabled) {
                                onUpdateControlCenter(controlCenterConfig.copy(doubleTapScreenshotEnabled = it))
                            }
                            CustomSwitch("Suppress native Android screenshot overlay", controlCenterConfig.suppressNativeScreenshotUi) {
                                onUpdateControlCenter(controlCenterConfig.copy(suppressNativeScreenshotUi = it))
                            }
                            CustomSwitch("Show brightness slider in Shade", controlCenterConfig.showBrightnessSlider) {
                                onUpdateControlCenter(controlCenterConfig.copy(showBrightnessSlider = it))
                            }
                            CustomSwitch("Show volume slider when expanded", controlCenterConfig.showVolumeSlider) {
                                onUpdateControlCenter(controlCenterConfig.copy(showVolumeSlider = it))
                            }
                            CustomSwitch("Show Silent / Ongoing notifications section", controlCenterConfig.showSilentNotifications) {
                                onUpdateControlCenter(controlCenterConfig.copy(showSilentNotifications = it))
                            }
                            OutlinedButton(
                                onClick = onOpenControlCenter,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, EmmaColors.Teal.copy(alpha = 0.6f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Open Olvie Control Center Shade Now", color = EmmaColors.Teal, fontWeight = FontWeight.Bold)
                            }

                            CustomSectionLabel("Taskbar App Slots (Tap to swap)")
                            val tbSlots = taskbarConfig.slots.take(6).ifEmpty { TaskbarConfig.DEFAULT_TASKBAR_SLOTS }
                            tbSlots.forEachIndexed { idx, slotKey ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = EmmaColors.SurfaceElevated,
                                    border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
                                    onClick = { editingTaskbarSlot = idx },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("Bar ${idx + 1}", color = EmmaColors.Teal, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        Spacer(Modifier.width(12.dp))
                                        Text(
                                            text = LauncherCatalog.labelForDockSlot(slotKey, installedApps),
                                            color = EmmaColors.TextPrimary,
                                            fontSize = 13.5.sp,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text("Change →", color = EmmaColors.Amber, fontSize = 12.sp)
                                    }
                                }
                            }

                            Text(
                                text = "Pixel Fold tip: Long-press empty space on Google's taskbar pill and toggle 'Always show taskbar' off so Olvie Taskbar is your only floating bar.",
                                color = EmmaColors.Teal,
                                fontSize = 11.sp,
                                lineHeight = 15.5.sp
                            )
                        }

                        3 -> {
                            CustomSwitch("Enable Olvie Ambient Lock Screen", lockConfig.enabled) {
                                onUpdateLock(lockConfig.copy(enabled = it))
                            }
                            Text(
                                text = "Displays Olvie's customizable clock, Wannlabs Calendar, swipe-to-dismiss notifications, and flashlight/camera shortcuts over your Pixel lock screen while keeping your fingerprint/PIN security untouched.",
                                color = EmmaColors.TextSecondary,
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp
                            )

                            Button(
                                onClick = onPreviewLockScreen,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Orange, contentColor = EmmaColors.OnAccent),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Rounded.Lock, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Preview Olvie Lock Screen", fontWeight = FontWeight.Bold)
                            }

                            CustomSectionLabel("Lock Clock Style")
                            ChoicePillRow(
                                options = listOf("stacked" to "Stacked Pixel", "large" to "Large", "minimal" to "Minimal"),
                                selected = lockConfig.clockStyle,
                                onSelect = { onUpdateLock(lockConfig.copy(clockStyle = it)) }
                            )

                            CustomSectionLabel("Lock Screen Accent")
                            ChoicePillRow(
                                options = listOf("ember" to "Ember", "teal" to "Teal", "gold" to "Gold", "coral" to "Coral", "violet" to "Violet"),
                                selected = lockConfig.accentTheme,
                                onSelect = { onUpdateLock(lockConfig.copy(accentTheme = it)) }
                            )

                            CustomSectionLabel("Lock Screen Dim (${(lockConfig.wallpaperDimAlpha * 100).toInt()}%)")
                            Slider(
                                value = lockConfig.wallpaperDimAlpha,
                                onValueChange = { onUpdateLock(lockConfig.copy(wallpaperDimAlpha = it)) },
                                valueRange = 0.1f..0.9f,
                                colors = SliderDefaults.colors(thumbColor = EmmaColors.Amber, activeTrackColor = EmmaColors.Orange)
                            )

                            CustomSectionLabel("Bottom-Left Shortcut")
                            ChoicePillRow(
                                options = listOf("flashlight" to "Flashlight", "emma" to "Ask Olvie", "phone" to "Phone", "none" to "None"),
                                selected = lockConfig.leftQuickAction,
                                onSelect = { onUpdateLock(lockConfig.copy(leftQuickAction = it)) }
                            )

                            CustomSectionLabel("Bottom-Right Shortcut")
                            ChoicePillRow(
                                options = listOf("camera" to "Camera", "emma" to "Ask Olvie", "messages" to "Messages", "none" to "None"),
                                selected = lockConfig.rightQuickAction,
                                onSelect = { onUpdateLock(lockConfig.copy(rightQuickAction = it)) }
                            )

                            CustomSectionLabel("Custom Lock Tagline / Owner Note")
                            OutlinedTextField(
                                value = lockConfig.customTagline,
                                onValueChange = { onUpdateLock(lockConfig.copy(customTagline = it.take(80))) },
                                placeholder = { Text("e.g., Stay focused · Wannlabs", fontSize = 13.sp) },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            )

                            CustomSwitch("24-hour clock", lockConfig.use24HourClock) {
                                onUpdateLock(lockConfig.copy(use24HourClock = it))
                            }
                            CustomSwitch("Show Wannlabs Calendar event", lockConfig.showCalendarEvent) {
                                onUpdateLock(lockConfig.copy(showCalendarEvent = it))
                            }
                            CustomSwitch("Show battery & charging status", lockConfig.showBatteryStatus) {
                                onUpdateLock(lockConfig.copy(showBatteryStatus = it))
                            }

                            CustomSectionLabel("Lock Screen Notifications")
                            CustomSwitch("Show incoming notifications", lockConfig.showNotifications) {
                                onUpdateLock(lockConfig.copy(showNotifications = it))
                            }
                            CustomSwitch("Swipe left/right to dismiss (syncs with tray)", lockConfig.allowSwipeDismiss) {
                                onUpdateLock(lockConfig.copy(allowSwipeDismiss = it))
                            }
                            CustomSwitch("Show Clear All button", lockConfig.showClearAllButton) {
                                onUpdateLock(lockConfig.copy(showClearAllButton = it))
                            }
                            CustomSwitch("Hide sensitive notification text", lockConfig.hideSensitiveNotifications) {
                                onUpdateLock(lockConfig.copy(hideSensitiveNotifications = it))
                            }

                            CustomSectionLabel("Notification Display Style")
                            ChoicePillRow(
                                options = listOf("detailed" to "Detailed", "compact" to "Compact", "icons" to "Icons Only"),
                                selected = lockConfig.notificationStyle,
                                onSelect = { onUpdateLock(lockConfig.copy(notificationStyle = it)) }
                            )

                            CustomSectionLabel("Max Notifications Shown")
                            ChoicePillRow(
                                options = listOf("3" to "3", "6" to "6", "12" to "12"),
                                selected = lockConfig.maxNotifications.toString(),
                                onSelect = { onUpdateLock(lockConfig.copy(maxNotifications = it.toIntOrNull() ?: 6)) }
                            )

                            if (lockConfig.mutedPackages.isNotEmpty()) {
                                OutlinedButton(
                                    onClick = { onUpdateLock(lockConfig.copy(mutedPackages = emptyList())) },
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, EmmaColors.Border),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        "Unmute ${lockConfig.mutedPackages.size} muted app(s)",
                                        color = EmmaColors.Teal,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }

                        else -> {
                            ScreenSaverCustomizeSection(
                                config = screenSaverConfig,
                                onUpdate = onUpdateScreenSaver,
                                onPreviewScreenSaver = onPreviewScreenSaver
                            )
                        }
                    }
                }
            }
        }
    }

    editingDockSlot?.let { slotIdx ->
        AlertDialog(
            onDismissRequest = { editingDockSlot = null },
            containerColor = EmmaColors.Surface,
            title = { Text("Choose App for Dock Slot ${slotIdx + 1}", color = EmmaColors.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("EMMA BUILT-IN", color = EmmaColors.Amber, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                    LauncherCatalog.BUILTIN_DOCK_OPTIONS.forEach { (key, label) ->
                        DockOptionItem(label) {
                            val nextSlots = launcherConfig.dockSlots.toMutableList()
                            while (nextSlots.size <= slotIdx) nextSlots.add("builtin:apps")
                            nextSlots[slotIdx] = key
                            onUpdateLauncher(launcherConfig.copy(dockSlots = nextSlots))
                            editingDockSlot = null
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("WANNLABS APPS", color = EmmaColors.Teal, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                    WannlabsAppsCatalog.ALL_APPS.forEach { app ->
                        DockOptionItem(app.name) {
                            val nextSlots = launcherConfig.dockSlots.toMutableList()
                            while (nextSlots.size <= slotIdx) nextSlots.add("builtin:apps")
                            nextSlots[slotIdx] = "wl:${app.key}"
                            onUpdateLauncher(launcherConfig.copy(dockSlots = nextSlots))
                            editingDockSlot = null
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("PHONE APPS", color = EmmaColors.TextSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                    installedApps.take(40).forEach { app ->
                        DockOptionItem(app.label) {
                            val nextSlots = launcherConfig.dockSlots.toMutableList()
                            while (nextSlots.size <= slotIdx) nextSlots.add("builtin:apps")
                            nextSlots[slotIdx] = app.componentPinKey()
                            onUpdateLauncher(launcherConfig.copy(dockSlots = nextSlots))
                            editingDockSlot = null
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { editingDockSlot = null }) {
                    Text("Cancel", color = EmmaColors.TextSecondary)
                }
            }
        )
    }

    editingTaskbarSlot?.let { slotIdx ->
        AlertDialog(
            onDismissRequest = { editingTaskbarSlot = null },
            containerColor = EmmaColors.Surface,
            title = { Text("Choose App for Taskbar Slot ${slotIdx + 1}", color = EmmaColors.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("EMMA BUILT-IN", color = EmmaColors.Amber, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                    LauncherCatalog.BUILTIN_DOCK_OPTIONS.forEach { (key, label) ->
                        DockOptionItem(label) {
                            val nextSlots = taskbarConfig.slots.toMutableList()
                            while (nextSlots.size <= slotIdx) nextSlots.add("builtin:emma")
                            nextSlots[slotIdx] = key
                            onUpdateTaskbar(taskbarConfig.copy(slots = nextSlots))
                            editingTaskbarSlot = null
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("WANNLABS APPS", color = EmmaColors.Teal, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                    WannlabsAppsCatalog.ALL_APPS.forEach { app ->
                        DockOptionItem(app.name) {
                            val nextSlots = taskbarConfig.slots.toMutableList()
                            while (nextSlots.size <= slotIdx) nextSlots.add("builtin:emma")
                            nextSlots[slotIdx] = "wl:${app.key}"
                            onUpdateTaskbar(taskbarConfig.copy(slots = nextSlots))
                            editingTaskbarSlot = null
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("PHONE APPS", color = EmmaColors.TextSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                    installedApps.take(40).forEach { app ->
                        DockOptionItem(app.label) {
                            val nextSlots = taskbarConfig.slots.toMutableList()
                            while (nextSlots.size <= slotIdx) nextSlots.add("builtin:emma")
                            nextSlots[slotIdx] = app.componentPinKey()
                            onUpdateTaskbar(taskbarConfig.copy(slots = nextSlots))
                            editingTaskbarSlot = null
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { editingTaskbarSlot = null }) {
                    Text("Cancel", color = EmmaColors.TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun DockOptionItem(label: String, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = EmmaColors.SurfaceElevated,
        onClick = onClick,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(label, color = EmmaColors.TextPrimary, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp))
    }
}

@Composable
private fun CustomSectionLabel(text: String) {
    Text(text, color = EmmaColors.Amber, fontSize = 12.sp, fontWeight = FontWeight.Bold)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChoicePillRow(
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { (key, label) ->
            val isSel = selected.equals(key, ignoreCase = true)
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = if (isSel) EmmaColors.Orange.copy(alpha = 0.22f) else EmmaColors.SurfaceElevated,
                border = BorderStroke(1.dp, if (isSel) EmmaColors.Orange else EmmaColors.BorderSubtle),
                onClick = { onSelect(key) }
            ) {
                Text(
                    text = label,
                    color = if (isSel) EmmaColors.Amber else EmmaColors.TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                )
            }
        }
    }
}

@Composable
private fun CustomSwitch(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(title, color = EmmaColors.TextPrimary, fontSize = 13.5.sp, modifier = Modifier.weight(1f).padding(end = 8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedThumbColor = EmmaColors.OnAccent, checkedTrackColor = EmmaColors.Orange)
        )
    }
}
