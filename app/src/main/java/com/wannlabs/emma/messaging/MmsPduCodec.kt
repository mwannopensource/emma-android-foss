package com.wannlabs.emma.messaging

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets

data class MmsNotificationInd(
    val transactionId: String,
    val contentLocation: String,
    val from: String,
    val subject: String,
    val messageSize: Long
)

data class MmsMediaPart(
    val contentType: String,
    val data: ByteArray,
    val fileName: String? = null
)

data class ParsedMmsMessage(
    val from: String,
    val to: List<String>,
    val subject: String,
    val textBody: String,
    val mediaParts: List<MmsMediaPart>,
    val timestampMs: Long = System.currentTimeMillis()
)

/**
 * Pure Kotlin OMA/WAP MMS binary PDU encoder & decoder (WSP / MMS 1.2 specification).
 * - Encodes M-Send.req PDUs for single-recipient photo MMS and multi-recipient Group MMS.
 * - Parses incoming M-Notification.ind WAP Push PDUs and downloaded M-Retrieve.conf PDUs.
 */
object MmsPduCodec {

    // Well-known MMS header field tokens (with high bit 0x80 set per OMA-TS-MMS_ENC)
    private const val HDR_BCC = 0x81
    private const val HDR_CC = 0x82
    private const val HDR_CONTENT_LOCATION = 0x83
    private const val HDR_CONTENT_TYPE = 0x84
    private const val HDR_DATE = 0x85
    private const val HDR_DELIVERY_REPORT = 0x86
    private const val HDR_EXPIRY = 0x88
    private const val HDR_FROM = 0x89
    private const val HDR_MESSAGE_CLASS = 0x8A
    private const val HDR_MESSAGE_ID = 0x8B
    private const val HDR_MESSAGE_TYPE = 0x8C
    private const val HDR_MMS_VERSION = 0x8D
    private const val HDR_MESSAGE_SIZE = 0x8E
    private const val HDR_PRIORITY = 0x8F
    private const val HDR_READ_REPORT = 0x90
    private const val HDR_SUBJECT = 0x96
    private const val HDR_TO = 0x97
    private const val HDR_TRANSACTION_ID = 0x98

    private const val MSG_TYPE_SEND_REQ = 0x80
    private const val MSG_TYPE_NOTIFICATION_IND = 0x82
    private const val MSG_TYPE_RETRIEVE_CONF = 0x84

    // Well-known WAP content types (short-int = value | 0x80)
    private const val CT_TEXT_PLAIN = 0x03 // text/plain
    private const val CT_IMAGE_GIF = 0x1D // image/gif
    private const val CT_IMAGE_JPEG = 0x1E // image/jpeg
    private const val CT_IMAGE_PNG = 0x20 // image/png
    private const val CT_MULTIPART_MIXED = 0x23 // application/vnd.wap.multipart.mixed
    private const val CT_MULTIPART_RELATED = 0x33 // application/vnd.wap.multipart.related

    private val WELL_KNOWN_CONTENT_TYPES = mapOf(
        0x00 to "*/*",
        0x01 to "text/*",
        0x02 to "text/html",
        0x03 to "text/plain",
        0x07 to "text/x-vCard",
        0x1C to "image/*",
        0x1D to "image/gif",
        0x1E to "image/jpeg",
        0x1F to "image/tiff",
        0x20 to "image/png",
        0x23 to "application/vnd.wap.multipart.mixed",
        0x33 to "application/vnd.wap.multipart.related",
        0x3E to "application/smil"
    )

