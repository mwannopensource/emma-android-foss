package com.wannlabs.emma.passkeys

import android.app.KeyguardManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.credentials.CredentialManager
import android.credentials.GetCredentialException
import android.credentials.GetCredentialRequest
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.OutcomeReceiver
import android.provider.Settings
import android.view.autofill.AutofillManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Password
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wannlabs.emma.ui.theme.EmmaColors
import com.wannlabs.emma.ui.theme.EmmaTheme
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * Emma Passkeys & Encrypted Password Vault.
 * - Uses existing Google Passkeys seamlessly via Android 14+ CredentialManager & side-by-side providers
 * - Registers EmmaAutofillService so Android autofills your vault across Chrome and apps
 * - Direct Google Password Manager CSV importer/exporter + RFC 6238 live 6-digit 2FA TOTP codes
 * - Hardware-backed AndroidKeyStore EC P-256 passkey management + guided Google Passkey transfer assistant
 */
class EmmaPasskeysActivity : ComponentActivity() {

    private var unlocked = mutableStateOf(false)

    @Suppress("DEPRECATION")
    private val unlockLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        if (res.resultCode == RESULT_OK) {
            unlocked.value = true
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val km = getSystemService(KeyguardManager::class.java)
        if (km == null || !km.isDeviceSecure) {
            unlocked.value = true
        }

        val vault = EmmaPasskeyVault(this)

        setContent {
            EmmaTheme {
                if (!unlocked.value) {
                    VaultLockGate(
                        onUnlock = { promptDeviceUnlock() },
                        onClose = { finish() }
                    )
                } else {
                    EmmaPasskeysScreen(
                        vault = vault,
                        isEmmaAutofillEnabled = isEmmaAutofillSelected(),
                        onCopy = { label, value ->
                            val cm = getSystemService(ClipboardManager::class.java)
                            cm?.setPrimaryClip(ClipData.newPlainText(label, value))
                            Toast.makeText(this, "$label copied", Toast.LENGTH_SHORT).show()
                        },
                        onEnableEmmaAutofill = { requestSetEmmaAutofill() },
                        onOpenAndroidCredentialSettings = { openAndroidPasskeySettings() },
                        onTriggerSystemPasskeyPrompt = { invokeNativeGooglePasskeyPrompt() },
                        onOpenUrl = { url ->
                            runCatching {
                                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }
                        },
                        onClose = { finish() }
                    )
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun promptDeviceUnlock() {
        val km = getSystemService(KeyguardManager::class.java)
        val intent = km?.createConfirmDeviceCredentialIntent(
            "Unlock Olvie Passkeys & Vault",
            "Verify your fingerprint, face, or PIN to access saved passkeys and passwords."
        )
        if (intent != null) {
            unlockLauncher.launch(intent)
        } else {
            unlocked.value = true
        }
    }

    private fun isEmmaAutofillSelected(): Boolean = runCatching {
        val afm = getSystemService(AutofillManager::class.java)
        afm?.hasEnabledAutofillServices() == true
    }.getOrDefault(false)

    private fun requestSetEmmaAutofill() {
        val ok = runCatching {
            val intent = Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE).apply {
                data = Uri.parse("package:$packageName")
            }
            startActivity(intent)
            true
        }.getOrDefault(false)
        if (!ok) openAndroidPasskeySettings()
    }

    private fun openAndroidPasskeySettings() {
        val actions = listOf(
            "android.settings.CREDENTIAL_PROVIDER",
            Settings.ACTION_SYNC_SETTINGS,
            Settings.ACTION_SECURITY_SETTINGS
        )
        for (a in actions) {
            val ok = runCatching {
                startActivity(Intent(a).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            }.getOrDefault(false)
            if (ok) return
        }
    }

    private fun invokeNativeGooglePasskeyPrompt() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            Toast.makeText(this, "Android 14+ is required for native Credential Manager passkeys.", Toast.LENGTH_LONG).show()
            openAndroidPasskeySettings()
            return
        }
        runCatching {
            val cm = getSystemService(CredentialManager::class.java)
            if (cm == null) {
                openAndroidPasskeySettings()
                return
            }
            // Query Android's Credential Manager (surfaces active Google Password Manager passkeys!)
            val reqJson = """{"challenge":"d2FubmxhYnMtZW1tYS1wYXNza2V5LWNoZWNr","rpId":"wannlabs.com","userVerification":"preferred"}"""
            val credData = Bundle().apply {
                putString("androidx.credentials.BUNDLE_KEY_REQUEST_JSON", reqJson)
            }
            val option = android.credentials.CredentialOption.Builder(
                "androidx.credentials.TYPE_PUBLIC_KEY_CREDENTIAL",
                credData,
                credData
            ).build()
            val request = GetCredentialRequest.Builder(Bundle())
                .addCredentialOption(option)
                .build()
            cm.getCredential(
                this,
                request,
                CancellationSignal(),
                mainExecutor,
                object : OutcomeReceiver<android.credentials.GetCredentialResponse, GetCredentialException> {
                    override fun onResult(result: android.credentials.GetCredentialResponse) {
                        Toast.makeText(
                            this@EmmaPasskeysActivity,
                            "Google / Android Passkey verified (${result.credential.type})!",
                            Toast.LENGTH_LONG
                        ).show()
                    }

                    override fun onError(error: GetCredentialException) {
                        Toast.makeText(
                            this@EmmaPasskeysActivity,
                            error.message ?: "No passkey found for wannlabs.com yet — add Google & Olvie providers in Passwords & Passkeys settings.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            )
        }.onFailure {
            openAndroidPasskeySettings()
        }
    }
}

@Composable
private fun VaultLockGate(onUnlock: () -> Unit, onClose: () -> Unit) {
    LaunchedEffect(Unit) { onUnlock() }
    Surface(modifier = Modifier.fillMaxSize(), color = EmmaColors.Background) {
        Column(
            modifier = Modifier.fillMaxSize().padding(28.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(Icons.Rounded.Fingerprint, null, tint = EmmaColors.Amber, modifier = Modifier.size(64.dp))
            Spacer(Modifier.height(14.dp))
            Text("Olvie Passkeys & Vault", color = EmmaColors.TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
            Spacer(Modifier.height(6.dp))
            Text("Protected with Android Keystore AES-256-GCM + device biometrics.", color = EmmaColors.TextSecondary, fontSize = 13.sp)
            Spacer(Modifier.height(22.dp))
            Button(
                onClick = onUnlock,
                colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Orange, contentColor = EmmaColors.OnAccent)
            ) {
                Icon(Icons.Rounded.Lock, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text("Unlock Vault", fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = onClose) { Text("Back", color = EmmaColors.TextSecondary) }
        }
    }
}

@Composable
private fun EmmaPasskeysScreen(
    vault: EmmaPasskeyVault,
    isEmmaAutofillEnabled: Boolean,
    onCopy: (String, String) -> Unit,
    onEnableEmmaAutofill: () -> Unit,
    onOpenAndroidCredentialSettings: () -> Unit,
    onTriggerSystemPasskeyPrompt: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onClose: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var tab by remember { mutableIntStateOf(0) } // 0=Passkeys, 1=Passwords & 2FA, 2=Transfer from Google
    var query by remember { mutableStateOf("") }
    var refreshTick by remember { mutableIntStateOf(0) }
    var passwords by remember(refreshTick) { mutableStateOf(vault.listPasswords()) }
    var passkeys by remember(refreshTick) { mutableStateOf(vault.listPasskeys()) }
    var nowSec by remember { mutableLongStateOf(System.currentTimeMillis() / 1000L) }
    var showAddPassword by remember { mutableStateOf(false) }
    var showAddPasskey by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000L)
            nowSec = System.currentTimeMillis() / 1000L
        }
    }

    val importCsvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            val csv = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
            val parsed = PasskeyVaultHelper.parseGooglePasswordsCsv(csv)
            val added = vault.importPasswords(parsed)
            refreshTick += 1
            Toast.makeText(context, "Imported $added credentials from Google CSV (${parsed.size} read)", Toast.LENGTH_LONG).show()
            tab = 1
        }.onFailure {
            Toast.makeText(context, "Import failed: ${it.message}", Toast.LENGTH_LONG).show()
        }
    }

    val exportCsvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            val csv = PasskeyVaultHelper.exportToGoogleCsv(vault.listPasswords())
            context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(csv) }
            Toast.makeText(context, "Exported ${passwords.size} accounts to CSV", Toast.LENGTH_SHORT).show()
        }.onFailure {
            Toast.makeText(context, "Export failed: ${it.message}", Toast.LENGTH_LONG).show()
        }
    }

    val filteredPasswords = remember(passwords, query) {
        val q = query.trim().lowercase(Locale.US)
        if (q.isBlank()) passwords
        else passwords.filter {
            it.title.lowercase(Locale.US).contains(q) ||
                it.domain.lowercase(Locale.US).contains(q) ||
                it.username.lowercase(Locale.US).contains(q)
        }
    }
    val filteredPasskeys = remember(passkeys, query) {
        val q = query.trim().lowercase(Locale.US)
        if (q.isBlank()) passkeys
        else passkeys.filter {
            it.rpId.lowercase(Locale.US).contains(q) ||
                it.userName.lowercase(Locale.US).contains(q) ||
                it.rpName.lowercase(Locale.US).contains(q)
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = EmmaColors.Background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(EmmaColors.Surface)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = EmmaColors.TextPrimary)
                }
                Icon(Icons.Rounded.Key, null, tint = EmmaColors.Amber, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Olvie Passkeys & Vault", color = EmmaColors.TextPrimary, fontSize = 17.5.sp, fontWeight = FontWeight.ExtraBold)
                    Text("${passkeys.size} passkeys · ${passwords.size} logins", color = EmmaColors.TextSecondary, fontSize = 11.sp)
                }
                IconButton(onClick = { if (tab == 0) showAddPasskey = true else showAddPassword = true }) {
                    Icon(Icons.Rounded.Add, "Add", tint = EmmaColors.Amber)
                }
            }

