package com.wannlabs.emma.messaging

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.wannlabs.emma.core.EmmaApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File

/**
 * Handles PendingIntent callbacks after SmsManager.sendMultimediaMessage and downloadMultimediaMessage.
 */
class MmsStatusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val filePath = intent.getStringExtra(EXTRA_FILE_PATH).orEmpty()
        val file = if (filePath.isNotBlank()) File(filePath) else null

        when (intent.action) {
            ACTION_MMS_SENT -> {
                runCatching { file?.delete() }
                EmmaApp.containerOf(context.applicationContext).smsMmsRepository.notifyChanged()
            }

            ACTION_MMS_DOWNLOADED -> {
                if (file == null || !file.exists()) return
                val pending = goAsync()
                val appCtx = context.applicationContext
                val container = EmmaApp.containerOf(appCtx)
                val fallbackFrom = intent.getStringExtra(EXTRA_FALLBACK_FROM).orEmpty()
                val fallbackSubject = intent.getStringExtra(EXTRA_FALLBACK_SUBJECT).orEmpty()

                container.appScope.launch(Dispatchers.IO) {
                    try {
                        val bytes = runCatching { file.readBytes() }.getOrNull()
                        runCatching { file.delete() }
                        if (bytes != null && bytes.isNotEmpty()) {
                            val parsed = MmsPduCodec.parseRetrieveConf(bytes) ?: ParsedMmsMessage(
                                from = fallbackFrom,
                                to = emptyList(),
                                subject = fallbackSubject,
                                textBody = "Received MMS attachment",
                                mediaParts = emptyList()
                            )
                            val finalMsg = if (parsed.from.isBlank() && fallbackFrom.isNotBlank()) {
                                parsed.copy(from = fallbackFrom)
                            } else {
                                parsed
                            }
                            val threadId = container.smsMmsRepository.insertIncomingMms(finalMsg)
                            val senderAddr = finalMsg.from.ifBlank { fallbackFrom }
                            val senderName = container.commsReader.resolveContactName(senderAddr)
                            val preview = buildString {
                                if (finalMsg.mediaParts.isNotEmpty()) append("📷 Photo ")
                                if (finalMsg.textBody.isNotBlank()) append(finalMsg.textBody)
                                else if (finalMsg.subject.isNotBlank()) append(finalMsg.subject)
                            }.trim().ifBlank { "New MMS message" }

                            SmsNotificationHelper.showIncomingMessageNotification(
                                context = appCtx,
                                threadId = threadId,
                                senderAddress = senderAddr,
                                senderName = senderName,
                                body = preview,
                                isMms = true
                            )
                        }
                    } finally {
                        pending.finish()
                    }
                }
            }
        }
    }

    companion object {
        const val ACTION_MMS_SENT = "com.wannlabs.emma.messaging.ACTION_MMS_SENT"
        const val ACTION_MMS_DOWNLOADED = "com.wannlabs.emma.messaging.ACTION_MMS_DOWNLOADED"
        const val EXTRA_FILE_PATH = "extra_file_path"
        const val EXTRA_FALLBACK_FROM = "extra_fallback_from"
        const val EXTRA_FALLBACK_SUBJECT = "extra_fallback_subject"
    }
}