    /**
     * Encodes an OMA MMS M-Send.req binary PDU containing optional UTF-8 text and 0..N media/file parts
     * (images, videos, audio, PDFs, vCards, documents).
     */
    fun encodeSendReqMulti(
        transactionId: String,
        recipients: List<String>,
        text: String? = null,
        attachments: List<MmsMediaPart> = emptyList(),
        subject: String? = null
    ): ByteArray {
        val cleanRecipients = recipients.mapNotNull { normalizePlmnAddress(it) }.distinct()
        require(cleanRecipients.isNotEmpty()) { "At least one recipient is required for MMS." }

        val out = ByteArrayOutputStream()

        // X-Mms-Message-Type: m-send-req
        out.write(HDR_MESSAGE_TYPE)
        out.write(MSG_TYPE_SEND_REQ)

        // X-Mms-Transaction-Id
        out.write(HDR_TRANSACTION_ID)
        writeTextString(out, transactionId.ifBlank { "emma${System.currentTimeMillis()}" })

        // X-Mms-MMS-Version: 1.2 (0x92 = 0x80 | 0x12)
        out.write(HDR_MMS_VERSION)
        out.write(0x92)

        // From: Insert-address-token (length = 1, value = 0x81) so carrier fills device MSISDN
        out.write(HDR_FROM)
        out.write(0x01)
        out.write(0x81)

        // To: one header per recipient (enables Group MMS automatically)
        cleanRecipients.forEach { plmn ->
            out.write(HDR_TO)
            writeTextString(out, plmn)
        }

        // Optional Subject
        if (!subject.isNullOrBlank()) {
            out.write(HDR_SUBJECT)
            writeEncodedUtf8String(out, subject.trim())
        }

        // X-Mms-Message-Class: Personal (0x80)
        out.write(HDR_MESSAGE_CLASS)
        out.write(0x80)

        // Content-Type: application/vnd.wap.multipart.mixed (must be LAST header before body!)
        out.write(HDR_CONTENT_TYPE)
        out.write(CT_MULTIPART_MIXED or 0x80)

        // Multipart body
        val parts = mutableListOf<ByteArray>()
        if (!text.isNullOrBlank()) {
            parts.add(encodeTextPart(text))
        }
        attachments.forEachIndexed { idx, att ->
            if (att.data.isNotEmpty()) {
                parts.add(encodeMediaPart(att.data, att.contentType, att.fileName, idx))
            }
        }
        require(parts.isNotEmpty()) { "MMS must contain text or an attachment." }

        writeUintVar(out, parts.size)
        parts.forEach { out.write(it) }
        return out.toByteArray()
    }

    /**
     * Convenience wrapper for single image/text MMS encoding.
     */
    fun encodeSendReq(
        transactionId: String,
        recipients: List<String>,
        text: String? = null,
        imageBytes: ByteArray? = null,
        imageMimeType: String = "image/jpeg",
        subject: String? = null
    ): ByteArray {
        val list = if (imageBytes != null && imageBytes.isNotEmpty()) {
            listOf(MmsMediaPart(contentType = imageMimeType, data = imageBytes, fileName = "image_0.jpg"))
        } else {
            emptyList()
        }
        return encodeSendReqMulti(
            transactionId = transactionId,
            recipients = recipients,
            text = text,
            attachments = list,
            subject = subject
        )
    }

    /**
     * Parses an incoming carrier WAP Push M-Notification.ind PDU.
     */
    fun parseNotificationInd(pdu: ByteArray): MmsNotificationInd? {
        if (pdu.size < 6) return null
        val reader = PduReader(pdu)
        var msgType = -1
        var txId = ""
        var contentLocation = ""
        var from = ""
        var subject = ""
        var msgSize = 0L

        while (reader.hasRemaining()) {
            val field = reader.readUnsignedByte()
            when (field) {
                HDR_MESSAGE_TYPE -> msgType = reader.readUnsignedByte()
                HDR_TRANSACTION_ID -> txId = reader.readTextString()
                HDR_MMS_VERSION -> reader.readUnsignedByte()
                HDR_CONTENT_LOCATION -> contentLocation = reader.readTextString()
                HDR_FROM -> from = stripPlmnSuffix(reader.readFromHeader())
                HDR_SUBJECT -> subject = reader.readEncodedString()
                HDR_MESSAGE_CLASS -> reader.skipShortOrTextValue()
                HDR_MESSAGE_SIZE -> msgSize = reader.readLongInteger()
                HDR_EXPIRY -> reader.skipValueLengthField()
                HDR_PRIORITY, HDR_DELIVERY_REPORT, HDR_READ_REPORT -> reader.readUnsignedByte()
                HDR_DATE -> reader.readLongInteger()
                else -> {
                    if (field >= 0x80) {
                        reader.skipUnknownHeaderValue()
                    } else {
                        break
                    }
                }
            }
        }

        if (msgType != MSG_TYPE_NOTIFICATION_IND || contentLocation.isBlank()) return null
        return MmsNotificationInd(
            transactionId = txId.ifBlank { "mms_${System.currentTimeMillis()}" },
            contentLocation = contentLocation.trim(),
            from = from,
            subject = subject,
            messageSize = msgSize
        )
    }

