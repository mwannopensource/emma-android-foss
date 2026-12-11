package com.wannlabs.emma.dialer

import com.wannlabs.emma.core.CallScreeningMode
import com.wannlabs.emma.core.CallScreeningVerdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CallScreeningEngineTest {

    @Test
    fun phoneNumberNormalizationHandlesFormattingAndCountryCode() {
        assertEquals("4035551234", CallScreeningEngine.normalizePhoneKey("+1 (403) 555-1234"))
        assertEquals("4035551234", CallScreeningEngine.normalizePhoneKey("403-555-1234"))
        assertTrue(CallScreeningEngine.numbersMatch("+1 403 555 1234", "(403) 555-1234"))
        assertFalse(CallScreeningEngine.numbersMatch("4035551234", "4035559999"))
        assertFalse(CallScreeningEngine.numbersMatch("", "4035551234"))
    }

    @Test
    fun blockedNumbersAreAlwaysRejected() {
        val decision = CallScreeningEngine.evaluateIncomingCall(
            rawNumber = "+1 (403) 555-0199",
            isKnownContact = true,
            stirVerification = "passed",
            mode = CallScreeningMode.OFF,
            blockedNumbers = listOf("403-555-0199"),
            vipNumbers = emptyList()
        )
        assertEquals(ScreeningAction.BLOCK_REJECT, decision.action)
        assertEquals(CallScreeningVerdict.BLOCKED, decision.verdict)
        assertEquals(100, decision.riskScore)
    }

    @Test
    fun vipNumbersAlwaysBypassScreening() {
        val decision = CallScreeningEngine.evaluateIncomingCall(
            rawNumber = "+14035550101",
            isKnownContact = false,
            stirVerification = "unverified",
            mode = CallScreeningMode.AUTO_SCREEN_ALL,
            blockedNumbers = emptyList(),
            vipNumbers = listOf("4035550101")
        )
        assertEquals(ScreeningAction.ALLOW, decision.action)
        assertFalse(decision.shouldAutoAnswerScreen)
        assertEquals(0, decision.riskScore)
    }

    @Test
    fun spoofedStirFailedUnknownCallerIsBlockedInSpamOnlyMode() {
        val decision = CallScreeningEngine.evaluateIncomingCall(
            rawNumber = "8885550123",
            isKnownContact = false,
            stirVerification = "failed",
            mode = CallScreeningMode.SPAM_ONLY,
            blockedNumbers = emptyList(),
            vipNumbers = emptyList()
        )
        assertEquals(ScreeningAction.BLOCK_REJECT, decision.action)
        assertEquals(CallScreeningVerdict.LIKELY_SPAM, decision.verdict)
        assertTrue(decision.riskScore >= 75)
    }

    @Test
    fun unknownCallerTriggersAutoScreeningInAutoScreenUnknownMode() {
        val unknownDecision = CallScreeningEngine.evaluateIncomingCall(
            rawNumber = "+14035557777",
            isKnownContact = false,
            stirVerification = "passed",
            mode = CallScreeningMode.AUTO_SCREEN_UNKNOWN,
            blockedNumbers = emptyList(),
            vipNumbers = emptyList()
        )
        assertEquals(ScreeningAction.SILENCE_AND_AUTO_SCREEN, unknownDecision.action)
        assertTrue(unknownDecision.shouldAutoAnswerScreen)

        val contactDecision = CallScreeningEngine.evaluateIncomingCall(
            rawNumber = "+14035557777",
            isKnownContact = true,
            stirVerification = "passed",
            mode = CallScreeningMode.AUTO_SCREEN_UNKNOWN,
            blockedNumbers = emptyList(),
            vipNumbers = emptyList()
        )
        assertEquals(ScreeningAction.ALLOW_WITH_SCREEN_BUTTON, contactDecision.action)
        assertFalse(contactDecision.shouldAutoAnswerScreen)
    }

    @Test
    fun localSpeechClassifierIdentifiesSpamDeliverySalesAndUrgent() {
        val spam = CallScreeningEngine.classifyCallerSpeechLocal(
            "Hello we are calling about your car's extended warranty final notice press 1"
        )
        assertEquals(CallScreeningVerdict.LIKELY_SPAM, spam.verdict)
        assertTrue(spam.riskScore >= 85)

        val delivery = CallScreeningEngine.classifyCallerSpeechLocal(
            "Hi I have an Amazon delivery package at the front door buzzer"
        )
        assertEquals(CallScreeningVerdict.DELIVERY_OR_APPOINTMENT, delivery.verdict)
        assertTrue(delivery.riskScore <= 20)

        val urgent = CallScreeningEngine.classifyCallerSpeechLocal(
            "Please pick up this is an urgent emergency at the hospital"
        )
        assertEquals(CallScreeningVerdict.URGENT, urgent.verdict)

        val sales = CallScreeningEngine.classifyCallerSpeechLocal(
            "We are calling with a special offer to lower your rate on business funding"
        )
        assertEquals(CallScreeningVerdict.SALES_OR_TELEMARKETER, sales.verdict)
    }

    @Test
    fun cloudScreeningJsonResponseParsesCleanlyAndFallsBackSafely() {
        val raw = """
            ```json
            {"verdict":"DELIVERY_OR_APPOINTMENT","riskScore":8,"summary":"Dentist confirming 2pm appointment","suggestedReplies":["Tell them I'll be there","Reschedule"]}
            ```
        """.trimIndent()
        val parsed = CallScreeningEngine.parseCloudScreeningResponse(raw, "dentist")
        assertEquals(CallScreeningVerdict.DELIVERY_OR_APPOINTMENT, parsed.verdict)
        assertEquals(8, parsed.riskScore)
        assertEquals("Dentist confirming 2pm appointment", parsed.summary)
        assertEquals(2, parsed.suggestedReplies.size)

        val fallback = CallScreeningEngine.parseCloudScreeningResponse("not json", "calling about your extended warranty")
        assertEquals(CallScreeningVerdict.LIKELY_SPAM, fallback.verdict)
    }

    @Test
    fun t9DialerMatchesContactsByNameOrDigits() {
        assertEquals("6262", DialerRepository.toT9Digits("Mama"))
        val contacts = listOf(
            DialerContact("1", "Alex Rivera", "+14035551111", true),
            DialerContact("2", "Dr. Patel", "+14035552222", false)
        )
        val byLetters = DialerRepository.matchT9Contacts("2539", contacts) // ALEX -> 2539
        assertEquals(1, byLetters.size)
        assertEquals("Alex Rivera", byLetters.first().displayName)

        val byDigits = DialerRepository.matchT9Contacts("2222", contacts)
        assertEquals(1, byDigits.size)
        assertEquals("Dr. Patel", byDigits.first().displayName)
    }
}
