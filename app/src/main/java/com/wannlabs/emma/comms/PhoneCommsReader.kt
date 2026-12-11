package com.wannlabs.emma.comms

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.CallLog
import android.provider.ContactsContract
import android.provider.Telephony
import androidx.core.content.ContextCompat
import com.wannlabs.emma.core.CallLogRecord
import com.wannlabs.emma.core.SmsMessageRecord
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Native on-device reader for SMS threads and Call Logs with contact-name resolution.
 * Only reads when the user has explicitly granted Android runtime permissions.
 */
class PhoneCommsReader(private val context: Context) {

    fun hasSmsPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) ==
            PackageManager.PERMISSION_GRANTED

    fun hasCallLogPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALL_LOG) ==
            PackageManager.PERMISSION_GRANTED

    fun readRecentSms(
        contactFilter: String = "",
        query: String = "",
        limit: Int = 12
    ): Result<List<SmsMessageRecord>> = runCatching {
        if (!hasSmsPermission()) {
            error("SMS permission not granted. Open Settings -> Phone Permissions to enable Read Texts.")
        }
        val safeLimit = limit.coerceIn(1, 30)
        val filterLower = contactFilter.trim().lowercase()
        val queryLower = query.trim().lowercase()
        val results = mutableListOf<SmsMessageRecord>()

        val projection = arrayOf(
            Telephony.Sms._ID,
            Telephony.Sms.ADDRESS,
            Telephony.Sms.BODY,
            Telephony.Sms.DATE,
            Telephony.Sms.TYPE
        )
        context.contentResolver.query(
            Telephony.Sms.CONTENT_URI,
            projection,
            null,
            null,
            "${Telephony.Sms.DATE} DESC"
        )?.use { cursor ->
            var scanned = 0
            while (cursor.moveToNext() && results.size < safeLimit && scanned < 250) {
                scanned++
                val id = cursor.getString(0).orEmpty()
                val address = cursor.getString(1).orEmpty()
                val body = cursor.getString(2).orEmpty()
                val dateMs = cursor.getLong(3)
                val type = cursor.getInt(4)
                val contactName = resolveContactName(address)

                if (filterLower.isNotBlank() &&
                    !contactName.lowercase().contains(filterLower) &&
                    !address.lowercase().contains(filterLower)
                ) continue

                if (queryLower.isNotBlank() &&
                    !body.lowercase().contains(queryLower) &&
                    !contactName.lowercase().contains(queryLower)
                ) continue

                results.add(
                    SmsMessageRecord(
                        id = id,
                        address = address,
                        contactName = contactName,
                        body = body.take(400),
                        timestampMs = dateMs,
                        isIncoming = type == Telephony.Sms.MESSAGE_TYPE_INBOX
                    )
                )
            }
        }
        results
    }

    fun readRecentCalls(limit: Int = 12, missedOnly: Boolean = false): Result<List<CallLogRecord>> =
        runCatching {
            if (!hasCallLogPermission()) {
                error("Call Log permission not granted. Enable Phone Permissions in Settings.")
            }
            val safeLimit = limit.coerceIn(1, 25)
            val results = mutableListOf<CallLogRecord>()
            val selection = if (missedOnly) "${CallLog.Calls.TYPE} = ?" else null
            val selectionArgs = if (missedOnly) arrayOf(CallLog.Calls.MISSED_TYPE.toString()) else null

            val projection = arrayOf(
                CallLog.Calls.NUMBER,
                CallLog.Calls.CACHED_NAME,
                CallLog.Calls.TYPE,
                CallLog.Calls.DURATION,
                CallLog.Calls.DATE
            )
            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                "${CallLog.Calls.DATE} DESC"
            )?.use { cursor ->
                while (cursor.moveToNext() && results.size < safeLimit) {
                    val number = cursor.getString(0).orEmpty()
                    val cachedName = cursor.getString(1).orEmpty()
                    val type = cursor.getInt(2)
                    val duration = cursor.getLong(3)
                    val dateMs = cursor.getLong(4)
                    val typeLabel = when (type) {
                        CallLog.Calls.INCOMING_TYPE -> "Incoming"
                        CallLog.Calls.OUTGOING_TYPE -> "Outgoing"
                        CallLog.Calls.MISSED_TYPE -> "Missed"
                        CallLog.Calls.REJECTED_TYPE -> "Rejected"
                        else -> "Call"
                    }
                    results.add(
                        CallLogRecord(
                            number = number,
                            contactName = cachedName.ifBlank { resolveContactName(number) },
                            typeLabel = typeLabel,
                            durationSec = duration,
                            timestampMs = dateMs
                        )
                    )
                }
            }
            results
        }

    fun resolveContactName(phoneNumber: String): String {
        if (phoneNumber.isBlank()) return "Unknown"
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) !=
            PackageManager.PERMISSION_GRANTED
        ) return phoneNumber

        return runCatching {
            val lookupUri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                Uri.encode(phoneNumber)
            )
            context.contentResolver.query(
                lookupUri,
                arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { c ->
                if (c.moveToFirst()) c.getString(0)?.takeIf { it.isNotBlank() } else null
            }
        }.getOrNull() ?: phoneNumber
    }

    companion object {
        private val fmt = SimpleDateFormat("MMM d, h:mm a", Locale.US)

        fun formatSmsList(list: List<SmsMessageRecord>): String {
            if (list.isEmpty()) return "No matching SMS messages found."
            return list.joinToString("\n") { m ->
                val dir = if (m.isIncoming) "From" else "To"
                val time = fmt.format(Date(m.timestampMs))
                val who = if (m.contactName != m.address) "${m.contactName} (${m.address})" else m.address
                "- [$time] $dir $who: ${m.body.replace("\n", " ")}"
            }
        }

        fun formatCallList(list: List<CallLogRecord>): String {
            if (list.isEmpty()) return "No matching calls found."
            return list.joinToString("\n") { c ->
                val time = fmt.format(Date(c.timestampMs))
                val who = if (c.contactName != c.number) "${c.contactName} (${c.number})" else c.number
                val dur = if (c.durationSec > 0) " (${c.durationSec}s)" else ""
                "- [$time] ${c.typeLabel} · $who$dur"
            }
        }
    }
}