    /**
     * Parses a downloaded carrier M-Retrieve.conf PDU into sender, recipients, text, and media parts.
     */
    fun parseRetrieveConf(pdu: ByteArray): ParsedMmsMessage? {
        if (pdu.size < 6) return null
        val reader = PduReader(pdu)
        var from = ""
        val recipients = mutableListOf<String>()
        var subject = ""
        var dateSec = 0L
        var topContentType = ""

        while (reader.hasRemaining()) {
            val field = reader.readUnsignedByte()
            when (field) {
                HDR_MESSAGE_TYPE -> {
                    val mt = reader.readUnsignedByte()
                    if (mt != MSG_TYPE_RETRIEVE_CONF && mt != MSG_TYPE_SEND_REQ) return null
                }
                HDR_TRANSACTION_ID, HDR_MESSAGE_ID, HDR_CONTENT_LOCATION -> reader.readTextString()
                HDR_MMS_VERSION, HDR_PRIORITY, HDR_DELIVERY_REPORT, HDR_READ_REPORT -> reader.readUnsignedByte()
                HDR_DATE -> dateSec = reader.readLongInteger()
                HDR_FROM -> from = stripPlmnSuffix(reader.readFromHeader())
                HDR_TO, HDR_CC, HDR_BCC -> {
                    val addr = stripPlmnSuffix(reader.readEncodedString())
                    if (addr.isNotBlank()) recipients.add(addr)
                }
                HDR_SUBJECT -> subject = reader.readEncodedString()
                HDR_MESSAGE_CLASS -> reader.skipShortOrTextValue()
                HDR_EXPIRY -> reader.skipValueLengthField()
                HDR_CONTENT_TYPE -> {
                    topContentType = reader.readContentType()
                    break // Content-Type is the final header before multipart body!
                }
                else -> {
                    if (field >= 0x80) {
                        reader.skipUnknownHeaderValue()
                    } else {
                        break
                    }
                }
            }
        }

        val textParts = mutableListOf<String>()
        val mediaParts = mutableListOf<MmsMediaPart>()

        if (topContentType.contains("multipart", ignoreCase = true) && reader.hasRemaining()) {
            val count = reader.readUintVar().coerceIn(0, 64)
            repeat(count) {
                if (!reader.hasRemaining()) return@repeat
                val headersLen = reader.readUintVar()
                val dataLen = reader.readUintVar()
                val headersEnd = (reader.pos + headersLen).coerceAtMost(pdu.size)
                val partContentType = if (reader.pos < headersEnd) {
                    reader.readContentType(headersEnd)
                } else {
                    "application/octet-stream"
                }
                val partFileName = reader.readPartContentLocation(headersEnd)
                reader.pos = headersEnd

                val safeDataLen = dataLen.coerceIn(0, (pdu.size - reader.pos).coerceAtLeast(0))
                val data = reader.readBytes(safeDataLen)
                val cleanCt = partContentType.substringBefore(';').trim()
                when {
                    cleanCt.startsWith("text/plain", ignoreCase = true) -> {
                        val txt = String(data, StandardCharsets.UTF_8).trim()
                        if (txt.isNotBlank()) textParts.add(txt)
                    }
                    cleanCt.equals("application/smil", ignoreCase = true) -> {
                        // Skip SMIL presentation metadata
                    }
                    else -> {
                        val ext = cleanCt.substringAfter('/').ifBlank { "bin" }
                        mediaParts.add(
                            MmsMediaPart(
                                contentType = cleanCt.ifBlank { "application/octet-stream" },
                                data = data,
                                fileName = partFileName?.takeIf { it.isNotBlank() }
                                    ?: "mms_${System.currentTimeMillis()}_${mediaParts.size}.$ext"
                            )
                        )
                    }
                }
            }
        } else if (topContentType.startsWith("text/plain", ignoreCase = true) && reader.hasRemaining()) {
            val txt = String(reader.readBytes(pdu.size - reader.pos), StandardCharsets.UTF_8).trim()
            if (txt.isNotBlank()) textParts.add(txt)
        }

        return ParsedMmsMessage(
            from = from,
            to = recipients.distinct(),
            subject = subject,
            textBody = textParts.joinToString("\n"),
            mediaParts = mediaParts,
            timestampMs = if (dateSec > 0L) dateSec * 1000L else System.currentTimeMillis()
        )
    }

    fun normalizePlmnAddress(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return null
        if (trimmed.endsWith("/TYPE=PLMN", ignoreCase = true)) return trimmed
        val clean = buildString {
            trimmed.forEachIndexed { idx, ch ->
                if (ch.isDigit() || (idx == 0 && ch == '+')) append(ch)
            }
        }
        if (clean.count { it.isDigit() } < 3) return null
        return "$clean/TYPE=PLMN"
    }

