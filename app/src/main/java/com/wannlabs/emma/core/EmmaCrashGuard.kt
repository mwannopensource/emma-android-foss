package com.wannlabs.emma.core

import android.content.Context
import android.os.Process
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Pure crash-loop detection and diagnostics helpers (unit-testable on JVM).
 */
object CrashGuardHelper {
    const val CRASH_LOOP_WINDOW_MS = 25_000L
    const val CRASH_LOOP_THRESHOLD = 3

    fun appendCrashTimestamp(existingCsv: String, nowMs: Long): List<Long> {
        val recent = existingCsv
            .split(",")
            .mapNotNull { it.trim().toLongOrNull() }
            .filter { nowMs - it in 0L..CRASH_LOOP_WINDOW_MS }
        return (recent + nowMs).takeLast(8)
    }

    fun isCrashLoop(recentTimestampsMs: List<Long>, nowMs: Long): Boolean {
        val withinWindow = recentTimestampsMs.count { nowMs - it in 0L..CRASH_LOOP_WINDOW_MS }
        return withinWindow >= CRASH_LOOP_THRESHOLD
    }

    fun formatRelativeAge(timestampMs: Long, nowMs: Long = System.currentTimeMillis()): String {
        val diffSec = ((nowMs - timestampMs) / 1000L).coerceAtLeast(0L)
        return when {
            diffSec < 60L -> "now"
            diffSec < 3_600L -> "${diffSec / 60L}m"
            diffSec < 86_400L -> "${diffSec / 3_600L}h"
            else -> "${diffSec / 86_400L}d"
        }
    }
}

data class LastCrashReport(
    val timestampMs: Long,
    val threadName: String,
    val summary: String,
    val stackTrace: String
)

/**
 * Process-wide uncaught exception safeguard & anti-black-screen recovery.
 * - Captures any unexpected crash into lightweight non-encrypted prefs so even Keystore failures are logged.
 * - Detects rapid crash loops (>=3 crashes within 25s) and automatically enables Safe Mode on the next launch
 *   so floating overlays and auto-lockscreen pause cleanly while Emma Home Launcher renders without trapping
 *   the user on a black screen.
 */
object EmmaCrashGuard {
    private const val PREFS_NAME = "emma_crash_guard_v1"
    private const val KEY_TIMESTAMPS = "recent_crash_ts"
    private const val KEY_SAFE_MODE = "safe_mode_active"
    private const val KEY_LAST_TS = "last_crash_ts"
    private const val KEY_LAST_THREAD = "last_crash_thread"
    private const val KEY_LAST_SUMMARY = "last_crash_summary"
    private const val KEY_LAST_STACK = "last_crash_stack"

    @Volatile
    private var installed = false

    @Volatile
    private var safeModeCached = false

    fun install(context: Context) {
        if (installed) return
        installed = true
        val appCtx = context.applicationContext
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        safeModeCached = prefs.getBoolean(KEY_SAFE_MODE, false)

        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val now = System.currentTimeMillis()
                val updatedTs = CrashGuardHelper.appendCrashTimestamp(
                    prefs.getString(KEY_TIMESTAMPS, "").orEmpty(),
                    now
                )
                val enterSafeMode = CrashGuardHelper.isCrashLoop(updatedTs, now)
                val sw = StringWriter()
                throwable.printStackTrace(PrintWriter(sw))
                val stack = sw.toString().take(4_000)
                val summary = "${throwable.javaClass.simpleName}: ${throwable.message.orEmpty()}".take(240)
                prefs.edit()
                    .putString(KEY_TIMESTAMPS, updatedTs.joinToString(","))
                    .putBoolean(KEY_SAFE_MODE, enterSafeMode || safeModeCached)
                    .putLong(KEY_LAST_TS, now)
                    .putString(KEY_LAST_THREAD, thread.name)
                    .putString(KEY_LAST_SUMMARY, summary)
                    .putString(KEY_LAST_STACK, stack)
                    .commit()
            }
            if (previous != null) {
                previous.uncaughtException(thread, throwable)
            } else {
                Process.killProcess(Process.myPid())
            }
        }
    }

    fun isSafeModeActive(context: Context? = null): Boolean {
        if (context != null) {
            safeModeCached = context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_SAFE_MODE, false)
        }
        return safeModeCached
    }

    fun exitSafeMode(context: Context) {
        safeModeCached = false
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_SAFE_MODE, false)
            .putString(KEY_TIMESTAMPS, "")
            .apply()
    }

    fun getLastCrashReport(context: Context): LastCrashReport? {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val ts = prefs.getLong(KEY_LAST_TS, 0L)
        if (ts <= 0L) return null
        return LastCrashReport(
            timestampMs = ts,
            threadName = prefs.getString(KEY_LAST_THREAD, "main").orEmpty(),
            summary = prefs.getString(KEY_LAST_SUMMARY, "Unknown error").orEmpty(),
            stackTrace = prefs.getString(KEY_LAST_STACK, "").orEmpty()
        )
    }

    fun clearCrashReport(context: Context) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_LAST_TS)
            .remove(KEY_LAST_THREAD)
            .remove(KEY_LAST_SUMMARY)
            .remove(KEY_LAST_STACK)
            .putString(KEY_TIMESTAMPS, "")
            .putBoolean(KEY_SAFE_MODE, false)
            .apply()
        safeModeCached = false
    }

    fun formatTimestamp(ms: Long): String =
        SimpleDateFormat("MMM d, h:mm:ss a", Locale.US).format(Date(ms))
}
