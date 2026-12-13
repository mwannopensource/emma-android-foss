package com.wannlabs.emma

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.wannlabs.emma.core.AppUpdateRelease
import com.wannlabs.emma.api.ParsedPairingQr
import com.wannlabs.emma.api.RemotePairingQrParser
import com.wannlabs.emma.core.EmmaApp
import com.wannlabs.emma.core.PackageInstallEvent
import com.wannlabs.emma.core.UpdateCheckResult
import com.wannlabs.emma.core.UpdateInstallEvents
import com.wannlabs.emma.core.UpdateInstallResult
import com.wannlabs.emma.ui.EmmaViewModel
import com.wannlabs.emma.ui.screens.ChatScreen
import com.wannlabs.emma.ui.screens.LiveVoiceScreen
import com.wannlabs.emma.ui.screens.LoginScreen
import com.wannlabs.emma.ui.screens.OnboardingIntroScreen
import com.wannlabs.emma.ui.screens.SettingsScreen
import com.wannlabs.emma.ui.screens.SubscriptionScreen
import com.wannlabs.emma.ui.screens.WannamiaSetupWizardScreen
import com.wannlabs.emma.ui.theme.EmmaColors
import com.wannlabs.emma.ui.theme.EmmaTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.io.File

private enum class ActiveDestination { CHAT, LIVE_VOICE, SETTINGS, SUBSCRIPTION }

class MainActivity : ComponentActivity() {

    private val viewModel: EmmaViewModel by viewModels {
        EmmaViewModel.Factory(applicationContext, EmmaApp.containerOf(this))
    }

