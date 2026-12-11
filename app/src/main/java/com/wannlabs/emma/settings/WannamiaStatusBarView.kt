package com.wannlabs.emma.settings

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.telephony.TelephonyManager
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.wannlabs.emma.R
import com.wannlabs.emma.core.EmmaApp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Custom Wannamia OS Top Status Bar replacing Android's stock SystemUI status bar.
 * Displays the Wannlabs 3D W emblem, live clock, unread notification count badge,
 * Wi-Fi/cellular indicators, and Ember battery pill while keeping the center cutout clear.
 */
class WannamiaStatusBarView(private val ctx: Context) {

    private val timeFmt = SimpleDateFormat("h:mm", Locale.US)

    private var clockLabel: TextView? = null
    private var notifBadge: TextView? = null
    private var wifiIcon: ImageView? = null
    private var signalIcon: ImageView? = null
    private var batteryPill: TextView? = null
    private var receiverRegistered = false
    private var lastNotifCount = 0

    private val statusReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            refresh()
        }
    }

    fun resolveStatusBarHeightPx(): Int {
        val resId = ctx.resources.getIdentifier("status_bar_height", "dimen", "android")
        val sysHeight = if (resId > 0) ctx.resources.getDimensionPixelSize(resId) else 0
        return sysHeight.coerceAtLeast(dp(36))
    }

    fun buildRootView(): FrameLayout {
        val bar = FrameLayout(ctx).apply {
            contentDescription = "Wannamia Status Bar · Tap or swipe down for Control Center"
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(
                    Color.parseColor("#C80B0C10"),
                    Color.parseColor("#660B0C10"),
                    Color.TRANSPARENT
                )
            )
            setPadding(dp(16), dp(4), dp(16), dp(2))
        }

        // Left cluster: Official Wannlabs W emblem + live clock + unread notification pill
        val leftRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val logoView = ImageView(ctx).apply {
            setImageResource(R.drawable.ic_wannlabs_logo)
            scaleType = ImageView.ScaleType.CENTER_CROP
            clipToOutline = true
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, dp(5).toFloat())
                }
            }
        }
        leftRow.addView(logoView, LinearLayout.LayoutParams(dp(18), dp(18)))

        val clock = TextView(ctx).apply {
            setTextColor(Color.parseColor("#F5F2EE"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(7), 0, 0, 0)
        }
        clockLabel = clock
        leftRow.addView(clock)

        val badge = TextView(ctx).apply {
            setTextColor(Color.parseColor("#FFA54C"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(6), dp(1), dp(6), dp(1))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#33FF7A3D"))
                cornerRadius = dp(999).toFloat()
                setStroke(dp(1), Color.parseColor("#88FF7A3D"))
            }
            visibility = View.GONE
        }
        notifBadge = badge
        leftRow.addView(
            badge,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = dp(7) }
        )

        bar.addView(
            leftRow,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.START or Gravity.CENTER_VERTICAL
            )
        )

        // Right cluster: Wi-Fi + Cellular Signal + Ember Battery Pill (center stays clear for camera punch-hole)
        val rightRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val wifi = ImageView(ctx).apply {
            setImageResource(R.drawable.ic_wannamia_wifi)
            setColorFilter(Color.parseColor("#38BDF8"))
        }
        wifiIcon = wifi
        rightRow.addView(
            wifi,
            LinearLayout.LayoutParams(dp(15), dp(15)).apply { marginEnd = dp(6) }
        )

        val signal = ImageView(ctx).apply {
            setImageResource(R.drawable.ic_wannamia_signal)
            setColorFilter(Color.parseColor("#E5E0DA"))
        }
        signalIcon = signal
        rightRow.addView(
            signal,
            LinearLayout.LayoutParams(dp(14), dp(14)).apply { marginEnd = dp(7) }
        )

        val battery = TextView(ctx).apply {
            setTextColor(Color.parseColor("#F5F2EE"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(7), dp(2), dp(7), dp(2))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#AA161412"))
                cornerRadius = dp(999).toFloat()
                setStroke(dp(1), Color.parseColor("#55FF7A3D"))
            }
        }
        batteryPill = battery
        rightRow.addView(battery)

        bar.addView(
            rightRow,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.END or Gravity.CENTER_VERTICAL
            )
        )

        registerReceivers()
        refresh()
        return bar
    }

    fun updateNotificationCount(count: Int) {
        lastNotifCount = count
        val badge = notifBadge ?: return
        if (count > 0) {
            badge.text = "• $count"
            badge.visibility = View.VISIBLE
        } else {
            badge.visibility = View.GONE
        }
    }

    fun refresh() {
        clockLabel?.text = timeFmt.format(Date())

        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        val activeCaps = runCatching { cm?.getNetworkCapabilities(cm.activeNetwork) }.getOrNull()
        @Suppress("DEPRECATION")
        val allCaps = runCatching {
            cm?.allNetworks?.mapNotNull { cm.getNetworkCapabilities(it) }.orEmpty()
        }.getOrDefault(emptyList())
        val hasWifi = activeCaps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true ||
            allCaps.any { it.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) }
        val tm = ctx.getSystemService(TelephonyManager::class.java)
        val simReady = runCatching { tm?.simState == TelephonyManager.SIM_STATE_READY }.getOrDefault(false)
        val hasCell = activeCaps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true ||
            allCaps.any { it.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) } ||
            simReady

        wifiIcon?.alpha = if (hasWifi) 1f else 0.28f
        signalIcon?.alpha = if (hasCell) 1f else 0.30f

        val bm = ctx.getSystemService(BatteryManager::class.java)
        val pct = runCatching { bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1 }
            .getOrDefault(-1)
        val charging = runCatching { bm?.isCharging == true }.getOrDefault(false)
        val label = when {
            pct in 0..100 && charging -> "⚡ $pct%"
            pct in 0..100 -> "$pct%"
            else -> "--%"
        }
        batteryPill?.apply {
            text = label
            setTextColor(
                when {
                    charging -> Color.parseColor("#4ADE80")
                    pct in 0..20 -> Color.parseColor("#FFA54C")
                    else -> Color.parseColor("#F5F2EE")
                }
            )
        }

        val liveCount = runCatching {
            EmmaApp.containerOf(ctx.applicationContext).notificationInbox.items.value.count { !it.isSilent }
        }.getOrDefault(lastNotifCount)
        updateNotificationCount(liveCount)
    }

    fun release() {
        if (receiverRegistered) {
            runCatching { ctx.applicationContext.unregisterReceiver(statusReceiver) }
            receiverRegistered = false
        }
        clockLabel = null
        notifBadge = null
        wifiIcon = null
        signalIcon = null
        batteryPill = null
    }

    private fun registerReceivers() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_BATTERY_CHANGED)
            @Suppress("DEPRECATION")
            addAction(ConnectivityManager.CONNECTIVITY_ACTION)
        }
        runCatching {
            ContextCompat.registerReceiver(
                ctx.applicationContext,
                statusReceiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED
            )
            receiverRegistered = true
        }
    }

    private fun dp(value: Int): Int = (value * ctx.resources.displayMetrics.density).toInt()
}
