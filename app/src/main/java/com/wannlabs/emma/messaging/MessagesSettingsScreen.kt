package com.wannlabs.emma.messaging

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Sms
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
import com.wannlabs.emma.core.EmmaConfig
import com.wannlabs.emma.core.MessagesConfig
import com.wannlabs.emma.core.RestrictedCapability
import com.wannlabs.emma.core.RestrictedSettingsHelper
import com.wannlabs.emma.ui.components.RestrictedSettingsInlineBanner
import com.wannlabs.emma.ui.theme.EmmaColors

/**
 * Pure JVM-testable helper for normalized blocked-number matching & Messages thread keys.
 */
object MessagesStateHelper {
    fun normalizeAddressKey(address: String): String {
        val digits = address.filter { it.isDigit() }
        return if (digits.length >= 10) digits.takeLast(10) else address.trim().lowercase()
    }

    fun isAddressBlocked(address: String, blockedAddresses: List<String>): Boolean {
        if (address.isBlank() || blockedAddresses.isEmpty()) return false
        val target = normalizeAddressKey(address)
        return blockedAddresses.any { normalizeAddressKey(it) == target }
    }

    fun threadDraftKey(threadId: Long, addresses: List<String>): String {
        if (threadId > 0L) return "thread:$threadId"
        val normalized = addresses.map { normalizeAddressKey(it) }.filter { it.isNotBlank() }.sorted()
        return if (normalized.isNotEmpty()) "addr:${normalized.joinToString(",")}" else ""
    }
}

