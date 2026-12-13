package com.wannlabs.emma.launcher

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.NightlightRound
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wannlabs.emma.core.ScreenSaverConfig
import com.wannlabs.emma.ui.theme.EmmaColors

/**
 * Full Screen Saver customization panel inside Launcher Customize Studio:
 * configures Android's DreamService ("Olvie Screen Saver") plus swipe-to-dismiss notifications,
 * OLED burn-in shift, Night Dim mode, photo slideshow, and Calendar/Battery widgets.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScreenSaverCustomizeSection(
    config: ScreenSaverConfig,
    onUpdate: (ScreenSaverConfig) -> Unit,
    onPreviewScreenSaver: () -> Unit
) {
    val context = LocalContext.current

    Text(
        text = "Select 'Olvie Screen Saver' in Android Display → Screen Saver so it runs automatically while charging or docked, with live swipe-to-dismiss notifications and OLED burn-in protection.",
        color = EmmaColors.TextSecondary,
        fontSize = 11.5.sp,
        lineHeight = 16.sp
    )

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Button(
            onClick = {
                runCatching {
                    context.startActivity(Intent(Settings.ACTION_DREAM_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }.onFailure {
                    runCatching {
                        context.startActivity(Intent(Settings.ACTION_DISPLAY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }
            },
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Orange, contentColor = EmmaColors.OnAccent),
            modifier = Modifier.weight(1f)
        ) {
            Icon(Icons.Rounded.Settings, null, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(5.dp))
            Text("Set Saver", fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        OutlinedButton(
            onClick = onPreviewScreenSaver,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, EmmaColors.Teal.copy(alpha = 0.6f)),
            modifier = Modifier.weight(1f)
        ) {
            Icon(Icons.Rounded.NightlightRound, null, tint = EmmaColors.Teal, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(5.dp))
            Text("Preview", color = EmmaColors.Teal, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }

    SaverLabel("Clock Style")
    SaverChoiceRow(
        options = listOf("stacked" to "Stacked Pixel", "large" to "Large", "minimal" to "Minimal", "hidden" to "Hidden"),
        selected = config.clockStyle,
        onSelect = { onUpdate(config.copy(clockStyle = it)) }
    )

    SaverLabel("Accent Theme")
    SaverChoiceRow(
        options = listOf("ember" to "Ember", "teal" to "Teal", "gold" to "Gold", "coral" to "Coral", "violet" to "Violet"),
        selected = config.accentTheme,
        onSelect = { onUpdate(config.copy(accentTheme = it)) }
    )

    SaverLabel("Screen Saver Brightness (${(config.brightnessAlpha * 100).toInt()}%)")
    Slider(
        value = config.brightnessAlpha,
        onValueChange = { onUpdate(config.copy(brightnessAlpha = it)) },
        valueRange = 0.25f..1.0f,
        colors = SliderDefaults.colors(thumbColor = EmmaColors.Amber, activeTrackColor = EmmaColors.Orange)
    )

    SaverSwitch("Night Mode (ultra-low OLED dim)", config.nightDimMode) {
        onUpdate(config.copy(nightDimMode = it))
    }
    SaverSwitch("OLED burn-in pixel shift (every 45s)", config.burnInShiftEnabled) {
        onUpdate(config.copy(burnInShiftEnabled = it))
    }
    SaverSwitch("Ambient photo slideshow background", config.showPhotoBackground) {
        onUpdate(config.copy(showPhotoBackground = it))
    }
    SaverSwitch("24-hour clock", config.use24HourClock) {
        onUpdate(config.copy(use24HourClock = it))
    }
    SaverSwitch("Show Wannlabs Calendar event", config.showCalendarEvent) {
        onUpdate(config.copy(showCalendarEvent = it))
    }
    SaverSwitch("Show battery & charging status", config.showBatteryStatus) {
        onUpdate(config.copy(showBatteryStatus = it))
    }

    SaverLabel("Screen Saver Notifications")
    SaverSwitch("Show incoming notifications", config.showNotifications) {
        onUpdate(config.copy(showNotifications = it))
    }
    SaverSwitch("Allow swiping notifications off (syncs with tray)", config.allowSwipeDismiss) {
        onUpdate(config.copy(allowSwipeDismiss = it))
    }
    SaverSwitch("Show Clear All button", config.showClearAllButton) {
        onUpdate(config.copy(showClearAllButton = it))
    }
    SaverSwitch("Hide sensitive notification content", config.hideSensitiveNotifications) {
        onUpdate(config.copy(hideSensitiveNotifications = it))
    }

    SaverLabel("Notification Style")
    SaverChoiceRow(
        options = listOf("detailed" to "Detailed", "compact" to "Compact", "icons" to "Icons Only"),
        selected = config.notificationStyle,
        onSelect = { onUpdate(config.copy(notificationStyle = it)) }
    )

    SaverLabel("Max Notifications Shown")
    SaverChoiceRow(
        options = listOf("3" to "3", "4" to "4", "6" to "6", "10" to "10"),
        selected = config.maxNotifications.toString(),
        onSelect = { onUpdate(config.copy(maxNotifications = it.toIntOrNull() ?: 4)) }
    )

    SaverLabel("Screen Saver Tagline")
    OutlinedTextField(
        value = config.customTagline,
        onValueChange = { onUpdate(config.copy(customTagline = it.take(80))) },
        placeholder = { Text("e.g., Charging · Wannlabs Studio", fontSize = 13.sp) },
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun SaverLabel(text: String) {
    Text(text, color = EmmaColors.Amber, fontSize = 12.sp, fontWeight = FontWeight.Bold)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SaverChoiceRow(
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
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                )
            }
        }
    }
}

@Composable
private fun SaverSwitch(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(title, color = EmmaColors.TextPrimary, fontSize = 13.5.sp, modifier = Modifier.weight(1f).padding(end = 8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedThumbColor = EmmaColors.OnAccent, checkedTrackColor = EmmaColors.Orange)
        )
    }
}
