package com.wannlabs.emma.messaging

import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.telephony.TelephonyManager
import com.wannlabs.emma.core.EmmaApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Mandatory Android Default SMS App service handling ACTION_RESPOND_VIA_MESSAGE
 * (used when declining an incoming call with a quick SMS response).
 */
class HeadlessSmsSendService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == TelephonyManager.ACTION_RESPOND_VIA_MESSAGE) {
            val recipients = MmsPduCodec.extractRecipientsFromUri(intent.data?.toString())
            val message = intent.getStringExtra(Intent.EXTRA_TEXT)
                ?: intent.getStringExtra("sms_body")
                ?: ""

            if (recipients.isNotEmpty() && message.isNotBlank()) {
                val container = EmmaApp.containerOf(applicationContext)
                container.appScope.launch(Dispatchers.IO) {
                    recipients.forEach { recipient ->
                        container.smsMmsRepository.sendSmsImmediate(recipient, message)
                    }
                    stopSelf(startId)
                }
                return START_NOT_STICKY
            }
        }
        stopSelf(startId)
        return START_NOT_STICKY
    }
}
