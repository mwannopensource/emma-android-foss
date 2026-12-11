package com.wannlabs.emma.dialer

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.CallLog
import android.provider.ContactsContract
import android.telecom.TelecomManager
import androidx.core.content.ContextCompat
import com.wannlabs.emma.comms.PhoneCommsReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class DialerCallEntry(
    val id: String,
    val number: String,
    val displayName: String,
    val type: Int,
    val durationSec: Long,
    val timestampMs: Long,
    val isNew: Boolean
)

data class DialerContact(
    val id: String,
    val displayName: String,
    val phoneNumber: String,
    val starred: Boolean,
    val photoUri: String? = null
)

/**
 * Native Android Contacts, Call Log, T9 matching, and Telecom call placement repository.
 */
class DialerRepository(
    private val context: Context,
    private val commsReader: PhoneCommsReader
) {
    fun hasCallLogPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALL_LOG) ==
            PackageManager.PERMISSION_GRANTED

    fun hasContactsPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED

    fun hasCallPhonePermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) ==
            PackageManager.PERMISSION_GRANTED

    suspend fun loadRecentCalls(limit: Int = 80): List<DialerCallEntry> = withContext(Dispatchers.IO) {
        if (!hasCallLogPermission()) return@withContext emptyList()
        val list = mutableListOf<DialerCallEntry>()
        val projection = arrayOf(
            CallLog.Calls._ID,
            CallLog.Calls.NUMBER,
            CallLog.Calls.CACHED_NAME,
            CallLog.Calls.TYPE,
            CallLog.Calls.DURATION,
            CallLog.Calls.DATE,
            CallLog.Calls.NEW
        )
        runCatching {
            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                projection,
                null,
                null,
                "${CallLog.Calls.DATE} DESC"
            )?.use { c ->
                while (c.moveToNext() && list.size < limit) {
                    val id = c.getString(0).orEmpty()
                    val num = c.getString(1).orEmpty()
                    val cached = c.getString(2).orEmpty()
                    val type = c.getInt(3)
                    val dur = c.getLong(4)
                    val date = c.getLong(5)
                    val isNew = c.getInt(6) == 1
                    val resolved = cached.ifBlank { commsReader.resolveContactName(num) }
                    list.add(
                        DialerCallEntry(
                            id = id,
                            number = num,
                            displayName = resolved.ifBlank { num.ifBlank { "Private Number" } },
                            type = type,
                            durationSec = dur,
                            timestampMs = date,
                            isNew = isNew
                        )
                    )
                }
            }
        }
        list
    }

    suspend fun loadContacts(limit: Int = 400): List<DialerContact> = withContext(Dispatchers.IO) {
        if (!hasContactsPermission()) return@withContext emptyList()
        val seen = LinkedHashMap<String, DialerContact>()
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
            ContactsContract.CommonDataKinds.Phone.STARRED,
            ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI
        )
        runCatching {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                null,
                null,
                "${ContactsContract.CommonDataKinds.Phone.STARRED} DESC, ${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
            )?.use { c ->
                while (c.moveToNext() && seen.size < limit) {
                    val contactId = c.getString(0).orEmpty()
                    val name = c.getString(1).orEmpty().trim()
                    val num = c.getString(2).orEmpty().trim()
                    val starred = c.getInt(3) == 1
                    val photo = c.getString(4)
                    if (num.isBlank()) continue
                    val dedupKey = "${name.lowercase()}|${CallScreeningEngine.normalizePhoneKey(num)}"
                    if (!seen.containsKey(dedupKey)) {
                        seen[dedupKey] = DialerContact(
                            id = "$contactId:$num",
                            displayName = name.ifBlank { num },
                            phoneNumber = num,
                            starred = starred,
                            photoUri = photo
                        )
                    }
                }
            }
        }
        seen.values.toList()
    }

    suspend fun markMissedCallsRead() = withContext(Dispatchers.IO) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALL_LOG) !=
            PackageManager.PERMISSION_GRANTED
        ) return@withContext
        runCatching {
            val values = ContentValues().apply {
                put(CallLog.Calls.IS_READ, 1)
                put(CallLog.Calls.NEW, 0)
            }
            context.contentResolver.update(
                CallLog.Calls.CONTENT_URI,
                values,
                "${CallLog.Calls.TYPE} = ? AND ${CallLog.Calls.NEW} = 1",
                arrayOf(CallLog.Calls.MISSED_TYPE.toString())
            )
        }
    }

    suspend fun deleteCallEntry(id: String) = withContext(Dispatchers.IO) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALL_LOG) !=
            PackageManager.PERMISSION_GRANTED
        ) return@withContext
        runCatching {
            context.contentResolver.delete(
                CallLog.Calls.CONTENT_URI,
                "${CallLog.Calls._ID} = ?",
                arrayOf(id)
            )
        }
    }

    @SuppressLint("MissingPermission")
    fun placeCall(rawNumber: String): Boolean {
        val trimmed = rawNumber.trim()
        if (trimmed.isBlank()) return false
        val uri = Uri.fromParts("tel", trimmed, null)

        if (hasCallPhonePermission()) {
            val tm = context.getSystemService(TelecomManager::class.java)
            if (tm != null) {
                val placed = runCatching {
                    tm.placeCall(uri, Bundle())
                    true
                }.getOrDefault(false)
                if (placed) return true
            }
            val callIntent = Intent(Intent.ACTION_CALL, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return runCatching {
                context.startActivity(callIntent)
                true
            }.getOrDefault(false)
        }

        val dialIntent = Intent(Intent.ACTION_DIAL, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(dialIntent)
            true
        }.getOrDefault(false)
    }

    companion object {
        fun matchT9Contacts(query: String, contacts: List<DialerContact>): List<DialerContact> {
            val q = query.trim()
            if (q.isBlank()) return emptyList()
            val digitsOnly = q.filter { it.isDigit() }
            val lower = q.lowercase()
            return contacts.filter { c ->
                val normNum = c.phoneNumber.filter { it.isDigit() }
                val t9Name = toT9Digits(c.displayName)
                c.displayName.lowercase().contains(lower) ||
                    (digitsOnly.isNotEmpty() && (normNum.contains(digitsOnly) || t9Name.contains(digitsOnly)))
            }.take(8)
        }

        fun toT9Digits(name: String): String = buildString {
            for (ch in name.lowercase()) {
                when (ch) {
                    in 'a'..'c' -> append('2')
                    in 'd'..'f' -> append('3')
                    in 'g'..'i' -> append('4')
                    in 'j'..'l' -> append('5')
                    in 'm'..'o' -> append('6')
                    in 'p'..'s' -> append('7')
                    in 't'..'v' -> append('8')
                    in 'w'..'z' -> append('9')
                    in '0'..'9' -> append(ch)
                }
            }
        }
    }
}
