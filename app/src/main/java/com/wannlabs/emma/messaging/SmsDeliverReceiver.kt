package com.wannlabs.emma.messaging

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import com.wannlabs.emma.core.EmmaApp
import com.wannlabs.emma.core.IncomingNotificationItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Mandatory Android Default SMS App receiver (android.provider.Telephony.SMS_DELIVER).
 * Persists incoming SMS into Telephony.Sms.Inbox, feeds Emma's background inbox/watchers,
 * and shows an inline-reply MessagingStyle notification.
 */
class SmsDeliverReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_DELIVER_ACTION) return
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        if (messages.isEmpty()) return

        val senderRaw = messages.first().originatingAddress.orEmpty()
        val fullBody = messages.joinToString("") { it.messageBody.orEmpty() }.trim()
        val timestamp = messages.first().timestampMillis.takeIf { it > 0L } ?: System.currentTimeMillis()
        if (senderRaw.isBlank() && fullBody.isBlank()) return

        val pending = goAsync()
        val appCtx = context.applicationContext
        val container = EmmaApp.containerOf(appCtx)

        container.appScope.launch(Dispatchers.IO) {
            try {
                val cfg = container.storage.getMessagesConfig()
                val blocked = MessagesStateHelper.isAddressBlocked(senderRaw, cfg.blockedAddresses)
                val threadId = container.smsMmsRepository.insertIncomingSms(senderRaw, fullBody, timestamp)
                val senderName = container.commsReader.resolveContactName(senderRaw)

                if (blocked) {
                    container.smsMmsRepository.markThreadRead(threadId)
                    return@launch
                }

                container.notificationInbox.record(
                    IncomingNotificationItem(
                        id = "sms_${senderRaw}_$timestamp",
                        packageName = appCtx.packageName,
                        appName = "Olvie Messages",
                        sender = senderName,
                        text = fullBody.take(500),
                        timestampMs = timestamp,
                        canDirectReply = false
                    )
                )
                container.backgroundTaskManager.onIncomingMessage(
                    source = "SMS",
                    sender = "$senderName ($senderRaw)",
                    body = fullBody
                )

                val muted = threadId in cfg.mutedThreadIds
                if (cfg.notificationsEnabled && !muted) {
                    SmsNotificationHelper.showIncomingMessageNotification(
                        context = appCtx,
                        threadId = threadId,
                        senderAddress = senderRaw,
                        senderName = senderName,
                        body = fullBody,
                        isMms = false
                    )
                }
            } finally {
                pending.finish()
            }
        }
    }
}
