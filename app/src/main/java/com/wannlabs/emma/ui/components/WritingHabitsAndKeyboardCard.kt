package com.wannlabs.emma.ui.components

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wannlabs.emma.core.ContactAutoReplyRule
import com.wannlabs.emma.core.EmmaApp
import com.wannlabs.emma.core.WritingHabitProfileLocal
import com.wannlabs.emma.ui.theme.EmmaColors

/**
 * Clean settings section for Emma Keyboard (including Pixel Fold split layout, key size,
 * letter pop-up tap effects) and writing style / contact rules.
 */
@Composable
fun EmmaKeyboardAndHabitsSection(
    profile: WritingHabitProfileLocal,
    habitSummary: String,
    onSetLearningEnabled: (Boolean) -> Unit,
    onSetDefaultRegister: (String) -> Unit,
    onAddContactRule: (ContactAutoReplyRule) -> Unit,
    onRemoveContactRule: (String) -> Unit,
    onResetHabits: () -> Unit
) {
    val context = LocalContext.current
    val storage = remember { EmmaApp.containerOf(context).storage }
    var kbPrefs by remember { mutableStateOf(storage.getKeyboardPreferences()) }

    val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
    val enabledImes = runCatching { imm?.enabledInputMethodList.orEmpty() }.getOrDefault(emptyList())
    val keyboardEnabled = enabledImes.any { it.packageName == context.packageName }

    var newContactName by remember { mutableStateOf("") }
    var newContactRegister by remember { mutableStateOf("non_professional") }
    var newContactAutoMode by remember { mutableStateOf("suggest_only") }

    fun updateKbPrefs(next: com.wannlabs.emma.core.KeyboardPreferences) {
        kbPrefs = next
        storage.setKeyboardPreferences(next)
    }

    // 1. Emma Keyboard Setup & Foldable Split Mode Card
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = EmmaColors.Surface,
        border = BorderStroke(1.dp, if (keyboardEnabled) EmmaColors.Teal.copy(alpha = 0.45f) else EmmaColors.BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Keyboard, contentDescription = null, tint = EmmaColors.Orange, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Olvie Keyboard", color = EmmaColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text(
                        text = if (keyboardEnabled) "Enabled · Supports Pixel Fold split layout & animated key pop-ups."
                        else "Enable Olvie Keyboard for unfolded split layout, bigger keys, letter pop-ups & Privacy Shield.",
                        color = EmmaColors.TextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 16.sp
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { runCatching { context.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) } },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Orange, contentColor = EmmaColors.OnAccent),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = if (keyboardEnabled) "Manage Keyboards" else "1. Enable Keyboard",
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
                OutlinedButton(
                    onClick = { runCatching { imm?.showInputMethodPicker() } },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    border = BorderStroke(1.dp, EmmaColors.Teal.copy(alpha = 0.7f)),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "2. Switch Keyboard",
                        color = EmmaColors.Teal,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
            }

            // Foldable Split Mode Selector
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Foldable & Tablet Layout", color = EmmaColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                SegmentedChoiceRow(
                    options = listOf("auto" to "Auto Split", "split" to "Always Split", "full" to "Full Width"),
                    selected = kbPrefs.layoutMode,
                    onSelect = { updateKbPrefs(kbPrefs.copy(layoutMode = it)) }
                )
            }

            // Key Height Selector
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Key Size", color = EmmaColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                val sizeKey = when {
                    kbPrefs.keyHeightScale >= 1.12f -> "xl"
                    kbPrefs.keyHeightScale >= 1.03f -> "large"
                    else -> "normal"
                }
                SegmentedChoiceRow(
                    options = listOf("normal" to "Standard", "large" to "Large", "xl" to "Extra Large"),
                    selected = sizeKey,
                    onSelect = { key ->
                        val scale = when (key) {
                            "xl" -> 1.16f
                            "large" -> 1.08f
                            else -> 1.0f
                        }
                        updateKbPrefs(kbPrefs.copy(keyHeightScale = scale))
                    }
                )
            }

            KeyboardToggleRow(
                title = "Pop-up letter on keypress",
                subtitle = "Shows a floating animated letter balloon above each tapped key.",
                checked = kbPrefs.keyPopupEnabled,
                onCheckedChange = { updateKbPrefs(kbPrefs.copy(keyPopupEnabled = it)) }
            )
            KeyboardToggleRow(
                title = "Number row on folded screen",
                subtitle = "Shows 1–0 row above letters in compact phone mode (split mode uses top-right superscripts).",
                checked = kbPrefs.showNumberRowInCompact,
                onCheckedChange = { updateKbPrefs(kbPrefs.copy(showNumberRowInCompact = it)) }
            )
            KeyboardToggleRow(
                title = "Haptic vibration on tap",
                subtitle = "Subtle tactile click on every key press.",
                checked = kbPrefs.hapticFeedbackEnabled,
                onCheckedChange = { updateKbPrefs(kbPrefs.copy(hapticFeedbackEnabled = it)) }
            )

            OutlinedButton(
                onClick = { openSpellCheckerSettings(context) },
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                border = BorderStroke(1.dp, EmmaColors.Border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Set Olvie as System Spell Checker",
                    color = EmmaColors.Amber,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }
        }
    }

    Spacer(Modifier.height(14.dp))

    // 2. Writing Style & Per-Contact Rules Card
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = EmmaColors.Surface,
        border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            KeyboardToggleRow(
                title = "Learn my writing style",
                subtitle = habitSummary,
                checked = profile.learningEnabled,
                onCheckedChange = onSetLearningEnabled
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Default Writing Tone", color = EmmaColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                SegmentedChoiceRow(
                    options = listOf("auto" to "Auto", "professional" to "Professional", "non_professional" to "Casual"),
                    selected = profile.defaultRegister,
                    onSelect = onSetDefaultRegister
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Per-Contact Reply Rules", color = EmmaColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                Text(
                    text = "Financial, legal, password, and urgent messages always pause for your approval.",
                    color = EmmaColors.TextSecondary,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp
                )
                OutlinedTextField(
                    value = newContactName,
                    onValueChange = { newContactName = it },
                    placeholder = { Text("Contact name (e.g. Jordan or Mom)", fontSize = 12.5.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            newContactRegister = if (newContactRegister == "professional") "non_professional" else "professional"
                        },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 9.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = if (newContactRegister == "professional") "Tone: Pro" else "Tone: Casual",
                            fontSize = 12.sp,
                            color = EmmaColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            newContactAutoMode = if (newContactAutoMode == "suggest_only") "auto_reply_safe" else "suggest_only"
                        },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 9.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = if (newContactAutoMode == "auto_reply_safe") "Auto-Reply" else "Suggest Only",
                            fontSize = 12.sp,
                            color = if (newContactAutoMode == "auto_reply_safe") EmmaColors.Amber else EmmaColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }
                }
                Button(
                    onClick = {
                        val clean = newContactName.trim()
                        if (clean.isNotEmpty()) {
                            onAddContactRule(
                                ContactAutoReplyRule(
                                    contactKey = clean.lowercase(),
                                    displayName = clean,
                                    relationship = if (newContactRegister == "professional") "client" else "friend",
                                    preferredRegister = newContactRegister,
                                    autoReplyMode = newContactAutoMode
                                )
                            )
                            newContactName = ""
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Orange.copy(alpha = 0.22f), contentColor = EmmaColors.Amber),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Save Contact Rule", fontWeight = FontWeight.Bold, fontSize = 12.5.sp, maxLines = 1)
                }
            }

            if (profile.contactRules.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    profile.contactRules.forEach { rule ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = EmmaColors.SurfaceElevated,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(rule.displayName, color = EmmaColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                    val regLabel = if (rule.preferredRegister == "professional") "Professional" else "Casual"
                                    val modeLabel = if (rule.autoReplyMode == "auto_reply_safe") "Auto-Reply Safe" else "Suggest Only"
                                    Text("$regLabel · $modeLabel", color = EmmaColors.TextSecondary, fontSize = 11.5.sp)
                                }
                                IconButton(onClick = { onRemoveContactRule(rule.contactKey) }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove rule", tint = EmmaColors.TextSecondary, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = onResetHabits,
                border = BorderStroke(1.dp, EmmaColors.Danger.copy(alpha = 0.55f)),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Clear Learned Writing Data",
                    color = EmmaColors.Danger,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun SegmentedChoiceRow(
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        options.forEach { (id, label) ->
            val isSelected = selected == id
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (isSelected) EmmaColors.Orange.copy(alpha = 0.22f) else EmmaColors.SurfaceElevated,
                border = BorderStroke(1.dp, if (isSelected) EmmaColors.Orange else EmmaColors.BorderSubtle),
                onClick = { onSelect(id) },
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = label,
                        color = if (isSelected) EmmaColors.Amber else EmmaColors.TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
private fun KeyboardToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, color = EmmaColors.TextPrimary, fontWeight = FontWeight.Medium, fontSize = 13.5.sp)
            Text(subtitle, color = EmmaColors.TextSecondary, fontSize = 11.5.sp, lineHeight = 16.sp)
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

private fun openSpellCheckerSettings(context: Context) {
    val candidates = listOf(
        Intent("android.settings.SPELL_CHECKER_SETTINGS"),
        Intent().setClassName(
            "com.android.settings",
            "com.android.settings.Settings\$SpellCheckersSettingsActivity"
        ),
        Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)
    )
    for (intent in candidates) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(intent) }.isSuccess) return
    }
}
