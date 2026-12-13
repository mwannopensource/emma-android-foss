package com.wannlabs.emma.ar

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableIntStateOf
import androidx.lifecycle.lifecycleScope
import com.wannlabs.emma.core.EmmaApp
import com.wannlabs.emma.ui.theme.EmmaTheme
import kotlinx.coroutines.launch

/**
 * Official Android XR Projected Eyewear Activity (`XR_PROJECTED` / `XR_PROJECTED_LAUNCHER`).
 * Renders the Olvie AR Mini-App Platform directly on connected Android XR display glasses
 * with an additive-transparent pure-black optical canvas and temple-gesture input events.
 */
class EmmaProjectedGlassesActivity : ComponentActivity() {

    private lateinit var controller: ArPlatformController
    private lateinit var hardwareBridge: ArHardwareBridge
    private val hardwareTriggerNonce = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val container = EmmaApp.containerOf(this)
        controller = ArPlatformController(container, lifecycleScope)

        intent?.getStringExtra(EmmaArActivity.EXTRA_INITIAL_LENS_ID)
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
                    isProjectedDisplay = true,
                    hardwareTriggerNonce = hardwareTriggerNonce.intValue,
                    onRecenterPose = { hardwareBridge.recenterHeadPose() },
                    onProjectToGlasses = {},
                    onClose = { finish() }
                )
            }
        }
    }

    override fun onDestroy() {
        hardwareBridge.stop()
        controller.release()
        super.onDestroy()
    }
}
