package com.wannlabs.emma.background

import com.wannlabs.emma.actions.ActionProtocol
import com.wannlabs.emma.comms.PhoneCommsReader
import com.wannlabs.emma.core.CallLogRecord
import com.wannlabs.emma.core.SmsMessageRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class BackgroundAndCommsTest {

    @Test
    fun computeNextRunMs_handlesDelayAndFutureDailyTime() {
        val now = ZonedDateTime.of(2026, 11, 27, 9, 0, 0, 0, ZoneId.of("America/Edmonton"))
        val in30 = BackgroundTaskManager.computeNextRunMs(delayMinutes = 30, timeHHMM = null, repeatIntervalMinutes = 0, now = now)
        assertEquals(now.plusMinutes(30).toInstant().toEpochMilli(), in30)

        // 08:00 when it's already 09:00 rolls forward to tomorrow 08:00
        val tomorrow8am = BackgroundTaskManager.computeNextRunMs(delayMinutes = null, timeHHMM = "08:00", repeatIntervalMinutes = 0, now = now)
        assertEquals(now.plusDays(1).withHour(8).withMinute(0).toInstant().toEpochMilli(), tomorrow8am)
    }

    @Test
    fun readActions_areSafeAutoAndTriggerFollowUp() {
        assertTrue(ActionProtocol.isSafeAutoAction("read_sms"))
        assertTrue(ActionProtocol.isSafeAutoAction("read_notifications"))
        assertTrue(ActionProtocol.isSafeAutoAction("read_calls"))
        assertTrue(ActionProtocol.isSafeAutoAction("schedule_task"))

        assertTrue(ActionProtocol.isReadFollowUpAction("read_sms"))
        assertTrue(ActionProtocol.isReadFollowUpAction("read_notifications"))
        assertTrue(ActionProtocol.isReadFollowUpAction("read_calls"))

        assertFalse(ActionProtocol.isSafeAutoAction("reply_notification"))
    }

    @Test
    fun formatters_renderReadableSmsAndCalls() {
        val sms = listOf(
            SmsMessageRecord("1", "+14035551234", "Alex", "Are we meeting at 5?", 1_795_760_000_000L, true)
        )
        val smsText = PhoneCommsReader.formatSmsList(sms)
        assertTrue(smsText.contains("From Alex (+14035551234): Are we meeting at 5?"))

        val calls = listOf(
            CallLogRecord("+14035559999", "Mom", "Missed", 0L, 1_795_760_000_000L)
        )
        val callsText = PhoneCommsReader.formatCallList(calls)
        assertTrue(callsText.contains("Missed · Mom (+14035559999)"))
    }
}
