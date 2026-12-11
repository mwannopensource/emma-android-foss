package com.wannlabs.emma.security

import com.wannlabs.emma.settings.WannamiaSystemManagers
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.crypto.KeyGenerator

class WannamiaSecurityAndManagersTest {

    @Test
    fun storageVaultAes256GcmRoundTripAndTamperDetection() {
        val kg = KeyGenerator.getInstance("AES").apply { init(256) }
        val key = kg.generateKey()
        val plaintext = "Wannamia Hardware Vault Secret · 2026".toByteArray(Charsets.UTF_8)

        val enc1 = WannamiaStorageEncryption.encryptWithKey(key, plaintext)
        val enc2 = WannamiaStorageEncryption.encryptWithKey(key, plaintext)
        assertFalse("Each encryption must use a fresh random 96-bit IV", enc1.contentEquals(enc2))

        val dec = WannamiaStorageEncryption.decryptWithKey(key, enc1)
        assertArrayEquals(plaintext, dec)

        // Flip a ciphertext byte -> GCM auth tag must reject
        val tampered = enc1.copyOf()
        tampered[tampered.lastIndex] = (tampered[tampered.lastIndex].toInt() xor 0xFF).toByte()
        var threw = false
        try {
            WannamiaStorageEncryption.decryptWithKey(key, tampered)
        } catch (_: Exception) {
            threw = true
        }
        assertTrue("Tampered AES-GCM payload must throw AEAD failure", threw)
    }

    @Test
    fun phoneTransferPbkdf2Aes256GcmRoundTripAndWrongPinRejection() {
        val payload = """{"schema":"wannamia-transfer-v1","wannlabsEmail":"user@wannlabs.com"}"""
            .toByteArray(Charsets.UTF_8)
        val pin = "482917"

        val bundle = WannamiaPhoneTransfer.encryptTransferPayload(payload, pin)
        val restored = WannamiaPhoneTransfer.decryptTransferPayload(bundle, pin)
        assertArrayEquals(payload, restored)

        var wrongPinFailed = false
        try {
            WannamiaPhoneTransfer.decryptTransferPayload(bundle, "000000")
        } catch (_: Exception) {
            wrongPinFailed = true
        }
        assertTrue("Wrong Pairing PIN must fail AEAD authentication", wrongPinFailed)
    }

    @Test
    fun gsmaLpaEsimActivationCodeParser() {
        val valid = WannamiaSystemManagers.parseLpaActivationCode("LPA:1\$smdp.wannlabs.carrier.net\$MATCH-8821-XYZ\$1.2.3.4\$1")
        assertNotNull(valid)
        assertEquals("smdp.wannlabs.carrier.net", valid!!.smdpAddress)
        assertEquals("MATCH-8821-XYZ", valid.matchingId)
        assertEquals("1.2.3.4", valid.oid)
        assertTrue(valid.confirmationRequired)

        val minimal = WannamiaSystemManagers.parseLpaActivationCode("LPA:1\$rsp.truphone.com\$ABCD1234")
        assertNotNull(minimal)
        assertFalse(minimal!!.confirmationRequired)

        assertNull(WannamiaSystemManagers.parseLpaActivationCode("not-an-esim-code"))
        assertNull(WannamiaSystemManagers.parseLpaActivationCode("LPA:1\$invalidhost\$ABC"))
    }
}
