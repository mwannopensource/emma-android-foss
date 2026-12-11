package com.wannlabs.emma.messaging

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class MmsPduCodecTest {

    @Test
    fun encodeSendReqAndParseRoundTripSingleAndGroupMms() {
        val fakeJpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3, 4)
        val pdu = MmsPduCodec.encodeSendReq(
            transactionId = "tx12345",
            recipients = listOf("+1 (403) 555-1111", "403-555-2222"),
            text = "Look at this photo from Calgary!",
            imageBytes = fakeJpeg,
            imageMimeType = "image/jpeg",
            subject = "Weekend Trip"
        )

        val parsed = MmsPduCodec.parseRetrieveConf(pdu)
        assertNotNull(parsed)
        parsed!!
        assertEquals(listOf("+14035551111", "4035552222"), parsed.to)
        assertEquals("Weekend Trip", parsed.subject)
        assertEquals("Look at this photo from Calgary!", parsed.textBody)
        assertEquals(1, parsed.mediaParts.size)
        assertEquals("image/jpeg", parsed.mediaParts.first().contentType)
        assertArrayEquals(fakeJpeg, parsed.mediaParts.first().data)
    }

    @Test
    fun parseNotificationIndExtractsLocationFromAndSize() {
        val out = ByteArrayOutputStream().apply {
            // X-Mms-Message-Type: m-notification-ind (0x82)
            write(0x8C); write(0x82)
            // X-Mms-Transaction-Id
            write(0x98); write("ntx99".toByteArray()); write(0x00)
            // X-Mms-MMS-Version: 1.2
            write(0x8D); write(0x92)
            // From: length + 0x80 (address present) + "+14035558888/TYPE=PLMN\0"
            val fromStr = "+14035558888/TYPE=PLMN".toByteArray()
            write(0x89)
            write(1 + fromStr.size + 1)
            write(0x80)
            write(fromStr)
            write(0x00)
            // Message-Size: 2 bytes -> 0x1000 (4096)
            write(0x8E); write(0x02); write(0x10); write(0x00)
            // Content-Location
            write(0x83); write("http://mmsc.carrier.net/mms/abc123".toByteArray()); write(0x00)
        }.toByteArray()

        val notif = MmsPduCodec.parseNotificationInd(out)
        assertNotNull(notif)
        notif!!
        assertEquals("ntx99", notif.transactionId)
        assertEquals("+14035558888", notif.from)
        assertEquals(4096L, notif.messageSize)
        assertEquals("http://mmsc.carrier.net/mms/abc123", notif.contentLocation)
    }

    @Test
    fun uriRecipientExtractionHandlesSingleAndGroupSchemes() {
        assertEquals(listOf("+14035551234"), MmsPduCodec.extractRecipientsFromUri("smsto:+14035551234"))
        assertEquals(listOf("+14035551234"), MmsPduCodec.extractRecipientsFromUri("smsto:%2B14035551234"))
        assertEquals(
            listOf("4035551111", "4035552222"),
            MmsPduCodec.extractRecipientsFromUri("mms:4035551111,4035552222?body=Hello")
        )
        assertTrue(MmsPduCodec.extractRecipientsFromUri(null).isEmpty())
    }

    @Test
    fun smishingDetectorFlagsSuspiciousLinksOnly() {
        assertTrue(SmsMmsRepository.isLikelySmishing("USPS: Your package is held due to address issue https://track-fake.xyz/pay"))
        assertFalse(SmsMmsRepository.isLikelySmishing("Hey, see you at 5pm for dinner!"))
        assertFalse(SmsMmsRepository.isLikelySmishing("Check out https://wannlabs.com when you have a minute"))
    }

    @Test
    fun multiAttachmentMmsPreservesPdfImageAndFileNames() {
        val fakeJpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2, 3)
        val fakePdf = "%PDF-1.7 test doc".toByteArray()
        val pdu = MmsPduCodec.encodeSendReqMulti(
            transactionId = "multi_1",
            recipients = listOf("+14035551234"),
            text = "Here is the receipt and photo",
            attachments = listOf(
                MmsMediaPart("image/jpeg", fakeJpeg, "receipt.jpg"),
                MmsMediaPart("application/pdf", fakePdf, "invoice.pdf")
            )
        )

        val parsed = MmsPduCodec.parseRetrieveConf(pdu)
        assertNotNull(parsed)
        parsed!!
        assertEquals("Here is the receipt and photo", parsed.textBody)
        assertEquals(2, parsed.mediaParts.size)
        assertEquals("receipt.jpg", parsed.mediaParts[0].fileName)
        assertEquals("application/pdf", parsed.mediaParts[1].contentType)
        assertEquals("invoice.pdf", parsed.mediaParts[1].fileName)
        assertArrayEquals(fakePdf, parsed.mediaParts[1].data)
    }

    @Test
    fun selfAddressFilterPreventsFakeTwoPersonGroupConversations() {
        val selfKeys = setOf("4035559999")
        val oneOnOne = SmsMmsRepository.filterOutSelfAddresses(
            listOf("+1 (403) 555-1234", "+14035559999", "403-555-1234"),
            selfKeys
        )
        assertEquals(1, oneOnOne.size)
        assertEquals("+1 (403) 555-1234", oneOnOne.first())

        val realGroup = SmsMmsRepository.filterOutSelfAddresses(
            listOf("+14035551111", "+14035552222", "+14035559999"),
            selfKeys
        )
        assertEquals(2, realGroup.size)

        val noteToSelf = SmsMmsRepository.filterOutSelfAddresses(
            listOf("+14035559999"),
            selfKeys
        )
        assertEquals(1, noteToSelf.size)
    }
}
