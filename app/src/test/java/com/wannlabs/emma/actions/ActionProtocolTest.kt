package com.wannlabs.emma.actions

import com.wannlabs.emma.core.ActionOrigin
import com.wannlabs.emma.core.ScreenContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ActionProtocolTest {

    @Test
    fun wrapWithAndroidContext_includesScreenAndAccessibilityWhenEnabled() {
        val screen = ScreenContext(
            packageName = "com.android.chrome",
            appLabel = "Chrome",
            webUrl = "https://wannlabs.com",
            extractedText = "Welcome to Wannlabs"
        )
        val wrapped = ActionProtocol.wrapWithAndroidContext(
            userText = "Summarize this page",
            screenContext = screen,
            accessibilityEnabled = true,
            lang = "en"
        )
        assertTrue(wrapped.startsWith(ActionProtocol.CTX_OPEN))
        assertTrue(wrapped.contains("Chrome"))
        assertTrue(wrapped.contains("https://wannlabs.com"))
        assertTrue(wrapped.contains("run_ui_task"))
        assertTrue(wrapped.endsWith("Summarize this page"))
        assertEquals("Summarize this page", ActionProtocol.stripContextHeader(wrapped))
    }

    @Test
    fun wrapWithAndroidContext_omitsUiTaskWhenAccessibilityDisabled() {
        val wrapped = ActionProtocol.wrapWithAndroidContext(
            userText = "Set a timer",
            accessibilityEnabled = false
        )
        assertFalse(wrapped.contains("run_ui_task"))
    }

    @Test
    fun parseReply_extractsPhoneActionAndCleansText() {
        val raw = """
            Sure, starting a 5-minute pasta timer now.
            ACTION {"name": "set_timer", "args": {"seconds": 300, "message": "Pasta"}}
        """.trimIndent()

        val parsed = ActionProtocol.parseReply(raw)
        assertEquals("Sure, starting a 5-minute pasta timer now.", parsed.visibleText)
        assertNotNull(parsed.action)
        assertEquals("set_timer", parsed.action?.name)
        assertEquals(ActionOrigin.PHONE_ACTION, parsed.action?.origin)
        assertEquals("300", parsed.action?.args?.get("seconds"))
        assertEquals("Pasta", parsed.action?.args?.get("message"))
    }

    @Test
    fun parseReply_classifiesUiAgentTaskCorrectly() {
        val raw = """
            I'll open Uber Eats and search for sushi for you.
            ACTION {"name": "run_ui_task", "args": {"goal": "Search for sushi", "app": "Uber Eats"}}
        """.trimIndent()

        val parsed = ActionProtocol.parseReply(raw)
        assertNotNull(parsed.action)
        assertEquals(ActionOrigin.UI_AGENT, parsed.action?.origin)
        assertEquals("run_ui_task", parsed.action?.name)
        assertFalse(ActionProtocol.isSafeAutoAction("run_ui_task"))
    }

    @Test
    fun parseReply_returnsNullActionForPlainText() {
        val parsed = ActionProtocol.parseReply("Calgary is in Alberta, Canada.")
        assertNull(parsed.action)
        assertEquals("Calgary is in Alberta, Canada.", parsed.visibleText)
    }

    @Test
    fun safetyClassification_requiresConfirmationForCommsAndUiAgent() {
        assertTrue(ActionProtocol.isSafeAutoAction("set_timer"))
        assertTrue(ActionProtocol.isSafeAutoAction("set_alarm"))
        assertTrue(ActionProtocol.isSafeAutoAction("toggle_flashlight"))
        assertTrue(ActionProtocol.isSafeAutoAction("open_app"))

        assertFalse(ActionProtocol.isSafeAutoAction("send_sms"))
        assertFalse(ActionProtocol.isSafeAutoAction("call_contact"))
        assertFalse(ActionProtocol.isSafeAutoAction("send_whatsapp"))
        assertFalse(ActionProtocol.isSafeAutoAction("run_ui_task"))
    }

    @Test
    fun stripActionForStreaming_hidesPartialActionLine() {
        val partial = "Turning on your flashlight.\nACTION {\"name\": \"toggle_fla"
        assertEquals("Turning on your flashlight.", ActionProtocol.stripActionForStreaming(partial))
    }

    @Test
    fun parseReply_ignoresUnknownServerToolEmittedAsAction() {
        val raw = """
            Let me check nearby airports for you.
            ACTION {"name": "web_search", "args": {"query": "nearest airport"}}
        """.trimIndent()
        val parsed = ActionProtocol.parseReply(raw)
        assertNull(parsed.action)
        assertEquals("Let me check nearby airports for you.", parsed.visibleText)
    }

    @Test
    fun wrapWithAndroidContext_includesLiveGpsLocationWhenProvided() {
        val wrapped = ActionProtocol.wrapWithAndroidContext(
            userText = "Where am I?",
            locationLine = "Calgary, AB, Canada [GPS: 51.04470, -114.07190]"
        )
        assertTrue(wrapped.contains("Calgary, AB, Canada"))
        assertTrue(wrapped.contains("51.04470"))
        assertTrue(wrapped.contains("Live Code Runner"))
        assertTrue(wrapped.contains("Wannlabs Docs"))
    }
}
