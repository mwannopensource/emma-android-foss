package com.wannlabs.emma.messaging

import android.Manifest
import android.app.PendingIntent
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.provider.Telephony
import android.telephony.SmsManager
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.wannlabs.emma.comms.PhoneCommsReader
import com.wannlabs.emma.core.DefaultRoleHelper
import com.wannlabs.emma.dialer.CallScreeningEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

data class SmsThreadSummary(
    val threadId: Long,
    val relatedThreadIds: List<Long> = listOf(threadId),
    val addresses: List<String>,
    val displayTitle: String,
    val snippet: String,
    val timestampMs: Long,
    val unreadCount: Int,
    val hasMms: Boolean = false,
    val isGroup: Boolean = false,
    val suspiciousWarning: Boolean = false
)

data class MmsAttachmentPart(
    val partId: Long,
    val uri: Uri?,
    val contentType: String,
    val fileName: String,
    val sizeBytes: Long = 0L
) {
    val isImage: Boolean get() = contentType.startsWith("image/", ignoreCase = true)
    val isVideo: Boolean get() = contentType.startsWith("video/", ignoreCase = true)
    val isAudio: Boolean get() = contentType.startsWith("audio/", ignoreCase = true)
    val isVisualMedia: Boolean get() = isImage || isVideo
}

data class DraftMmsAttachment(
    val id: String = UUID.randomUUID().toString(),
    val uri: Uri,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long = 0L
) {
    val isImage: Boolean get() = mimeType.startsWith("image/", ignoreCase = true)
}

data class SmsMmsMessage(
    val id: Long,
    val threadId: Long,
    val isMms: Boolean,
    val isIncoming: Boolean,
    val senderAddress: String,
    val senderName: String,
    val body: String,
    val timestampMs: Long,
    val imageUris: List<Uri> = emptyList(),
    val attachments: List<MmsAttachmentPart> = emptyList(),
    val subject: String = "",
    val read: Boolean = true
)

/**
 * Unified native Android SMS + MMS repository backing Emma Messages (ROLE_SMS).
 * Supports SMS, multi-attachment Photo/Video/File/vCard MMS, Group MMS, and Conversation Storage indexing.
 */
