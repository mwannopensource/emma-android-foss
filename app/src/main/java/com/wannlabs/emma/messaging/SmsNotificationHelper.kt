package com.wannlabs.emma.messaging

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import com.wannlabs.emma.R
import com.wannlabs.emma.core.EmmaApp
import com.wannlabs.emma.core.EmmaConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Posts rich Android MessagingStyle SMS/MMS notifications with Inline Direct Reply & Mark Read.
 */
object SmsNotificationHelper {

    const val KEY_TEXT_REPLY = "emma_sms_inline_reply"

    fun showIncomingMessageNotification(
        context: Context,
        threadId: Long,
        senderAddress: String,
        senderName: String,
        body: String,
        isMms: Boolean = false
    ) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val notifId = (5200 + (threadId.toInt() and 0x0FFF))

        val openIntent = Intent(context, EmmaMessagesActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(EmmaMessagesActivity.EXTRA_THREAD_ID, threadId)
            putExtra(EmmaMessagesActivity.EXTRA_ADDRESS, senderAddress)
        }
        val openPi = PendingIntent.getActivity(
            context,
            notifId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val remoteInput = RemoteInput.Builder(KEY_TEXT_REPLY)
            .setLabel("Reply to $senderName")
            .build()

        val replyIntent = Intent(context, SmsNotificationActionReceiver::class.java).apply {
            action = SmsNotificationActionReceiver.ACTION_REPLY
            putExtra(SmsNotificationActionReceiver.EXTRA_ADDRESS, senderAddress)
            putExtra(SmsNotificationActionReceiver.EXTRA_THREAD_ID, threadId)
            putExtra(SmsNotificationActionReceiver.EXTRA_NOTIF_ID, notifId)
        }
        val replyPi = PendingIntent.getBroadcast(
            context,
            notifId + 10_000,
            replyIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        )

        val markReadIntent = Intent(context, SmsNotificationActionReceiver::class.java).apply {
            action = SmsNotificationActionReceiver.ACTION_MARK_READ
            putExtra(SmsNotificationActionReceiver.EXTRA_THREAD_ID, threadId)
            putExtra(SmsNotificationActionReceiver.EXTRA_NOTIF_ID, notifId)
        }
        val markReadPi = PendingIntent.getBroadcast(
            context,
            notifId + 20_000,
            markReadIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val person = Person.Builder()
            .setName(senderName.ifBlank { senderAddress })
            .setKey(senderAddress)
            .build()

        val style = NotificationCompat.MessagingStyle(Person.Builder().setName("You").build())
            .addMessage(body.ifBlank { if (isMms) "📷 Sent an MMS" else "New message" }, System.currentTimeMillis(), person)

        val replyAction = NotificationCompat.Action.Builder(
            R.drawable.ic_kb_send,
            "Reply",
            replyPi
        ).addRemoteInput(remoteInput).build()

        val builder = NotificationCompat.Builder(context, EmmaConfig.NOTIFICATION_CHANNEL_MESSAGES)
            .setSmallIcon(R.drawable.ic_emma_tile)
            .setStyle(style)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openPi)
            .addAction(replyAction)
            .addAction(R.drawable.ic_kb_done, "Mark Read", markReadPi)

        runCatching { nm.notify(notifId, builder.build()) }
    }
}

class SmsNotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val container = EmmaApp.containerOf(context.applicationContext)
        val threadId = intent.getLongExtra(EXTRA_THREAD_ID, -1L)
        val address = intent.getStringExtra(EXTRA_ADDRESS).orEmpty()
        val notifId = intent.getIntExtra(EXTRA_NOTIF_ID, 0)

        container.appScope.launch(Dispatchers.IO) {
            try {
                when (intent.action) {
                    ACTION_REPLY -> {
                        val replyText = RemoteInput.getResultsFromIntent(intent)
                            ?.getCharSequence(SmsNotificationHelper.KEY_TEXT_REPLY)
                            ?.toString()
                            ?.trim()
                            .orEmpty()
                        if (address.isNotBlank() && replyText.isNotBlank()) {
                            container.smsMmsRepository.sendSmsImmediate(address, replyText)
                        }
                        if (threadId > 0L) container.smsMmsRepository.markThreadRead(threadId)
                    }
                    ACTION_MARK_READ -> {
                        if (threadId > 0L) container.smsMmsRepository.markThreadRead(threadId)
                    }
                }
                if (notifId != 0) {
                    context.getSystemService(NotificationManager::class.java)?.cancel(notifId)
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_REPLY = "com.wannlabs.emma.messaging.ACTION_REPLY"
        const val ACTION_MARK_READ = "com.wannlabs.emma.messaging.ACTION_MARK_READ"
        const val EXTRA_ADDRESS = "extra_address"
        const val EXTRA_THREAD_ID = "extra_thread_id"
        const val EXTRA_NOTIF_ID = "extra_notif_id"
    }
}
