package com.wannlabs.emma.core

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import android.view.WindowManager

/**
 * Provides a visual WindowContext on Android 11+ (API 30+) for TYPE_APPLICATION_OVERLAY windows.
 * Using a visual WindowContext instead of raw ApplicationContext avoids StrictMode violations,
 * BadTokenException, and stale DisplayMetrics across Pixel Fold fold/unfold transitions.
 */
object OverlayWindowHelper {

    fun createOverlayContext(base: Context): Context {
        val appCtx = base.applicationContext
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val dm = appCtx.getSystemService(DisplayManager::class.java)
            val display = dm?.getDisplay(Display.DEFAULT_DISPLAY)
            if (display != null) {
                return runCatching {
                    appCtx.createWindowContext(
                        display,
                        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                        null
                    )
                }.getOrDefault(appCtx)
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return runCatching {
                appCtx.createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
            }.getOrDefault(appCtx)
        }
        return appCtx
    }

    fun windowManagerOf(overlayContext: Context): WindowManager? =
        runCatching { overlayContext.getSystemService(Context.WINDOW_SERVICE) as? WindowManager }.getOrNull()

    fun currentDisplayWidthPx(overlayContext: Context): Int {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = runCatching {
                windowManagerOf(overlayContext)?.currentWindowMetrics?.bounds
            }.getOrNull()
            if (bounds != null && bounds.width() > 0) return bounds.width()
        }
        return overlayContext.resources.displayMetrics.widthPixels.coerceAtLeast(320)
    }
}