            // Tab pills
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                listOf(0 to "Passkeys", 1 to "Passwords & 2FA", 2 to "Google Transfer").forEach { (idx, label) ->
                    val sel = tab == idx
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (sel) EmmaColors.Orange.copy(alpha = 0.22f) else EmmaColors.Surface,
                        border = BorderStroke(1.dp, if (sel) EmmaColors.Orange else EmmaColors.Border),
                        onClick = { tab = idx },
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(modifier = Modifier.padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                            Text(label, color = if (sel) EmmaColors.Amber else EmmaColors.TextSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                }
            }

            if (tab != 2) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search sites, domains, emails…", color = EmmaColors.TextSecondary, fontSize = 13.sp) },
                    leadingIcon = { Icon(Icons.Rounded.Search, null, tint = EmmaColors.Amber) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = EmmaColors.Orange,
                        unfocusedBorderColor = EmmaColors.Border,
                        focusedContainerColor = EmmaColors.Surface,
                        unfocusedContainerColor = EmmaColors.Surface,
                        focusedTextColor = EmmaColors.TextPrimary,
                        unfocusedTextColor = EmmaColors.TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp).padding(bottom = 8.dp)
                )
            }

            LazyColumn(
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                when (tab) {
                    0 -> {
                        item {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = EmmaColors.Surface,
                                border = BorderStroke(1.dp, EmmaColors.Teal.copy(alpha = 0.5f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Rounded.Shield, null, tint = EmmaColors.Teal, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text("Use Your Google Passkeys Alongside Olvie", color = EmmaColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                    }
                                    Text(
                                        "Android 14+ lets Google Password Manager and Olvie Vault stay active side-by-side so all your existing Google Passkeys keep working everywhere while you store new logins & hardware EC-256 passkeys in Olvie.",
                                        color = EmmaColors.TextSecondary,
                                        fontSize = 12.sp,
                                        lineHeight = 17.sp
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = onTriggerSystemPasskeyPrompt,
                                            colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Orange, contentColor = EmmaColors.OnAccent),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text("Use Google Passkey", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        }
                                        OutlinedButton(
                                            onClick = onOpenAndroidCredentialSettings,
                                            border = BorderStroke(1.dp, EmmaColors.Teal.copy(alpha = 0.6f)),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text("Providers", color = EmmaColors.Teal, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }

                        if (filteredPasskeys.isEmpty()) {
                            item {
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = EmmaColors.Surface,
                                    border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                        Icon(Icons.Rounded.Fingerprint, null, tint = EmmaColors.Amber, modifier = Modifier.size(34.dp))
                                        Spacer(Modifier.height(8.dp))
                                        Text("No Olvie hardware passkeys yet", color = EmmaColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                        Text("Create a hardware-backed EC P-256 passkey or transfer accounts from Google.", color = EmmaColors.TextSecondary, fontSize = 12.sp)
                                        Spacer(Modifier.height(10.dp))
                                        Button(
                                            onClick = { showAddPasskey = true },
                                            colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Orange, contentColor = EmmaColors.OnAccent)
                                        ) {
                                            Text("Create Olvie Passkey", fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        } else {
                            items(filteredPasskeys, key = { it.id }) { pk ->
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = EmmaColors.Surface,
                                    border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Rounded.Fingerprint, null, tint = EmmaColors.Teal, modifier = Modifier.size(26.dp))
                                        Spacer(Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(pk.rpName, color = EmmaColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                            Text("${pk.userName} · ${pk.rpId}", color = EmmaColors.TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("AndroidKeyStore EC-256 hardware key", color = EmmaColors.Teal, fontSize = 10.5.sp)
                                        }
                                        IconButton(onClick = { onCopy("Public Key", pk.publicKeyBase64) }) {
                                            Icon(Icons.Rounded.ContentCopy, "Copy key", tint = EmmaColors.Amber, modifier = Modifier.size(18.dp))
                                        }
                                        IconButton(onClick = { vault.deletePasskey(pk.id); refreshTick += 1 }) {
                                            Icon(Icons.Rounded.Delete, "Delete", tint = EmmaColors.Danger, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }

                    1 -> {
                        item {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = if (isEmmaAutofillEnabled) EmmaColors.Teal.copy(alpha = 0.14f) else EmmaColors.Orange.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, if (isEmmaAutofillEnabled) EmmaColors.Teal else EmmaColors.Orange),
                                onClick = onEnableEmmaAutofill,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.Password, null, tint = if (isEmmaAutofillEnabled) EmmaColors.Teal else EmmaColors.Amber)
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            if (isEmmaAutofillEnabled) "Olvie Autofill Active" else "Enable Olvie System Autofill",
                                            color = EmmaColors.TextPrimary,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text("Autofill your imported Google logins across Chrome & all Android apps.", color = EmmaColors.TextSecondary, fontSize = 11.5.sp)
                                    }
                                }
                            }
                        }

                        if (filteredPasswords.isEmpty()) {
                            item {
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = EmmaColors.Surface,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text("No logins saved yet", color = EmmaColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                        Spacer(Modifier.height(6.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Button(
                                                onClick = { importCsvLauncher.launch(arrayOf("text/csv", "text/comma-separated-values", "text/*", "*/*")) },
                                                colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Orange, contentColor = EmmaColors.OnAccent)
                                            ) {
                                                Text("Import Google CSV", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                            }
                                            OutlinedButton(onClick = { showAddPassword = true }) {
                                                Text("Add Login", color = EmmaColors.Amber, fontSize = 12.sp)
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            items(filteredPasswords, key = { it.id }) { entry ->
                                val totp = remember(entry.totpSecret, nowSec / 30L) {
                                    if (entry.totpSecret.isNotBlank()) PasskeyVaultHelper.generateTotpCode(entry.totpSecret, nowSec) else null
                                }
                                val totpRem = 30 - (nowSec % 30).toInt()
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = EmmaColors.Surface,
                                    border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(entry.title, color = EmmaColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text(entry.username.ifBlank { entry.domain }, color = EmmaColors.TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                            if (entry.source == "google_csv") {
                                                Surface(shape = RoundedCornerShape(999.dp), color = EmmaColors.Teal.copy(alpha = 0.18f)) {
                                                    Text("Google", color = EmmaColors.Teal, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp))
                                                }
                                            }
                                            IconButton(onClick = { vault.deletePassword(entry.id); refreshTick += 1 }, modifier = Modifier.size(30.dp)) {
                                                Icon(Icons.Rounded.Delete, "Delete", tint = EmmaColors.Danger, modifier = Modifier.size(16.dp))
                                            }
                                        }
                                        if (totp != null) {
                                            Surface(
                                                shape = RoundedCornerShape(10.dp),
                                                color = EmmaColors.Orange.copy(alpha = 0.14f),
                                                onClick = { onCopy("2FA Code", totp) }
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text("2FA Code: ", color = EmmaColors.TextSecondary, fontSize = 11.5.sp)
                                                    Text(
                                                        "${totp.take(3)} ${totp.drop(3)}",
                                                        color = EmmaColors.Amber,
                                                        fontFamily = FontFamily.Monospace,
                                                        fontSize = 15.sp,
                                                        fontWeight = FontWeight.ExtraBold,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                    Text("${totpRem}s · Tap to copy", color = EmmaColors.TextSecondary, fontSize = 10.5.sp)
                                                }
                                            }
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedButton(
                                                onClick = { onCopy("Username", entry.username) },
                                                border = BorderStroke(1.dp, EmmaColors.Border),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Text("Copy User", color = EmmaColors.TextPrimary, fontSize = 11.5.sp)
                                            }
                                            Button(
                                                onClick = { onCopy("Password", entry.password) },
                                                colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Orange, contentColor = EmmaColors.OnAccent),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Text("Copy Pass", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    else -> {
                        // Tab 2: Transfer from Google Password Manager & Passkeys Guide + 1-Tap Tools
                        item {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = EmmaColors.Surface,
                                border = BorderStroke(1.dp, EmmaColors.Orange.copy(alpha = 0.55f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("Step 1 · Import Google Passwords (Instant)", color = EmmaColors.Amber, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                                    Text(
                                        "1. Tap 'Open Google Passwords' below → Settings (gear) → Export passwords (.csv).\n2. Tap 'Import Google CSV into Olvie' to encrypt all your logins locally with Android Keystore AES-256-GCM.",
                                        color = EmmaColors.TextSecondary,
                                        fontSize = 12.sp,
                                        lineHeight = 18.sp
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(
                                            onClick = { onOpenUrl("https://passwords.google.com/options") },
                                            border = BorderStroke(1.dp, EmmaColors.Teal),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, tint = EmmaColors.Teal, modifier = Modifier.size(15.dp))
                                            Spacer(Modifier.width(5.dp))
                                            Text("Google Passwords", color = EmmaColors.Teal, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                        }
                                        Button(
                                            onClick = { importCsvLauncher.launch(arrayOf("text/csv", "text/comma-separated-values", "text/*", "*/*")) },
                                            colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Orange, contentColor = EmmaColors.OnAccent),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(Icons.Rounded.UploadFile, null, modifier = Modifier.size(15.dp))
                                            Spacer(Modifier.width(5.dp))
                                            Text("Import CSV", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = EmmaColors.Surface,
                                border = BorderStroke(1.dp, EmmaColors.Teal.copy(alpha = 0.55f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("Step 2 · Use & Transfer Google Passkeys", color = EmmaColors.Teal, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                                    Text(
                                        "Google Password Manager encrypts existing passkey private keys inside Google Play Services and does not export raw passkey files yet (until FIDO CXP rollout). Olvie handles this two ways:\n\n• Keep Google Password Manager enabled alongside Olvie in Android's Passwords & Passkeys settings — your existing Google Passkeys work seamlessly right through Olvie & Android!\n• Re-register passkeys on key accounts below whenever you want hardware-backed keys managed directly on this device.",
                                        color = EmmaColors.TextSecondary,
                                        fontSize = 12.sp,
                                        lineHeight = 18.sp
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = onOpenAndroidCredentialSettings,
                                            colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Teal, contentColor = EmmaColors.OnAccent),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text("Enable Side-by-Side", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                        }
                                        OutlinedButton(
                                            onClick = { exportCsvLauncher.launch("emma-vault-backup.csv") },
                                            border = BorderStroke(1.dp, EmmaColors.Border),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(Icons.Rounded.Download, null, tint = EmmaColors.Amber, modifier = Modifier.size(15.dp))
                                            Spacer(Modifier.width(5.dp))
                                            Text("Export Backup", color = EmmaColors.Amber, fontSize = 11.5.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Add Login / 2FA Dialog
    if (showAddPassword) {
        var title by remember { mutableStateOf("") }
        var url by remember { mutableStateOf("") }
        var user by remember { mutableStateOf("") }
        var pass by remember { mutableStateOf("") }
        var totp by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddPassword = false },
            containerColor = EmmaColors.Surface,
            title = { Text("Save Login to Olvie Vault", color = EmmaColors.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Site / App Name") }, singleLine = true)
                    OutlinedTextField(value = url, onValueChange = { url = it }, label = { Text("Website URL (e.g. github.com)") }, singleLine = true)
                    OutlinedTextField(value = user, onValueChange = { user = it }, label = { Text("Email / Username") }, singleLine = true)
                    OutlinedTextField(value = pass, onValueChange = { pass = it }, label = { Text("Password") }, singleLine = true)
                    OutlinedTextField(value = totp, onValueChange = { totp = it }, label = { Text("2FA TOTP Secret (optional)") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (title.isNotBlank() || url.isNotBlank()) {
                        val domain = PasskeyVaultHelper.extractDomain(url.ifBlank { title })
                        vault.upsertPassword(
                            VaultPasswordEntry(
                                title = title.ifBlank { domain },
                                url = url,
                                domain = domain,
                                username = user,
                                password = pass,
                                totpSecret = PasskeyVaultHelper.extractTotpSecret(totp)
                            )
                        )
                        refreshTick += 1
                    }
                    showAddPassword = false
                }) { Text("Save", color = EmmaColors.Amber, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showAddPassword = false }) { Text("Cancel", color = EmmaColors.TextSecondary) }
            }
        )
    }

    // Create Hardware Passkey Dialog
    if (showAddPasskey) {
        var rpId by remember { mutableStateOf("") }
        var user by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddPasskey = false },
            containerColor = EmmaColors.Surface,
            title = { Text("Create Olvie Hardware Passkey", color = EmmaColors.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Generates an AndroidKeyStore EC P-256 (ES256) hardware keypair bound to this phone.", color = EmmaColors.TextSecondary, fontSize = 12.sp)
                    OutlinedTextField(value = rpId, onValueChange = { rpId = it }, label = { Text("Site domain (e.g. wannlabs.com)") }, singleLine = true)
                    OutlinedTextField(value = user, onValueChange = { user = it }, label = { Text("Account email / username") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val res = vault.createHardwarePasskey(rpId, user)
                    res.onSuccess {
                        refreshTick += 1
                        Toast.makeText(context, "Hardware passkey created for ${it.rpId}", Toast.LENGTH_SHORT).show()
                    }.onFailure {
                        Toast.makeText(context, it.message ?: "Could not create passkey", Toast.LENGTH_SHORT).show()
                    }
                    showAddPasskey = false
                }) { Text("Create", color = EmmaColors.Amber, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showAddPasskey = false }) { Text("Cancel", color = EmmaColors.TextSecondary) }
            }
        )
    }
}
