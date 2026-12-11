package com.wannlabs.emma

import android.text.InputType
import android.view.inputmethod.EditorInfo
import com.wannlabs.emma.comms.WritingHabitLearner
import com.wannlabs.emma.core.IncomingNotificationItem
import com.wannlabs.emma.keyboard.EmmaKeyboardController
import com.wannlabs.emma.keyboard.KeyboardLayouts
import com.wannlabs.emma.keyboard.KeyboardPage
import com.wannlabs.emma.keyboard.ShiftState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WritingHabitAndKeyboardTest {

    @Test
    fun detectsSensitivePasswordAndOtpInputs() {
        assertTrue(EmmaKeyboardController.isSensitiveInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD))
        assertTrue(EmmaKeyboardController.isSensitiveInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD))
        assertTrue(EmmaKeyboardController.isSensitiveInputType(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD))
        assertFalse(EmmaKeyboardController.isSensitiveInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_SHORT_MESSAGE))

        assertTrue(WritingHabitLearner.isSensitiveText("Your verification code is 492811"))
        assertTrue(WritingHabitLearner.isSensitiveText("password=mySecret99"))
        assertTrue(WritingHabitLearner.isSensitiveText("4532 1234 5678 9012"))
        assertFalse(WritingHabitLearner.isSensitiveText("Hey Jordan, Friday at 10 works great!"))
    }

    @Test
    fun mapsAppsToCorrectChannelAndDefaultRegister() {
        val wa = WritingHabitLearner.resolveAppChannel("com.whatsapp")
        assertEquals("whatsapp", wa.channel)
        assertEquals("non_professional", wa.defaultRegister)

        val mail = WritingHabitLearner.resolveAppChannel("com.wannlabs.mail")
        assertEquals("email", mail.channel)
        assertEquals("professional", mail.defaultRegister)

        val slack = WritingHabitLearner.resolveAppChannel("com.Slack")
        assertEquals("slack", slack.channel)
        assertEquals("professional", slack.defaultRegister)

        val ig = WritingHabitLearner.resolveAppChannel("com.instagram.android")
        assertEquals("instagram_dm", ig.channel)
        assertEquals("non_professional", ig.defaultRegister)
    }

    @Test
    fun keyboardControllerEnforcesPrivacyShieldAndMatchesAppNotification() {
        val controller = EmmaKeyboardController()
        val now = System.currentTimeMillis()
        val notifs = listOf(
            IncomingNotificationItem("n1", "com.whatsapp", "WhatsApp", "Jay", "Still down for tacos at 7?", now - 15_000L, true),
            IncomingNotificationItem("n2", "com.wannlabs.mail", "Mail", "Claire", "Can we move Friday?", now - 30_000L, false)
        )

        val waSnap = controller.onStartInput("com.whatsapp", InputType.TYPE_CLASS_TEXT, notifs, "")
        assertFalse(waSnap.sensitiveField)
        assertEquals("non_professional", waSnap.registerFilter)
        assertEquals(ShiftState.ONCE, waSnap.shift)
        assertNotNull(waSnap.latestIncoming)
        assertEquals("Jay", waSnap.latestIncoming?.sender)

        // Password field clears incoming context and activates Privacy Shield
        val pwSnap = controller.onStartInput(
            "com.whatsapp",
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
            notifs,
            ""
        )
        assertTrue(pwSnap.sensitiveField)
        assertNull(pwSnap.latestIncoming)
    }

    @Test
    fun shiftDoubleTapCapsLockAndUndoDraftWorkCleanly() {
        val controller = EmmaKeyboardController()
        controller.onStartInput("com.whatsapp", InputType.TYPE_CLASS_TEXT, emptyList(), "hi")
        assertEquals(ShiftState.OFF, controller.state.shift)

        controller.toggleShift(nowMs = 1000L)
        assertEquals(ShiftState.ONCE, controller.state.shift)

        controller.toggleShift(nowMs = 1200L)
        assertEquals(ShiftState.CAPS_LOCK, controller.state.shift)

        controller.onCharacterTyped("A")
        assertEquals(ShiftState.CAPS_LOCK, controller.state.shift)

        controller.toggleShift(nowMs = 2000L)
        assertEquals(ShiftState.OFF, controller.state.shift)

        controller.recordBeforeInsert("rough draft")
        assertTrue(controller.state.canUndoInsert)
        assertEquals("rough draft", controller.consumeUndoDraft())
        assertFalse(controller.state.canUndoInsert)
    }

    @Test
    fun layoutsAndRegisterChipsCoverProCasualAndEmojiPages() {
        assertEquals(5, KeyboardLayouts.alphaRows(false, false, "Send").size)
        assertEquals(5, KeyboardLayouts.symbols1Rows("Send").size)
        assertEquals(5, KeyboardLayouts.symbols2Rows("Send").size)
        assertEquals(5, KeyboardLayouts.EMOJI_ROWS.size)

        val proChips = KeyboardLayouts.chipsForRegister("professional")
        val casualChips = KeyboardLayouts.chipsForRegister("non_professional")
        assertTrue(proChips.any { it.id == "executive_brief" })
        assertTrue(proChips.none { it.id == "playful_banter" })
        assertTrue(casualChips.any { it.id == "playful_banter" })
        assertTrue(casualChips.none { it.id == "executive_brief" })
        assertEquals("Send", EmmaKeyboardController.resolveEnterLabel(EditorInfo.IME_ACTION_SEND))
        assertEquals(KeyboardPage.ALPHA, EmmaKeyboardController().state.page)
    }
}
