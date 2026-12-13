package com.wannlabs.emma.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.clickable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.wannlabs.emma.api.ParsedPairingQr
import com.wannlabs.emma.ui.EmmaUiState
import com.wannlabs.emma.ui.theme.EmmaColors

@Composable
fun RemoteModeDialog(
    state: EmmaUiState,
    onScan: () -> Unit,
    onPair: (hostUrl: String, code: String) -> Unit,
    onPairFromQr: (ParsedPairingQr) -> Unit,
    onToggleRemoteMode: (Boolean) -> Unit,
    onRunCommand: (String) -> Unit,
    onUnpair: () -> Unit,
    onDismiss: () -> Unit
) {
    var showAdvancedUrl by remember { mutableStateOf(false) }
    var customHostUrl by remember { mutableStateOf("") }
    var pairingCode by remember { mutableStateOf("") }
    var quickCmd by remember { mutableStateOf("") }
    var qrScannerOpen by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (!state.remotePaired && !state.remoteScanning && !state.remoteConnecting) onScan()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            shape = RoundedCornerShape(24.dp),
            color = EmmaColors.Surface,
            border = BorderStroke(1.dp, if (state.remoteModeEnabled) EmmaColors.Teal else EmmaColors.Border)
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.Computer,
                        contentDescription = null,
                        tint = if (state.remoteModeEnabled) EmmaColors.Teal else EmmaColors.Amber
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Remote Mode (Olvie Desktop)",
                            color = EmmaColors.TextPrimary,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 17.sp
                        )
                        Text(
                            text = if (state.remotePaired) {
                                "Paired with ${state.remoteDesktopName}"
                            } else {
                                "Connect to Standalone Olvie Desktop on your Mac/PC"
                            },
                            color = if (state.remotePaired) EmmaColors.Teal else EmmaColors.TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = EmmaColors.TextSecondary)
                    }
                }

                Spacer(Modifier.height(14.dp))

                if (state.remotePaired) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = EmmaColors.SurfaceElevated,
                        border = BorderStroke(1.dp, if (state.remoteModeEnabled) EmmaColors.Teal else EmmaColors.BorderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Route Olvie to Desktop", color = EmmaColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text(
                                    text = "Connected to ${state.remoteDesktopName}",
                                    color = EmmaColors.Teal,
                                    fontSize = 11.sp
                                )
                            }
                            Switch(
                                checked = state.remoteModeEnabled,
                                onCheckedChange = onToggleRemoteMode,
                                colors = SwitchDefaults.colors(checkedTrackColor = EmmaColors.Teal)
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    Text("Quick Desktop Terminal", color = EmmaColors.Amber, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = quickCmd,
                            onValueChange = { quickCmd = it },
                            placeholder = { Text("git status, yarn build…", fontSize = 13.sp) },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = EmmaColors.Teal,
                                unfocusedBorderColor = EmmaColors.BorderSubtle,
                                focusedTextColor = EmmaColors.TextPrimary,
                                unfocusedTextColor = EmmaColors.TextPrimary
                            ),
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                if (quickCmd.isNotBlank()) {
                                    onRunCommand(quickCmd.trim())
                                    quickCmd = ""
                                    onDismiss()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Teal, contentColor = EmmaColors.OnAccent),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Rounded.Terminal, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = { qrScannerOpen = true },
                        enabled = !state.remoteConnecting,
                        modifier = Modifier.fillMaxWidth(),
                        border = BorderStroke(1.dp, EmmaColors.Amber.copy(alpha = 0.45f)),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        if (state.remoteConnecting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = EmmaColors.Amber
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Connecting…", color = EmmaColors.Amber)
                        } else {
                            Icon(
                                Icons.Rounded.QrCodeScanner,
                                contentDescription = null,
                                tint = EmmaColors.Amber,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Scan QR to Reconnect / Switch Mac", color = EmmaColors.Amber)
                        }
                    }

                    if (!state.remoteError.isNullOrBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(state.remoteError, color = EmmaColors.Danger, fontSize = 12.sp)
                    }

                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = onUnpair,
                        modifier = Modifier.fillMaxWidth(),
                        border = BorderStroke(1.dp, EmmaColors.Danger.copy(alpha = 0.5f)),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.LinkOff, contentDescription = null, tint = EmmaColors.Danger, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Disconnect & Unpair Desktop", color = EmmaColors.Danger)
                    }
                } else {
                    Button(
                        onClick = { qrScannerOpen = true },
                        enabled = !state.remoteConnecting,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = EmmaColors.Orange,
                            contentColor = EmmaColors.OnAccent
                        ),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        if (state.remoteConnecting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = EmmaColors.OnAccent
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Connecting to Desktop…", fontWeight = FontWeight.Bold)
                        } else {
                            Icon(
                                Icons.Rounded.QrCodeScanner,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Scan QR Code on Desktop", fontWeight = FontWeight.Bold)
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        HorizontalDivider(modifier = Modifier.weight(1f), color = EmmaColors.BorderSubtle)
                        Text(
                            text = "  OR ENTER CODE  ",
                            color = EmmaColors.TextSecondary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        HorizontalDivider(modifier = Modifier.weight(1f), color = EmmaColors.BorderSubtle)
                    }

                    Spacer(Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = EmmaColors.SurfaceElevated,
                        border = BorderStroke(
                            1.dp,
                            if (state.discoveredDesktopName != null) EmmaColors.Teal.copy(alpha = 0.55f) else EmmaColors.BorderSubtle
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = when {
                                        state.remoteScanning -> "Searching Wi-Fi for Olvie Desktop…"
                                        state.discoveredDesktopName != null -> "Found ${state.discoveredDesktopName} on Wi-Fi"
                                        else -> "Open Olvie Desktop on your computer"
                                    },
                                    color = if (state.discoveredDesktopName != null) EmmaColors.Teal else EmmaColors.TextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            if (state.remoteScanning) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = EmmaColors.Amber)
                            } else {
                                Text(
                                    text = "Rescan",
                                    color = EmmaColors.Amber,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clickable(onClick = onScan)
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = pairingCode,
                        onValueChange = { pairingCode = it.filter { ch -> ch.isDigit() }.take(6) },
                        label = { Text("6-Digit Pairing Code") },
                        placeholder = { Text("123456") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = EmmaColors.Orange,
                            unfocusedBorderColor = EmmaColors.BorderSubtle,
                            focusedTextColor = EmmaColors.TextPrimary,
                            unfocusedTextColor = EmmaColors.TextPrimary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = if (showAdvancedUrl) "Hide custom address" else "Connecting remotely? Enter custom address",
                        color = EmmaColors.TextSecondary,
                        fontSize = 12.sp,
                        modifier = Modifier.clickable { showAdvancedUrl = !showAdvancedUrl }
                    )

                    if (showAdvancedUrl) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = customHostUrl,
                            onValueChange = { customHostUrl = it },
                            label = { Text("Custom Desktop Address") },
                            placeholder = { Text("https://my-desktop.ts.net") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = EmmaColors.Orange,
                                unfocusedBorderColor = EmmaColors.BorderSubtle,
                                focusedTextColor = EmmaColors.TextPrimary,
                                unfocusedTextColor = EmmaColors.TextPrimary
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    if (!state.remoteError.isNullOrBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(state.remoteError, color = EmmaColors.Danger, fontSize = 12.sp)
                    }

                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = { onPair(customHostUrl, pairingCode) },
                        enabled = !state.remoteConnecting && pairingCode.length == 6 &&
                            (customHostUrl.isNotBlank() || !state.discoveredDesktopUrl.isNullOrBlank()),
                        modifier = Modifier.fillMaxWidth(),
                        border = BorderStroke(1.dp, EmmaColors.Orange.copy(alpha = 0.6f)),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        if (state.remoteConnecting) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = EmmaColors.Orange)
                        } else {
                            Text("Pair with 6-Digit Code", color = EmmaColors.Amber, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }

    if (qrScannerOpen) {
        QrScannerDialog(
            onScanned = { parsed ->
                qrScannerOpen = false
                onPairFromQr(parsed)
            },
            onDismiss = { qrScannerOpen = false }
        )
    }
}
