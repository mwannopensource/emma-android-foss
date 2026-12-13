package com.wannlabs.emma.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.KeyguardManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Display
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.LinearLayout
import android.widget.TextView
import com.wannlabs.emma.assistant.ScreenContextHolder
import com.wannlabs.emma.assistant.ScreenTextBlock
import com.wannlabs.emma.core.EmmaApp
import com.wannlabs.emma.core.EmmaCrashGuard
import com.wannlabs.emma.core.ScreenContext
import com.wannlabs.emma.core.UiNodeSnapshot
import com.wannlabs.emma.core.WannamiaOsRuntime
import com.wannlabs.emma.settings.EmmaControlCenterActivity
import com.wannlabs.emma.settings.EmmaShadeController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/**
 * Pure JVM-testable classifier that identifies Android's native SystemUI Notification Shade /
 * Quick Settings pull-down while strictly ignoring Volume sliders, Lock screen Keyguard,
 * Power menu, Screenshot previews, and Permission dialogs.
 */
object NativeShadeInterceptor {
    private val EVENT_IGNORED_TOKENS = listOf(
        "volume", "global_actions", "globalactions", "power off", "restart", "emergency",
        "keyguard", "bouncer", "lockscreen", "screenshot", "chooser", "biometric", "permission"
    )
    // Note: Android 14-16 NotificationShadeWindowView contains hidden keyguard_* / lockscreen_*
    // children even when unlocked, so window checks rely on KeyguardManager.isKeyguardLocked
    // and only exclude non-shade full-screen SystemUI dialogs (Power menu, Volume, Biometric).
    private val WINDOW_IGNORED_TOKENS = listOf(
        "volume_dialog", "volume_panel", "global_actions", "globalactions",
        "biometric", "auth_container", "chooser", "screenshot_preview"
    )
    private val SHADE_TOKENS = listOf(
        "notificationshade", "notification shade", "quick settings", "quicksettings",
        "shadewindow", "status_bar_expanded", "qs_panel", "notification panel",
        "notification_stack", "qs_frame", "qs_tile", "shade_header", "brightness_slider",
        "split_shade", "quick_qs", "notification_panel", "tile_label", "clear_all", "manage_text"
    )

    fun isNativeShadeEvent(
        packageName: String?,
        className: String?,
        eventTextJoined: String?,
        isKeyguardLocked: Boolean
    ): Boolean {
        if (isKeyguardLocked) return false
        if (!packageName.equals("com.android.systemui", ignoreCase = true)) return false
        val hay = "${className.orEmpty()} ${eventTextJoined.orEmpty()}".lowercase(Locale.US)
        if (hay.isBlank()) return false
        if (EVENT_IGNORED_TOKENS.any { hay.contains(it) }) return false
        return SHADE_TOKENS.any { hay.contains(it) }
    }

    /**
     * Android 15/16 Pixel SystemUI opens NotificationShade as a full-screen TYPE_SYSTEM window
     * with title=null (sharing NotificationShadeWindowView with hidden keyguard_* views).
     * When KeyguardManager confirms unlocked, any full-screen focused TYPE_SYSTEM window from
     * com.android.systemui not matching Power/Volume/Biometric dialogs is the notification shade.
     */
    fun isNativeShadeWindow(
        packageName: String?,
        isSystemWindow: Boolean,
        boundsWidth: Int,
        boundsHeight: Int,
        screenWidth: Int,
        screenHeight: Int,
        nodeHintsJoined: String,
        isKeyguardLocked: Boolean
    ): Boolean {
        if (isKeyguardLocked || !isSystemWindow) return false
        val pkg = packageName?.trim().orEmpty()
        if (pkg.isNotEmpty() && !pkg.equals("com.android.systemui", ignoreCase = true)) return false
        if (screenWidth <= 0 || screenHeight <= 0) return false
        val wideEnough = boundsWidth >= (screenWidth * 0.72f)
        val tallEnough = boundsHeight >= (screenHeight * 0.72f)
        if (!wideEnough || !tallEnough) return false

        val hay = nodeHintsJoined.lowercase(Locale.US)
        if (WINDOW_IGNORED_TOKENS.any { hay.contains(it) }) return false
        return true
    }
}

