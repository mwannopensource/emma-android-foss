package com.wannlabs.emma.settings

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import com.wannlabs.emma.accessibility.EmmaAccessibilityService
import com.wannlabs.emma.core.OverlayWindowHelper
import com.wannlabs.emma.core.WannamiaOsRuntime
import kotlin.math.abs

/**
 * Top-edge Wannamia Status Bar & pull-down Control Center trigger (SYSTEM_ALERT_WINDOW).
 *
 * On Wannamia OS (with privileged STATUS_BAR permission):
 *  - Completely suppresses Android's stock SystemUI top status bar & pull-down shade
 *  - Renders Wannamia's own custom top status bar (Wannlabs 3D W emblem, live clock,
 *    notification badge, Wi-Fi/cellular indicators, Ember battery pill)
 *  - Tap or swipe down anywhere on the bar to open Wannamia Control Center
 *
 * On stock Android (non-privileged):
 *  - Renders a slim non-intrusive top pull-down handle strip.
 */
class EmmaShadeEdgeOverlay(context: Context) {

    private val overlayContext: Context = OverlayWindowHelper.createOverlayContext(context)
    private val windowManager: WindowManager? = OverlayWindowHelper.windowManagerOf(overlayContext)
    private val mainHandler = Handler(Looper.getMainLooper())

    private var rootView: View? = null
    private var attachedWindowManager: WindowManager? = null
    private var wannamiaBar: WannamiaStatusBarView? = null
    private var currentState: ShadeEdgeRuntimeState = ShadeEdgeRuntimeState()
    private var lastAppliedKey: String? = null
    private var nativeBarSuppressed: Boolean = false

    fun applyState(state: ShadeEdgeRuntimeState) {
        currentState = state
        mainHandler.post {
            val osInfo = WannamiaOsRuntime.inspect(overlayContext)
            val a11ySvc = EmmaAccessibilityService.instance
            val canAttachOverlay = a11ySvc != null || Settings.canDrawOverlays(overlayContext)
            val useWannamiaStatusBar = osInfo.isWannamiaOs &&
                !state.isSafeMode &&
                state.config.enabled &&
                state.config.replaceNativeShade &&
                canAttachOverlay

            syncNativeStatusBarSuppression(useWannamiaStatusBar)

            if (!state.shouldShowEdgeHandle() || !canAttachOverlay) {
                detach()
                return@post
            }
            val useA11yLayer = useWannamiaStatusBar && a11ySvc != null
            val mode = when {
                useA11yLayer -> "wannamia-bar-a11y"
                useWannamiaStatusBar -> "wannamia-bar-app"
                else -> "edge-strip"
            }
            val key = "$mode:${state.hostRevision}:${state.config.edgeZone}:${state.config.doubleTapScreenshotEnabled}:${OverlayWindowHelper.currentDisplayWidthPx(overlayContext)}"
            if (rootView != null && lastAppliedKey == key) {
                wannamiaBar?.refresh()
                return@post
            }
            rebuild(key, useWannamiaStatusBar, useA11yLayer)
        }
    }

    fun updateNotificationCount(count: Int) {
        mainHandler.post {
            wannamiaBar?.updateNotificationCount(count)
        }
    }

    fun onConfigurationChanged() {
        mainHandler.post {
            if (rootView != null && currentState.shouldShowEdgeHandle()) {
                val osInfo = WannamiaOsRuntime.inspect(overlayContext)
                val a11ySvc = EmmaAccessibilityService.instance
                val useWannamiaStatusBar = osInfo.isWannamiaOs &&
                    !currentState.isSafeMode &&
                    currentState.config.enabled &&
                    currentState.config.replaceNativeShade
                val useA11yLayer = useWannamiaStatusBar && a11ySvc != null
                val mode = when {
                    useA11yLayer -> "wannamia-bar-a11y"
                    useWannamiaStatusBar -> "wannamia-bar-app"
                    else -> "edge-strip"
                }
                val key = "$mode:${currentState.hostRevision}:${currentState.config.edgeZone}:${currentState.config.doubleTapScreenshotEnabled}:${OverlayWindowHelper.currentDisplayWidthPx(overlayContext)}"
                if (lastAppliedKey != key) {
                    rebuild(key, useWannamiaStatusBar, useA11yLayer)
                }
            }
        }
    }

    fun destroy() {
        mainHandler.post {
            detach()
            syncNativeStatusBarSuppression(false)
        }
    }

    private fun syncNativeStatusBarSuppression(shouldHide: Boolean) {
        if (nativeBarSuppressed == shouldHide) return
        val ok = WannamiaOsRuntime.setNativeStatusBarHidden(overlayContext, shouldHide)
        if (ok || !shouldHide) {
            nativeBarSuppressed = shouldHide
        }
    }

