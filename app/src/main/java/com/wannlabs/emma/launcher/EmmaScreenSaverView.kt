package com.wannlabs.emma.launcher

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.wannlabs.emma.comms.NotificationInboxStore
import com.wannlabs.emma.core.CalendarEventItem
import com.wannlabs.emma.core.EmmaApp
import com.wannlabs.emma.core.IncomingNotificationItem
import com.wannlabs.emma.core.ScreenSaverConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * Shared OLED-safe Screen Saver UI powering both Android's official [EmmaScreenSaverService]
 * (DreamService) and [EmmaScreenSaverActivity] (instant preview & bedside clock mode).
 * Features customizable clock styles, Night Dim mode, OLED burn-in drift, optional photo
 * slideshow background, Wannlabs Calendar glance, and interactive swipe-to-dismiss notifications.
 */
class EmmaScreenSaverController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val isPreview: Boolean,
    private val onExitRequested: () -> Unit
) {
    private val container = EmmaApp.containerOf(context.applicationContext)
    private val mainHandler = Handler(Looper.getMainLooper())

    private var config: ScreenSaverConfig = container.storage.getScreenSaverConfig()
    private var nextEvent: CalendarEventItem? = null
    private var burnInStep = 0
    private var jobs = mutableListOf<Job>()

    private lateinit var rootFrame: FrameLayout
    private lateinit var photoBgView: ImageView
    private lateinit var contentColumn: LinearLayout
    private lateinit var clockContainer: LinearLayout
    private lateinit var dateView: TextView
    private lateinit var taglineView: TextView
    private lateinit var metaView: TextView
    private lateinit var calendarPill: TextView
    private lateinit var notifSection: LinearLayout
    private lateinit var notifHeaderText: TextView
    private lateinit var clearAllBtn: TextView
    private lateinit var notifListLayout: LinearLayout

    fun createView(): View {
        config = container.storage.getScreenSaverConfig()
        val accentInt = accentIntFor(config.accentTheme)
        val dimAlpha = if (config.nightDimMode) {
            config.brightnessAlpha.coerceIn(0.22f, 0.55f)
        } else {
            config.brightnessAlpha.coerceIn(0.35f, 1.0f)
        }

        rootFrame = FrameLayout(context).apply {
            setBackgroundColor(Color.BLACK)
            setOnClickListener { onExitRequested() }
        }

        photoBgView = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            alpha = if (config.nightDimMode) 0.16f else 0.34f
            visibility = if (config.showPhotoBackground) View.VISIBLE else View.GONE
        }
        rootFrame.addView(
            photoBgView,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )

        // Subtle obsidian scrim over photo or pure black OLED canvas
        val scrim = View(context).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(
                    Color.parseColor("#CC080706"),
                    Color.parseColor(if (config.nightDimMode) "#EE000000" else "#B8140E0B"),
                    Color.parseColor("#DD060505")
                )
            )
        }
        rootFrame.addView(
            scrim,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )

        val scroll = ScrollView(context).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
        }
        contentColumn = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24), dp(46), dp(24), dp(36))
            alpha = dimAlpha
            setOnClickListener { onExitRequested() }
        }
        scroll.addView(
            contentColumn,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT)
        )
        rootFrame.addView(
            scroll,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )

        if (isPreview) {
            val badge = TextView(context).apply {
                text = "Screen Saver Preview · Tap anywhere to exit"
                textSize = 11.5f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(accentInt)
                setPadding(dp(12), dp(5), dp(12), dp(5))
                background = pillBg(Color.argb(46, Color.red(accentInt), Color.green(accentInt), Color.blue(accentInt)), accentInt)
                setOnClickListener { onExitRequested() }
            }
            contentColumn.addView(badge, wrapCenteredParams(bottomDp = 16))
        }

        clockContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        contentColumn.addView(clockContainer, wrapCenteredParams(topDp = 14, bottomDp = 6))

        dateView = TextView(context).apply {
            textSize = 16f
            setTextColor(Color.parseColor("#FFD29A"))
            gravity = Gravity.CENTER
        }
        contentColumn.addView(dateView, wrapCenteredParams(bottomDp = 4))

        taglineView = TextView(context).apply {
            textSize = 13f
            setTextColor(Color.parseColor("#B8ACA2"))
            gravity = Gravity.CENTER
            visibility = if (config.customTagline.isNotBlank()) View.VISIBLE else View.GONE
            text = config.customTagline
        }
        contentColumn.addView(taglineView, wrapCenteredParams(bottomDp = 8))

        metaView = TextView(context).apply {
            textSize = 12.5f
            setTextColor(Color.parseColor("#2DD4BF"))
            gravity = Gravity.CENTER
            visibility = if (config.showBatteryStatus) View.VISIBLE else View.GONE
        }
        contentColumn.addView(metaView, wrapCenteredParams(bottomDp = 12))

        calendarPill = TextView(context).apply {
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#FFF5EB"))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(14), dp(8), dp(14), dp(8))
            background = pillBg(Color.parseColor("#B81E1916"), accentInt)
            visibility = View.GONE
        }
        contentColumn.addView(calendarPill, wrapCenteredParams(bottomDp = 16))

        // Notifications section (with Swipe Left/Right to Dismiss + Clear All)
        notifSection = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), 0, dp(4), dp(8))
        }
        notifHeaderText = TextView(context).apply {
            textSize = 11.5f
            setTextColor(Color.parseColor("#B8ACA2"))
        }
        headerRow.addView(
            notifHeaderText,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        clearAllBtn = TextView(context).apply {
            text = "Clear all"
            textSize = 11.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(accentInt)
            setPadding(dp(11), dp(4), dp(11), dp(4))
            background = pillBg(Color.parseColor("#CC1E1916"), Color.parseColor("#44FFA54C"))
            setOnClickListener { container.notificationInbox.dismissAll() }
        }
        headerRow.addView(clearAllBtn)
        notifSection.addView(headerRow, matchWidthParams())

        notifListLayout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        notifSection.addView(notifListLayout, matchWidthParams())
        contentColumn.addView(
            notifSection,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(8)
            }
        )

        renderClockAndBattery()
        return rootFrame
    }

    fun start() {
        stop()
        // Live notifications stream
        jobs += scope.launch {
            container.notificationInbox.items.collect { items ->
                renderNotifications(items)
            }
        }
        // Clock + battery + OLED burn-in drift loop
        jobs += scope.launch {
            if (config.showCalendarEvent && container.authRepository.isSignedIn()) {
                val from = Instant.now().toString()
                val to = Instant.now().plus(1, ChronoUnit.DAYS).toString()
                nextEvent = container.calendarClient.listItems(from, to).getOrNull()?.firstOrNull()
                renderCalendar()
            }
            var ticks = 0
            while (true) {
                renderClockAndBattery()
                if (config.burnInShiftEnabled && ticks > 0 && ticks % 3 == 0) {
                    applyBurnInShift()
                }
                ticks++
                delay(15_000L)
            }
        }
        // Optional ambient photo slideshow from device gallery / Emma Camera
        if (config.showPhotoBackground) {
            jobs += scope.launch {
                val uris = loadRecentPhotoUris()
                var idx = 0
                while (uris.isNotEmpty()) {
                    val bmp = withContext(Dispatchers.IO) {
                        runCatching {
                            context.contentResolver.openInputStream(uris[idx % uris.size])?.use { ins ->
                                val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                                BitmapFactory.decodeStream(ins, null, opts)
                            }
                        }.getOrNull()
                    }
                    if (bmp != null) {
                        photoBgView.setImageBitmap(bmp)
                    }
                    idx++
                    delay(20_000L)
                }
            }
        }
    }

    fun stop() {
        jobs.forEach { it.cancel() }
        jobs.clear()
        mainHandler.removeCallbacksAndMessages(null)
    }

    private fun renderClockAndBattery() {
        val now = Date(System.currentTimeMillis())
        val accentInt = accentIntFor(config.accentTheme)
        val hourFmt = SimpleDateFormat(if (config.use24HourClock) "HH" else "h", Locale.US)
        val minFmt = SimpleDateFormat("mm", Locale.US)
        val fullFmt = SimpleDateFormat(if (config.use24HourClock) "HH:mm" else "h:mm", Locale.US)
        val dateFmt = SimpleDateFormat("EEEE, MMMM d", Locale.US)

        clockContainer.removeAllViews()
        when (config.clockStyle) {
            "hidden" -> clockContainer.visibility = View.GONE
            "stacked" -> {
                clockContainer.visibility = View.VISIBLE
                clockContainer.addView(TextView(context).apply {
                    text = hourFmt.format(now)
                    textSize = 78f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(accentInt)
                    includeFontPadding = false
                })
                clockContainer.addView(TextView(context).apply {
                    text = minFmt.format(now)
                    textSize = 78f
                    setTextColor(Color.parseColor("#FFF5EB"))
                    includeFontPadding = false
                })
            }
            "minimal" -> {
                clockContainer.visibility = View.VISIBLE
                clockContainer.addView(TextView(context).apply {
                    text = fullFmt.format(now)
                    textSize = 46f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(Color.parseColor("#FFF5EB"))
                })
            }
            else -> {
                clockContainer.visibility = View.VISIBLE
                clockContainer.addView(TextView(context).apply {
                    text = fullFmt.format(now)
                    textSize = 68f
                    setTextColor(Color.parseColor("#FFF5EB"))
                })
            }
        }

        dateView.text = dateFmt.format(now)

        if (config.showBatteryStatus) {
            val reading = com.wannlabs.emma.settings.BatteryInfoReader.read(context)
            metaView.text = when {
                !reading.isKnown -> "Battery · --%"
                reading.charging -> "⚡ Charging · ${reading.percent}%"
                else -> "Battery · ${reading.percent}%"
            }
            metaView.visibility = View.VISIBLE
        } else {
            metaView.visibility = View.GONE
        }
    }

    private fun renderCalendar() {
        val ev = nextEvent
        if (config.showCalendarEvent && ev != null) {
            calendarPill.text = "📅  ${ev.title}"
            calendarPill.visibility = View.VISIBLE
        } else {
            calendarPill.visibility = View.GONE
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun renderNotifications(allItems: List<IncomingNotificationItem>) {
        if (!config.showNotifications) {
            notifSection.visibility = View.GONE
            return
        }
        val visible = NotificationInboxStore.filterForDisplay(allItems, config.mutedPackages, config.maxNotifications)
        if (visible.isEmpty()) {
            notifSection.visibility = View.GONE
            return
        }
        val accentInt = accentIntFor(config.accentTheme)
        notifSection.visibility = View.VISIBLE
        notifHeaderText.text = if (config.allowSwipeDismiss) {
            "${visible.size} notifications · Swipe left or right to dismiss"
        } else {
            "${visible.size} notifications"
        }
        clearAllBtn.visibility = if (config.showClearAllButton) View.VISIBLE else View.GONE
        notifListLayout.removeAllViews()

        if (config.notificationStyle == "icons") {
            val strip = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_HORIZONTAL
            }
            visible.groupBy { it.appName }.entries.take(5).forEach { (appName, group) ->
                val chip = TextView(context).apply {
                    text = "$appName (${group.size})"
                    textSize = 12f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(Color.parseColor("#FFF5EB"))
                    setPadding(dp(12), dp(7), dp(12), dp(7))
                    background = pillBg(Color.parseColor("#CC1E1916"), accentInt)
                    setOnClickListener {
                        if (config.allowSwipeDismiss) {
                            group.forEach { container.notificationInbox.dismiss(it.id) }
                        }
                    }
                }
                strip.addView(chip, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = dp(8)
                })
            }
            notifListLayout.addView(strip, matchWidthParams())
            return
        }

        visible.forEach { item ->
            val card = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), dp(10), dp(10), dp(10))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(16).toFloat()
                    setColor(Color.parseColor("#CC1A1614"))
                    setStroke(dp(1), Color.parseColor("#44FFFFFF"))
                }
            }

            val textCol = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
            }
            textCol.addView(TextView(context).apply {
                text = "${item.appName} · ${item.sender}"
                textSize = 11.5f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(accentInt)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            })
            if (config.notificationStyle != "compact") {
                textCol.addView(TextView(context).apply {
                    text = if (config.hideSensitiveNotifications) "New notification (unlock to view)" else item.text
                    textSize = 13f
                    setTextColor(Color.parseColor("#FFF5EB"))
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.END
                })
            }
            card.addView(textCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

            if (config.allowSwipeDismiss) {
                val closeBtn = TextView(context).apply {
                    text = "✕"
                    textSize = 14f
                    setTextColor(Color.parseColor("#B8ACA2"))
                    gravity = Gravity.CENTER
                    setPadding(dp(10), dp(6), dp(8), dp(6))
                    setOnClickListener { container.notificationInbox.dismiss(item.id) }
                }
                card.addView(closeBtn)

                // Horizontal swipe left or right smoothly dismisses the notification!
                var downX = 0f
                var swiping = false
                card.setOnTouchListener { v, ev ->
                    when (ev.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            downX = ev.rawX
                            swiping = false
                            true
                        }
                        MotionEvent.ACTION_MOVE -> {
                            val dx = ev.rawX - downX
                            if (abs(dx) > dp(10)) {
                                swiping = true
                                v.parent?.requestDisallowInterceptTouchEvent(true)
                                v.translationX = dx
                                v.alpha = (1f - abs(dx) / (v.width.coerceAtLeast(300) * 0.85f)).coerceIn(0.15f, 1f)
                            }
                            true
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            val dx = ev.rawX - downX
                            if (swiping && abs(dx) > dp(88)) {
                                val targetX = if (dx > 0) v.width.toFloat() else -v.width.toFloat()
                                v.animate().translationX(targetX).alpha(0f).setDuration(160L).withEndAction {
                                    container.notificationInbox.dismiss(item.id)
                                }.start()
                            } else {
                                v.animate().translationX(0f).alpha(1f).setDuration(140L).start()
                                if (!swiping && ev.actionMasked == MotionEvent.ACTION_UP) {
                                    container.notificationInbox.openNotification(context, item)
                                    onExitRequested()
                                }
                            }
                            true
                        }
                        else -> false
                    }
                }
            }

            notifListLayout.addView(
                card,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(8)
                }
            )
        }
    }

    private fun applyBurnInShift() {
        val offsets = listOf(0 to 0, 10 to 8, -10 to 12, 8 to -10, -8 to -6)
        burnInStep = (burnInStep + 1) % offsets.size
        val (dx, dy) = offsets[burnInStep]
        contentColumn.animate()
            .translationX(dp(dx).toFloat())
            .translationY(dp(dy).toFloat())
            .setDuration(900L)
            .start()
    }

    private suspend fun loadRecentPhotoUris() = withContext(Dispatchers.IO) {
        val out = mutableListOf<android.net.Uri>()
        runCatching {
            val proj = arrayOf(MediaStore.Images.Media._ID)
            context.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                proj,
                null,
                null,
                "${MediaStore.Images.Media.DATE_MODIFIED} DESC"
            )?.use { c ->
                val idIdx = c.getColumnIndex(MediaStore.Images.Media._ID)
                while (c.moveToNext() && out.size < 20) {
                    val id = c.getLong(idIdx)
                    out.add(android.content.ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id))
                }
            }
        }
        out
    }

    private fun accentIntFor(themeKey: String): Int = when (themeKey.lowercase()) {
        "teal" -> Color.parseColor("#2DD4BF")
        "gold" -> Color.parseColor("#FBBF24")
        "coral" -> Color.parseColor("#FF7A59")
        "violet" -> Color.parseColor("#A78BFA")
        else -> Color.parseColor("#FFA54C")
    }

    private fun pillBg(fill: Int, stroke: Int): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(999).toFloat()
        setColor(fill)
        setStroke(dp(1), stroke)
    }

    private fun wrapCenteredParams(topDp: Int = 0, bottomDp: Int = 0): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = dp(topDp)
            bottomMargin = dp(bottomDp)
        }

    private fun matchWidthParams(): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)

    private fun dp(v: Int): Int = (v * context.resources.displayMetrics.density).toInt()
}
