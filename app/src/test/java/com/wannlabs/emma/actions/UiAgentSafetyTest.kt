package com.wannlabs.emma.actions

import com.wannlabs.emma.core.UiNodeSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UiAgentSafetyTest {

    @Test
    fun parsePlannedStep_parsesJsonInsideWrapper() {
        val raw = "```json\n{\"action\":\"click\",\"index\":4,\"reason\":\"Open search\",\"risky\":false}\n```"
        val step = UiAgentController.parsePlannedStep(raw)
        assertNotNull(step)
        assertEquals("click", step?.action)
        assertEquals(4, step?.index)
        assertFalse(step?.risky ?: true)
    }

    @Test
    fun safetyGate_blocksPaymentAndSendEvenIfModelSaysSafe() {
        val payButton = UiNodeSnapshot(
            index = 9,
            text = "Place Order $42.50",
            contentDesc = "",
            className = "Button",
            viewId = "btn_checkout",
            clickable = true,
            editable = false,
            scrollable = false,
            checked = null,
            centerX = 540,
            centerY = 1800
        )
        val step = PlannedUiStep(action = "click", index = 9, reason = "Finish checkout", risky = false)
        assertTrue(UiAgentController.isHighRiskUiStep(step, payButton))

        val sendButton = payButton.copy(text = "Send", viewId = "send_btn")
        val sendStep = PlannedUiStep(action = "click", index = 9, reason = "Tap button", risky = false)
        assertTrue(UiAgentController.isHighRiskUiStep(sendStep, sendButton))
    }

    @Test
    fun safetyGate_allowsBenignNavigationClick() {
        val searchBox = UiNodeSnapshot(
            index = 2,
            text = "Search restaurants",
            contentDesc = "Search",
            className = "EditText",
            viewId = "search_input",
            clickable = true,
            editable = true,
            scrollable = false,
            checked = null,
            centerX = 500,
            centerY = 200
        )
        val step = PlannedUiStep(action = "click", index = 2, reason = "Focus search box", risky = false)
        assertFalse(UiAgentController.isHighRiskUiStep(step, searchBox))
    }

    @Test
    fun buildStepPrompt_includesIndexedNodesAndHistory() {
        val node = UiNodeSnapshot(1, "Settings", "", "Button", "btn_settings", true, false, false, null, 100, 100)
        val prompt = UiAgentController.buildStepPrompt(
            goal = "Enable dark mode",
            appLabel = "Settings",
            nodes = listOf(node),
            history = listOf("Step 1: Opened Settings")
        )
        assertTrue(prompt.contains("GOAL: Enable dark mode"))
        assertTrue(prompt.contains("[1] Button(click): \"Settings\""))
        assertTrue(prompt.contains("Step 1: Opened Settings"))
    }
}