    private fun detach() {
        wannamiaBar?.release()
        wannamiaBar = null
        val wm = attachedWindowManager ?: windowManager
        rootView?.let { v ->
            runCatching { wm?.removeViewImmediate(v) }
                .onFailure { runCatching { wm?.removeView(v) } }
        }
        rootView = null
        attachedWindowManager = null
        lastAppliedKey = null
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun rebuild(layoutKey: String, useWannamiaStatusBar: Boolean, useA11yLayer: Boolean) {
        val a11ySvc = if (useA11yLayer) EmmaAccessibilityService.instance else null
        val activeWm = if (a11ySvc != null) {
            a11ySvc.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: windowManager
        } else {
            windowManager
        } ?: return
        val canAttach = a11ySvc != null || Settings.canDrawOverlays(overlayContext)
        if (!canAttach) {
            detach()
            return
        }
        detach()

        val screenWidth = OverlayWindowHelper.currentDisplayWidthPx(overlayContext)
        val zone = currentState.config.edgeZone
        val widthPx = if (useWannamiaStatusBar || zone == "full") {
            WindowManager.LayoutParams.MATCH_PARENT
        } else if (zone == "center") {
            (screenWidth * 0.34f).toInt().coerceIn(dp(104), dp(220))
        } else {
            (screenWidth * 0.32f).toInt().coerceIn(dp(104), dp(220))
        }
        val grav = when {
            useWannamiaStatusBar || zone == "full" || zone == "center" -> Gravity.TOP or Gravity.CENTER_HORIZONTAL
            else -> Gravity.TOP or Gravity.END
        }

        val strip: FrameLayout
        val stripHeightPx: Int
        if (useWannamiaStatusBar) {
            val barView = WannamiaStatusBarView(overlayContext)
            wannamiaBar = barView
            strip = barView.buildRootView()
            stripHeightPx = barView.resolveStatusBarHeightPx()
        } else {
            stripHeightPx = dp(20)
            strip = FrameLayout(overlayContext).apply {
                contentDescription = "Swipe down for Olvie Control Center"
            }
            val indicator = View(overlayContext).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(999).toFloat()
                    setColor(Color.parseColor("#55FFA54C"))
                }
            }
            strip.addView(
                indicator,
                FrameLayout.LayoutParams(dp(44), dp(3), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
                    topMargin = dp(2)
                }
            )
        }

        var downX = 0f
        var downY = 0f
        var triggered = false
        var moved = false
        var lastTapMs = 0L
        var lastTapX = 0f
        var lastTapY = 0f
        val doubleTapSlopPx = dp(52).toFloat()
        val swipeThresholdPx = if (useWannamiaStatusBar) dp(14) else dp(18)

        strip.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.rawX
                    downY = ev.rawY
                    triggered = false
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dy = ev.rawY - downY
                    val dx = abs(ev.rawX - downX)
                    if (abs(dy) > dp(10) || dx > dp(10)) moved = true
                    if (!triggered && dy > swipeThresholdPx && dy > dx * 1.0f) {
                        triggered = true
                        lastTapMs = 0L
                        openControlCenter()
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!triggered && !moved) {
                        if (useWannamiaStatusBar) {
                            openControlCenter()
                        } else if (currentState.config.doubleTapScreenshotEnabled) {
                            val now = System.currentTimeMillis()
                            if (EmmaScreenshotHelper.isDoubleTap(
                                    lastTapMs, now, lastTapX, lastTapY, ev.rawX, ev.rawY, doubleTapSlopPx
                                )
                            ) {
                                lastTapMs = 0L
                                EmmaScreenshotManager.captureAndSave(overlayContext)
                            } else {
                                lastTapMs = now
                                lastTapX = ev.rawX
                                lastTapY = ev.rawY
                            }
                        }
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> true
                else -> false
            }
        }

        val windowType = if (a11ySvc != null) {
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        } else {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        }

        val params = WindowManager.LayoutParams(
            widthPx,
            stripHeightPx,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = grav
            y = 0
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        runCatching {
            activeWm.addView(strip, params)
            rootView = strip
            attachedWindowManager = activeWm
            lastAppliedKey = layoutKey
        }
    }

    private fun openControlCenter() {
        WannamiaOsRuntime.collapseNativeStatusBar(overlayContext)
        EmmaAccessibilityService.dismissNativeShadeIfConnected()
        val intent = Intent(overlayContext, EmmaControlCenterActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_NO_ANIMATION
            )
        }
        val a11y = EmmaAccessibilityService.instance
        if (a11y == null || !runCatching { a11y.startActivity(intent); true }.getOrDefault(false)) {
            runCatching { overlayContext.startActivity(intent) }
        }
        mainHandler.postDelayed({
            WannamiaOsRuntime.collapseNativeStatusBar(overlayContext)
            EmmaAccessibilityService.dismissNativeShadeIfConnected()
        }, 140L)
        mainHandler.postDelayed({
            WannamiaOsRuntime.collapseNativeStatusBar(overlayContext)
            EmmaAccessibilityService.dismissNativeShadeIfConnected()
        }, 320L)
    }

    private fun dp(value: Int): Int = (value * overlayContext.resources.displayMetrics.density).toInt()
}
