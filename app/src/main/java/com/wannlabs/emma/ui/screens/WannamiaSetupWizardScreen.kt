package com.wannlabs.emma.ui.screens

import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wannlabs.emma.auth.MailClaimResult
import com.wannlabs.emma.auth.MailHandleCheckResult
import com.wannlabs.emma.auth.WannlabsMailSetupClient
import com.wannlabs.emma.core.DefaultRoleHelper
import com.wannlabs.emma.core.DefaultSuiteActivator
import com.wannlabs.emma.core.EmmaApp
import com.wannlabs.emma.core.EmmaConfig
import com.wannlabs.emma.core.RestrictedCapability
import com.wannlabs.emma.core.RestrictedSettingsHelper
import com.wannlabs.emma.core.WannamiaOsRuntime
import com.wannlabs.emma.BuildConfig
import com.wannlabs.emma.R
import com.wannlabs.emma.ui.EmmaUiState
import com.wannlabs.emma.ui.components.DefaultSuiteHeroCard
import com.wannlabs.emma.ui.components.RestrictedSettingsDialog
import com.wannlabs.emma.ui.components.RestrictedSettingsInlineBanner
import com.wannlabs.emma.ui.components.rememberDefaultSuiteController
import com.wannlabs.emma.ui.theme.EmmaColors
import kotlinx.coroutines.launch

/**
 * 4-Step Wannamia Phone First-Run & Sideload Setup Wizard:
 *  1. Welcome to Wannamia (Free & Open)
 *  2. Create Free Wannlabs Account + Claim `@wannlabs.com` Email
 *  3. Activate Wannlabs Apps & Install Wannamia Open Store (`store.wannlabs.com`)
 *  4. Set Wannamia as Default Home, Assistant, Phone, Messages & Keyboard
 */
