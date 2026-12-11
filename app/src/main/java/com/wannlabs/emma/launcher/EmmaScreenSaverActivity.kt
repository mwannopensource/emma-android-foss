package com.wannlabs.emma.launcher

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope

/**
 * Full-screen preview & on-demand Bedside Screen Saver Activity sharing the exact same
 * [EmmaScreenSaverController] as [EmmaScreenSaverService] (including swipe-to-dismiss notifications).
 */
class EmmaScreenSaverActivity : ComponentActivity() {

    private var controller: EmmaScreenSaverController? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val isPreview = intent?.getBooleanExtra(EXTRA_PREVIEW_MODE, true) != false
        val ctrl = EmmaScreenSaverController(
            context = this,
            scope = lifecycleScope,
            isPreview = isPreview,
            onExitRequested = { finish() }
        )
        controller = ctrl
        setContentView(ctrl.createView())
    }

    override fun onStart() {
        super.onStart()
        controller?.start()
    }

    override fun onStop() {
        controller?.stop()
        super.onStop()
    }

    companion object {
        const val EXTRA_PREVIEW_MODE = "extra_preview_mode"
    }
}
