package com.wannlabs.emma.launcher

import android.service.dreams.DreamService
import com.wannlabs.emma.core.EmmaApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/**
 * Official Android Screen Saver (DreamService) powered by Emma:
 * Selectable in Android Settings → Display → Screen Saver ("Olvie Screen Saver").
 * Supports interactive swipe-to-dismiss notifications, Clear All, OLED burn-in shift,
 * Night Dim mode, ambient photo slideshow, battery status, and Wannlabs Calendar glance.
 */
class EmmaScreenSaverService : DreamService() {

    private var dreamScope: CoroutineScope? = null
    private var controller: EmmaScreenSaverController? = null

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        val cfg = EmmaApp.containerOf(applicationContext).storage.getScreenSaverConfig()
        isInteractive = true
        isFullscreen = true
        isScreenBright = !cfg.nightDimMode

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        dreamScope = scope
        val ctrl = EmmaScreenSaverController(
            context = this,
            scope = scope,
            isPreview = false,
            onExitRequested = { finish() }
        )
        controller = ctrl
        setContentView(ctrl.createView())
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        controller?.start()
    }

    override fun onDreamingStopped() {
        controller?.stop()
        super.onDreamingStopped()
    }

    override fun onDetachedFromWindow() {
        controller?.stop()
        controller = null
        dreamScope?.cancel()
        dreamScope = null
        super.onDetachedFromWindow()
    }
}
