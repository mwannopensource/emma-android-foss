package com.wannlabs.emma.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wannlabs.emma.core.SecureBrowserPolicy
import com.wannlabs.emma.ui.theme.EmmaColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SecureBrowserSettingsCard(
    enabled: Boolean,
    antiFingerprinting: Boolean,
    blockTrackers: Boolean,
    trustedDomains: List<String>,
    onSetEnabled: (Boolean) -> Unit,
    onSetAntiFingerprint: (Boolean) -> Unit,
    onSetBlockTrackers: (Boolean) -> Unit,
    onAddTrustedDomain: (String) -> Unit,
    onRemoveTrustedDomain: (String) -> Unit
) {
    var domainDraft by remember { mutableStateOf("") }
    val context = LocalContext.current

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = EmmaColors.Surface,
        border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            SecureToggleRow(
                title = "Anti-Fingerprinting Secure Browser",
                subtitle = "Opens external links in Olvie's private multi-tab browser with Stealth device/browser masking. Wannlabs apps stay trusted with SSO.",
                checked = enabled,
                onCheckedChange = onSetEnabled
            )

            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { com.wannlabs.emma.browser.OlvieBrowserActivity.launch(context) },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Orange, contentColor = Color.White),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Open Olvie Browser", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = { com.wannlabs.emma.browser.OlvieBrowserActivity.launch(context, openSettings = true) },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.SurfaceElevated, contentColor = EmmaColors.Teal),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Full Browser Settings", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            if (enabled) {
                Spacer(Modifier.height(10.dp))
                SecureToggleRow(
                    title = "Anti-Fingerprinting Shield",
                    subtitle = "Masks WebGL GPU, Canvas, AudioContext, phone model UA & WebRTC leaks on external sites.",
                    checked = antiFingerprinting,
                    onCheckedChange = onSetAntiFingerprint
                )
                Spacer(Modifier.height(10.dp))
                SecureToggleRow(
                    title = "Block Trackers & Fingerprinting Scripts",
                    subtitle = "Blocks GA, Meta Pixel, FingerprintJS, Hotjar, Clarity & cross-site trackers.",
                    checked = blockTrackers,
                    onCheckedChange = onSetBlockTrackers
                )

                Spacer(Modifier.height(14.dp))
                Text(
                    text = "TRUSTED APPS (BYPASS ANTI-FINGERPRINTING)",
                    color = EmmaColors.TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(8.dp))

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SecureBrowserPolicy.DEFAULT_TRUSTED_DOMAINS
                        .filter { it != "127.0.0.1" }
                        .forEach { domain ->
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = EmmaColors.Teal.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, EmmaColors.Teal.copy(alpha = 0.35f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Rounded.Shield,
                                        contentDescription = null,
                                        tint = EmmaColors.Teal,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = domain,
                                        color = EmmaColors.Teal,
                                        fontSize = 11.5.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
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
                                Text(
                                    text = domain,
                                    color = EmmaColors.TextPrimary,
                                    fontSize = 11.5.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                                IconButton(
                                    onClick = { onRemoveTrustedDomain(domain) },
                                    modifier = Modifier.size(22.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = "Remove $domain",
                                        tint = EmmaColors.TextSecondary,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = domainDraft,
                        onValueChange = { domainDraft = it },
                        singleLine = true,
                        placeholder = { Text("Add trusted domain (e.g. myapp.com)", fontSize = 12.sp) },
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
                        colors = ButtonDefaults.buttonColors(
                            containerColor = EmmaColors.Orange,
                            contentColor = Color.White
                        )
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Add", modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun SecureToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, color = EmmaColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, color = EmmaColors.TextSecondary, fontSize = 12.sp, lineHeight = 16.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = EmmaColors.Teal
            )
        )
    }
}
