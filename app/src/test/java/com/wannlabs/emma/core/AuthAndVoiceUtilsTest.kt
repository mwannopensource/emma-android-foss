package com.wannlabs.emma.core

import com.wannlabs.emma.actions.PhoneActionExecutor
import com.wannlabs.emma.api.EmmaVoiceClient
import com.wannlabs.emma.auth.AuthRepository
import com.wannlabs.emma.voice.VoiceController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class AuthAndVoiceUtilsTest {

    @Test
    fun decodeJwtExpiryMs_extractsExpirationCorrectly() {
        val header = Base64.getUrlEncoder().withoutPadding().encodeToString("""{"alg":"HS256"}""".toByteArray())
        val payload = Base64.getUrlEncoder().withoutPadding()
            .encodeToString("""{"sub":"user-123","exp":1900000000,"aal":"aal2"}""".toByteArray())
        val token = "$header.$payload.signature"

        assertEquals(1_900_000_000_000L, AuthRepository.decodeJwtExpiryMs(token))
        assertEquals("aal2", AuthRepository.decodeJwtClaim(token, "aal"))
        assertEquals(0L, AuthRepository.decodeJwtExpiryMs("not-a-jwt"))
    }

    @Test
    fun stripMarkdownForSpeech_cleansLinksAndCode() {
        val md = "Here is **your deck**: [Open Slides](https://drive.wannlabs.com/123)\n```kotlin\nval x = 1\n```"
        val spoken = EmmaVoiceClient.stripMarkdownForSpeech(md)
        assertTrue(spoken.contains("Here is your deck: Open Slides"))
        assertTrue(spoken.contains("code block"))
    }

    @Test
    fun wrapPcmAsWav_createsValidRiffWaveHeader() {
        val pcm = ByteArray(100) { 0x12 }
        val wav = VoiceController.wrapPcmAsWav(pcm, sampleRate = 16000, channels = 1, bitsPerSample = 16)
        assertEquals(144, wav.size)
        assertEquals("RIFF", String(wav, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(wav, 8, 4, Charsets.US_ASCII))
        assertEquals("data", String(wav, 36, 4, Charsets.US_ASCII))
    }

    @Test
    fun normalizeUrl_handlesBareDomainAndBlankInput() {
        assertEquals("https://wannlabs.com", PhoneActionExecutor.normalizeUrl("wannlabs.com"))
        assertEquals("https://build.wannlabs.com", PhoneActionExecutor.normalizeUrl("https://build.wannlabs.com"))
        assertNull(PhoneActionExecutor.normalizeUrl("   "))
    }
}