    private var pendingCameraUri: Uri? = null
    private var openLiveVoiceOnLaunch = mutableStateOf(false)
    private var incomingDraftText = mutableStateOf("")
    private var pendingQrPair = mutableStateOf<ParsedPairingQr?>(null)
    private var openRemoteDialogSignal = mutableStateOf(0)

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val denied = results.filterValues { !it }.keys
        if (denied.isEmpty()) {
            Toast.makeText(this, "All Olvie permissions granted.", Toast.LENGTH_SHORT).show()
        }
    }

    private val imagePicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) viewModel.attachUri(uri, "photo.jpg")
    }

    private val filePicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) viewModel.attachUri(uri, "document.pdf")
    }

    private val cameraLauncher = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = pendingCameraUri
        if (ok && uri != null) {
            viewModel.attachUri(uri, "camera_${System.currentTimeMillis()}.jpg")
        }
    }

    override fun onResume() {
        super.onResume()
        EmmaApp.isAppInForeground = true
        UpdateInstallEvents.foregroundActivityConsuming = true
        EmmaApp.startBackgroundServiceIfNeeded(this)
    }

    override fun onPause() {
        EmmaApp.isAppInForeground = false
        UpdateInstallEvents.foregroundActivityConsuming = false
        super.onPause()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIntent(intent)

        setContent {
            EmmaTheme {
                val container = remember { EmmaApp.containerOf(this@MainActivity) }
                val state by viewModel.state.collectAsState()
                val voicePhase by viewModel.voicePhase.collectAsState()
                val voiceAmplitude by viewModel.voiceAmplitude.collectAsState()
                var destination by remember { mutableStateOf(ActiveDestination.CHAT) }
                var showIntro by remember { mutableStateOf(!container.storage.hasCompletedIntro()) }
                var showPublicPlans by remember { mutableStateOf(false) }
                val uiScope = rememberCoroutineScope()
                var availableUpdate by remember { mutableStateOf<AppUpdateRelease?>(null) }
                var updatingNow by remember { mutableStateOf(false) }

                LaunchedEffect(Unit) {
                    UpdateInstallEvents.events.collect { ev ->
                        when (ev) {
                            is PackageInstallEvent.PendingUserAction -> {
                                runCatching { startActivity(ev.confirmIntent) }
                            }
                            is PackageInstallEvent.Success -> {
                                availableUpdate = null
                            }
                            is PackageInstallEvent.Failure -> {
                                Toast.makeText(this@MainActivity, ev.message, Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                }

                LaunchedEffect(Unit) {
                    if (BuildConfig.ENABLE_SELF_UPDATE) {
                        val updater = container.appUpdater
                        val res = updater.checkForUpdate(BuildConfig.VERSION_CODE, BuildConfig.VERSION_NAME)
                        if (res is UpdateCheckResult.Available) {
                            availableUpdate = res.release
                        }
                    }
                }

                LaunchedEffect(state.signedIn) {
                    if (state.signedIn) {
                        val storage = EmmaApp.containerOf(this@MainActivity).storage
                        if (!storage.hasPromptedInitialPermissions() && !hasCorePermissions()) {
                            storage.setPromptedInitialPermissions(true)
                            requestCorePermissions()
                        }
                    }
                }

                LaunchedEffect(openLiveVoiceOnLaunch.value, state.signedIn) {
                    if (openLiveVoiceOnLaunch.value && state.signedIn) {
                        openLiveVoiceOnLaunch.value = false
                        ensureMicPermissionAndStartLive {
                            destination = ActiveDestination.LIVE_VOICE
                            viewModel.startLiveVoiceMode()
                        }
                    }
                }

                LaunchedEffect(pendingQrPair.value, state.signedIn) {
                    val qr = pendingQrPair.value ?: return@LaunchedEffect
                    if (state.signedIn) {
                        pendingQrPair.value = null
                        destination = ActiveDestination.CHAT
                        openRemoteDialogSignal.value += 1
                        viewModel.pairFromQr(qr)
                    } else {
                        val label = qr.machineName ?: "Olvie Desktop"
                        Toast.makeText(
                            this@MainActivity,
                            "Sign in to Olvie to finish connecting to $label.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }

                LaunchedEffect(state.toastMessage) {
                    val msg = state.toastMessage
                    if (!msg.isNullOrBlank()) {
                        Toast.makeText(this@MainActivity, msg, Toast.LENGTH_SHORT).show()
                        viewModel.clearToast()
                    }
                }

                if (showIntro) {
                    WannamiaSetupWizardScreen(
                        state = state,
                        onSignUpFree = viewModel::signUpWithPassword,
                        onSignIn = viewModel::signInWithPassword,
                        onGoogleSignIn = {
                            val url = com.wannlabs.emma.auth.OAuthCallbackParser.buildGoogleAuthorizeUrl()
                            runCatching {
                                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }.onFailure {
                                Toast.makeText(this@MainActivity, "Could not open browser for Google sign-in.", Toast.LENGTH_LONG).show()
                            }
                        },
                        onFinishSetup = {
                            container.storage.setCompletedIntro(true)
                            showIntro = false
                            if (com.wannlabs.emma.core.WannamiaOsRuntime.inspect(this@MainActivity).isWannamiaOs) {
                                runCatching {
                                    startActivity(
                                        Intent(this@MainActivity, com.wannlabs.emma.launcher.EmmaLauncherActivity::class.java)
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                    )
                                }
                            }
                        }
                    )
                } else if (!state.signedIn) {
                    if (showPublicPlans) {
                        SubscriptionScreen(
                            signedIn = false,
                            userEmail = "",
                            account = state.account,
                            billingClient = container.billingClient,
                            onRequestSignIn = { showPublicPlans = false },
                            onRefreshAccount = {},
                            onBack = { showPublicPlans = false }
                        )
                    } else {
                        LoginScreen(
                            state = state,
                            onPasswordLogin = viewModel::signInWithPassword,
                            onSignUp = viewModel::signUpWithPassword,
                            onGoogleLogin = {
                                val url = com.wannlabs.emma.auth.OAuthCallbackParser.buildGoogleAuthorizeUrl()
                                runCatching {
                                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                }.onFailure {
                                    Toast.makeText(this@MainActivity, "Could not open browser for Google sign-in.", Toast.LENGTH_LONG).show()
                                }
                            },
                            onVerifyMfa = viewModel::verifyMfa,
                            onSendOtp = viewModel::sendEmailOtp,
                            onVerifyOtp = viewModel::verifyEmailOtp,
                            onSwitchKeyboard = {
                                runCatching {
                                    val imm = getSystemService(android.view.inputmethod.InputMethodManager::class.java)
                                    imm?.showInputMethodPicker()
                                }
                            },
                            onOpenOfflineTool = { tool ->
                                val cls: Class<*>? = when (tool) {
                                    "settings" -> com.wannlabs.emma.settings.EmmaSettingsActivity::class.java
                                    "messages" -> com.wannlabs.emma.messaging.EmmaMessagesActivity::class.java
                                    "passkeys" -> com.wannlabs.emma.passkeys.EmmaPasskeysActivity::class.java
                                    "phone" -> com.wannlabs.emma.dialer.EmmaDialerActivity::class.java
                                    "camera" -> com.wannlabs.emma.camera.EmmaCameraActivity::class.java
                                    "ar" -> com.wannlabs.emma.ar.EmmaArActivity::class.java
                                    "files" -> com.wannlabs.emma.files.EmmaFilesActivity::class.java
                                    else -> null
                                }
                                if (cls != null) {
                                    runCatching { startActivity(Intent(this@MainActivity, cls).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                                }
                            },
                            onOpenPlans = { showPublicPlans = true },
                            onOpenIntro = { showIntro = true },
                            onBack = viewModel::resetAuthStep
                        )
                    }
                } else {
                    when (destination) {
                        ActiveDestination.SUBSCRIPTION -> SubscriptionScreen(
                            signedIn = true,
                            userEmail = state.user?.email.orEmpty(),
                            account = state.account,
                            billingClient = container.billingClient,
                            onRequestSignIn = {},
                            onRefreshAccount = { viewModel.bootstrapSignedInSession() },
                            onBack = { destination = ActiveDestination.CHAT }
                        )

                        ActiveDestination.LIVE_VOICE -> LiveVoiceScreen(
                            state = state,
                            phase = voicePhase,
                            amplitude = voiceAmplitude,
                            authToken = viewModel.getAuthHeaderToken(),
                            attachmentUrlBuilder = viewModel::rawAttachmentUrl,
                            onTapOrb = viewModel::tapVoiceOrb,
                            onToggleContinuous = viewModel::toggleLiveContinuous,
                            onDecideAction = viewModel::decidePendingAction,
                            onClose = {
                                viewModel.stopLiveVoiceMode()
                                destination = ActiveDestination.CHAT
                            }
                        )

                        ActiveDestination.SETTINGS -> SettingsScreen(
                            state = state,
                            hasCorePermissions = hasCorePermissions(),
                            onRequestPermissions = ::requestCorePermissions,
                            onSetVoiceEngine = viewModel::setVoiceEngine,
                            onSetLanguage = viewModel::setLanguage,
                            onSetAutoRunSafe = viewModel::setAutoRunSafeActions,
                            onSetSpeakOverlay = viewModel::setSpeakOverlayReplies,
                            onSetShareLocation = viewModel::setShareLocationEnabled,
                            onSetBackgroundMode = viewModel::setBackgroundModeEnabled,
                            onAddDailyBriefing = viewModel::addDailyBriefingTask,
                            onRunTaskNow = viewModel::runBackgroundTaskNow,
                            onCancelTask = viewModel::cancelBackgroundTask,
                            onSetWritingLearning = viewModel::setWritingLearningEnabled,
                            onSetWritingDefaultRegister = viewModel::setWritingDefaultRegister,
                            onAddContactRule = viewModel::upsertContactAutoReplyRule,
                            onRemoveContactRule = viewModel::removeContactAutoReplyRule,
                            onResetWritingHabits = viewModel::resetWritingHabits,
                            onSetSecureBrowserEnabled = viewModel::setSecureBrowserEnabled,
                            onSetSecureBrowserAntiFingerprint = viewModel::setSecureBrowserAntiFingerprint,
                            onSetSecureBrowserBlockTrackers = viewModel::setSecureBrowserBlockTrackers,
                            onAddSecureBrowserTrustedDomain = viewModel::addSecureBrowserTrustedDomain,
                            onRemoveSecureBrowserTrustedDomain = viewModel::removeSecureBrowserTrustedDomain,
                            onSetCallScreeningMode = viewModel::setCallScreeningMode,
                            onSetDefaultSearchMode = viewModel::setDefaultSearchMode,
                            onSetWebSearchEngine = viewModel::setWebSearchEngine,
                            onOpenRemoteDesktop = {
                                destination = ActiveDestination.CHAT
                                openRemoteDialogSignal.value += 1
                            },
                            onOpenSubscription = { destination = ActiveDestination.SUBSCRIPTION },
                            onOpenIntroTour = { showIntro = true },
                            onSignOut = {
                                viewModel.signOut()
                                destination = ActiveDestination.CHAT
                            },
                            onBack = { destination = ActiveDestination.CHAT }
                        )

                        ActiveDestination.CHAT -> ChatScreen(
                            state = state,
                            voicePhase = voicePhase,
                            authToken = viewModel.getAuthHeaderToken(),
                            initialDraftText = incomingDraftText.value,
                            onConsumeDraftText = { incomingDraftText.value = "" },
                            attachmentUrlBuilder = viewModel::rawAttachmentUrl,
                            onSend = { viewModel.sendMessage(it) },
                            onStop = viewModel::stopStreaming,
                            onQuickMic = {
                                ensureMicPermissionAndStartLive {
                                    viewModel.listenForVoiceTurn(autoSpeak = false)
                                }
                            },
                            onOpenLiveVoice = {
                                ensureMicPermissionAndStartLive {
                                    destination = ActiveDestination.LIVE_VOICE
                                    viewModel.startLiveVoiceMode()
                                }
                            },
                            onOpenSettings = { destination = ActiveDestination.SETTINGS },
                            onOpenSubscription = { destination = ActiveDestination.SUBSCRIPTION },
                            onPickImage = { imagePicker.launch("image/*") },
                            onPickFile = { filePicker.launch("*/*") },
                            onTakePhoto = ::launchCamera,
                            onRemoveAttachment = viewModel::removeDraftAttachment,
                            onNewChat = viewModel::startNewConversation,
                            onSelectConversation = viewModel::loadConversation,
                            onDeleteConversation = viewModel::deleteConversation,
                            onSelectModel = viewModel::selectModel,
                            onDecideAction = viewModel::decidePendingAction,
                            onStopUiAgent = viewModel::stopUiAgentTask,
                            openRemoteDialogSignal = openRemoteDialogSignal.value,
                            onConsumeRemoteDialogSignal = { openRemoteDialogSignal.value = 0 },
                            onScanRemote = viewModel::scanForDesktopEmma,
                            onPairRemote = viewModel::pairRemoteDesktop,
                            onPairRemoteFromQr = viewModel::pairFromQr,
                            onToggleRemoteMode = viewModel::toggleRemoteMode,
                            onRunRemoteCommand = viewModel::runRemoteDesktopCommand,
                            onUnpairRemote = viewModel::unpairRemoteDesktop
                        )
                    }
                }

                // Non-intrusive floating Update Available banner (direct HTTPS APK update, no Play Store)
                val pendingRel = availableUpdate
                if (pendingRel != null && destination != ActiveDestination.LIVE_VOICE) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = EmmaColors.SurfaceElevated,
                            shadowElevation = 8.dp,
                            modifier = Modifier
                                .statusBarsPadding()
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                                .fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = "Olvie v${pendingRel.versionName} ready",
                                    color = EmmaColors.TextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f)
                                )
                                Button(
                                    onClick = {
                                        if (updatingNow) return@Button
                                        updatingNow = true
                                        uiScope.launch {
                                            val updater = EmmaApp.containerOf(this@MainActivity).appUpdater
                                            when (val r = updater.downloadAndInstall(this@MainActivity, pendingRel) {}) {
                                                UpdateInstallResult.LaunchedInstaller -> {
                                                    availableUpdate = null
                                                }
                                                UpdateInstallResult.NeedsUnknownSourcesPermission -> {
                                                    Toast.makeText(
                                                        this@MainActivity,
                                                        "Enable 'Allow from this source' once, then tap Update again.",
                                                        Toast.LENGTH_LONG
                                                    ).show()
                                                }
                                                is UpdateInstallResult.Error -> {
                                                    Toast.makeText(this@MainActivity, r.message, Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                            updatingNow = false
                                        }
                                    },
                                    enabled = !updatingNow,
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = EmmaColors.Orange,
                                        contentColor = EmmaColors.TextPrimary
                                    )
                                ) {
                                    Text(if (updatingNow) "Downloading…" else "Update", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                                Spacer(Modifier.width(4.dp))
                                TextButton(onClick = { availableUpdate = null }) {
                                    Text("Later", color = EmmaColors.TextSecondary, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        val data = intent.data
        if (data?.scheme.equals("emma", ignoreCase = true) &&
            (data?.host.equals("auth-callback", ignoreCase = true) || data?.path.orEmpty().contains("auth-callback", ignoreCase = true))
        ) {
            viewModel.completeOAuthCallback(data.toString())
            return
        }
        if (data?.scheme.equals("emma", ignoreCase = true) &&
            (data?.host.equals("pair", ignoreCase = true) || data?.path.equals("/pair", ignoreCase = true))
        ) {
            val parsed = RemotePairingQrParser.parse(data.toString())
            if (parsed != null) {
                pendingQrPair.value = parsed
            } else {
                Toast.makeText(this, "Invalid Olvie Desktop pairing QR code.", Toast.LENGTH_SHORT).show()
            }
        }
        if (intent.getBooleanExtra(EXTRA_OPEN_LIVE_VOICE, false) || data?.host == "live") {
            openLiveVoiceOnLaunch.value = true
        }
        if (intent.getBooleanExtra(EXTRA_HAS_SHARED_PAYLOAD, false)) {
            val sharedText = viewModel.consumePendingShare()
            if (!sharedText.isNullOrBlank()) {
                incomingDraftText.value = sharedText
            }
        }
    }

    private fun launchCamera() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA))
            return
        }
        val dir = File(cacheDir, "camera").apply { mkdirs() }
        val photo = File(dir, "capture_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", photo)
        pendingCameraUri = uri
        cameraLauncher.launch(uri)
    }

    private fun ensureMicPermissionAndStartLive(onReady: () -> Unit) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            onReady()
        } else {
            permissionLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
        }
    }

    private fun hasCorePermissions(): Boolean = corePermissions().all { perm ->
        ContextCompat.checkSelfPermission(this, perm) == PackageManager.PERMISSION_GRANTED
    }

    private fun requestCorePermissions() {
        permissionLauncher.launch(corePermissions())
    }

    private fun corePermissions(): Array<String> = buildList {
        add(Manifest.permission.ACCESS_FINE_LOCATION)
        add(Manifest.permission.ACCESS_COARSE_LOCATION)
        add(Manifest.permission.RECORD_AUDIO)
        add(Manifest.permission.CAMERA)
        add(Manifest.permission.READ_CONTACTS)
        add(Manifest.permission.READ_SMS)
        add(Manifest.permission.RECEIVE_SMS)
        add(Manifest.permission.RECEIVE_MMS)
        add(Manifest.permission.READ_CALL_LOG)
        add(Manifest.permission.WRITE_CALL_LOG)
        add(Manifest.permission.READ_PHONE_STATE)
        add(Manifest.permission.ANSWER_PHONE_CALLS)
        add(Manifest.permission.CALL_PHONE)
        add(Manifest.permission.SEND_SMS)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            add(Manifest.permission.POST_NOTIFICATIONS)
        }
    }.toTypedArray()

    companion object {
        const val EXTRA_OPEN_LIVE_VOICE = "extra_open_live_voice"
        const val EXTRA_HAS_SHARED_PAYLOAD = "extra_has_shared_payload"
    }
}