/**
 * Opt-in Accessibility Service that powers Emma's Agentic UI Control:
 * - Reads live screen hierarchy (indexed UI tree)
 * - Performs clicks, text input, swipes/scrolls, Back/Home
 * - Displays an always-accessible floating "Olvie Working · Stop" overlay pill while running
 */
class EmmaAccessibilityService : AccessibilityService() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var lastCapturedNodes: List<Pair<UiNodeSnapshot, AccessibilityNodeInfo>> = emptyList()
    private var overlayView: LinearLayout? = null
    private var overlayStatusLabel: TextView? = null
    private var windowManager: WindowManager? = null
    private var lastShadeInterceptMs: Long = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _connected.value = true
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        EmmaShadeController.bumpHostRevision()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        runCatching {
            val pkg = event.packageName?.toString()
            if (!pkg.isNullOrBlank() && pkg != packageName && pkg != "com.android.systemui") {
                lastForegroundPackage = pkg
            }

            val type = event.eventType

            // Automatically suppress native Android screenshot preview/editor overlay ONLY when explicitly opted in
            if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
                (pkg.equals("com.android.systemui", ignoreCase = true) || pkg.equals("com.google.android.markup", ignoreCase = true))
            ) {
                if (maybeDismissNativeScreenshotUi(event)) return@runCatching
            }

            // Opt-in only: intercept Android's native SystemUI pull-down shade (both state & windows changes)
            if ((type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
                    pkg.equals("com.android.systemui", ignoreCase = true)) ||
                type == AccessibilityEvent.TYPE_WINDOWS_CHANGED
            ) {
                maybeReplaceNativeShade(event)
            }
        }
    }

    private var lastScreenshotDismissMs: Long = 0L

    private fun maybeDismissNativeScreenshotUi(event: AccessibilityEvent): Boolean {
        if (EmmaCrashGuard.isSafeModeActive(applicationContext)) return false
        val now = System.currentTimeMillis()
        if (now - lastScreenshotDismissMs < 900L) return false
        val cfg = runCatching {
            EmmaApp.containerOf(applicationContext).storage.getControlCenterConfig()
        }.getOrNull() ?: return false
        if (!cfg.suppressNativeScreenshotUi) return false

        val cls = event.className?.toString().orEmpty()
        val root = runCatching { rootInActiveWindow }.getOrNull()
        val hints = buildString {
            event.text?.forEach { append(it).append(' ') }
            event.contentDescription?.let { append(it).append(' ') }
            append(collectShallowIdHints(root, maxNodes = 16))
        }
        val pkg = event.packageName?.toString()
        if (!com.wannlabs.emma.settings.EmmaScreenshotHelper.isNativeScreenshotOverlay(pkg, cls, hints)) {
            return false
        }
        lastScreenshotDismissMs = now
        // Click native dismiss button if present, otherwise Back cleanly dismisses the native screenshot overlay
        val dismissBtn = runCatching {
            root?.findAccessibilityNodeInfosByViewId("com.android.systemui:id/screenshot_dismiss_button")?.firstOrNull()
                ?: root?.findAccessibilityNodeInfosByViewId("com.android.systemui:id/screenshot_dismiss_image")?.firstOrNull()
        }.getOrNull()
        if (dismissBtn != null) {
            runCatching { dismissBtn.performAction(AccessibilityNodeInfo.ACTION_CLICK) }
        } else {
            performGlobalAction(GLOBAL_ACTION_BACK)
        }
        return true
    }

    private fun maybeReplaceNativeShade(event: AccessibilityEvent) {
        if (EmmaCrashGuard.isSafeModeActive(applicationContext)) return
        val alreadyOpen = EmmaShadeController.state.value.isShadeOpen
        val now = System.currentTimeMillis()
        val minGapMs = if (alreadyOpen) 250L else 850L
        if (now - lastShadeInterceptMs < minGapMs) return

        val cfg = runCatching {
            EmmaApp.containerOf(applicationContext).storage.getControlCenterConfig()
        }.getOrNull() ?: return
        if (!cfg.enabled || !cfg.replaceNativeShade) return

        val km = getSystemService(KeyguardManager::class.java)
        val locked = km?.isKeyguardLocked == true
        if (locked) return

        val cls = event.className?.toString().orEmpty()
        val textJoined = buildString {
            event.text?.forEach { append(it).append(' ') }
            event.contentDescription?.let { append(it) }
        }
        var isShade = NativeShadeInterceptor.isNativeShadeEvent(event.packageName?.toString(), cls, textJoined, false)

        if (!isShade) {
            val dm = resources.displayMetrics
            val systemWins = runCatching {
                windows?.filter { w ->
                    w.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_SYSTEM
                }.orEmpty()
            }.getOrDefault(emptyList())
            for (win in systemWins) {
                val rect = Rect()
                win.getBoundsInScreen(rect)
                if (rect.width() < (dm.widthPixels * 0.72f) || rect.height() < (dm.heightPixels * 0.72f)) continue
                if (!win.isFocused && !win.isActive) continue
                val root = runCatching { win.root }.getOrNull()
                val winPkg = root?.packageName?.toString()
                    ?: event.packageName?.toString()
                val hints = collectShallowIdHints(root, maxNodes = 24)
                if (NativeShadeInterceptor.isNativeShadeWindow(
                        packageName = winPkg,
                        isSystemWindow = true,
                        boundsWidth = rect.width(),
                        boundsHeight = rect.height(),
                        screenWidth = dm.widthPixels,
                        screenHeight = dm.heightPixels,
                        nodeHintsJoined = hints,
                        isKeyguardLocked = false
                    )
                ) {
                    isShade = true
                    break
                }
            }
        }
        if (!isShade) return

        lastShadeInterceptMs = now
        val collapsedPrivileged = WannamiaOsRuntime.collapseNativeStatusBar(applicationContext)
        val dismissedA11y = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
        } else {
            performGlobalAction(GLOBAL_ACTION_BACK)
        }
        if (collapsedPrivileged || dismissedA11y) {
            if (!alreadyOpen) {
                mainHandler.postDelayed({
                    runCatching {
                        WannamiaOsRuntime.collapseNativeStatusBar(applicationContext)
                        startActivity(
                            Intent(applicationContext, EmmaControlCenterActivity::class.java).apply {
                                addFlags(
                                    Intent.FLAG_ACTIVITY_NEW_TASK or
                                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                                        Intent.FLAG_ACTIVITY_NO_ANIMATION
                                )
                            }
                        )
                    }
                }, 60L)
            } else {
                // Re-sweep briefly after finger lift so native SystemUI never lingers above Wannamia Control Center
                mainHandler.postDelayed({
                    WannamiaOsRuntime.collapseNativeStatusBar(applicationContext)
                    dismissNativeShadeIfConnected()
                }, 140L)
            }
        }
    }

    private fun collectShallowIdHints(root: AccessibilityNodeInfo?, maxNodes: Int): String {
        if (root == null) return ""
        val sb = StringBuilder()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var seen = 0
        while (queue.isNotEmpty() && seen < maxNodes) {
            val n = queue.removeFirst()
            seen++
            n.viewIdResourceName?.let { sb.append(it).append(' ') }
            n.className?.let { sb.append(it).append(' ') }
            for (i in 0 until n.childCount.coerceAtMost(8)) {
                n.getChild(i)?.let { queue.add(it) }
            }
        }
        return sb.toString()
    }

    override fun onInterrupt() {
        hideStopOverlay()
    }

    override fun onDestroy() {
        hideStopOverlay()
        clearCapturedNodes()
        if (instance === this) instance = null
        _connected.value = false
        EmmaShadeController.bumpHostRevision()
        super.onDestroy()
    }

    fun captureLiveScreenContext(): ScreenContext {
        val root = rootInActiveWindow ?: return ScreenContext(packageName = lastForegroundPackage)
        clearCapturedNodes()
        val collected = mutableListOf<Pair<UiNodeSnapshot, AccessibilityNodeInfo>>()
        val textParts = mutableListOf<String>()
        val textBlocks = mutableListOf<ScreenTextBlock>()
        val pkg = root.packageName?.toString().orEmpty().ifBlank { lastForegroundPackage }

        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 22 || collected.size >= MAX_UI_NODES) return
            if (!node.isVisibleToUser) return

            val text = node.text?.toString()?.trim().orEmpty()
            val desc = node.contentDescription?.toString()?.trim().orEmpty()
            val viewId = node.viewIdResourceName?.substringAfterLast("/")?.trim().orEmpty()
            val cls = node.className?.toString()?.substringAfterLast(".")?.trim().orEmpty()
            val interactive = node.isClickable || node.isEditable || node.isCheckable || node.isScrollable

            if (text.isNotBlank() && textParts.size < 80) textParts.add(text)
            if (interactive || text.isNotBlank() || desc.isNotBlank()) {
                val rect = Rect()
                node.getBoundsInScreen(rect)
                if (rect.width() > 4 && rect.height() > 4) {
                    if (text.isNotBlank() && textBlocks.size < 120) {
                        textBlocks.add(ScreenTextBlock(text.take(300), rect.left, rect.top, rect.right, rect.bottom))
                    } else if (desc.isNotBlank() && textBlocks.size < 120) {
                        textBlocks.add(ScreenTextBlock(desc.take(220), rect.left, rect.top, rect.right, rect.bottom))
                    }
                    val snapshot = UiNodeSnapshot(
                        index = collected.size + 1,
                        text = text.take(120),
                        contentDesc = desc.take(100),
                        className = cls,
                        viewId = viewId.take(60),
                        clickable = node.isClickable,
                        editable = node.isEditable,
                        scrollable = node.isScrollable,
                        checked = if (node.isCheckable) node.isChecked else null,
                        centerX = rect.centerX(),
                        centerY = rect.centerY()
                    )
                    val keptNode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        node
                    } else {
                        @Suppress("DEPRECATION")
                        AccessibilityNodeInfo.obtain(node)
                    }
                    collected.add(snapshot to keptNode)
                }
            }

            for (i in 0 until node.childCount) {
                walk(node.getChild(i), depth + 1)
            }
        }

        walk(root, 0)
        lastCapturedNodes = collected
        if (textBlocks.isNotEmpty()) {
            ScreenContextHolder.updateScreenTextBlocks(textBlocks)
        }

        val appLabel = runCatching {
            val ai = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(ai).toString()
        }.getOrDefault(pkg)

        return ScreenContext(
            packageName = pkg,
            appLabel = appLabel,
            extractedText = textParts.distinct().joinToString(" | ").take(1800),
            uiNodes = collected.map { it.first }
        )
    }

    fun getNodeSnapshot(index: Int): UiNodeSnapshot? =
        lastCapturedNodes.firstOrNull { it.first.index == index }?.first

    fun clickNode(index: Int): Boolean {
        val pair = lastCapturedNodes.firstOrNull { it.first.index == index } ?: return false
        val (snap, node) = pair
        var cursor: AccessibilityNodeInfo? = node
        var hops = 0
        while (cursor != null && hops < 5) {
            if (cursor.isClickable) {
                val ok = cursor.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                if (ok) return true
            }
            cursor = cursor.parent
            hops++
        }
        return tapCoordinates(snap.centerX.toFloat(), snap.centerY.toFloat())
    }

    fun typeText(index: Int, text: String): Boolean {
        val pair = lastCapturedNodes.firstOrNull { it.first.index == index } ?: return false
        val (snap, node) = pair
        node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        val setOk = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        if (!setOk) {
            tapCoordinates(snap.centerX.toFloat(), snap.centerY.toFloat())
        }
        return setOk
    }

    fun tapCoordinates(x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 60L)
        return dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    fun scrollScreen(direction: String): Boolean {
        val dm = resources.displayMetrics
        val cx = dm.widthPixels / 2f
        val cy = dm.heightPixels / 2f
        val (startX, startY, endX, endY) = when (direction.lowercase()) {
            "up" -> listOf(cx, dm.heightPixels * 0.30f, cx, dm.heightPixels * 0.78f)
            "left" -> listOf(dm.widthPixels * 0.80f, cy, dm.widthPixels * 0.20f, cy)
            "right" -> listOf(dm.widthPixels * 0.20f, cy, dm.widthPixels * 0.80f, cy)
            else -> listOf(cx, dm.heightPixels * 0.78f, cx, dm.heightPixels * 0.26f)
        }
        val path = Path().apply {
            moveTo(startX, startY)
            lineTo(endX, endY)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 320L)
        return dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    fun goBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)
    fun goHome(): Boolean = performGlobalAction(GLOBAL_ACTION_HOME)

    /**
     * Captures a live software Bitmap of the active display on Android 11+ (API 30+)
     * for Emma Circle to Search & Copy when triggered from the Control Center or Floating Taskbar.
     */
    fun captureScreenBitmap(onResult: (Bitmap?) -> Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            onResult(null)
            return
        }
        runCatching {
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                mainExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(screenshot: ScreenshotResult) {
                        val bmp = runCatching {
                            val hw = Bitmap.wrapHardwareBuffer(screenshot.hardwareBuffer, screenshot.colorSpace)
                            val copy = hw?.copy(Bitmap.Config.ARGB_8888, false)
                            hw?.recycle()
                            screenshot.hardwareBuffer.close()
                            copy
                        }.getOrNull()
                        onResult(bmp)
                    }

                    override fun onFailure(errorCode: Int) {
                        onResult(null)
                    }
                }
            )
        }.onFailure { onResult(null) }
    }

    fun showStopOverlay(status: String, onStop: () -> Unit) {
        mainHandler.post {
            if (overlayView != null) {
                overlayStatusLabel?.text = status
                return@post
            }
            val wm = windowManager ?: return@post
            val dp = { v: Int ->
                TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()
            }

            val container = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(10), dp(12), dp(10))
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#EE181310"))
                    cornerRadius = dp(28).toFloat()
                    setStroke(dp(1), Color.parseColor("#AAFF7A3D"))
                }
                elevation = dp(8).toFloat()
            }

            val statusView = TextView(this).apply {
                text = status
                setTextColor(Color.parseColor("#F5F2EE"))
                textSize = 13f
                maxLines = 1
                setPadding(0, 0, dp(12), 0)
            }

            val stopButton = TextView(this).apply {
                text = "STOP"
                setTextColor(Color.parseColor("#140E0B"))
                textSize = 12f
                setPadding(dp(12), dp(6), dp(12), dp(6))
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#FF7A3D"))
                    cornerRadius = dp(18).toFloat()
                }
                setOnClickListener {
                    onStop()
                    hideStopOverlay()
                }
            }

            container.addView(statusView)
            container.addView(stopButton)

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                y = dp(48)
            }

            runCatching {
                wm.addView(container, params)
                overlayView = container
                overlayStatusLabel = statusView
            }
        }
    }

    fun updateStopOverlay(status: String) {
        mainHandler.post {
            overlayStatusLabel?.text = status
        }
    }

    fun hideStopOverlay() {
        mainHandler.post {
            val view = overlayView ?: return@post
            runCatching { windowManager?.removeView(view) }
            overlayView = null
            overlayStatusLabel = null
        }
    }

    private fun clearCapturedNodes() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            for ((_, node) in lastCapturedNodes) {
                @Suppress("DEPRECATION")
                runCatching { node.recycle() }
            }
        }
        lastCapturedNodes = emptyList()
    }

    companion object {
        private const val MAX_UI_NODES = 65

        @Volatile
        var instance: EmmaAccessibilityService? = null
            private set

        @Volatile
        var lastForegroundPackage: String = ""
            private set

        private val _connected = MutableStateFlow(false)
        val connected: StateFlow<Boolean> = _connected.asStateFlow()

        fun dismissNativeShadeIfConnected(): Boolean {
            val svc = instance ?: return false
            return runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    svc.performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
                } else {
                    svc.performGlobalAction(GLOBAL_ACTION_BACK)
                }
            }.getOrDefault(false)
        }
    }
}