    fun stripPlmnSuffix(raw: String): String {
        val idx = raw.indexOf("/TYPE=", ignoreCase = true)
        return (if (idx >= 0) raw.substring(0, idx) else raw).trim()
    }

    fun extractRecipientsFromUri(uriStr: String?): List<String> {
        if (uriStr.isNullOrBlank()) return emptyList()
        val afterScheme = uriStr.substringAfter(':', uriStr)
            .substringBefore('?')
            .trim()
        if (afterScheme.isBlank()) return emptyList()
        return afterScheme
            .split(',', ';')
            .map { part ->
                // Preserve literal '+' phone prefixes while still decoding '%2B' / '%20' sequences
                java.net.URLDecoder.decode(part.trim().replace("+", "%2B"), "UTF-8").trim()
            }
            .filter { it.isNotBlank() }
            .distinct()
    }

    private fun encodeTextPart(text: String): ByteArray {
        val data = text.toByteArray(StandardCharsets.UTF_8)
        val headers = ByteArrayOutputStream().apply {
            // Content-type general form: Value-length (3), Short-int text/plain (0x83), Charset param (0x81), UTF-8 (0xEA = 0x6A | 0x80)
            write(0x03)
            write(CT_TEXT_PLAIN or 0x80)
            write(0x81) // Well-known parameter: Charset
            write(0xEA) // MIBenum UTF-8 (106 = 0x6A -> short-int 0xEA)
            // Content-Location header (0x8E)
            write(0x8E)
            writeTextString(this, "text_0.txt")
        }.toByteArray()

        return ByteArrayOutputStream().apply {
            writeUintVar(this, headers.size)
            writeUintVar(this, data.size)
            write(headers)
            write(data)
        }.toByteArray()
    }

    private fun encodeMediaPart(
        bytes: ByteArray,
        mimeType: String,
        fileName: String? = null,
        index: Int = 0
    ): ByteArray {
        val lower = mimeType.substringBefore(';').trim().lowercase()
        val ext = when {
            lower.contains("jpeg") || lower.contains("jpg") -> "jpg"
            lower.contains("png") -> "png"
            lower.contains("gif") -> "gif"
            lower.contains("webp") -> "webp"
            lower.contains("pdf") -> "pdf"
            lower.contains("mp4") -> "mp4"
            lower.contains("vcard") -> "vcf"
            lower.contains("audio") -> "m4a"
            else -> lower.substringAfter('/').take(6).ifBlank { "bin" }
        }
        val safeName = fileName?.trim()?.takeIf { it.isNotBlank() }?.take(80) ?: "attachment_$index.$ext"
        val headers = ByteArrayOutputStream().apply {
            when {
                lower.contains("jpeg") || lower.contains("jpg") -> write(CT_IMAGE_JPEG or 0x80)
                lower.contains("png") -> write(CT_IMAGE_PNG or 0x80)
                lower.contains("gif") -> write(CT_IMAGE_GIF or 0x80)
                else -> writeTextString(this, lower.ifBlank { "application/octet-stream" })
            }
            // Content-Location (0x8E)
            write(0x8E)
            writeTextString(this, safeName)
        }.toByteArray()

        return ByteArrayOutputStream().apply {
            writeUintVar(this, headers.size)
            writeUintVar(this, bytes.size)
            write(headers)
            write(bytes)
        }.toByteArray()
    }

    private fun writeTextString(out: ByteArrayOutputStream, text: String) {
        val bytes = text.toByteArray(StandardCharsets.UTF_8)
        if (bytes.isNotEmpty() && (bytes[0].toInt() and 0xFF) >= 0x80) {
            out.write(0x7F) // Quote prefix per WSP
        }
        out.write(bytes)
        out.write(0x00)
    }

    private fun writeEncodedUtf8String(out: ByteArrayOutputStream, text: String) {
        val bytes = text.toByteArray(StandardCharsets.UTF_8)
        val innerLen = 1 + bytes.size + 1 // charset byte + text + NUL
        writeValueLength(out, innerLen)
        out.write(0xEA) // UTF-8 short-int
        out.write(bytes)
        out.write(0x00)
    }

    private fun writeValueLength(out: ByteArrayOutputStream, length: Int) {
        if (length < 31) {
            out.write(length)
        } else {
            out.write(31)
            writeUintVar(out, length)
        }
    }