class SmsMmsRepository(
    private val context: Context,
    private val commsReader: PhoneCommsReader
) {
    private val _changes = MutableSharedFlow<Long>(extraBufferCapacity = 16)
    val changes: SharedFlow<Long> = _changes.asSharedFlow()

    fun notifyChanged() {
        _changes.tryEmit(System.currentTimeMillis())
    }

    fun hasReadSmsPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) ==
            PackageManager.PERMISSION_GRANTED

    fun hasSendSmsPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) ==
            PackageManager.PERMISSION_GRANTED

    fun resolveDraftAttachment(uri: Uri, fallbackName: String = "attachment"): DraftMmsAttachment {
        val cr = context.contentResolver
        val mime = cr.getType(uri)?.takeIf { it.isNotBlank() } ?: guessMimeFromName(fallbackName)
        var name = fallbackName
        var size = 0L
        runCatching {
            cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    c.getString(0)?.takeIf { it.isNotBlank() }?.let { name = it }
                    size = c.getLong(1)
                }
            }
        }
        return DraftMmsAttachment(uri = uri, fileName = name, mimeType = mime, sizeBytes = size)
    }

    suspend fun loadThreads(limit: Int = 80): List<SmsThreadSummary> = withContext(Dispatchers.IO) {
        if (!hasReadSmsPermission()) return@withContext emptyList()

        val selfKeys = detectSelfPhoneKeys().toMutableSet()

        data class MutableThread(
            val threadId: Long,
            val addressesByKey: LinkedHashMap<String, String> = linkedMapOf(),
            var snippet: String = "",
            var timestampMs: Long = 0L,
            var unreadCount: Int = 0,
            var hasMms: Boolean = false
        ) {
            fun addAddress(raw: String) {
                val clean = raw.trim()
                if (clean.isBlank()) return
                val normKey = CallScreeningEngine.normalizePhoneKey(clean).ifBlank { clean.lowercase() }
                if (!addressesByKey.containsKey(normKey)) {
                    addressesByKey[normKey] = clean
                }
            }
        }

        val map = LinkedHashMap<Long, MutableThread>()

        // 1. Scan SMS table
        runCatching {
            val proj = arrayOf(
                Telephony.Sms.THREAD_ID,
                Telephony.Sms.ADDRESS,
                Telephony.Sms.BODY,
                Telephony.Sms.DATE,
                Telephony.Sms.READ,
                Telephony.Sms.TYPE
            )
            context.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                proj,
                null,
                null,
                "${Telephony.Sms.DATE} DESC"
            )?.use { c ->
                var scanned = 0
                while (c.moveToNext() && scanned < 1500) {
                    scanned++
                    val tid = c.getLong(0)
                    if (tid <= 0L) continue
                    val addr = c.getString(1).orEmpty().trim()
                    val body = c.getString(2).orEmpty()
                    val date = c.getLong(3)
                    val read = c.getInt(4) == 1
                    val type = c.getInt(5)

                    val entry = map.getOrPut(tid) { MutableThread(tid) }
                    if (addr.isNotBlank()) entry.addAddress(addr)
                    if (date >= entry.timestampMs) {
                        entry.timestampMs = date
                        entry.snippet = body.replace('\n', ' ').trim()
                    }
                    if (!read && type == Telephony.Sms.MESSAGE_TYPE_INBOX) {
                        entry.unreadCount += 1
                    }
                }
            }
        }

        // 2. Scan MMS table (Telephony.Mms.DATE is in SECONDS)
        runCatching {
            val mmsProj = arrayOf(
                Telephony.Mms._ID,
                Telephony.Mms.THREAD_ID,
                Telephony.Mms.DATE,
                Telephony.Mms.READ,
                Telephony.Mms.MESSAGE_BOX,
                Telephony.Mms.SUBJECT
            )
            context.contentResolver.query(
                Telephony.Mms.CONTENT_URI,
                mmsProj,
                null,
                null,
                "${Telephony.Mms.DATE} DESC"
            )?.use { c ->
                var scanned = 0
                while (c.moveToNext() && scanned < 350) {
                    scanned++
                    val mmsId = c.getLong(0)
                    val tid = c.getLong(1)
                    if (tid <= 0L) continue
                    val dateMs = c.getLong(2) * 1000L
                    val read = c.getInt(3) == 1
                    val box = c.getInt(4)
                    val subject = c.getString(5).orEmpty()

                    val entry = map.getOrPut(tid) { MutableThread(tid) }
                    entry.hasMms = true

                    // Extract FROM (137) and TO/CC (151/130) separately so we learn & exclude user's own SIM number!
                    val (fromAddrs, toAddrs) = loadMmsAddressesByRole(mmsId)
                    if (box == Telephony.Mms.MESSAGE_BOX_SENT) {
                        fromAddrs.forEach { f ->
                            val k = CallScreeningEngine.normalizePhoneKey(f)
                            if (k.length >= 7) selfKeys.add(k)
                        }
                        toAddrs.forEach { entry.addAddress(it) }
                    } else {
                        if (toAddrs.size == 1 && fromAddrs.size == 1) {
                            val toKey = CallScreeningEngine.normalizePhoneKey(toAddrs.first())
                            val fromKey = CallScreeningEngine.normalizePhoneKey(fromAddrs.first())
                            if (toKey.length >= 7 && toKey != fromKey) {
                                selfKeys.add(toKey)
                            }
                        }
                        fromAddrs.forEach { entry.addAddress(it) }
                        toAddrs.forEach { entry.addAddress(it) }
                    }

                    if (dateMs >= entry.timestampMs) {
                        entry.timestampMs = dateMs
                        val (textSnippet, parts) = loadMmsParts(mmsId)
                        val imgCount = parts.count { it.isImage }
                        val vidCount = parts.count { it.isVideo }
                        val fileCount = parts.count { !it.isVisualMedia }
                        entry.snippet = when {
                            textSnippet.isNotBlank() && parts.isNotEmpty() -> "📎 $textSnippet"
                            textSnippet.isNotBlank() -> textSnippet
                            imgCount > 0 -> "📷 Photo" + if (imgCount > 1) " ($imgCount)" else ""
                            vidCount > 0 -> "🎬 Video" + if (vidCount > 1) " ($vidCount)" else ""
                            fileCount > 0 -> "📄 ${parts.first().fileName}"
                            subject.isNotBlank() -> subject
                            else -> "MMS message"
                        }
                    }
                    if (!read && box == Telephony.Mms.MESSAGE_BOX_INBOX) {
                        entry.unreadCount += 1
                    }
                }
            }
        }

        // Filter out user's own number from every thread's participants AND merge duplicate threads for the same contact(s)!
        data class MergedGroup(
            var primaryThreadId: Long,
            val threadIds: MutableList<Long>,
            val addresses: List<String>,
            var snippet: String,
            var timestampMs: Long,
            var unreadCount: Int,
            var hasMms: Boolean
        )

        val merged = LinkedHashMap<String, MergedGroup>()
        for (mt in map.values.sortedByDescending { it.timestampMs }) {
            val cleanedAddrs = filterOutSelfAddresses(mt.addressesByKey.values.toList(), selfKeys)
            val canonicalKey = if (cleanedAddrs.isEmpty()) {
                "tid:${mt.threadId}"
            } else {
                cleanedAddrs
                    .map { CallScreeningEngine.normalizePhoneKey(it).ifBlank { it.lowercase() } }
                    .distinct()
                    .sorted()
                    .joinToString("|")
            }

            val existing = merged[canonicalKey]
            if (existing == null) {
                merged[canonicalKey] = MergedGroup(
                    primaryThreadId = mt.threadId,
                    threadIds = mutableListOf(mt.threadId),
                    addresses = cleanedAddrs,
                    snippet = mt.snippet,
                    timestampMs = mt.timestampMs,
                    unreadCount = mt.unreadCount,
                    hasMms = mt.hasMms
                )
            } else {
                existing.threadIds.add(mt.threadId)
                existing.unreadCount += mt.unreadCount
                existing.hasMms = existing.hasMms || mt.hasMms
                if (mt.timestampMs > existing.timestampMs) {
                    existing.timestampMs = mt.timestampMs
                    existing.snippet = mt.snippet
                    existing.primaryThreadId = mt.threadId
                }
            }
        }

        merged.values
            .sortedByDescending { it.timestampMs }
            .take(limit)
            .map { mg ->
                val addrList = mg.addresses
                val title = if (addrList.isEmpty()) {
                    "Conversation #${mg.primaryThreadId}"
                } else {
                    addrList.take(3).joinToString(", ") { a -> commsReader.resolveContactName(a) } +
                        if (addrList.size > 3) " +${addrList.size - 3}" else ""
                }
                SmsThreadSummary(
                    threadId = mg.primaryThreadId,
                    relatedThreadIds = mg.threadIds.distinct(),
                    addresses = addrList,
                    displayTitle = title,
                    snippet = mg.snippet.ifBlank { "(No text)" },
                    timestampMs = mg.timestampMs,
                    unreadCount = mg.unreadCount,
                    hasMms = mg.hasMms,
                    isGroup = addrList.size > 1,
                    suspiciousWarning = isLikelySmishing(mg.snippet)
                )
            }
    }

    suspend fun loadMessagesForThreads(threadIds: List<Long>, limit: Int = 200): List<SmsMmsMessage> =
        withContext(Dispatchers.IO) {
            val valid = threadIds.filter { it > 0L }.distinct()
            if (!hasReadSmsPermission() || valid.isEmpty()) return@withContext emptyList()
            val all = valid.flatMap { tid ->
                loadMessagesInternal(threadId = tid, smsLimit = limit, mmsLimit = 100)
            }
            all.distinctBy { "${if (it.isMms) "m" else "s"}_${it.id}" }
                .sortedBy { it.timestampMs }
        }

    suspend fun loadMessagesForThread(threadId: Long, limit: Int = 200): List<SmsMmsMessage> =
        loadMessagesForThreads(listOf(threadId), limit)

    /**
     * Loads SMS + MMS messages across ALL threads (when threadId == null) or a single thread,
     * used by the Conversation Media, Files & Links Storage explorer.
     */
    suspend fun loadMessagesForStorage(threadId: Long? = null): List<SmsMmsMessage> =
        withContext(Dispatchers.IO) {
            if (!hasReadSmsPermission()) return@withContext emptyList()
            loadMessagesInternal(
                threadId = threadId,
                smsLimit = if (threadId == null) 800 else 500,
                mmsLimit = if (threadId == null) 300 else 200
            )
        }

    private fun loadMessagesInternal(
        threadId: Long?,
        smsLimit: Int,
        mmsLimit: Int
    ): List<SmsMmsMessage> {
        val combined = mutableListOf<SmsMmsMessage>()
        val smsSelection = if (threadId != null) "${Telephony.Sms.THREAD_ID} = ?" else null
        val smsArgs = if (threadId != null) arrayOf(threadId.toString()) else null

        // SMS messages
        runCatching {
            val proj = arrayOf(
                Telephony.Sms._ID,
                Telephony.Sms.THREAD_ID,
                Telephony.Sms.ADDRESS,
                Telephony.Sms.BODY,
                Telephony.Sms.DATE,
                Telephony.Sms.TYPE,
                Telephony.Sms.READ
            )
            context.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                proj,
                smsSelection,
                smsArgs,
                "${Telephony.Sms.DATE} DESC"
            )?.use { c ->
                var count = 0
                while (c.moveToNext() && count < smsLimit) {
                    count++
                    val id = c.getLong(0)
                    val tid = c.getLong(1)
                    val addr = c.getString(2).orEmpty()
                    val body = c.getString(3).orEmpty()
                    val date = c.getLong(4)
                    val type = c.getInt(5)
                    val read = c.getInt(6) == 1
                    val incoming = type == Telephony.Sms.MESSAGE_TYPE_INBOX
                    combined.add(
                        SmsMmsMessage(
                            id = id,
                            threadId = tid,
                            isMms = false,
                            isIncoming = incoming,
                            senderAddress = addr,
                            senderName = if (incoming) commsReader.resolveContactName(addr) else "You",
                            body = body,
                            timestampMs = date,
                            read = read
                        )
                    )
                }
            }
        }

        // MMS messages
        val mmsSelection = if (threadId != null) "${Telephony.Mms.THREAD_ID} = ?" else null
        val mmsArgs = if (threadId != null) arrayOf(threadId.toString()) else null
        runCatching {
            val proj = arrayOf(
                Telephony.Mms._ID,
                Telephony.Mms.THREAD_ID,
                Telephony.Mms.DATE,
                Telephony.Mms.MESSAGE_BOX,
                Telephony.Mms.READ,
                Telephony.Mms.SUBJECT
            )
            context.contentResolver.query(
                Telephony.Mms.CONTENT_URI,
                proj,
                mmsSelection,
                mmsArgs,
                "${Telephony.Mms.DATE} DESC"
            )?.use { c ->
                var count = 0
                while (c.moveToNext() && count < mmsLimit) {
                    count++
                    val mmsId = c.getLong(0)
                    val tid = c.getLong(1)
                    val dateMs = c.getLong(2) * 1000L
                    val box = c.getInt(3)
                    val read = c.getInt(4) == 1
                    val subject = c.getString(5).orEmpty()
                    val incoming = box == Telephony.Mms.MESSAGE_BOX_INBOX
                    val (body, parts) = loadMmsParts(mmsId)
                    val sender = loadMmsSender(mmsId).orEmpty()
                    combined.add(
                        SmsMmsMessage(
                            id = mmsId,
                            threadId = tid,
                            isMms = true,
                            isIncoming = incoming,
                            senderAddress = sender,
                            senderName = if (incoming) commsReader.resolveContactName(sender) else "You",
                            body = body,
                            timestampMs = dateMs,
                            imageUris = parts.filter { it.isImage }.mapNotNull { it.uri },
                            attachments = parts,
                            subject = subject,
                            read = read
                        )
                    )
                }
            }
        }

        return combined.sortedBy { it.timestampMs }
    }

    fun getOrCreateThreadId(addresses: List<String>): Long {
        val clean = addresses.map { it.trim() }.filter { it.isNotBlank() }.toSet()
        if (clean.isEmpty()) return -1L
        return runCatching {
            Telephony.Threads.getOrCreateThreadId(context, clean)
        }.getOrDefault(-1L)
    }

    @Suppress("DEPRECATION")
    fun sendSmsImmediate(address: String, body: String): Result<Long> = runCatching {
        val cleanAddr = address.trim()
        val cleanBody = body.trim()
        require(cleanAddr.isNotBlank() && cleanBody.isNotBlank()) { "Recipient and message required." }
        if (!hasSendSmsPermission()) error("SEND_SMS permission is required.")

        val smsManager = getSmsManager()
        val parts = smsManager.divideMessage(cleanBody)
        if (parts.size > 1) {
            smsManager.sendMultipartTextMessage(cleanAddr, null, parts, null, null)
        } else {
            smsManager.sendTextMessage(cleanAddr, null, cleanBody, null, null)
        }

        val threadId = getOrCreateThreadId(listOf(cleanAddr))
        if (DefaultRoleHelper.isDefaultSmsApp(context)) {
            runCatching {
                val cv = ContentValues().apply {
                    put(Telephony.Sms.ADDRESS, cleanAddr)
                    put(Telephony.Sms.BODY, cleanBody)
                    put(Telephony.Sms.DATE, System.currentTimeMillis())
                    put(Telephony.Sms.READ, 1)
                    put(Telephony.Sms.SEEN, 1)
                    put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_SENT)
                    if (threadId > 0L) put(Telephony.Sms.THREAD_ID, threadId)
                }
                context.contentResolver.insert(Telephony.Sms.Sent.CONTENT_URI, cv)
            }
        }
        notifyChanged()
        threadId
    }

    suspend fun sendMmsMessage(
        recipients: List<String>,
        text: String?,
        imageUri: Uri?
    ): Result<Long> {
        val list = if (imageUri != null) {
            listOf(resolveDraftAttachment(imageUri, "photo.jpg"))
        } else {
            emptyList()
        }
        return sendMmsWithAttachments(recipients, text, list)
    }

    /**
     * Sends a single-recipient or Group MMS with 0..N attachments (photos, videos, PDFs, audio, files, vCards).
     * Automatically compresses images to respect carrier MMS payload budgets (~900 KB total).
     */
    suspend fun sendMmsWithAttachments(
        recipients: List<String>,
        text: String?,
        attachments: List<DraftMmsAttachment>,
        subject: String? = null
    ): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanRecipients = recipients.map { it.trim() }.filter { it.isNotBlank() }.distinct()
            require(cleanRecipients.isNotEmpty()) { "At least one recipient is required." }
            if (!hasSendSmsPermission()) error("SMS/MMS send permission is required.")

            val cleanText = text?.trim()?.takeIf { it.isNotBlank() }
            val perImageBudget = if (attachments.size > 1) (750_000 / attachments.size).coerceAtLeast(180_000) else 520_000
            val encodedParts = mutableListOf<MmsMediaPart>()
            var totalBytes = 0

            for (att in attachments) {
                val bytes = if (att.isImage && !att.mimeType.contains("gif", ignoreCase = true)) {
                    compressImageForMms(att.uri, maxBytes = perImageBudget)
                } else {
                    readRawAttachmentBytes(att.uri, maxBytes = 950_000)
                } ?: error("\"${att.fileName}\" exceeds carrier MMS limit (~950 KB) or couldn't be read.")

                if (totalBytes + bytes.size > 1_050_000) {
                    error("Total MMS attachments exceed carrier ~1 MB limit. Remove a file or send separately.")
                }
                totalBytes += bytes.size
                val finalMime = if (att.isImage && !att.mimeType.contains("gif", ignoreCase = true)) {
                    "image/jpeg"
                } else {
                    att.mimeType
                }
                encodedParts.add(
                    MmsMediaPart(
                        contentType = finalMime,
                        data = bytes,
                        fileName = att.fileName
                    )
                )
            }

            if (cleanText == null && encodedParts.isEmpty()) {
                error("Add text or an attachment to send.")
            }

            val txId = "wl_${UUID.randomUUID().toString().take(12)}"
            val pdu = MmsPduCodec.encodeSendReqMulti(
                transactionId = txId,
                recipients = cleanRecipients,
                text = cleanText,
                attachments = encodedParts,
                subject = subject
            )

            val mmsDir = File(context.cacheDir, "mms").apply { mkdirs() }
            val pduFile = File(mmsDir, "send_$txId.pdu")
            FileOutputStream(pduFile).use { it.write(pdu) }
            val contentUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", pduFile)
            grantCarrierMmsUriPermissions(contentUri)

            val sentIntent = Intent(context, MmsStatusReceiver::class.java).apply {
                action = MmsStatusReceiver.ACTION_MMS_SENT
                putExtra(MmsStatusReceiver.EXTRA_FILE_PATH, pduFile.absolutePath)
            }
            val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
            val sentPi = PendingIntent.getBroadcast(
                context,
                txId.hashCode(),
                sentIntent,
                piFlags
            )

            getSmsManager().sendMultimediaMessage(context, contentUri, null, null, sentPi)

            val threadId = getOrCreateThreadId(cleanRecipients)
            if (DefaultRoleHelper.isDefaultSmsApp(context)) {
                persistMmsRowMulti(
                    threadId = threadId,
                    box = Telephony.Mms.MESSAGE_BOX_SENT,
                    from = null,
                    to = cleanRecipients,
                    text = cleanText.orEmpty(),
                    parts = encodedParts,
                    subject = subject.orEmpty()
                )
            }
            notifyChanged()
            threadId
        }
    }

    fun insertIncomingSms(address: String, body: String, timestampMs: Long = System.currentTimeMillis()): Long {
        val threadId = getOrCreateThreadId(listOf(address))
        if (DefaultRoleHelper.isDefaultSmsApp(context)) {
            runCatching {
                val cv = ContentValues().apply {
                    put(Telephony.Sms.ADDRESS, address)
                    put(Telephony.Sms.BODY, body)
                    put(Telephony.Sms.DATE, timestampMs)
                    put(Telephony.Sms.DATE_SENT, timestampMs)
                    put(Telephony.Sms.READ, 0)
                    put(Telephony.Sms.SEEN, 0)
                    put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_INBOX)
                    if (threadId > 0L) put(Telephony.Sms.THREAD_ID, threadId)
                }
                context.contentResolver.insert(Telephony.Sms.Inbox.CONTENT_URI, cv)
            }
        }
        notifyChanged()
        return threadId
    }

    fun insertIncomingMms(parsed: ParsedMmsMessage): Long {
        val participants = (listOf(parsed.from) + parsed.to).filter { it.isNotBlank() }.distinct()
        val threadId = getOrCreateThreadId(participants)
        if (DefaultRoleHelper.isDefaultSmsApp(context)) {
            persistMmsRowMulti(
                threadId = threadId,
                box = Telephony.Mms.MESSAGE_BOX_INBOX,
                from = parsed.from,
                to = parsed.to,
                text = parsed.textBody,
                parts = parsed.mediaParts,
                subject = parsed.subject,
                timestampMs = parsed.timestampMs
            )
        }
        notifyChanged()
        return threadId
    }

    fun startDownloadIncomingMms(notification: MmsNotificationInd) {
        val mmsDir = File(context.cacheDir, "mms").apply { mkdirs() }
        val dlFile = File(mmsDir, "recv_${System.currentTimeMillis()}.pdu")
        dlFile.createNewFile()
        val contentUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", dlFile)
        grantCarrierMmsUriPermissions(contentUri)

        val doneIntent = Intent(context, MmsStatusReceiver::class.java).apply {
            action = MmsStatusReceiver.ACTION_MMS_DOWNLOADED
            putExtra(MmsStatusReceiver.EXTRA_FILE_PATH, dlFile.absolutePath)
            putExtra(MmsStatusReceiver.EXTRA_FALLBACK_FROM, notification.from)
            putExtra(MmsStatusReceiver.EXTRA_FALLBACK_SUBJECT, notification.subject)
        }
        val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        val donePi = PendingIntent.getBroadcast(
            context,
            notification.transactionId.hashCode(),
            doneIntent,
            piFlags
        )

        runCatching {
            getSmsManager().downloadMultimediaMessage(
                context,
                notification.contentLocation,
                contentUri,
                null,
                donePi
            )
        }
    }

    private fun grantCarrierMmsUriPermissions(uri: Uri) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        listOf("com.android.mms.service", "com.android.phone").forEach { pkg ->
            runCatching { context.grantUriPermission(pkg, uri, flags) }
        }
    }

    /**
     * Copies an MMS part into FileProvider cache and opens or shares it via Android Intent.
     */
    suspend fun exportPartToShareUri(part: MmsAttachmentPart): Uri? = withContext(Dispatchers.IO) {
        val srcUri = part.uri ?: return@withContext null
        runCatching {
            val dir = File(context.cacheDir, "mms").apply { mkdirs() }
            val safeName = part.fileName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "attachment_${part.partId}" }
            val outFile = File(dir, "part_${part.partId}_$safeName")
            context.contentResolver.openInputStream(srcUri)?.use { input ->
                FileOutputStream(outFile).use { output -> input.copyTo(output) }
            } ?: return@runCatching null
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
        }.getOrNull()
    }

    /**
     * Saves an MMS photo, video, or file permanently to Android Downloads/EmmaMessages.
     */
    suspend fun saveAttachmentToDownloads(part: MmsAttachmentPart): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val srcUri = part.uri ?: error("Attachment URI unavailable.")
            val bytes = context.contentResolver.openInputStream(srcUri)?.use { it.readBytes() }
                ?: error("Couldn't read attachment bytes.")
            val safeName = part.fileName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "emma_${part.partId}" }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                    put(MediaStore.Downloads.MIME_TYPE, part.contentType)
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/EmmaMessages")
                }
                val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: error("Couldn't create file in Downloads.")
                context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                "Saved $safeName to Downloads/EmmaMessages"
            } else {
                @Suppress("DEPRECATION")
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "EmmaMessages"
                ).apply { mkdirs() }
                val out = File(dir, safeName)
                FileOutputStream(out).use { it.write(bytes) }
                "Saved $safeName to Downloads/EmmaMessages"
            }
        }
    }

    suspend fun markThreadRead(threadId: Long) = withContext(Dispatchers.IO) {
        if (!DefaultRoleHelper.isDefaultSmsApp(context) || threadId <= 0L) return@withContext
        runCatching {
            val cv = ContentValues().apply {
                put(Telephony.Sms.READ, 1)
                put(Telephony.Sms.SEEN, 1)
            }
            context.contentResolver.update(
                Telephony.Sms.CONTENT_URI,
                cv,
                "${Telephony.Sms.THREAD_ID} = ? AND ${Telephony.Sms.READ} = 0",
                arrayOf(threadId.toString())
            )
        }
        runCatching {
            val cv = ContentValues().apply {
                put(Telephony.Mms.READ, 1)
                put(Telephony.Mms.SEEN, 1)
            }
            context.contentResolver.update(
                Telephony.Mms.CONTENT_URI,
                cv,
                "${Telephony.Mms.THREAD_ID} = ? AND ${Telephony.Mms.READ} = 0",
                arrayOf(threadId.toString())
            )
        }
        notifyChanged()
    }

    suspend fun deleteThread(threadId: Long) = withContext(Dispatchers.IO) {
        if (!DefaultRoleHelper.isDefaultSmsApp(context) || threadId <= 0L) return@withContext
        runCatching {
            context.contentResolver.delete(
                Telephony.Sms.CONTENT_URI,
                "${Telephony.Sms.THREAD_ID} = ?",
                arrayOf(threadId.toString())
            )
            context.contentResolver.delete(
                Telephony.Mms.CONTENT_URI,
                "${Telephony.Mms.THREAD_ID} = ?",
                arrayOf(threadId.toString())
            )
        }
        notifyChanged()
    }

    private fun persistMmsRowMulti(
        threadId: Long,
        box: Int,
        from: String?,
        to: List<String>,
        text: String,
        parts: List<MmsMediaPart>,
        subject: String,
        timestampMs: Long = System.currentTimeMillis()
    ) {
        runCatching {
            val mmsValues = ContentValues().apply {
                if (threadId > 0L) put(Telephony.Mms.THREAD_ID, threadId)
                put(Telephony.Mms.DATE, timestampMs / 1000L)
                put(Telephony.Mms.MESSAGE_BOX, box)
                put(Telephony.Mms.READ, if (box == Telephony.Mms.MESSAGE_BOX_SENT) 1 else 0)
                put(Telephony.Mms.SEEN, if (box == Telephony.Mms.MESSAGE_BOX_SENT) 1 else 0)
                put(Telephony.Mms.CONTENT_TYPE, "application/vnd.wap.multipart.mixed")
                put(Telephony.Mms.MMS_VERSION, 18)
                put(Telephony.Mms.MESSAGE_TYPE, if (box == Telephony.Mms.MESSAGE_BOX_SENT) 128 else 132)
                if (subject.isNotBlank()) put(Telephony.Mms.SUBJECT, subject)
            }
            val baseUri = if (box == Telephony.Mms.MESSAGE_BOX_SENT) Telephony.Mms.Sent.CONTENT_URI else Telephony.Mms.Inbox.CONTENT_URI
            val insertedUri = context.contentResolver.insert(baseUri, mmsValues) ?: return
            val mmsId = ContentUris.parseId(insertedUri)

            val partUri = Uri.parse("content://mms/$mmsId/part")
            if (text.isNotBlank()) {
                val textPart = ContentValues().apply {
                    put(Telephony.Mms.Part.MSG_ID, mmsId)
                    put(Telephony.Mms.Part.CONTENT_TYPE, "text/plain")
                    put(Telephony.Mms.Part.CHARSET, 106)
                    put(Telephony.Mms.Part.TEXT, text)
                    put(Telephony.Mms.Part.NAME, "text_0.txt")
                }
                context.contentResolver.insert(partUri, textPart)
            }
            parts.forEachIndexed { idx, media ->
                if (media.data.isNotEmpty()) {
                    val fileName = media.fileName?.takeIf { it.isNotBlank() } ?: "attachment_$idx"
                    val mediaPart = ContentValues().apply {
                        put(Telephony.Mms.Part.MSG_ID, mmsId)
                        put(Telephony.Mms.Part.CONTENT_TYPE, media.contentType)
                        put(Telephony.Mms.Part.NAME, fileName)
                        put(Telephony.Mms.Part.CONTENT_LOCATION, fileName)
                    }
                    val newPartUri = context.contentResolver.insert(partUri, mediaPart)
                    if (newPartUri != null) {
                        context.contentResolver.openOutputStream(newPartUri)?.use { os ->
                            os.write(media.data)
                        }
                    }
                }
            }

            val addrUri = Uri.parse("content://mms/$mmsId/addr")
            if (!from.isNullOrBlank()) {
                val cv = ContentValues().apply {
                    put(Telephony.Mms.Addr.ADDRESS, from)
                    put(Telephony.Mms.Addr.TYPE, 137)
                    put(Telephony.Mms.Addr.CHARSET, 106)
                }
                context.contentResolver.insert(addrUri, cv)
            }
            to.forEach { recipient ->
                val cv = ContentValues().apply {
                    put(Telephony.Mms.Addr.ADDRESS, recipient)
                    put(Telephony.Mms.Addr.TYPE, 151)
                    put(Telephony.Mms.Addr.CHARSET, 106)
                }
                context.contentResolver.insert(addrUri, cv)
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun detectSelfPhoneKeys(): Set<String> {
        val keys = mutableSetOf<String>()
        val hasPhonePerm = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) ==
            PackageManager.PERMISSION_GRANTED
        if (hasPhonePerm) {
            runCatching {
                val tm = context.getSystemService(TelephonyManager::class.java)
                val line1 = tm?.line1Number.orEmpty()
                val k = CallScreeningEngine.normalizePhoneKey(line1)
                if (k.length >= 7) keys.add(k)
            }
            runCatching {
                val sm = context.getSystemService(SubscriptionManager::class.java)
                sm?.activeSubscriptionInfoList?.forEach { info ->
                    val rawNum = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        runCatching { sm.getPhoneNumber(info.subscriptionId) }.getOrNull().orEmpty()
                    } else {
                        info.number.orEmpty()
                    }
                    val k = CallScreeningEngine.normalizePhoneKey(rawNum)
                    if (k.length >= 7) keys.add(k)
                }
            }
        }
        return keys
    }

    private fun loadMmsAddressesByRole(mmsId: Long): Pair<List<String>, List<String>> = runCatching {
        val fromList = mutableListOf<String>()
        val toList = mutableListOf<String>()
        val uri = Uri.parse("content://mms/$mmsId/addr")
        context.contentResolver.query(
            uri,
            arrayOf(Telephony.Mms.Addr.ADDRESS, Telephony.Mms.Addr.TYPE),
            null,
            null,
            null
        )?.use { c ->
            while (c.moveToNext()) {
                val addr = c.getString(0).orEmpty().trim()
                val type = c.getInt(1)
                if (addr.isBlank() || addr.equals("insert-address-token", ignoreCase = true)) continue
                when (type) {
                    137 -> fromList.add(addr) // PduHeaders.FROM
                    151, 130 -> toList.add(addr) // PduHeaders.TO / CC
                }
            }
        }
        fromList.distinct() to toList.distinct()
    }.getOrDefault(emptyList<String>() to emptyList())

    private fun loadMmsSender(mmsId: Long): String? = runCatching {
        val uri = Uri.parse("content://mms/$mmsId/addr")
        context.contentResolver.query(
            uri,
            arrayOf(Telephony.Mms.Addr.ADDRESS),
            "${Telephony.Mms.Addr.TYPE} = 137",
            null,
            null
        )?.use { c ->
            if (c.moveToFirst()) c.getString(0)?.takeIf { it != "insert-address-token" } else null
        }
    }.getOrNull()

    private fun loadMmsParts(mmsId: Long): Pair<String, List<MmsAttachmentPart>> = runCatching {
        val texts = mutableListOf<String>()
        val parts = mutableListOf<MmsAttachmentPart>()
        val uri = Uri.parse("content://mms/part")
        context.contentResolver.query(
            uri,
            arrayOf(
                Telephony.Mms.Part._ID,
                Telephony.Mms.Part.CONTENT_TYPE,
                Telephony.Mms.Part.TEXT,
                Telephony.Mms.Part._DATA,
                Telephony.Mms.Part.NAME,
                Telephony.Mms.Part.CONTENT_LOCATION
            ),
            "${Telephony.Mms.Part.MSG_ID} = ?",
            arrayOf(mmsId.toString()),
            null
        )?.use { c ->
            while (c.moveToNext()) {
                val partId = c.getLong(0)
                val ct = c.getString(1).orEmpty().lowercase()
                val text = c.getString(2).orEmpty()
                val dataPath = c.getString(3)
                val nameCol = c.getString(4).orEmpty()
                val clCol = c.getString(5).orEmpty()
                val partUri = Uri.parse("content://mms/part/$partId")

                when {
                    ct.startsWith("text/plain") -> {
                        if (text.isNotBlank()) {
                            texts.add(text)
                        } else if (!dataPath.isNullOrBlank()) {
                            runCatching {
                                context.contentResolver.openInputStream(partUri)?.bufferedReader()?.use { it.readText() }
                            }.getOrNull()?.takeIf { it.isNotBlank() }?.let { texts.add(it) }
                        }
                    }
                    ct.startsWith("text/html") -> {
                        val rawHtml = text.ifBlank {
                            runCatching {
                                context.contentResolver.openInputStream(partUri)?.bufferedReader()?.use { it.readText() }
                            }.getOrNull().orEmpty()
                        }
                        val stripped = rawHtml.replace(Regex("<[^>]+>"), " ").replace(Regex("\\s+"), " ").trim()
                        if (stripped.isNotBlank()) texts.add(stripped)
                    }
                    ct == "application/smil" || ct.contains("smil") || ct.isBlank() -> {
                        // Presentation XML metadata — skip
                    }
                    else -> {
                        val size = runCatching {
                            context.contentResolver.openAssetFileDescriptor(partUri, "r")?.use { it.length.coerceAtLeast(0L) }
                        }.getOrNull() ?: 0L
                        val ext = ct.substringAfter('/').substringBefore(';').ifBlank { "bin" }
                        val resolvedName = nameCol.ifBlank { clCol }.ifBlank { "file_$partId.$ext" }
                        parts.add(
                            MmsAttachmentPart(
                                partId = partId,
                                uri = partUri,
                                contentType = ct.substringBefore(';'),
                                fileName = resolvedName,
                                sizeBytes = size
                            )
                        )
                    }
                }
            }
        }
        texts.joinToString("\n").trim() to parts
    }.getOrDefault("" to emptyList())

    private fun readRawAttachmentBytes(uri: Uri, maxBytes: Int): ByteArray? = runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            var total = 0
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                total += n
                if (total > maxBytes) return@runCatching null
                out.write(buf, 0, n)
            }
            out.toByteArray()
        }
    }.getOrNull()

    private fun compressImageForMms(uri: Uri, maxBytes: Int = 520_000): ByteArray? = runCatching {
        val original = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
            ?: return@runCatching null
        val maxDim = 1280
        val scale = minOf(1f, maxDim.toFloat() / maxOf(original.width, original.height).coerceAtLeast(1))
        val scaled = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                original,
                (original.width * scale).toInt().coerceAtLeast(1),
                (original.height * scale).toInt().coerceAtLeast(1),
                true
            )
        } else {
            original
        }

        var quality = 82
        var bytes: ByteArray
        do {
            val baos = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, quality, baos)
            bytes = baos.toByteArray()
            quality -= 12
        } while (bytes.size > maxBytes && quality >= 28)

        if (scaled !== original) scaled.recycle()
        original.recycle()
        bytes
    }.getOrNull()

    @Suppress("DEPRECATION")
    private fun getSmsManager(): SmsManager =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(SmsManager::class.java)
        } else {
            SmsManager.getDefault()
        }

    companion object {
        private val SMISHING_PATTERNS = listOf(
            "your package is held", "unpaid toll", "usps", "canada post fee",
            "verify your bank", "account suspended", "click here to claim",
            "bit.ly/", "tinyurl.com/", "irs refund", "cra e-transfer"
        )

        fun isLikelySmishing(text: String): Boolean {
            val lower = text.lowercase()
            val hasLink = lower.contains("http://") || lower.contains("https://") || lower.contains(".xyz") || lower.contains(".top/")
            return hasLink && SMISHING_PATTERNS.any { lower.contains(it) }
        }

        fun filterOutSelfAddresses(addresses: List<String>, selfPhoneKeys: Set<String>): List<String> {
            val deduped = linkedMapOf<String, String>()
            addresses.forEach { raw ->
                val clean = raw.trim()
                if (clean.isBlank()) return@forEach
                val key = CallScreeningEngine.normalizePhoneKey(clean).ifBlank { clean.lowercase() }
                if (!deduped.containsKey(key)) deduped[key] = clean
            }
            if (deduped.size <= 1 || selfPhoneKeys.isEmpty()) return deduped.values.toList()
            val withoutSelf = deduped.entries.filterNot { (key, _) ->
                selfPhoneKeys.any { sk -> CallScreeningEngine.numbersMatch(sk, key) }
            }.map { it.value }
            return withoutSelf.ifEmpty { deduped.values.take(1) }
        }

        fun guessMimeFromName(name: String): String {
            val lower = name.lowercase()
            return when {
                lower.endsWith(".jpg") || lower.endsWith(".jpeg") -> "image/jpeg"
                lower.endsWith(".png") -> "image/png"
                lower.endsWith(".gif") -> "image/gif"
                lower.endsWith(".webp") -> "image/webp"
                lower.endsWith(".mp4") -> "video/mp4"
                lower.endsWith(".mov") -> "video/quicktime"
                lower.endsWith(".pdf") -> "application/pdf"
                lower.endsWith(".vcf") -> "text/x-vcard"
                lower.endsWith(".mp3") -> "audio/mpeg"
                lower.endsWith(".m4a") -> "audio/mp4"
                lower.endsWith(".wav") -> "audio/wav"
                lower.endsWith(".txt") -> "text/plain"
                else -> "application/octet-stream"
            }
        }
    }
}
