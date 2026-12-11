package com.wannlabs.emma.settings

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import kotlin.math.roundToInt

/**
 * Pure JVM-testable snapshot of device battery state.
 * [percent] is in 0..100 when valid, or -1 when Android reports an unknown / disconnected gauge
 * (for example, the "?" status-bar fuel-gauge state on foldable hinge flex disconnects).
 */
data class BatteryReading(
    val percent: Int,
    val charging: Boolean,
    val temperatureC: Float,
    val present: Boolean = true
) {
    val isKnown: Boolean get() = present && percent in 0..100

    fun shortLabel(): String = if (isKnown) "$percent%" else "--%"

    fun detailedLabel(powerSaveMode: Boolean = false): String = buildString {
        if (!isKnown) {
            append("Battery sensor unavailable")
        } else if (charging) {
            append("Charging · $percent%")
        } else {
            append("$percent%")
        }
        if (temperatureC > 0f) append(" · %.1f°C".format(temperatureC))
        if (powerSaveMode) append(" · Battery Saver ON")
    }
}

/**
 * Resilient battery readout helper that cross-checks [Intent.ACTION_BATTERY_CHANGED]
 * and [BatteryManager.BATTERY_PROPERTY_CAPACITY] so invalid / [Integer.MIN_VALUE] sensor values
 * never silently clamp to fake 0% or 100%.
 */
object BatteryInfoReader {

    /**
     * Pure JVM-testable resolution logic.
     * Prefers valid [intentLevel]/[intentScale] from sticky [Intent.ACTION_BATTERY_CHANGED],
     * falls back to [managerCapacity] when in 1..100 (or 0 when present and level == 0),
     * and returns -1 when the battery fuel gauge reports unknown/not present.
     */
    fun resolveBatteryPercent(
        intentLevel: Int,
        intentScale: Int,
        intentPresent: Boolean,
        managerCapacity: Int
    ): Int {
        if (!intentPresent) return -1
        if (intentLevel >= 0 && intentScale > 0) {
            val computed = ((intentLevel * 100f) / intentScale.toFloat()).roundToInt()
            if (computed in 0..100) return computed
        }
        if (managerCapacity in 0..100) {
            return managerCapacity
        }
        return -1
    }

    fun read(context: Context): BatteryReading {
        val bm = runCatching { context.getSystemService(BatteryManager::class.java) }.getOrNull()
        val intent = runCatching {
            context.applicationContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()

        val present = intent?.getBooleanExtra(BatteryManager.EXTRA_PRESENT, true) ?: true
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
            ?: BatteryManager.BATTERY_STATUS_UNKNOWN
        val plugged = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val tempTenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0

        val managerCapacity = runCatching {
            bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: Int.MIN_VALUE
        }.getOrDefault(Int.MIN_VALUE)

        val percent = resolveBatteryPercent(
            intentLevel = level,
            intentScale = scale,
            intentPresent = present,
            managerCapacity = managerCapacity
        )
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL ||
            plugged != 0 ||
            runCatching { bm?.isCharging == true }.getOrDefault(false)

        val tempC = if (tempTenths in 1..1200) tempTenths / 10f else 0f
        return BatteryReading(
            percent = percent,
            charging = charging,
            temperatureC = tempC,
            present = present && percent >= 0
        )
    }
}
