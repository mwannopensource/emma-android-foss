package com.wannlabs.emma.launcher

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.wannlabs.emma.R
import com.wannlabs.emma.core.EmmaConfig
import kotlinx.coroutines.CoroutineScope
import kotlin.math.abs

/**
 * Pixel Fold / Large-Screen style Floating Taskbar Overlay powered by Emma APK.
 * Floats cleanly above all apps (SYSTEM_ALERT_WINDOW), collapses into a sleek slim
 * bottom handle so it never obstructs content, auto-hides whenever Emma Keyboard or
 * Emma Home Screen is active, and launches Emma All Apps, Emma Search, Emma Phone,
 * Emma Messages, Emma Camera, Emma Files, and Wannlabs Apps with 1 tap.
 */
class EmmaTaskbarOverlay(
    baseContext: Context,
    private val scope: CoroutineScope
) {
    private val context: Context = com.wannlabs.emma.core.OverlayWindowHelper.createOverlayContext(baseContext)
    private val windowManager: WindowManager? = com.wannlabs.emma.core.OverlayWindowHelper.windowManagerOf(context)
    private val mainHandler = Handler(Looper.getMainLooper())

    private var rootView: View? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var currentState: TaskbarRuntimeState = TaskbarRuntimeState()
    private var expanded: Boolean = true
    private var yOffsetPx: Int = dp(18)

    private val autoCollapseRunnable = Runnable {
        if (expanded && currentState.config.autoCollapseSeconds > 0) {
            expanded = false
            rebuildOverlayView()
        }
    }

    fun applyState(state: TaskbarRuntimeState) {
        val prevConfig = currentState.config
        currentState = state
        mainHandler.post {
            if (!state.shouldBeVisible() || !Settings.canDrawOverlays(context)) {
                detachOverlay()
                return@post
            }
            if (prevConfig.autoCollapseSeconds != state.config.autoCollapseSeconds && state.config.autoCollapseSeconds == 0) {
                expanded = true
            }
            rebuildOverlayView()
            scheduleAutoCollapseIfNeeded()
        }
    }

    fun onConfigurationChanged() {
        mainHandler.post {
            if (rootView != null && currentState.shouldBeVisible()) {
                rebuildOverlayView()
            }
        }
    }

    fun destroy() {
        mainHandler.removeCallbacks(autoCollapseRunnable)
        mainHandler.post { detachOverlay() }
    }

    private fun scheduleAutoCollapseIfNeeded() {
        mainHandler.removeCallbacks(autoCollapseRunnable)
        val secs = currentState.config.autoCollapseSeconds
        if (expanded && secs > 0) {
            mainHandler.postDelayed(autoCollapseRunnable, secs * 1000L)
        }
    }

    private fun detachOverlay() {
        mainHandler.removeCallbacks(autoCollapseRunnable)
        rootView?.let { v ->
            runCatching { windowManager?.removeViewImmediate(v) }
                .onFailure { runCatching { windowManager?.removeView(v) } }
        }
        rootView = null
        layoutParams = null
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun rebuildOverlayView() {
        val wm = windowManager ?: return
        if (!Settings.canDrawOverlays(context) || com.wannlabs.emma.core.EmmaCrashGuard.isSafeModeActive(context)) {
            detachOverlay()
            return
        }
        val newView = if (expanded) buildExpandedBar() else buildCollapsedHandle()
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = yOffsetPx
        }

        // Touch outside expanded bar smoothly collapses it into the slim pill handle
        newView.setOnTouchListener { _, ev ->
            if (expanded && ev.action == MotionEvent.ACTION_OUTSIDE && currentState.config.autoCollapseSeconds > 0) {
                expanded = false
                rebuildOverlayView()
                true
            } else {
                false
            }
        }

        detachOverlay()
        runCatching {
            wm.addView(newView, params)
            rootView = newView
            layoutParams = params
            scheduleAutoCollapseIfNeeded()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildCollapsedHandle(): View {
        val hitBox = FrameLayout(context).apply {
            setPadding(dp(18), dp(8), dp(18), dp(6))
            contentDescription = "Expand Olvie Taskbar"
        }
        val pill = View(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(999).toFloat()
                setColor(Color.parseColor("#D9FF8C42"))
                setStroke(dp(1), Color.parseColor("#88FFE1B5"))
            }
        }
        hitBox.addView(pill, FrameLayout.LayoutParams(dp(64), dp(6), Gravity.CENTER))

        var downY = 0f
        var startOffsetY = yOffsetPx
        var moved = false
        var longPressTriggered = false
        val longPressRunnable = Runnable {
            if (!moved) {
                longPressTriggered = true
                runCatching { hitBox.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS) }
                com.wannlabs.emma.search.EmmaCircleSearchActivity.launchFromLiveScreen(context)
            }
        }
        hitBox.setOnTouchListener { _, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    downY = ev.rawY
                    startOffsetY = yOffsetPx
                    moved = false
                    longPressTriggered = false
                    mainHandler.removeCallbacks(longPressRunnable)
                    mainHandler.postDelayed(longPressRunnable, 380L)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dy = downY - ev.rawY
                    if (abs(dy) > dp(10)) {
                        mainHandler.removeCallbacks(longPressRunnable)
                    }
                    if (longPressTriggered) return@setOnTouchListener true
                    if (dy > dp(14)) {
                        // Swipe up expands the full Emma Floating Taskbar immediately!
                        expanded = true
                        rebuildOverlayView()
                        return@setOnTouchListener true
                    }
                    if (abs(dy) > dp(8)) {
                        moved = true
                        yOffsetPx = (startOffsetY + dy.toInt()).coerceIn(dp(6), dp(220))
                        layoutParams?.let { p ->
                            p.y = yOffsetPx
                            rootView?.let { v -> runCatching { windowManager?.updateViewLayout(v, p) } }
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    mainHandler.removeCallbacks(longPressRunnable)
                    if (ev.action == MotionEvent.ACTION_UP && !moved && !longPressTriggered) {
                        expanded = true
                        rebuildOverlayView()
                    }
                    true
                }
                else -> false
            }
        }
        return hitBox
    }

    private fun buildExpandedBar(): View {
        val cfg = currentState.config
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(7), dp(10), dp(7))
            elevation = dp(12).toFloat()
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(30).toFloat()
                setColor(Color.parseColor("#EC151210"))
                setStroke(dp(1), Color.parseColor("#55FFA54C"))
            }
        }

        // 1. Leftmost Emma All Apps & Search button (replaces Google's All Apps button)
        if (cfg.showAllAppsButton) {
            val appsBtn = buildCircleDrawableButton(
                drawable = ContextCompat.getDrawable(context, R.drawable.ic_taskbar_apps),
                bgColor = Color.parseColor("#26FFFFFF"),
                strokeColor = Color.parseColor("#44FFA54C"),
                iconPaddingDp = 8,
                contentDesc = "Olvie All Apps & Search",
                onClick = {
                    collapseAfterLaunchIfNeeded()
                    TaskbarSlotLauncher.openAllAppsDrawer(context)
                },
                onLongClick = {
                    collapseAfterLaunchIfNeeded()
                    TaskbarSlotLauncher.openEmmaSearch(context)
                    true
                }
            )
            container.addView(appsBtn, slotParams(marginEndDp = 6))
        }

        // 2. Pinned customizable Emma / Wannlabs / Phone slots
        val slots = cfg.slots.take(6).ifEmpty { com.wannlabs.emma.core.TaskbarConfig.DEFAULT_TASKBAR_SLOTS }
        slots.forEachIndexed { idx, slotKey ->
            val v = buildSlotButton(slotKey)
            container.addView(v, slotParams(marginEndDp = if (idx < slots.lastIndex) 5 else 0))
        }

        // 3. Divider + Dynamic Recent Wannlabs / Emma Apps (like Pixel Fold taskbar right-hand section)
        val recents = currentState.visibleRecentSlots(maxRecents = 2)
        if (recents.isNotEmpty()) {
            val divider = View(context).apply {
                setBackgroundColor(Color.parseColor("#40FFFFFF"))
            }
            val divParams = LinearLayout.LayoutParams(dp(1), dp(26)).apply {
                marginStart = dp(8)
                marginEnd = dp(8)
            }
            container.addView(divider, divParams)

            recents.forEachIndexed { idx, slotKey ->
                val v = buildSlotButton(slotKey)
                container.addView(v, slotParams(marginEndDp = if (idx < recents.lastIndex) 5 else 0))
            }
        }

        // 3b. Quick Control Center / Shade button (tap = Emma Pull-Down Shade, long-press = Circle to Search!)
        if (cfg.showControlCenterButton) {
            val shadeBtn = buildCircleDrawableButton(
                drawable = ContextCompat.getDrawable(context, R.drawable.ic_taskbar_shade),
                bgColor = Color.parseColor("#26FFFFFF"),
                strokeColor = Color.parseColor("#442DD4BF"),
                iconPaddingDp = 9,
                contentDesc = "Olvie Control Center & Circle Search",
                onClick = {
                    collapseAfterLaunchIfNeeded()
                    runCatching {
                        context.startActivity(
                            android.content.Intent(context, com.wannlabs.emma.settings.EmmaControlCenterActivity::class.java).apply {
                                addFlags(
                                    android.content.Intent.FLAG_ACTIVITY_NEW_TASK or
                                        android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP or
                                        android.content.Intent.FLAG_ACTIVITY_NO_ANIMATION
                                )
                            }
                        )
                    }
                },
                onLongClick = {
                    collapseAfterLaunchIfNeeded()
                    com.wannlabs.emma.search.EmmaCircleSearchActivity.launchFromLiveScreen(context)
                    true
                }
            )
            container.addView(shadeBtn, slotParams(marginEndDp = 2).apply { marginStart = dp(6) })
        }

        // 4. Compact Collapse button (tucks bar back into tiny pill handle immediately)
        val collapseBtn = TextView(context).apply {
            text = "⌄"
            textSize = 15f
            setTextColor(Color.parseColor("#B8ACA2"))
            gravity = Gravity.CENTER
            contentDescription = "Hide Olvie Taskbar"
            setOnClickListener {
                expanded = false
                rebuildOverlayView()
            }
        }
        val colParams = LinearLayout.LayoutParams(dp(24), dp(36)).apply {
            marginStart = dp(4)
        }
        container.addView(collapseBtn, colParams)

        return container
    }

    private fun collapseAfterLaunchIfNeeded() {
        if (currentState.config.autoCollapseSeconds > 0) {
            expanded = false
            rebuildOverlayView()
        }
    }

    private fun buildSlotButton(slotKey: String): View {
        val onClickAction = {
            collapseAfterLaunchIfNeeded()
            TaskbarSlotLauncher.launchSlot(context, slotKey, scope)
        }
        val onLongClickAction = {
            collapseAfterLaunchIfNeeded()
            com.wannlabs.emma.search.EmmaCircleSearchActivity.launchFromLiveScreen(context)
            true
        }

        // Built-in Emma native icons (use our real launcher adaptive mipmaps!)
        when (slotKey) {
            "builtin:phone" -> return buildCircleDrawableButton(
                drawable = ContextCompat.getDrawable(context, R.mipmap.ic_launcher_phone),
                bgColor = Color.TRANSPARENT,
                strokeColor = Color.parseColor("#5534D399"),
                iconPaddingDp = 0,
                contentDesc = "Olvie Phone",
                onClick = onClickAction,
                onLongClick = onLongClickAction
            )
            "builtin:messages" -> return buildCircleDrawableButton(
                drawable = ContextCompat.getDrawable(context, R.mipmap.ic_launcher_messages),
                bgColor = Color.TRANSPARENT,
                strokeColor = Color.parseColor("#552DD4BF"),
                iconPaddingDp = 0,
                contentDesc = "Olvie Messages",
                onClick = onClickAction,
                onLongClick = onLongClickAction
            )
            "builtin:camera" -> return buildCircleDrawableButton(
                drawable = ContextCompat.getDrawable(context, R.mipmap.ic_launcher_camera),
                bgColor = Color.TRANSPARENT,
                strokeColor = Color.parseColor("#55FF7A3D"),
                iconPaddingDp = 0,
                contentDesc = "Olvie Camera",
                onClick = onClickAction,
                onLongClick = onLongClickAction
            )
            "builtin:files" -> return buildCircleDrawableButton(
                drawable = ContextCompat.getDrawable(context, R.mipmap.ic_launcher_files),
                bgColor = Color.TRANSPARENT,
                strokeColor = Color.parseColor("#5538BDF8"),
                iconPaddingDp = 0,
                contentDesc = "Olvie Files",
                onClick = onClickAction,
                onLongClick = onLongClickAction
            )
            "builtin:settings" -> return buildCircleDrawableButton(
                drawable = ContextCompat.getDrawable(context, R.mipmap.ic_launcher_settings),
                bgColor = Color.TRANSPARENT,
                strokeColor = Color.parseColor("#5594A3B8"),
                iconPaddingDp = 0,
                contentDesc = "Olvie Settings",
                onClick = onClickAction,
                onLongClick = onLongClickAction
            )
            "builtin:store" -> return buildCircleDrawableButton(
                drawable = ContextCompat.getDrawable(context, R.mipmap.ic_launcher_round),
                bgColor = Color.parseColor("#2A1810"),
                strokeColor = Color.parseColor("#88FF7A3D"),
                iconPaddingDp = 4,
                contentDesc = "Wannamia Store",
                onClick = onClickAction,
                onLongClick = onLongClickAction
            )
            "builtin:emma" -> return buildCircleDrawableButton(
                drawable = ContextCompat.getDrawable(context, R.mipmap.ic_launcher_round),
                bgColor = Color.TRANSPARENT,
                strokeColor = Color.parseColor("#88FFA54C"),
                iconPaddingDp = 0,
                contentDesc = "Olvie AI",
                onClick = onClickAction,
                onLongClick = onLongClickAction
            )
            "builtin:search" -> return buildCircleDrawableButton(
                drawable = ContextCompat.getDrawable(context, R.drawable.ic_search_glass),
                bgColor = Color.parseColor("#2A211B"),
                strokeColor = Color.parseColor("#66FBBF24"),
                iconPaddingDp = 9,
                contentDesc = "Olvie Search",
                onClick = onClickAction,
                onLongClick = onLongClickAction
            )
            "builtin:browser" -> return buildMonogramBadge(
                glyph = "B",
                accentHex = "#38BDF8",
                contentDesc = "Olvie Browser",
                onClick = onClickAction,
                onLongClick = onLongClickAction
            )
            "builtin:netguard" -> return buildMonogramBadge(
                glyph = "N",
                accentHex = "#2DD4BF",
                contentDesc = "Olvie NetGuard",
                onClick = onClickAction,
                onLongClick = onLongClickAction
            )
        }

        // Wannlabs Mail / Calendar: use native installed icon if present, else branded badge
        if (slotKey == "wl:mail") {
            loadPackageIcon(EmmaConfig.WANNLABS_MAIL_PACKAGE)?.let { icon ->
                return buildCircleDrawableButton(
                    drawable = icon,
                    bgColor = Color.TRANSPARENT,
                    strokeColor = Color.parseColor("#66FF7A3D"),
                    iconPaddingDp = 0,
                    contentDesc = "Wannlabs Mail",
                    onClick = onClickAction,
                    onLongClick = onLongClickAction
                )
            }
        }
        if (slotKey == "wl:calendar") {
            loadPackageIcon(EmmaConfig.WANNLABS_CALENDAR_PACKAGE)?.let { icon ->
                return buildCircleDrawableButton(
                    drawable = icon,
                    bgColor = Color.TRANSPARENT,
                    strokeColor = Color.parseColor("#662DD4BF"),
                    iconPaddingDp = 0,
                    contentDesc = "Wannlabs Calendar",
                    onClick = onClickAction,
                    onLongClick = onLongClickAction
                )
            }
        }

        // Installed Android app via cmp:<pkg>/<act> or pkg:<pkg>
        if (slotKey.startsWith("cmp:") || slotKey.startsWith("pkg:")) {
            val raw = slotKey.substringAfter(':')
            val pkg = raw.substringBefore('/')
            val act = raw.substringAfter('/', "")
            val icon = if (act.isNotBlank()) {
                runCatching {
                    context.packageManager.getActivityIcon(android.content.ComponentName(pkg, act))
                }.getOrNull() ?: loadPackageIcon(pkg)
            } else {
                loadPackageIcon(pkg)
            }
            if (icon != null) {
                return buildCircleDrawableButton(
                    drawable = icon,
                    bgColor = Color.TRANSPARENT,
                    strokeColor = Color.parseColor("#44FFFFFF"),
                    iconPaddingDp = 0,
                    contentDesc = pkg,
                    onClick = onClickAction,
                    onLongClick = onLongClickAction
                )
            }
        }

        // Any of the 18 Wannlabs standalone web apps -> crisp branded monogram badge
        val wlKey = slotKey.removePrefix("wl:").lowercase()
        val (glyph, accentHex, name) = when (wlKey) {
            "mail" -> Triple("M", "#FF7A3D", "Wannlabs Mail")
            "calendar" -> Triple("Cal", "#2DD4BF", "Wannlabs Calendar")
            "drive" -> Triple("Dr", "#38BDF8", "Wannlabs Drive")
            "docs" -> Triple("Doc", "#60A5FA", "Wannlabs Docs")
            "sheets" -> Triple("Sh", "#34D399", "Wannlabs Sheets")
            "ppt" -> Triple("Sl", "#FB923C", "Wannlabs Slides")
            "pdf" -> Triple("PDF", "#F87171", "Wannlabs PDF")
            "imagewin" -> Triple("Img", "#F472B6", "Wannlabs Image")
            "build" -> Triple("</>", "#FFA54C", "Wannlabs Build")
            "forms" -> Triple("Frm", "#4ADE80", "Wannlabs Forms")
            else -> Triple(wlKey.take(2).uppercase().ifBlank { "W" }, "#FFA54C", "Wannlabs")
        }
        return buildMonogramBadge(glyph, accentHex, name, onClickAction, onLongClickAction)
    }

    private fun loadPackageIcon(pkg: String): Drawable? =
        runCatching { context.packageManager.getApplicationIcon(pkg) }.getOrNull()

    private fun buildCircleDrawableButton(
        drawable: Drawable?,
        bgColor: Int,
        strokeColor: Int,
        iconPaddingDp: Int,
        contentDesc: String,
        onClick: () -> Unit,
        onLongClick: () -> Boolean
    ): View {
        val frame = FrameLayout(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(bgColor)
                setStroke(dp(1), strokeColor)
            }
            clipToOutline = true
            contentDescription = contentDesc
            setOnClickListener { onClick() }
            setOnLongClickListener { onLongClick() }
        }
        val iv = ImageView(context).apply {
            setImageDrawable(drawable)
            scaleType = ImageView.ScaleType.CENTER_CROP
            val pad = dp(iconPaddingDp)
            setPadding(pad, pad, pad, pad)
        }
        frame.addView(iv, FrameLayout.LayoutParams(dp(42), dp(42), Gravity.CENTER))
        return frame
    }

    private fun buildMonogramBadge(
        glyph: String,
        accentHex: String,
        contentDesc: String,
        onClick: () -> Unit,
        onLongClick: () -> Boolean
    ): View {
        val accent = Color.parseColor(accentHex)
        val bg = Color.argb(46, Color.red(accent), Color.green(accent), Color.blue(accent))
        return TextView(context).apply {
            text = glyph
            textSize = if (glyph.length >= 3) 10.5f else 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(accent)
            gravity = Gravity.CENTER
            contentDescription = contentDesc
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(bg)
                setStroke(dp(1), accent)
            }
            setOnClickListener { onClick() }
            setOnLongClickListener { onLongClick() }
        }
    }

    private fun slotParams(marginEndDp: Int): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(dp(42), dp(42)).apply {
            marginEnd = dp(marginEndDp)
        }

    private fun dp(value: Int): Int = (value * context.resources.displayMetrics.density).toInt()
}
