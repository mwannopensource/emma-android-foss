package com.wannlabs.emma.dialer

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.InCallService
import androidx.core.app.NotificationCompat
import com.wannlabs.emma.R
import com.wannlabs.emma.core.EmmaConfig

/**
 * Android Default Dialer InCallService.
 * Receives live Telecom Call objects, coordinates with CallManager, shows high-priority
 * incoming/ongoing call notifications with full-screen intent, and launches InCallActivity.
 */
class EmmaInCallService : InCallService() {

    override fun onCreate() {
        super.onCreate()
        CallManager.attachService(this)
    }

    override fun onDestroy() {
        cancelCallNotification()
        CallManager.detachService(this)
        super.onDestroy()
    }

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        CallManager.attachService(this)
        CallManager.onCallAdded(applicationContext, call)

        val state = CallManager.state.value
        postCallNotification(
            callerName = state.displayName.ifBlank { state.number.ifBlank { "Incoming Call" } },
            number = state.number,
            isIncoming = state.stage == EmmaCallStage.RINGING
        )

        val uiIntent = Intent(this, InCallActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
            )
        }
        runCatching { startActivity(uiIntent) }
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        cancelCallNotification()
        CallManager.onCallRemoved(applicationContext, call)
    }

    @Deprecated("Deprecated in Java")
    override fun onCallAudioStateChanged(audioState: CallAudioState?) {
        super.onCallAudioStateChanged(audioState)
        if (audioState != null) {
            CallManager.onAudioStateChanged(audioState)
        }
    }

    private fun postCallNotification(callerName: String, number: String, isIncoming: Boolean) {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val fullScreenIntent = Intent(this, InCallActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val fullScreenPi = PendingIntent.getActivity(
            this,
            CALL_NOTIF_ID,
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(this, EmmaConfig.NOTIFICATION_CHANNEL_CALLS)
            .setSmallIcon(R.drawable.ic_emma_tile)
            .setContentTitle(callerName)
            .setContentText(
                if (isIncoming) "Incoming call${if (number.isNotBlank() && number != callerName) " · $number" else ""}"
                else "Ongoing call with Olvie Phone"
            )
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true)
            .setAutoCancel(false)
            .setContentIntent(fullScreenPi)

        if (isIncoming) {
            builder.setFullScreenIntent(fullScreenPi, true)

            val answerPi = PendingIntent.getBroadcast(
                this,
                301,
                Intent(this, CallNotificationActionReceiver::class.java)
                    .setAction(CallNotificationActionReceiver.ACTION_ANSWER),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val screenPi = PendingIntent.getBroadcast(
                this,
                302,
                Intent(this, CallNotificationActionReceiver::class.java)
                    .setAction(CallNotificationActionReceiver.ACTION_SCREEN),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val declinePi = PendingIntent.getBroadcast(
                this,
                303,
                Intent(this, CallNotificationActionReceiver::class.java)
                    .setAction(CallNotificationActionReceiver.ACTION_DECLINE),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            builder
                .addAction(R.drawable.ic_emma_tile, "Screen (Olvie)", screenPi)
                .addAction(android.R.drawable.ic_menu_call, "Answer", answerPi)
                .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Decline", declinePi)
        } else {
            val hangupPi = PendingIntent.getBroadcast(
                this,
                304,
                Intent(this, CallNotificationActionReceiver::class.java)
                    .setAction(CallNotificationActionReceiver.ACTION_DECLINE),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(android.R.drawable.ic_menu_close_clear_cancel, "End Call", hangupPi)
        }

        runCatching { nm.notify(CALL_NOTIF_ID, builder.build()) }
    }

    private fun cancelCallNotification() {
        runCatching {
            getSystemService(NotificationManager::class.java)?.cancel(CALL_NOTIF_ID)
        }
    }

    companion object {
        const val CALL_NOTIF_ID = 4401
    }
}
