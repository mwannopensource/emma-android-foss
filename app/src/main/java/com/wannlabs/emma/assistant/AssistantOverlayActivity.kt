package com.wannlabs.emma.assistant

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import com.wannlabs.emma.MainActivity
import com.wannlabs.emma.core.EmmaApp
import com.wannlabs.emma.ui.EmmaViewModel
import com.wannlabs.emma.ui.screens.OverlaySheetContent
import com.wannlabs.emma.ui.theme.EmmaTheme

/**
 * Translucent floating bottom-sheet Digital Assistant overlay summoned by:
 * - Power button long-press / corner swipe (Default Digital Assistant)
 * - Quick Settings Tile ("Ask Olvie")
 * - Home Screen Widget
 * - ACTION_ASSIST / ACTION_VOICE_COMMAND
 */
class AssistantOverlayActivity : ComponentActivity() {

    private val viewModel: EmmaViewModel by viewModels {
        EmmaViewModel.Factory(applicationContext, EmmaApp.containerOf(this))
    }

    private val micPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.listenForVoiceTurn(autoSpeak = viewModel.state.value.speakOverlayReplies)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Direct system ACTION_ASSIST (long-press Home / bottom pill) -> launch Emma Circle to Search & OCR
        if (intent?.action == Intent.ACTION_ASSIST && intent?.getBooleanExtra(EXTRA_FROM_ASSIST, false) != true) {
            com.wannlabs.emma.search.EmmaCircleSearchActivity.launchFromLiveScreen(applicationContext)
            finish()
            return
        }
        val autoListen = intent?.getBooleanExtra(EXTRA_AUTO_LISTEN, false) == true ||
            intent?.action == Intent.ACTION_VOICE_COMMAND

        setContent {
            EmmaTheme {
                val state by viewModel.state.collectAsState()
                val voicePhase by viewModel.voicePhase.collectAsState()

                LaunchedEffect(autoListen, state.signedIn) {
                    if (autoListen && state.signedIn) {
                        triggerOverlayVoice()
                    }
                }

                OverlaySheetContent(
                    state = state,
                    voicePhase = voicePhase,
                    authToken = viewModel.getAuthHeaderToken(),
                    attachmentUrlBuilder = viewModel::rawAttachmentUrl,
                    onSend = { text, withScreen ->
                        viewModel.sendMessage(
                            rawText = text,
                            speakResult = state.speakOverlayReplies,
                            useScreenContext = withScreen
                        )
                    },
                    onMic = ::triggerOverlayVoice,
                    onToggleScreenContext = viewModel::toggleIncludeScreenContext,
                    onDecideAction = viewModel::decidePendingAction,
                    onOpenFullApp = {
                        startActivity(
                            Intent(this@AssistantOverlayActivity, MainActivity::class.java)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        )
                        finish()
                    },
                    onOpenLiveVoice = {
                        startActivity(
                            Intent(this@AssistantOverlayActivity, MainActivity::class.java).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                putExtra(MainActivity.EXTRA_OPEN_LIVE_VOICE, true)
                            }
                        )
                        finish()
                    },
                    onDismiss = {
                        viewModel.stopLiveVoiceMode()
                        finish()
                    }
                )
            }
        }
    }

    private fun triggerOverlayVoice() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            viewModel.listenForVoiceTurn(autoSpeak = viewModel.state.value.speakOverlayReplies)
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    companion object {
        const val EXTRA_FROM_ASSIST = "extra_from_assist"
        const val EXTRA_AUTO_LISTEN = "extra_auto_listen"
    }
}
