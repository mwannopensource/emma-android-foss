package com.wannlabs.emma.settings

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.EnhancedEncryption
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SimCard
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wannlabs.emma.security.TransferExportResult
import com.wannlabs.emma.security.WannamiaPhoneTransfer
import com.wannlabs.emma.security.WannamiaStorageEncryption
import com.wannlabs.emma.ui.theme.EmmaColors

@Composable
private fun hubFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = EmmaColors.Orange,
    unfocusedBorderColor = EmmaColors.Border,
    focusedTextColor = EmmaColors.TextPrimary,
    unfocusedTextColor = EmmaColors.TextPrimary,
    focusedLabelColor = EmmaColors.Amber,
    unfocusedLabelColor = EmmaColors.TextSecondary,
    cursorColor = EmmaColors.Amber
)

@Composable
internal fun WannamiaSimEsimSection(tick: Int, onRefresh: () -> Unit) {
    val ctx = LocalContext.current
    val snap = remember(tick) { WannamiaSystemManagers.inspectSimAndEsim(ctx) }
    var lpaInput by remember { mutableStateOf("") }
    val parsedLpa = remember(lpaInput) { WannamiaSystemManagers.parseLpaActivationCode(lpaInput) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingsSectionCard("SIM & eSIM Status", EmmaColors.Orange) {
            Text(
                text = "SIM State: ${snap.simStateLabel} · Carrier: ${snap.activeCarrier.ifBlank { "No Carrier" }}",
                color = EmmaColors.TextPrimary,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = if (snap.esimHardwareSupported) {
                    "eSIM Hardware (eUICC): Ready${if (snap.esimEid.isNotBlank()) " · EID …${snap.esimEid.takeLast(8)}" else ""}"
                } else {
                    "eSIM Hardware (eUICC): Device/Emulator reports physical SIM slot only (LPA transfer activates on eSIM-capable phones)"
                },
                color = EmmaColors.TextSecondary,
                fontSize = 12.sp
            )
            snap.activeSims.forEach { sim ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = EmmaColors.SurfaceElevated,
                    border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.SimCard, null, tint = EmmaColors.Amber, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${sim.displayName} (${if (sim.isEmbedded) "eSIM" else "Physical SIM"})", color = EmmaColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            Text("Slot ${sim.slotIndex + 1} · ${sim.carrierName.ifBlank { "Carrier" }} · Roaming ${if (sim.isDataRoaming) "On" else "Off"}", color = EmmaColors.TextSecondary, fontSize = 11.5.sp)
                        }
                    }
                }
            }
            SettingsActionRow(
                icon = Icons.Rounded.SimCard,
                title = "Manage SIM Cards, 5G & Data Roaming",
                subtitle = "Preferred SIM for calls/SMS/data, APN & carrier selection",
                tint = Color(0xFF34D399),
                onClick = { WannamiaSystemManagers.openSimManager(ctx) }
            )
        }

        SettingsSectionCard("Transfer or Add eSIM (GSMA LPA)", EmmaColors.Amber) {
            Text(
                "Transfer an eSIM from your old phone or enter your carrier's LPA activation code (LPA:1\$SM-DP+\$MatchingID).",
                color = EmmaColors.TextSecondary,
                fontSize = 12.sp
            )
            OutlinedTextField(
                value = lpaInput,
                onValueChange = { lpaInput = it },
                label = { Text("LPA Activation Code (optional)") },
                placeholder = { Text("LPA:1\$smdp.carrier.com\$MATCHING-ID") },
                singleLine = true,
                colors = hubFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )
            if (lpaInput.isNotBlank()) {
                Text(
                    text = if (parsedLpa != null) {
                        "Valid GSMA eSIM · SM-DP+: ${parsedLpa.smdpAddress} · ID: ${parsedLpa.matchingId}"
                    } else {
                        "Format must start with LPA:1\$<sm-dp+>\$<matching-id>"
                    },
                    color = if (parsedLpa != null) Color(0xFF4ADE80) else EmmaColors.Orange,
                    fontSize = 11.5.sp
                )
            }
            Button(
                onClick = {
                    val launched = WannamiaSystemManagers.launchEsimTransferOrAdd(ctx, lpaInput)
                    if (!launched) Toast.makeText(ctx, "No carrier eSIM manager installed on this device", Toast.LENGTH_SHORT).show()
                    onRefresh()
                },
                colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Orange, contentColor = Color(0xFF140E0B)),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.QrCodeScanner, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (parsedLpa != null) "Install eSIM Profile" else "Transfer / Scan Carrier eSIM QR", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
internal fun WannamiaVpnDnsSection(tick: Int, onRefresh: () -> Unit) {
    val ctx = LocalContext.current
    val vpn = remember(tick) { WannamiaSystemManagers.inspectVpnAndDns(ctx) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingsSectionCard("Wannamia VPN & Kill-Switch", Color(0xFF38BDF8)) {
            Text(
                text = if (vpn.vpnActive) "VPN Tunnel Active · Encrypted Traffic" else "VPN Disconnected",
                color = if (vpn.vpnActive) Color(0xFF4ADE80) else EmmaColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Always-On VPN: ${vpn.alwaysOnPackage.ifBlank { "Not configured" }} · Block non-VPN: ${if (vpn.lockdownEnabled) "ON" else "Off"}",
                color = EmmaColors.TextSecondary,
                fontSize = 12.sp
            )
            SettingsActionRow(
                icon = Icons.Rounded.VpnKey,
                title = "VPN Profiles, WireGuard & Always-On Kill-Switch",
                subtitle = "Configure IKEv2/IPSec, WireGuard, or Wannlabs private tunnel",
                tint = Color(0xFF38BDF8),
                badge = if (vpn.vpnActive) "ON" else "Setup",
                onClick = { WannamiaSystemManagers.openVpnSettings(ctx) }
            )
        }

        SettingsSectionCard("Encrypted Private DNS (DNS-over-TLS)", EmmaColors.Teal) {
            Text(
                text = "Current Mode: ${vpn.privateDnsMode}${if (vpn.privateDnsHost.isNotBlank()) " · ${vpn.privateDnsHost}" else ""}",
                color = EmmaColors.TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
            val presets = listOf(
                "Quad9 Malware Block" to "dns.quad9.net",
                "Cloudflare 1.1.1.1" to "one.one.one.one",
                "Mullvad Ad-Block" to "adblock.dns.mullvad.net",
                "Automatic (OS Default)" to null
            )
            presets.forEach { (label, host) ->
                val isSelected = (host == null && vpn.privateDnsMode != "hostname") ||
                    (host != null && vpn.privateDnsMode == "hostname" && vpn.privateDnsHost.equals(host, true))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isSelected) EmmaColors.Teal.copy(alpha = 0.16f) else EmmaColors.SurfaceElevated,
                    border = BorderStroke(1.dp, if (isSelected) EmmaColors.Teal else EmmaColors.BorderSubtle),
                    onClick = {
                        val ok = WannamiaSystemManagers.setPrivateDnsHostname(ctx, host)
                        Toast.makeText(
                            ctx,
                            if (ok) "Private DNS updated: ${host ?: "Automatic"}" else "Open Network settings to change Private DNS",
                            Toast.LENGTH_SHORT
                        ).show()
                        onRefresh()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Dns, null, tint = if (isSelected) EmmaColors.Teal else EmmaColors.TextSecondary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(label, color = EmmaColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text(host ?: "Opportunistic DoT", color = EmmaColors.TextSecondary, fontSize = 11.sp)
                        }
                        if (isSelected) Text("ACTIVE", color = EmmaColors.Teal, fontSize = 10.5.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
        }
    }
}

@Composable
internal fun WannamiaStorageEncryptionSection(tick: Int, onRefresh: () -> Unit) {
    val ctx = LocalContext.current
    val status = remember(tick) { WannamiaStorageEncryption.inspect(ctx) }
    val entries = remember(tick) { WannamiaStorageEncryption.listVaultEntries(ctx) }
    var entryName by remember { mutableStateOf("") }
    var entrySecret by remember { mutableStateOf("") }
    var decryptedPreview by remember { mutableStateOf<String?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingsSectionCard("Hardware Device Storage Encryption (FBE v2)", Color(0xFF4ADE80)) {
            Text(status.summaryLabel, color = Color(0xFF4ADE80), fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text(
                text = "Crypto State: ${status.fbeState} (${status.fbeType}) · Contents: ${status.contentsCipher} · Filenames: ${status.filenamesCipher}",
                color = EmmaColors.TextSecondary,
                fontSize = 12.sp
            )
            Text(
                text = "Hardware Keystore: ${if (status.strongBoxAvailable) "StrongBox HSM" else "TEE Hardware Keystore"} · Lock PIN Bound: ${if (status.deviceLockSecured) "Yes" else "Not Yet"}",
                color = EmmaColors.TextSecondary,
                fontSize = 12.sp
            )
            Button(
                onClick = { WannamiaStorageEncryption.openDeviceEncryptionOrLockSetup(ctx) },
                colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Orange, contentColor = Color(0xFF140E0B)),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.Lock, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    if (status.deviceLockSecured) "Update Lock Screen PIN / Biometrics" else "Bind Storage Encryption with Device PIN",
                    fontWeight = FontWeight.Bold
                )
            }
        }

        SettingsSectionCard("Wannamia AES-256-GCM Encrypted Storage Vault", EmmaColors.Amber) {
            Text(
                "Hardware-Keystore-backed AES-256-GCM vault on device storage (${status.vaultFileCount} encrypted items). Keys never leave TEE/StrongBox.",
                color = EmmaColors.TextSecondary,
                fontSize = 12.sp
            )
            OutlinedTextField(
                value = entryName,
                onValueChange = { entryName = it },
                label = { Text("Encrypted File / Note Name") },
                placeholder = { Text("recovery-keys") },
                singleLine = true,
                colors = hubFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = entrySecret,
                onValueChange = { entrySecret = it },
                label = { Text("Sensitive Data to Encrypt on Storage") },
                colors = hubFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = {
                    if (entryName.isBlank() || entrySecret.isBlank()) {
                        Toast.makeText(ctx, "Enter both a name and content to encrypt", Toast.LENGTH_SHORT).show()
                    } else {
                        val res = WannamiaStorageEncryption.encryptToVault(ctx, entryName, entrySecret.toByteArray(Charsets.UTF_8))
                        if (res.isSuccess) {
                            entryName = ""
                            entrySecret = ""
                            decryptedPreview = null
                            Toast.makeText(ctx, "Encrypted with hardware AES-256-GCM", Toast.LENGTH_SHORT).show()
                            onRefresh()
                        } else {
                            Toast.makeText(ctx, "Vault error: ${res.exceptionOrNull()?.message}", Toast.LENGTH_LONG).show()
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Amber, contentColor = Color(0xFF140E0B)),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.EnhancedEncryption, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Encrypt & Lock in Device Vault", fontWeight = FontWeight.Bold)
            }

            decryptedPreview?.let { text ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFF15221B),
                    border = BorderStroke(1.dp, Color(0xFF4ADE80).copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(text, color = Color(0xFFD1FAE5), fontSize = 12.sp, modifier = Modifier.padding(12.dp))
                }
            }

            entries.forEach { item ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = EmmaColors.SurfaceElevated,
                    border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
                    onClick = {
                        val res = WannamiaStorageEncryption.decryptFromVault(ctx, item.name)
                        decryptedPreview = res.fold(
                            onSuccess = { "${item.name}: ${String(it, Charsets.UTF_8)}" },
                            onFailure = { "Decrypt failed: ${it.message}" }
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Lock, null, tint = EmmaColors.Amber, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.name, color = EmmaColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text("${item.sizeBytes} B · AES-256-GCM (.wvault) · Tap to decrypt", color = EmmaColors.TextSecondary, fontSize = 11.sp)
                        }
                        IconButton(onClick = {
                            WannamiaStorageEncryption.deleteVaultEntry(ctx, item.name)
                            decryptedPreview = null
                            onRefresh()
                        }) {
                            Icon(Icons.Rounded.Delete, "Wipe", tint = EmmaColors.Orange, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun WannamiaPhoneTransferSection(tick: Int, onRefresh: () -> Unit) {
    val ctx = LocalContext.current
    var exported by remember { mutableStateOf<TransferExportResult?>(null) }
    var importPin by remember { mutableStateOf("") }
    var importStatus by remember { mutableStateOf<String?>(null) }
    val localBundles = remember(tick) { WannamiaPhoneTransfer.listExportedBundles(ctx) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        if (importPin.trim().length < 6) {
            importStatus = "Enter the 6-digit Pairing PIN first, then pick your .wannamia-transfer file."
            return@rememberLauncherForActivityResult
        }
        val bytes = runCatching { ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
        if (bytes == null) {
            importStatus = "Could not read selected file."
            return@rememberLauncherForActivityResult
        }
        val res = WannamiaPhoneTransfer.importEncryptedBundle(ctx, bytes, importPin.trim())
        importStatus = res.fold(
            onSuccess = { "Restored from ${it.sourceModel} (${it.sourceOs}) · Account: ${it.wannlabsEmail.ifBlank { "Local" }}" },
            onFailure = { "Decryption failed (check Pairing PIN): ${it.message}" }
        )
        onRefresh()
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingsSectionCard("Send Data to Another Phone (Zero Google Cloud)", EmmaColors.Orange) {
            Text(
                "Packages your Wannlabs account, Open Store subscriptions, launcher layout, and Wannamia Control Center config into an E2E AES-256-GCM encrypted bundle protected by a 6-digit Pairing PIN.",
                color = EmmaColors.TextSecondary,
                fontSize = 12.sp
            )
            Button(
                onClick = {
                    val res = WannamiaPhoneTransfer.exportEncryptedBundle(ctx)
                    res.onSuccess {
                        exported = it
                        onRefresh()
                    }.onFailure {
                        Toast.makeText(ctx, "Export failed: ${it.message}", Toast.LENGTH_LONG).show()
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Orange, contentColor = Color(0xFF140E0B)),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.PhoneAndroid, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Create Encrypted Transfer Bundle", fontWeight = FontWeight.Bold)
            }

            exported?.let { exp ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFF181512),
                    border = BorderStroke(1.dp, EmmaColors.Amber),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Pairing PIN: ${exp.pairingPin}", color = EmmaColors.Amber, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                        Text("File: ${exp.file.name} (${exp.bytesWritten} B · SHA-256 ${exp.sha256Short}…)", color = EmmaColors.TextSecondary, fontSize = 11.5.sp)
                        OutlinedButton(
                            onClick = { WannamiaPhoneTransfer.shareBundle(ctx, exp.file) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Share, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Send via Nearby / USB-C / Bluetooth / Wi-Fi")
                        }
                    }
                }
            }
        }

        SettingsSectionCard("Receive / Restore from Old Phone", EmmaColors.Teal) {
            OutlinedTextField(
                value = importPin,
                onValueChange = { importPin = it.filter { ch -> ch.isDigit() }.take(8) },
                label = { Text("6-Digit Pairing PIN from Old Phone") },
                singleLine = true,
                colors = hubFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = { picker.launch(arrayOf("*/*")) },
                colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Teal, contentColor = Color(0xFF061614)),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.UploadFile, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Select .wannamia-transfer Bundle & Restore", fontWeight = FontWeight.Bold)
            }
            importStatus?.let {
                Text(it, color = EmmaColors.Amber, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
            if (localBundles.isNotEmpty()) {
                Text("Saved local transfer bundles: ${localBundles.size}", color = EmmaColors.TextSecondary, fontSize = 11.5.sp)
            }
        }
    }
}

@Composable
internal fun WannamiaDevModeSection(tick: Int, onRefresh: () -> Unit) {
    val ctx = LocalContext.current
    val dev = remember(tick) { WannamiaSystemManagers.inspectDevMode(ctx) }

    SettingsSectionCard("Wannamia Developer Mode & ADB", EmmaColors.Amber) {
        Text(
            if (dev.canToggleDirectly) "Privileged Wannamia OS controls active · 1-tap instant toggles"
            else "Standard Android mode · toggles open Android Developer Options",
            color = EmmaColors.TextSecondary,
            fontSize = 12.sp
        )

        @Composable
        fun DevToggleRow(title: String, subtitle: String, checked: Boolean, onToggle: (Boolean) -> Unit) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, color = EmmaColors.TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                    Text(subtitle, color = EmmaColors.TextSecondary, fontSize = 11.5.sp)
                }
                Switch(
                    checked = checked,
                    onCheckedChange = { next ->
                        onToggle(next)
                        onRefresh()
                    },
                    colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF140E0B), checkedTrackColor = EmmaColors.Orange)
                )
            }
        }

        DevToggleRow("Developer Mode", "Unlock system debugging & profiling tools", dev.developerModeEnabled) {
            if (!WannamiaSystemManagers.setDeveloperMode(ctx, it)) WannamiaSystemManagers.openDeveloperOptions(ctx)
        }
        DevToggleRow("USB Debugging (ADB)", "Allow adb & fastboot debugging over USB-C", dev.usbDebuggingEnabled) {
            if (!WannamiaSystemManagers.setUsbDebugging(ctx, it)) WannamiaSystemManagers.openDeveloperOptions(ctx)
        }
        DevToggleRow("Wireless Debugging", "Pair adb over local Wi-Fi network", dev.wirelessDebuggingEnabled) {
            if (!WannamiaSystemManagers.setWirelessDebugging(ctx, it)) WannamiaSystemManagers.openDeveloperOptions(ctx)
        }
        DevToggleRow("Stay Awake While Charging", "Keep display on when plugged in for builds", dev.stayAwakeEnabled) {
            if (!WannamiaSystemManagers.setStayAwake(ctx, it)) WannamiaSystemManagers.openDeveloperOptions(ctx)
        }

        Spacer(Modifier.height(4.dp))
        Text("Animation Speed (${dev.animationScale}x)", color = EmmaColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            listOf("1.0x" to 1.0f, "0.5x Fast" to 0.5f, "0x Instant" to 0.0f).forEach { (label, scale) ->
                val active = kotlin.math.abs(dev.animationScale - scale) < 0.05f
                OutlinedButton(
                    onClick = {
                        WannamiaSystemManagers.setAnimationScale(ctx, scale)
                        onRefresh()
                    },
                    border = BorderStroke(1.dp, if (active) EmmaColors.Orange else EmmaColors.BorderSubtle),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(label, color = if (active) EmmaColors.Amber else EmmaColors.TextSecondary, fontSize = 11.5.sp)
                }
            }
        }

        SettingsActionRow(
            icon = Icons.Rounded.Code,
            title = "Full Android Developer Options",
            subtitle = "OEM unlocking, GPU profiling, USB defaults & logs",
            tint = EmmaColors.Amber,
            onClick = { WannamiaSystemManagers.openDeveloperOptions(ctx) }
        )
    }
}
