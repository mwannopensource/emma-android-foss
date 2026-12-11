package com.wannlabs.emma.comms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import com.wannlabs.emma.core.DefaultRoleHelper
import com.wannlabs.emma.core.EmmaApp
import com.wannlabs.emma.core.IncomingNotificationItem
import com.wannlabs.emma.messaging.MessagesStateHelper
import com.wannlabs.emma.messaging.SmsNotificationHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Captures incoming SMS messages live in the background when Emma is NOT the default SMS app.
 * Triggers live Emma Messages inbox refresh and posts optional Emma notifications so messages
 * are never missed in the background.
 */
class SmsMonitorReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        if (DefaultRoleHelper.isDefaultSmsApp(context)) return
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        if (messages.isEmpty()) return

        val senderRaw = messages.first().originatingAddress.orEmpty()
        val fullBody = messages.joinToString("") { it.messageBody.orEmpty() }.trim()
        if (fullBody.isBlank()) return

        val pending = goAsync()
        val appCtx = context.applicationContext
        val container = EmmaApp.containerOf(appCtx)

        container.appScope.launch(Dispatchers.IO) {
            try {
                val cfg = container.storage.getMessagesConfig()
                if (MessagesStateHelper.isAddressBlocked(senderRaw, cfg.blockedAddresses)) {
                    return@launch
                }
                val senderName = container.commsReader.resolveContactName(senderRaw)
                val now = System.currentTimeMillis()

                container.notificationInbox.record(
                    IncomingNotificationItem(
                        id = "sms_${senderRaw}_$now",
                        packageName = "sms",
                        appName = "SMS",
                        sender = senderName,
                        text = fullBody.take(500),
                        timestampMs = now,
                        canDirectReply = false
                    )
                )
                container.backgroundTaskManager.onIncomingMessage(
                    source = "SMS",
                    sender = "$senderName ($senderRaw)",
                    body = fullBody
                )

                // Immediately wake Emma Messages inbox/threads in background!
                container.smsMmsRepository.notifyChanged()

                if (cfg.notificationsEnabled && cfg.notifyWhenNotDefaultSms) {
                    val threadId = container.smsMmsRepository.getOrCreateThreadId(listOf(senderRaw))
                    if (threadId !in cfg.mutedThreadIds) {
                        SmsNotificationHelper.showIncomingMessageNotification(
                            context = appCtx,
                            threadId = threadId,
                            senderAddress = senderRaw,
                            senderName = senderName,
                            body = fullBody,
                            isMms = false
                        )
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }
}