    fun writeUintVar(out: ByteArrayOutputStream, value: Int) {
        var v = value
        val chunks = IntArray(5)
        var count = 0
        do {
            chunks[count++] = v and 0x7F
            v = v ushr 7
        } while (v != 0 && count < 5)
        for (i in count - 1 downTo 0) {
            val b = if (i > 0) chunks[i] or 0x80 else chunks[i]
            out.write(b)
        }
    }

    private class PduReader(private val buf: ByteArray) {
        var pos: Int = 0

        fun hasRemaining(): Boolean = pos < buf.size

        fun peek(): Int = if (pos < buf.size) buf[pos].toInt() and 0xFF else -1

        fun readUnsignedByte(): Int = if (pos < buf.size) buf[pos++].toInt() and 0xFF else 0

        fun readBytes(len: Int): ByteArray {
            val end = (pos + len).coerceAtMost(buf.size)
            val slice = buf.copyOfRange(pos, end)
            pos = end
            return slice
        }

        fun readUintVar(): Int {
            var result = 0
            var count = 0
            while (hasRemaining() && count < 5) {
                val b = readUnsignedByte()
                result = (result shl 7) or (b and 0x7F)
                count++
                if ((b and 0x80) == 0) break
            }
            return result
        }

        fun readValueLength(): Int {
            val b = readUnsignedByte()
            return if (b < 31) b else if (b == 31) readUintVar() else 0
        }

        fun readLongInteger(): Long {
            val len = readUnsignedByte().coerceIn(0, 8)
            var v = 0L
            repeat(len) {
                v = (v shl 8) or readUnsignedByte().toLong()
            }
            return v
        }

        fun readTextString(limit: Int = buf.size): String {
            if (pos >= limit) return ""
            if ((buf[pos].toInt() and 0xFF) == 0x7F) pos++
            val start = pos
            while (pos < limit && buf[pos].toInt() != 0) pos++
            val str = String(buf, start, (pos - start).coerceAtLeast(0), StandardCharsets.UTF_8)
            if (pos < limit && buf[pos].toInt() == 0) pos++
            return str
        }

        fun readEncodedString(): String {
            val first = peek()
            if (first < 0) return ""
            return if (first in 0..31) {
                val len = readValueLength()
                val end = (pos + len).coerceAtMost(buf.size)
                if (pos < end) {
                    val charsetByte = peek()
                    if (charsetByte >= 0x80) readUnsignedByte() else if (charsetByte < 32) readLongInteger()
                }
                val str = readTextString(end)
                pos = end
                str
            } else {
                readTextString()
            }
        }

        fun readFromHeader(): String {
            val len = readValueLength()
            val end = (pos + len).coerceAtMost(buf.size)
            if (pos >= end) return ""
            val token = readUnsignedByte()
            val result = if (token == 0x80) { // Address-present-token
                readEncodedString()
            } else {
                ""
            }
            pos = end
            return result
        }

        fun readContentType(limit: Int = buf.size): String {
            if (pos >= limit) return "application/octet-stream"
            val first = peek()
            return when {
                first >= 0x80 -> {
                    val shortInt = readUnsignedByte() and 0x7F
                    WELL_KNOWN_CONTENT_TYPES[shortInt] ?: "application/octet-stream"
                }
                first in 0..31 -> {
                    val len = readValueLength()
                    val end = (pos + len).coerceAtMost(limit)
                    val innerFirst = peek()
                    val ct = if (innerFirst >= 0x80) {
                        val shortInt = readUnsignedByte() and 0x7F
                        WELL_KNOWN_CONTENT_TYPES[shortInt] ?: "application/octet-stream"
                    } else {
                        readTextString(end)
                    }
                    pos = end
                    ct
                }
                else -> readTextString(limit)
            }
        }

        fun readPartContentLocation(limit: Int): String? {
            while (pos < limit) {
                val hdr = readUnsignedByte()
                when (hdr) {
                    0x8E -> return readTextString(limit) // Content-Location
                    0xC0 -> readTextString(limit) // Content-ID
                    else -> {
                        if (hdr >= 0x80) skipUnknownHeaderValue() else break
                    }
                }
            }
            return null
        }

        fun skipShortOrTextValue() {
            val first = peek()
            if (first >= 0x80) readUnsignedByte() else readTextString()
        }

        fun skipValueLengthField() {
            val len = readValueLength()
            pos = (pos + len).coerceAtMost(buf.size)
        }

        fun skipUnknownHeaderValue() {
            val first = peek()
            when {
                first < 0 -> return
                first >= 0x80 -> readUnsignedByte()
                first in 0..31 -> skipValueLengthField()
                else -> readTextString()
            }
        }
    }
}