@Composable
fun MessagesSettingsScreen(
    config: MessagesConfig,
    isDefaultSms: Boolean,
    onUpdateConfig: (MessagesConfig) -> Unit,
    onRequestDefaultSms: () -> Unit,
    onOpenRestrictedHelp: () -> Unit = {},
    onMarkAllRead: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val provenance = remember { RestrictedSettingsHelper.inspectProvenance(context) }
    val showRestrictedHint = RestrictedSettingsHelper.shouldShowInlineRestrictedHint(
        snapshot = provenance,
        capability = RestrictedCapability.DEFAULT_SMS,
        isGrantedNow = isDefaultSms
    )
    var blockInput by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(EmmaColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Header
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
            Spacer(Modifier.width(4.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("Messages Settings", color = EmmaColors.TextPrimary, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
                Text("SMS, Rich MMS, RCS Status & Background Sync", color = EmmaColors.TextSecondary, fontSize = 11.5.sp)
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Default SMS & Background Sync
            MsgSettingsSectionHeader("DEFAULT SMS & BACKGROUND DELIVERY")
            MsgSettingsCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (isDefaultSms) Icons.Rounded.CheckCircle else Icons.Rounded.Sms,
                        contentDescription = null,
                        tint = if (isDefaultSms) EmmaColors.Teal else EmmaColors.Amber,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isDefaultSms) "Olvie Messages is Default SMS" else "Not set as Default SMS App",
                            color = EmmaColors.TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.5.sp
                        )
                        Text(
                            text = if (isDefaultSms) "Receives SMS & MMS directly in the background."
                            else "Set Olvie as default SMS to receive MMS, delete threads, and send inline replies reliably.",
                            color = EmmaColors.TextSecondary,
                            fontSize = 12.sp,
                            lineHeight = 16.sp
                        )
                    }
                }
                if (!isDefaultSms) {
                    Button(
                        onClick = onRequestDefaultSms,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Orange, contentColor = EmmaColors.OnAccent),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Set Olvie as Default SMS App", fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
                    }
                    if (showRestrictedHint) {
                        RestrictedSettingsInlineBanner(
                            capability = RestrictedCapability.DEFAULT_SMS,
                            isGrapheneOs = provenance.isGrapheneOrHardenedOs,
                            onOpenAppInfo = { RestrictedSettingsHelper.openAppInfo(context) },
                            onShowGuide = onOpenRestrictedHelp
                        )
                    }
                }

                MsgToggleRow(
                    title = "Background message sync",
                    subtitle = "Keeps SMS/MMS listener active so new texts update immediately even when Olvie is minimized.",
                    checked = config.backgroundSyncEnabled,
                    onCheckedChange = { onUpdateConfig(config.copy(backgroundSyncEnabled = it)) }
                )
                MsgToggleRow(
                    title = "Incoming message notifications",
                    subtitle = "Show heads-up alerts with quick inline Reply and Mark Read.",
                    checked = config.notificationsEnabled,
                    onCheckedChange = { onUpdateConfig(config.copy(notificationsEnabled = it)) }
                )
                MsgToggleRow(
                    title = "Notify even when not Default SMS",
                    subtitle = "Still capture and alert incoming texts while another SMS app is default.",
                    checked = config.notifyWhenNotDefaultSms,
                    onCheckedChange = { onUpdateConfig(config.copy(notifyWhenNotDefaultSms = it)) }
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                val intent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
                                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                    putExtra(Settings.EXTRA_CHANNEL_ID, EmmaConfig.NOTIFICATION_CHANNEL_MESSAGES)
                                }
                                context.startActivity(intent)
                            }.onFailure {
                                runCatching {
                                    context.startActivity(
                                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                    )
                                }
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        border = BorderStroke(1.dp, EmmaColors.Border),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.NotificationsActive, null, tint = EmmaColors.Amber, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Sound & Alerts", color = EmmaColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = onMarkAllRead,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        border = BorderStroke(1.dp, EmmaColors.Teal.copy(alpha = 0.55f)),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Mark All Read", color = EmmaColors.Teal, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, textAlign = TextAlign.Center)
                    }
                }
            }

            // 2. RCS & Rich Messaging
            MsgSettingsSectionHeader("RCS & RICH MESSAGING (MMS)")
            MsgSettingsCard(borderColor = EmmaColors.Teal.copy(alpha = 0.4f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Info, null, tint = EmmaColors.Teal, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Carrier RCS Status & Rich MMS", color = EmmaColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                        Text(
                            text = "Rich MMS + Group MMS + Link Previews active",
                            color = EmmaColors.Teal,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                Text(
                    text = "Android restricts Carrier Jibe RCS exclusively to Google Messages (Google does not expose a public RCS API to open-source SMS apps). To make sure texts from RCS contacts never get stuck on Google's servers, turn off RCS Chats in Google Messages or deregister your number — Olvie automatically handles HD photos, videos, PDFs, group chats, and rich link previews over carrier MMS.",
                    color = EmmaColors.TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )
                OutlinedButton(
                    onClick = {
                        val openedGoogleMessages = runCatching {
                            val launch = context.packageManager.getLaunchIntentForPackage("com.google.android.apps.messaging")
                            if (launch != null) {
                                context.startActivity(launch)
                                true
                            } else false
                        }.getOrDefault(false)
                        if (!openedGoogleMessages) {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://messages.google.com/disable-chat")))
                            }
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    border = BorderStroke(1.dp, EmmaColors.Teal.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Manage / Disable Carrier RCS Interop",
                        color = EmmaColors.Teal,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }

                MsgToggleRow(
                    title = "Auto-download MMS",
                    subtitle = "Automatically retrieve incoming photo, video, file, and group MMS messages.",
                    checked = config.autoDownloadMms,
                    onCheckedChange = { onUpdateConfig(config.copy(autoDownloadMms = it)) }
                )
                MsgToggleRow(
                    title = "Group MMS replies",
                    subtitle = "Send group messages as MMS so everyone stays in one shared thread.",
                    checked = config.groupMmsEnabled,
                    onCheckedChange = { onUpdateConfig(config.copy(groupMmsEnabled = it)) }
                )
                MsgToggleRow(
                    title = "Rich link previews",
                    subtitle = "Fetch clean OpenGraph title & image previews for web links inside conversations.",
                    checked = config.richLinkPreviewsEnabled,
                    onCheckedChange = { onUpdateConfig(config.copy(richLinkPreviewsEnabled = it)) }
                )
                MsgToggleRow(
                    title = "SMS delivery reports",
                    subtitle = "Request carrier delivery confirmation when sending SMS messages.",
                    checked = config.deliveryReportsEnabled,
                    onCheckedChange = { onUpdateConfig(config.copy(deliveryReportsEnabled = it)) }
                )
            }

            // 3. Emma AI & Smishing Shield
            MsgSettingsSectionHeader("EMMA AI & SPAM SHIELD")
            MsgSettingsCard {
                MsgToggleRow(
                    title = "Olvie Smart Replies",
                    subtitle = "Show 1-tap style-matched reply suggestions inside threads.",
                    checked = config.smartRepliesEnabled,
                    onCheckedChange = { onUpdateConfig(config.copy(smartRepliesEnabled = it)) }
                )
                MsgToggleRow(
                    title = "Smishing & phishing alerts",
                    subtitle = "Flag suspicious links and known scam patterns inside incoming texts.",
                    checked = config.spamFilterEnabled,
                    onCheckedChange = { onUpdateConfig(config.copy(spamFilterEnabled = it)) }
                )
            }

            // 4. Blocked Senders & Archived/Draft Maintenance
            MsgSettingsSectionHeader("BLOCKED SENDERS & STORAGE")
            MsgSettingsCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Block, null, tint = EmmaColors.Danger, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Blocked Numbers (${config.blockedAddresses.size})", color = EmmaColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = blockInput,
                        onValueChange = { blockInput = it },
                        placeholder = { Text("Phone number or short code", fontSize = 12.5.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            val clean = blockInput.trim()
                            if (clean.isNotBlank() && !MessagesStateHelper.isAddressBlocked(clean, config.blockedAddresses)) {
                                onUpdateConfig(config.copy(blockedAddresses = config.blockedAddresses + clean))
                                blockInput = ""
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Orange, contentColor = EmmaColors.OnAccent)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Block", modifier = Modifier.size(18.dp))
                    }
                }
                config.blockedAddresses.forEach { addr ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = EmmaColors.SurfaceElevated,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(addr, color = EmmaColors.TextPrimary, fontSize = 13.sp, modifier = Modifier.weight(1f))
                            IconButton(
                                onClick = {
                                    onUpdateConfig(config.copy(blockedAddresses = config.blockedAddresses.filterNot { it == addr }))
                                },
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, "Unblock", tint = EmmaColors.TextSecondary, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            onUpdateConfig(config.copy(archivedThreadIds = emptyList()))
                            Toast.makeText(context, "All archived chats restored.", Toast.LENGTH_SHORT).show()
                        },
                        enabled = config.archivedThreadIds.isNotEmpty(),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        border = BorderStroke(1.dp, EmmaColors.Border),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = "Unarchive (${config.archivedThreadIds.size})",
                            color = EmmaColors.TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            onUpdateConfig(config.copy(draftsByThreadKey = emptyMap()))
                            Toast.makeText(context, "Saved drafts cleared.", Toast.LENGTH_SHORT).show()
                        },
                        enabled = config.draftsByThreadKey.isNotEmpty(),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        border = BorderStroke(1.dp, EmmaColors.Danger.copy(alpha = 0.5f)),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = "Clear Drafts (${config.draftsByThreadKey.size})",
                            color = EmmaColors.Danger,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun MsgSettingsSectionHeader(title: String) {
    Text(
        text = title,
        color = EmmaColors.Amber,
        fontSize = 11.5.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.8.sp,
        modifier = Modifier.padding(start = 4.dp)
    )
}

@Composable
private fun MsgSettingsCard(
    borderColor: androidx.compose.ui.graphics.Color = EmmaColors.BorderSubtle,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = EmmaColors.Surface,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            content()
        }
    }
}

@Composable
private fun MsgToggleRow(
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
