package com.wannlabs.emma.core

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.wannlabs.emma.R
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

sealed interface PackageInstallEvent {
    data class PendingUserAction(
        val sessionId: Int,
        val appLabel: String,
        val confirmIntent: Intent
    ) : PackageInstallEvent

    data class Success(
        val sessionId: Int,
        val appLabel: String
    ) : PackageInstallEvent

    data class Failure(
        val sessionId: Int,
        val appLabel: String,
        val status: Int,
        val message: String
    ) : PackageInstallEvent
}

/**
 * In-process event bus delivering PackageInstaller.Session callbacks to whichever
 * foreground Emma Activity (Launcher, MainActivity, Settings) initiated the update,
 * avoiding Android 14–16 Background Activity Launch (BAL) restrictions.
 */
object UpdateInstallEvents {
    private val _events = MutableSharedFlow<PackageInstallEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<PackageInstallEvent> = _events.asSharedFlow()

    @Volatile
    var foregroundActivityConsuming: Boolean = false

    fun emit(event: PackageInstallEvent) {
        _events.tryEmit(event)
    }
}

/**
 * Explicit BroadcastReceiver for Android PackageInstaller.Session commit callbacks.
 * - STATUS_PENDING_USER_ACTION: forwards system confirmation Intent to foreground UI
 *   (and posts a tap-to-install notification if backgrounded so BAL never drops it).
 * - STATUS_SUCCESS: notifies user (including silent zero-tap updates on Android 12+!).
 * - STATUS_FAILURE_*: surfaces the exact Android PackageInstaller error message.
 */
class UpdateInstallResultReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val sessionId = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
        val rawMsg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
        val appLabel = intent.getStringExtra(EXTRA_APP_LABEL).orEmpty().ifBlank { "Wannlabs App" }

        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmIntent: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                if (confirmIntent != null) {
                    confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    UpdateInstallEvents.emit(
                        PackageInstallEvent.PendingUserAction(sessionId, appLabel, confirmIntent)
                    )
                    if (!UpdateInstallEvents.foregroundActivityConsuming) {
                        val launched = runCatching { context.startActivity(confirmIntent); true }.getOrDefault(false)
                        if (!launched) {
                            postConfirmNotification(context, sessionId, appLabel, confirmIntent)
                        }
                    }
                } else {
                    UpdateInstallEvents.emit(
                        PackageInstallEvent.Failure(sessionId, appLabel, status, "Installer prompt missing confirmation intent")
                    )
                }
            }

            PackageInstaller.STATUS_SUCCESS -> {
                clearConfirmNotification(context, sessionId)
                UpdateInstallEvents.emit(PackageInstallEvent.Success(sessionId, appLabel))
                Toast.makeText(context, "$appLabel updated!", Toast.LENGTH_SHORT).show()
            }

            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                clearConfirmNotification(context, sessionId)
                UpdateInstallEvents.emit(
                    PackageInstallEvent.Failure(sessionId, appLabel, status, "Update cancelled")
                )
            }

            else -> {
                clearConfirmNotification(context, sessionId)
                val friendly = AppUpdater.formatInstallFailure(status, rawMsg)
                UpdateInstallEvents.emit(
                    PackageInstallEvent.Failure(sessionId, appLabel, status, friendly)
                )
                Toast.makeText(context, "$appLabel update failed: $friendly", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun postConfirmNotification(context: Context, sessionId: Int, appLabel: String, confirmIntent: Intent) {
        runCatching {
            val pi = PendingIntent.getActivity(
                context,
                6100 + (sessionId and 0x3FF),
                confirmIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notif = NotificationCompat.Builder(context, EmmaConfig.NOTIFICATION_CHANNEL_RESULTS)
                .setSmallIcon(R.drawable.ic_emma_tile)
                .setContentTitle("Finish installing $appLabel")
                .setContentText("Tap to confirm the verified Wannlabs update.")
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(pi)
                .build()
            val nm = context.getSystemService(NotificationManager::class.java)
            nm?.notify(6100 + (sessionId and 0x3FF), notif)
        }
    }

    private fun clearConfirmNotification(context: Context, sessionId: Int) {
        if (sessionId < 0) return
        runCatching {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm?.cancel(6100 + (sessionId and 0x3FF))
        }
    }

    companion object {
        const val ACTION_INSTALL_RESULT = "com.wannlabs.emma.ACTION_PACKAGE_INSTALL_RESULT"
        const val EXTRA_APP_LABEL = "extra_app_label"
    }
}
