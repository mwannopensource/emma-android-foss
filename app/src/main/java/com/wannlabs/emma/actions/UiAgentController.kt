package com.wannlabs.emma.actions

import com.wannlabs.emma.accessibility.EmmaAccessibilityService
import com.wannlabs.emma.api.EmmaChatClient
import com.wannlabs.emma.core.ActionOrigin
import com.wannlabs.emma.core.PendingAction
import com.wannlabs.emma.core.UiAgentState
import com.wannlabs.emma.core.UiNodeSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.UUID

data class PlannedUiStep(
    val action: String,
    val index: Int? = null,
    val text: String = "",
    val direction: String = "down",
    val app: String = "",
    val reason: String = "",
    val risky: Boolean = false
)

/**
 * Multi-step Android UI Automation Agent powered by EmmaAccessibilityService + Emma LLM.
 * Inspects the live UI tree, picks atomic gestures, displays a floating Stop pill,
 * and ALWAYS pauses for user approval before high-risk actions (payments, sends, deletes).
 */
class UiAgentController(
    private val chatClient: EmmaChatClient,
    private val phoneExecutor: PhoneActionExecutor,
    private val scope: CoroutineScope
) {
    private val _state = MutableStateFlow(UiAgentState())
    val state: StateFlow<UiAgentState> = _state.asStateFlow()

    private var activeJob: Job? = null
    private var pendingDecision: CompletableDeferred<Boolean>? = null

    fun startTask(goal: String, startApp: String? = null, model: String? = null, onFinished: (String) -> Unit = {}) {
        val service = EmmaAccessibilityService.instance
        if (service == null) {
            onFinished("Enable Olvie UI Agent in Android Accessibility settings first.")
            return
        }

        stopTask()
        activeJob = scope.launch(Dispatchers.IO) {
            val history = mutableListOf<String>()
            _state.value = UiAgentState(
                running = true,
                goal = goal,
                stepNumber = 0,
                statusText = "Starting: $goal",
                log = listOf("Goal: $goal")
            )
            service.showStopOverlay("Olvie: Starting…") { stopTask() }

            try {
                if (!startApp.isNullOrBlank()) {
                    val opened = phoneExecutor.openApp(startApp)
                    history.add("Opened $startApp -> ${opened.message}")
                    appendLog("Opened $startApp")
                    delay(1400)
                }

                for (step in 1..MAX_STEPS) {
                    val liveService = EmmaAccessibilityService.instance
                        ?: error("Accessibility service disconnected.")

                    _state.update { it.copy(stepNumber = step, statusText = "Reading screen (step $step)…") }
                    liveService.updateStopOverlay("Olvie · Step $step/$MAX_STEPS")

                    val screen = liveService.captureLiveScreenContext()
                    val prompt = buildStepPrompt(goal, screen.appLabel, screen.uiNodes, history)
                    val reply = chatClient.completeStateless(AGENT_SYSTEM_PROMPT, prompt, model)
                        .getOrElse { e -> error("Planner error: ${e.message}") }

                    val planned = parsePlannedStep(reply)
                        ?: error("Couldn't parse next UI step.")

                    val targetNode = planned.index?.let { liveService.getNodeSnapshot(it) }
                    val riskyDetected = isHighRiskUiStep(planned, targetNode)

                    if (planned.action == "done") {
                        val summary = planned.reason.ifBlank { "Task completed." }
                        appendLog("Done: $summary")
                        onFinished(summary)
                        return@launch
                    }

                    if (planned.action == "fail") {
                        val reason = planned.reason.ifBlank { "Couldn't complete the task." }
                        appendLog("Stopped: $reason")
                        onFinished(reason)
                        return@launch
                    }

                    if (riskyDetected) {
                        val confirmMsg = planned.reason.ifBlank {
                            "Confirm ${planned.action} on \"${targetNode?.text?.ifBlank { targetNode.contentDesc } ?: "element"}\""
                        }
                        val deferred = CompletableDeferred<Boolean>()
                        pendingDecision = deferred
                        liveService.updateStopOverlay("Olvie: Waiting for OK")
                        _state.update {
                            it.copy(
                                statusText = "Waiting for your approval…",
                                awaitingConfirmation = PendingAction(
                                    id = UUID.randomUUID().toString(),
                                    origin = ActionOrigin.UI_AGENT,
                                    name = planned.action,
                                    reason = confirmMsg,
                                    args = mapOf(
                                        "target" to (targetNode?.text?.ifBlank { targetNode.contentDesc } ?: ""),
                                        "text" to planned.text
                                    )
                                )
                            )
                        }
                        val approved = deferred.await()
                        _state.update { it.copy(awaitingConfirmation = null) }
                        if (!approved) {
                            appendLog("Cancelled by user before: $confirmMsg")
                            onFinished("Stopped before \"$confirmMsg\" as requested.")
                            return@launch
                        }
                    }

                    val stepSummary = executeUiStep(liveService, planned)
                    history.add("Step $step: $stepSummary")
                    appendLog(stepSummary)
                    liveService.updateStopOverlay("Olvie: ${stepSummary.take(28)}")
                    delay(1100)
                }

                onFinished("Reached $MAX_STEPS steps. Tap Olvie again if you want me to keep going.")
            } catch (_: CancellationException) {
                appendLog("Stopped by user.")
                onFinished("Stopped UI task.")
            } catch (e: Exception) {
                val msg = e.message ?: "UI agent failed."
                appendLog("Error: $msg")
                onFinished(msg)
            } finally {
                pendingDecision?.cancel()
                pendingDecision = null
                EmmaAccessibilityService.instance?.hideStopOverlay()
                _state.update { it.copy(running = false, awaitingConfirmation = null) }
            }
        }
    }

    fun respondToConfirmation(approved: Boolean) {
        pendingDecision?.complete(approved)
        pendingDecision = null
    }

    fun stopTask() {
        pendingDecision?.complete(false)
        pendingDecision = null
        activeJob?.cancel()
        activeJob = null
        EmmaAccessibilityService.instance?.hideStopOverlay()
        _state.update { it.copy(running = false, awaitingConfirmation = null, statusText = "Stopped") }
    }

    private fun executeUiStep(service: EmmaAccessibilityService, step: PlannedUiStep): String =
        when (step.action) {
            "click" -> {
                val idx = step.index ?: return "Missing node index for click"
                val ok = service.clickNode(idx)
                if (ok) "Clicked [$idx] ${step.reason}" else "Click failed on [$idx]"
            }
            "type" -> {
                val idx = step.index ?: return "Missing node index for type"
                val ok = service.typeText(idx, step.text)
                if (ok) "Typed into [$idx]" else "Type failed on [$idx]"
            }
            "scroll" -> {
                service.scrollScreen(step.direction)
                "Scrolled ${step.direction}"
            }
            "open_app" -> {
                val res = phoneExecutor.openApp(step.app)
                res.message
            }
            "back" -> {
                service.goBack()
                "Pressed Back"
            }
            "home" -> {
                service.goHome()
                "Went Home"
            }
            "wait" -> "Waited for screen to load"
            else -> "Skipped unknown step ${step.action}"
        }

    private fun appendLog(line: String) {
        _state.update { cur -> cur.copy(log = (cur.log + line).takeLast(20)) }
    }

    companion object {
        const val MAX_STEPS = 12

        private val HIGH_RISK_KEYWORDS = Regex(
            """\b(pay|purchase|buy\s+now|place\s+order|checkout|confirm\s+order|transfer|send\s+money|delete|remove\s+account|uninstall|erase|wipe|send|post|publish|submit\s+payment|authorize)\b""",
            RegexOption.IGNORE_CASE
        )

        private const val AGENT_SYSTEM_PROMPT = """
You are Emma's Android UI Agent. You control the user's phone one atomic step at a time to accomplish their goal.
Reply with ONLY a single JSON object (no markdown, no explanation):
{"action":"click|type|scroll|open_app|back|home|wait|done|fail","index":1,"text":"","direction":"down|up|left|right","app":"","reason":"short description","risky":false}
Rules:
- Set "risky":true before clicking Send, Pay, Buy, Place Order, Transfer, Delete, or irreversible Submit buttons.
- Use "done" as soon as the goal is satisfied.
- Use "fail" if blocked by login, CAPTCHA, or missing info.
"""

        fun buildStepPrompt(
            goal: String,
            appLabel: String,
            nodes: List<UiNodeSnapshot>,
            history: List<String>
        ): String {
            val sb = StringBuilder()
            sb.appendLine("GOAL: $goal")
            sb.appendLine("ACTIVE APP: ${appLabel.ifBlank { "Unknown" }}")
            if (history.isNotEmpty()) {
                sb.appendLine("PREVIOUS STEPS:")
                history.takeLast(6).forEach { sb.appendLine("- $it") }
            }
            sb.appendLine("SCREEN ELEMENTS:")
            for (n in nodes.take(55)) {
                val flags = buildList {
                    if (n.clickable) add("click")
                    if (n.editable) add("edit")
                    if (n.scrollable) add("scroll")
                    if (n.checked != null) add(if (n.checked) "checked" else "unchecked")
                }.joinToString(",")
                val label = listOf(n.text, n.contentDesc).filter { it.isNotBlank() }.joinToString(" / ")
                sb.appendLine("[${n.index}] ${n.className}($flags): \"$label\"")
            }
            return sb.toString()
        }

        fun parsePlannedStep(raw: String): PlannedUiStep? {
            val start = raw.indexOf('{')
            val end = raw.lastIndexOf('}')
            if (start < 0 || end <= start) return null
            val obj = runCatching { JSONObject(raw.substring(start, end + 1)) }.getOrNull() ?: return null
            val action = obj.optString("action").trim().lowercase()
            if (action.isBlank()) return null
            return PlannedUiStep(
                action = action,
                index = if (obj.has("index") && !obj.isNull("index")) obj.optInt("index") else null,
                text = obj.optString("text"),
                direction = obj.optString("direction", "down"),
                app = obj.optString("app"),
                reason = obj.optString("reason"),
                risky = obj.optBoolean("risky", false)
            )
        }

        fun isHighRiskUiStep(step: PlannedUiStep, node: UiNodeSnapshot?): Boolean {
            if (step.risky) return true
            if (step.action !in setOf("click", "type")) return false
            val combined = listOf(
                step.reason,
                node?.text.orEmpty(),
                node?.contentDesc.orEmpty(),
                node?.viewId.orEmpty()
            ).joinToString(" ")
            return HIGH_RISK_KEYWORDS.containsMatchIn(combined)
        }
    }
}