@Composable
fun WannamiaSetupWizardScreen(
    state: EmmaUiState,
    onSignUpFree: (email: String, password: String) -> Unit,
    onSignIn: (email: String, password: String) -> Unit,
    onGoogleSignIn: () -> Unit,
    onFinishSetup: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var step by remember { mutableIntStateOf(0) }
    var authMode by remember { mutableStateOf("signup") } // "signup" | "signin"
    var emailInput by remember { mutableStateOf("") }
    var passwordInput by remember { mutableStateOf("") }
    var mailHandle by remember { mutableStateOf("") }
    var mailStatus by remember { mutableStateOf<String?>(null) }
    var mailClaimedAddress by remember { mutableStateOf<String?>(null) }
    var mailBusy by remember { mutableStateOf(false) }
    var roleRefreshTick by remember { mutableIntStateOf(0) }
    val provenance = remember { RestrictedSettingsHelper.inspectProvenance(context) }
    var pendingRoleCap by remember { mutableStateOf<RestrictedCapability?>(null) }
    var restrictedDialogCap by remember { mutableStateOf<RestrictedCapability?>(null) }

    val roleLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        val cap = pendingRoleCap
        pendingRoleCap = null
        if (cap != null) {
            val granted = when (cap) {
                RestrictedCapability.DEFAULT_SMS -> DefaultRoleHelper.isDefaultSmsApp(context)
                RestrictedCapability.DEFAULT_DIALER -> DefaultRoleHelper.isDefaultDialer(context)
                RestrictedCapability.OVERLAY -> DefaultRoleHelper.canDrawOverlays(context)
                else -> true
            }
            if (RestrictedSettingsHelper.shouldShowUnlockDialogAfterDenial(
                    apiLevel = provenance.apiLevel,
                    capability = cap,
                    isGrantedNow = granted,
                    installerPackage = provenance.installerPackage,
                    packageSource = provenance.packageSource,
                    isGrapheneOs = provenance.isGrapheneOrHardenedOs
                )
            ) {
                restrictedDialogCap = cap
            }
        }
        roleRefreshTick++
    }

    fun launchRole(capability: RestrictedCapability?, intent: Intent) {
        pendingRoleCap = capability
        runCatching { roleLauncher.launch(intent) }.onFailure {
            runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }

    val roles = remember(roleRefreshTick) { DefaultRoleHelper.snapshot(context) }
    val browserEligible = remember { DefaultSuiteActivator.isBrowserRoleEligible(context) }
    val suiteSummary = remember(roles, browserEligible) {
        DefaultSuiteActivator.summarize(
            snapshot = roles,
            includeHome = true,
            includeOverlay = true,
            includeBrowser = browserEligible
        )
    }
    val suiteController = rememberDefaultSuiteController { roleRefreshTick++ }
    val storeInstalled = remember(roleRefreshTick) {
        context.packageManager.getLaunchIntentForPackage(EmmaConfig.WANNAMIA_STORE_PACKAGE) != null
    }
    val hasInternet = remember(roleRefreshTick) {
        runCatching {
            val cm = context.getSystemService(ConnectivityManager::class.java)
            val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
            caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        }.getOrDefault(false)
    }
    val osInfo = remember { WannamiaOsRuntime.inspect(context) }
    val requireAccountLogin = osInfo.isWannamiaOs && BuildConfig.ENABLE_SELF_UPDATE

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = EmmaColors.Orange,
        unfocusedBorderColor = EmmaColors.Border,
        focusedTextColor = EmmaColors.TextPrimary,
        unfocusedTextColor = EmmaColors.TextPrimary,
        focusedLabelColor = EmmaColors.Amber,
        unfocusedLabelColor = EmmaColors.TextSecondary,
        cursorColor = EmmaColors.Amber
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(EmmaColors.BackgroundWarm, EmmaColors.Background)))
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 620.dp)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Wannamia Setup · Step ${step + 1} of 4",
                    color = EmmaColors.Amber,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                if (state.signedIn || !requireAccountLogin) {
                    TextButton(onClick = onFinishSetup) {
                        Text(
                            if (state.signedIn) "Finish Setup" else "Skip Setup",
                            color = EmmaColors.TextSecondary,
                            fontSize = 13.sp
                        )
                    }
                }
            }

            LinearProgressIndicator(
                progress = { (step + 1) / 4f },
                modifier = Modifier.fillMaxWidth().height(5.dp),
                color = EmmaColors.Orange,
                trackColor = EmmaColors.Surface
            )

            when (step) {
                0 -> {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = Color(0xFF1A1B1F),
                            border = BorderStroke(1.5.dp, EmmaColors.Amber.copy(alpha = 0.45f)),
                            shadowElevation = 12.dp,
                            modifier = Modifier.size(88.dp)
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.ic_wannlabs_logo),
                                contentDescription = "Wannlabs Logo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(24.dp))
                            )
                        }
                        Text(
                            text = "Welcome to Wannamia",
                            color = EmmaColors.TextPrimary,
                            fontSize = 28.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = if (osInfo.isWannamiaOs)
                                "Wannamia OS · Owned by you, powered by Olvie AI."
                            else
                                "Turn any Android phone you own into a private Wannamia phone — completely free to start.",
                            color = EmmaColors.TextSecondary,
                            fontSize = 14.sp
                        )
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp),
                            color = EmmaColors.Surface,
                            border = BorderStroke(1.dp, EmmaColors.Border)
                        ) {
                            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                WizardBullet("Create your free Wannlabs account & reserve your @wannlabs.com email")
                                WizardBullet("Get Wannamia Store (store.wannlabs.com) — Olvie checks every app for security & functionality")
                                WizardBullet("Add third-party stores (F-Droid, indie stores, or your own) with zero gatekeepers")
                                WizardBullet("Built-in Olvie Home, Keyboard, Phone, Messages, Camera, Files & Control Center")
                            }
                        }
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            color = EmmaColors.Surface,
                            border = BorderStroke(1.dp, if (hasInternet) Color(0x5534D399) else EmmaColors.Border)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = if (hasInternet) "Wi-Fi / Internet Connected ✓" else "Connect to Wi-Fi First",
                                        color = if (hasInternet) Color(0xFF34D399) else EmmaColors.TextPrimary,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp
                                    )
                                    Text(
                                        text = "Needed to create your free Wannlabs account & @wannlabs.com email",
                                        color = EmmaColors.TextSecondary,
                                        fontSize = 11.sp
                                    )
                                }
                                OutlinedButton(
                                    onClick = {
                                        val wifiIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                            Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
                                        } else {
                                            Intent(Settings.ACTION_WIFI_SETTINGS)
                                        }
                                        runCatching { context.startActivity(wifiIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                                            .onFailure {
                                                runCatching {
                                                    context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                                }
                                            }
                                        roleRefreshTick++
                                    },
                                    shape = RoundedCornerShape(10.dp)
                                ) { Text(if (hasInternet) "Change" else "Wi-Fi", fontSize = 12.sp) }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    com.wannlabs.emma.settings.WannamiaSystemHubActivity.launch(
                                        context,
                                        com.wannlabs.emma.settings.WannamiaHubTab.TRANSFER
                                    )
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            ) { Text("Transfer Phone / eSIM", fontSize = 11.5.sp) }
                            OutlinedButton(
                                onClick = {
                                    com.wannlabs.emma.settings.WannamiaSystemHubActivity.launch(
                                        context,
                                        com.wannlabs.emma.settings.WannamiaHubTab.ENCRYPTION
                                    )
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            ) { Text("Encrypt Storage", fontSize = 11.5.sp) }
                        }
                        Spacer(Modifier.height(4.dp))
                        Button(
                            onClick = { roleRefreshTick++; step = 1 },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Orange),
                            modifier = Modifier.fillMaxWidth().height(52.dp)
                        ) {
                            Text("Start Free Setup", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        }
                    }
                }

                1 -> {
                    Text(
                        text = "Free Wannlabs Account & Email",
                        color = EmmaColors.TextPrimary,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Sign up free to unlock Wannlabs Mail, Drive, Docs, Calendar, Olvie AI, and synced Passkeys.",
                        color = EmmaColors.TextSecondary,
                        fontSize = 13.sp
                    )

                    if (!state.signedIn) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp),
                            color = EmmaColors.Surface,
                            border = BorderStroke(1.dp, EmmaColors.Border)
                        ) {
                            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    OutlinedButton(
                                        onClick = { authMode = "signup" },
                                        modifier = Modifier.weight(1f),
                                        border = BorderStroke(1.dp, if (authMode == "signup") EmmaColors.Orange else EmmaColors.Border)
                                    ) { Text("Create Free Account", fontSize = 12.sp) }
                                    OutlinedButton(
                                        onClick = { authMode = "signin" },
                                        modifier = Modifier.weight(1f),
                                        border = BorderStroke(1.dp, if (authMode == "signin") EmmaColors.Orange else EmmaColors.Border)
                                    ) { Text("Sign In", fontSize = 12.sp) }
                                }

                                OutlinedTextField(
                                    value = emailInput,
                                    onValueChange = { emailInput = it },
                                    label = { Text("Your email") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                                    colors = fieldColors,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = passwordInput,
                                    onValueChange = { passwordInput = it },
                                    label = { Text("Password (8+ characters)") },
                                    singleLine = true,
                                    visualTransformation = PasswordVisualTransformation(),
                                    colors = fieldColors,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                state.authError?.let { err ->
                                    Text(err, color = EmmaColors.Amber, fontSize = 12.sp)
                                }
                                Button(
                                    onClick = {
                                        if (authMode == "signup") onSignUpFree(emailInput, passwordInput)
                                        else onSignIn(emailInput, passwordInput)
                                    },
                                    enabled = !state.authLoading && emailInput.isNotBlank() && passwordInput.length >= 8,
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Orange),
                                    modifier = Modifier.fillMaxWidth().height(48.dp)
                                ) {
                                    Text(
                                        if (state.authLoading) "Creating account…"
                                        else if (authMode == "signup") "Create Free Wannlabs Account"
                                        else "Sign In to Wannlabs",
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    } else {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp),
                            color = EmmaColors.Surface,
                            border = BorderStroke(1.dp, Color(0x5534D399))
                        ) {
                            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.CheckCircle, null, tint = Color(0xFF34D399))
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        "Signed in as ${state.user?.email ?: "Wannlabs Member"}",
                                        color = EmmaColors.TextPrimary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.Email, null, tint = EmmaColors.Amber, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Claim Your @wannlabs.com Email", color = EmmaColors.Amber, fontWeight = FontWeight.Bold)
                                }
                                OutlinedTextField(
                                    value = mailHandle,
                                    onValueChange = { mailHandle = it.lowercase().filter { c -> c.isLetterOrDigit() || c in "._-" } },
                                    label = { Text("Desired handle") },
                                    suffix = { Text("@wannlabs.com", color = EmmaColors.Amber) },
                                    singleLine = true,
                                    colors = fieldColors,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    OutlinedButton(
                                        onClick = {
                                            scope.launch {
                                                mailBusy = true
                                                val token = EmmaApp.containerOf(context).authRepository.getValidAccessToken().orEmpty()
                                                mailStatus = when (val r = WannlabsMailSetupClient.checkHandleAvailability(EmmaApp.containerOf(context).httpClient, token, mailHandle)) {
                                                    is MailHandleCheckResult.Available -> "Available! ${r.address} is ready to claim."
                                                    is MailHandleCheckResult.Unavailable -> r.reason
                                                }
                                                mailBusy = false
                                            }
                                        },
                                        enabled = !mailBusy && mailHandle.length >= 3,
                                        modifier = Modifier.weight(1f)
                                    ) { Text("Check", fontSize = 12.sp) }

                                    Button(
                                        onClick = {
                                            scope.launch {
                                                mailBusy = true
                                                val token = EmmaApp.containerOf(context).authRepository.getValidAccessToken().orEmpty()
                                                when (val r = WannlabsMailSetupClient.claimMailbox(EmmaApp.containerOf(context).httpClient, token, mailHandle)) {
                                                    is MailClaimResult.Claimed -> {
                                                        mailClaimedAddress = r.address
                                                        mailStatus = "Created ${r.address} (${r.plan} plan)!"
                                                    }
                                                    is MailClaimResult.PendingOrError -> {
                                                        mailStatus = r.message
                                                    }
                                                }
                                                mailBusy = false
                                            }
                                        },
                                        enabled = !mailBusy && mailHandle.length >= 3,
                                        colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Orange),
                                        modifier = Modifier.weight(1f)
                                    ) { Text(if (mailBusy) "Claiming…" else "Claim Email", fontSize = 12.sp) }
                                }
                                mailStatus?.let { msg ->
                                    Text(
                                        msg,
                                        color = if (mailClaimedAddress != null) Color(0xFF34D399) else EmmaColors.Amber,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }
                    }

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { step = 0 }) { Text("Back") }
                        Button(
                            onClick = { step = 2 },
                            enabled = state.signedIn || !requireAccountLogin,
                            colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Orange)
                        ) {
                            Text(
                                when {
                                    state.signedIn -> "Next: Wannamia Store"
                                    requireAccountLogin -> "Sign In Above to Continue"
                                    else -> "Continue Free Offline"
                                }
                            )
                        }
                    }
                }

                2 -> {
                    Text("Wannamia Store & Wannlabs Suite", color = EmmaColors.TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text(
                        text = "Install Wannamia Store to get Olvie-reviewed apps from store.wannlabs.com and add any third-party app store.",
                        color = EmmaColors.TextSecondary,
                        fontSize = 13.sp
                    )
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        color = EmmaColors.Surface,
                        border = BorderStroke(1.dp, EmmaColors.Border)
                    ) {
                        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Storefront, null, tint = EmmaColors.Orange, modifier = Modifier.size(28.dp))
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text("Wannamia Open App Store", color = EmmaColors.TextPrimary, fontWeight = FontWeight.Bold)
                                    Text(
                                        when {
                                            storeInstalled -> "Installed and ready on your phone"
                                            BuildConfig.ENABLE_SELF_UPDATE -> "Sideload from store.wannlabs.com"
                                            else -> "Available as open source on F-Droid"
                                        },
                                        color = if (storeInstalled) Color(0xFF34D399) else EmmaColors.TextSecondary,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                            Button(
                                onClick = {
                                    if (storeInstalled) {
                                        WannamiaOsRuntime.openWannamiaStore(context)
                                    } else {
                                        val targetUri = if (BuildConfig.ENABLE_SELF_UPDATE) {
                                            Uri.parse("${EmmaConfig.WANNAMIA_STORE_URL}/downloads/Wannamia-Store-latest.apk")
                                        } else {
                                            Uri.parse("https://f-droid.org/packages/${EmmaConfig.WANNAMIA_STORE_PACKAGE}/")
                                        }
                                        runCatching {
                                            context.startActivity(Intent(Intent.ACTION_VIEW, targetUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                        }
                                    }
                                    roleRefreshTick++
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Orange),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    when {
                                        storeInstalled -> "Open Wannamia Store"
                                        BuildConfig.ENABLE_SELF_UPDATE -> "Download Wannamia Store APK"
                                        else -> "Open Wannamia Store on F-Droid"
                                    }
                                )
                            }
                            WizardBullet("Wannlabs Mail, Calendar, Drive, Docs, Sheets & Passkeys are built into your launcher")
                            WizardBullet("Submit your own apps at store.wannlabs.com — Olvie checks security & functionality")
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton(onClick = { step = 1 }) { Text("Back") }
                        Button(
                            onClick = { roleRefreshTick++; step = 3 },
                            colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Orange)
                        ) { Text("Next: Phone Defaults") }
                    }
                }

                else -> {
                    Text("Make Wannamia Your Phone", color = EmmaColors.TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text(
                        text = "Tap once below to set Olvie Home plus all Olvie apps as default back-to-back, or configure individually.",
                        color = EmmaColors.TextSecondary,
                        fontSize = 13.sp
                    )
                    DefaultSuiteHeroCard(
                        summary = suiteSummary,
                        onActivateAll = { suiteController.startSuite(includeHome = true) }
                    )
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        color = EmmaColors.Surface,
                        border = BorderStroke(1.dp, EmmaColors.Border)
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            RoleSetupRow("Wannamia Home Launcher", roles.isDefaultLauncher) {
                                suiteController.startSuite(includeHome = true)
                            }
                            RoleSetupRow("Olvie Digital Assistant", roles.isDefaultAssistant) {
                                launchRole(null, DefaultRoleHelper.createRequestAssistantIntent(context))
                            }
                            RoleSetupRow("Olvie Phone (Dialer)", roles.isDefaultDialer) {
                                launchRole(RestrictedCapability.DEFAULT_DIALER, DefaultRoleHelper.createRequestDialerIntent(context))
                            }
                            RoleSetupRow("Olvie Messages (SMS/MMS)", roles.isDefaultSmsApp) {
                                launchRole(RestrictedCapability.DEFAULT_SMS, DefaultRoleHelper.createRequestSmsIntent(context))
                            }
                            RoleSetupRow("Control Center & Taskbar Overlay", roles.canDrawOverlays) {
                                launchRole(RestrictedCapability.OVERLAY, DefaultRoleHelper.createRequestOverlayPermissionIntent(context))
                            }
                            RoleSetupRow("Olvie AI Keyboard", false) {
                                launchRole(null, Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
                            }
                        }
                    }

                    if (provenance.isRestrictedSettingsApplicable && (!roles.isDefaultSmsApp || !roles.isDefaultDialer)) {
                        RestrictedSettingsInlineBanner(
                            capability = RestrictedCapability.DEFAULT_SMS,
                            isGrapheneOs = provenance.isGrapheneOrHardenedOs,
                            onOpenAppInfo = { RestrictedSettingsHelper.openAppInfo(context) },
                            onShowGuide = { restrictedDialogCap = RestrictedCapability.DEFAULT_SMS }
                        )
                    }

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton(onClick = { step = 2 }) { Text("Back") }
                        Button(
                            onClick = onFinishSetup,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Orange)
                        ) {
                            Icon(Icons.Rounded.Home, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Finish & Enter Wannamia", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }

    restrictedDialogCap?.let { cap ->
        RestrictedSettingsDialog(
            capability = cap,
            isGrapheneOs = provenance.isGrapheneOrHardenedOs,
            onOpenAppInfo = { RestrictedSettingsHelper.openAppInfo(context) },
            onOpenDefaultApps = { RestrictedSettingsHelper.openDefaultAppsSettings(context) },
            onRetry = {
                restrictedDialogCap = null
                val retryIntent = when (cap) {
                    RestrictedCapability.DEFAULT_SMS -> DefaultRoleHelper.createRequestSmsIntent(context)
                    RestrictedCapability.DEFAULT_DIALER -> DefaultRoleHelper.createRequestDialerIntent(context)
                    RestrictedCapability.OVERLAY -> DefaultRoleHelper.createRequestOverlayPermissionIntent(context)
                    else -> RestrictedSettingsHelper.createDefaultAppsSettingsIntent()
                }
                launchRole(cap, retryIntent)
            },
            onDismiss = { restrictedDialogCap = null }
        )
    }
}

@Composable
private fun WizardBullet(text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Icon(Icons.Rounded.CheckCircle, null, tint = EmmaColors.Amber, modifier = Modifier.size(16.dp).padding(top = 2.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, color = EmmaColors.TextPrimary, fontSize = 13.sp)
    }
}

@Composable
private fun RoleSetupRow(label: String, granted: Boolean, onConfigure: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = EmmaColors.TextPrimary, fontSize = 13.sp, modifier = Modifier.weight(1f))
        if (granted) {
            Text("Active ✓", color = Color(0xFF34D399), fontWeight = FontWeight.Bold, fontSize = 12.sp)
        } else {
            OutlinedButton(onClick = onConfigure, shape = RoundedCornerShape(10.dp)) {
                Text("Set", fontSize = 12.sp)
            }
        }
    }
}
