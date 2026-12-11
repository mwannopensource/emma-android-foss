package com.wannlabs.emma.messaging

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import com.wannlabs.emma.core.EmmaApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Mandatory Android Default MMS App receiver (android.provider.Telephony.WAP_PUSH_DELIVER).
 * Uses goAsync() so carrier MMS downloads complete reliably even while the device is idle.
 */
class MmsDeliverReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.WAP_PUSH_DELIVER_ACTION) return
        val mime = intent.type.orEmpty()
        if (!mime.equals("application/vnd.wap.mms-message", ignoreCase = true)) return

        val pdu = intent.getByteArrayExtra("data") ?: return
        val notification = MmsPduCodec.parseNotificationInd(pdu) ?: return

        val pending = goAsync()
        val appCtx = context.applicationContext
        val container = EmmaApp.containerOf(appCtx)
        container.appScope.launch(Dispatchers.IO) {
            try {
                val cfg = container.storage.getMessagesConfig()
                if (MessagesStateHelper.isAddressBlocked(notification.from, cfg.blockedAddresses)) {
                    return@launch
                }
                if (cfg.autoDownloadMms) {
                    container.smsMmsRepository.startDownloadIncomingMms(notification)
                } else {
                    container.smsMmsRepository.notifyChanged()
                }
            } finally {
                pending.finish()
            }
        }
    }
}
