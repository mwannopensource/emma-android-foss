package com.wannlabs.emma.ar

import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableIntStateOf
import androidx.lifecycle.lifecycleScope
import com.wannlabs.emma.core.EmmaApp
import com.wannlabs.emma.ui.theme.EmmaTheme
import kotlinx.coroutines.launch

/**
 * Standalone phone launcher Activity for the Olvie AR Mini-App Platform & Glasses Simulator.
 * Lets users test Power Scouter, MonsterDex AR, Olvie Live Vision, Live OCR/Translate,
 * and custom Olvie-built AR lenses on their phone today, and project directly to
 * connected Android XR glasses when paired.
 */
class EmmaArActivity : ComponentActivity() {

    private lateinit var controller: ArPlatformController
    private lateinit var hardwareBridge: ArHardwareBridge
    private val hardwareTriggerNonce = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val container = EmmaApp.containerOf(this)
        controller = ArPlatformController(container, lifecycleScope)

        intent?.getStringExtra(EXTRA_INITIAL_LENS_ID)
            ?.takeIf { it.isNotBlank() }
            ?.let { controller.selectLens(it) }

        hardwareBridge = ArHardwareBridge(
            activity = this,
            scope = lifecycleScope,
            onTempleTrigger = { hardwareTriggerNonce.intValue += 1 }
        )
        hardwareBridge.start()

        lifecycleScope.launch {
            hardwareBridge.hardwareStatus.collect { controller.updateHardwareStatus(it) }
        }
        lifecycleScope.launch {
            hardwareBridge.headPose.collect { controller.updateHeadPose(it) }
        }

        setContent {
            EmmaTheme {
                EmmaArHostScreen(
                    controller = controller,
                    isProjectedDisplay = false,
                    hardwareTriggerNonce = hardwareTriggerNonce.intValue,
                    onRecenterPose = { hardwareBridge.recenterHeadPose() },
                    onProjectToGlasses = {
                        val ok = hardwareBridge.launchOnConnectedGlasses(controller.state.value.activeLensId)
                        if (!ok) {
                            Toast.makeText(
                                this,
                                "Connect Android XR glasses to project directly to lenses.",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    },
                    onClose = { finish() }
                )
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        return when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> {
                hardwareTriggerNonce.intValue += 1
                true
            }
            KeyEvent.KEYCODE_VOLUME_DOWN -> {
                controller.cycleLens(1)
                true
            }
            else -> super.onKeyDown(keyCode, event)
        }
    }

    override fun onDestroy() {
        hardwareBridge.stop()
        controller.release()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_INITIAL_LENS_ID = "extra_initial_lens_id"
    }
}
