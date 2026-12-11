package com.wannlabs.emma.dialer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Handles quick action buttons on the incoming/ongoing call notification.
 */
class CallNotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_ANSWER -> {
                CallManager.answerCall()
                launchInCallUi(context)
            }
            ACTION_SCREEN -> {
                CallManager.startEmmaCallScreening(context)
                launchInCallUi(context)
            }
            ACTION_DECLINE -> {
                CallManager.rejectOrDisconnect(context, blockCaller = false)
            }
        }
    }

    private fun launchInCallUi(context: Context) {
        val uiIntent = Intent(context, InCallActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        runCatching { context.startActivity(uiIntent) }
    }

    companion object {
        const val ACTION_ANSWER = "com.wannlabs.emma.dialer.ACTION_ANSWER"
        const val ACTION_SCREEN = "com.wannlabs.emma.dialer.ACTION_SCREEN"
        const val ACTION_DECLINE = "com.wannlabs.emma.dialer.ACTION_DECLINE"
    }
}
