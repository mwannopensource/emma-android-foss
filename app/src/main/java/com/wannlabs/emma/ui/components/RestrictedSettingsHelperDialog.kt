package com.wannlabs.emma.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wannlabs.emma.core.RestrictedCapability
import com.wannlabs.emma.core.RestrictedSettingsHelper
import com.wannlabs.emma.ui.theme.EmmaColors

/**
 * Guided recovery dialog shown when Android 13-16 / GrapheneOS Enhanced Confirmation Mode (ECM)
 * blocks a sideloaded app from acquiring ROLE_SMS, ROLE_DIALER, ROLE_CALL_SCREENING, Overlay,
 * Notification Access, or Accessibility permissions.
 */
@Composable
fun RestrictedSettingsDialog(
    capability: RestrictedCapability,
    isGrapheneOs: Boolean,
    onOpenAppInfo: () -> Unit,
    onOpenDefaultApps: () -> Unit,
    onRetry: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val steps = RestrictedSettingsHelper.unlockStepsFor(capability, isGrapheneOs)
    val osHeading = if (isGrapheneOs) "GrapheneOS" else "Android 15+"

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = EmmaColors.Surface,
        icon = {
            Icon(
                imageVector = Icons.Rounded.AdminPanelSettings,
                contentDescription = null,
                tint = EmmaColors.Amber,
                modifier = Modifier.size(30.dp)
            )
        },
        title = {
            Text(
                text = "Allow Restricted Settings ($osHeading)",
                color = EmmaColors.TextPrimary,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 17.sp
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "$osHeading blocks sideloaded apps from becoming the ${capability.roleLabel} (and using SMS, Phone, Accessibility, or Notification Access) until you unlock Restricted Settings once in App info.",
                    color = EmmaColors.TextSecondary,
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp
                )
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = EmmaColors.SurfaceElevated,
                    border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        steps.forEachIndexed { idx, step ->
                            Row(
                                verticalAlignment = Alignment.Top,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "${idx + 1}.",
                                    color = EmmaColors.Amber,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 12.5.sp,
                                    modifier = Modifier.width(18.dp)
                                )
                                Text(
                                    text = step,
                                    color = EmmaColors.TextPrimary,
                                    fontSize = 12.sp,
                                    lineHeight = 16.5.sp,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
                Button(
                    onClick = onOpenAppInfo,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = EmmaColors.Orange,
                        contentColor = EmmaColors.OnAccent
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Open Olvie App Info", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (onRetry != null) {
                        OutlinedButton(
                            onClick = onRetry,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            border = BorderStroke(1.dp, EmmaColors.Teal.copy(alpha = 0.6f)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Refresh, null, tint = EmmaColors.Teal, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Try Again", color = EmmaColors.Teal, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1)
                        }
                    }
                    OutlinedButton(
                        onClick = onOpenDefaultApps,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        border = BorderStroke(1.dp, EmmaColors.Border),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = "Default Apps",
                            color = EmmaColors.TextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = EmmaColors.TextSecondary, fontWeight = FontWeight.SemiBold)
            }
        }
    )
}

/**
 * Compact inline banner shown in Messages Settings / Permissions on GrapheneOS & sideloaded
 * Android 13-16 installs so users can open App Info → Allow restricted settings in 1 tap.
 */
@Composable
fun RestrictedSettingsInlineBanner(
    capability: RestrictedCapability,
    isGrapheneOs: Boolean,
    onOpenAppInfo: () -> Unit,
    onShowGuide: () -> Unit,
    modifier: Modifier = Modifier
) {
    val label = if (isGrapheneOs) "GrapheneOS Restricted Settings" else "Sideloaded APK / GrapheneOS?"
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = EmmaColors.SurfaceElevated,
        border = BorderStroke(1.dp, EmmaColors.Amber.copy(alpha = 0.45f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = EmmaColors.Amber,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = label,
                    color = EmmaColors.Amber,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.5.sp
                )
            }
            Text(
                text = "If Android says \"App was denied access to be ${capability.roleLabel}\", open Olvie App Info → ⋮ menu (or bottom toggle) → Allow restricted settings, then tap Set Default again.",
                color = EmmaColors.TextSecondary,
                fontSize = 11.5.sp,
                lineHeight = 16.sp
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = onOpenAppInfo,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    border = BorderStroke(1.dp, EmmaColors.Orange.copy(alpha = 0.7f)),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, tint = EmmaColors.Orange, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = "Open App Info",
                        color = EmmaColors.Orange,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                OutlinedButton(
                    onClick = onShowGuide,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    border = BorderStroke(1.dp, EmmaColors.Border),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "Step-by-Step Fix",
                        color = EmmaColors.TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
