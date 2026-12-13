package com.wannlabs.emma.actions

import com.wannlabs.emma.core.ActionOrigin
import com.wannlabs.emma.core.PendingAction
import com.wannlabs.emma.core.ScreenContext
import org.json.JSONObject
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID

data class ParsedAssistantReply(
    val visibleText: String,
    val action: PendingAction?
)

/**
 * Bridges Emma's backend (which natively strips ⟦wl-ctx⟧...⟦/wl-ctx⟧ and follows ACTION {...})
 * with Android phone capabilities, SMS/notification/call readers, background tasks,
 * Wannlabs Calendar, and the opt-in Accessibility UI Agent.
 */
object ActionProtocol {
    const val CTX_OPEN = "\u27E6wl-ctx\u27E7"
    const val CTX_CLOSE = "\u27E6/wl-ctx\u27E7"

    private val ACTION_LINE_REGEX = Regex("""(?m)^\s*ACTION\s+(\{.*\})\s*$""")
    private val FENCED_ACTION_REGEX = Regex("""(?s)```(?:json)?\s*ACTION\s*(\{.*?\})\s*```""")

    private val SAFE_AUTO_ACTIONS = setOf(
        "set_alarm",
        "set_timer",
        "open_app",
        "navigate",
        "search_nearby",
        "get_location",
        "play_media",
        "toggle_flashlight",
        "device_control",
        "open_url",
        "calendar_list",
        "calendar_create",
        "compose_email",
        "open_settings",
        "read_sms",
        "read_notifications",
        "read_calls",
        "schedule_task",
        "list_background_tasks",
        "cancel_background_task"
    )

    private val READ_FOLLOWUP_ACTIONS = setOf(
        "read_sms",
        "read_notifications",
        "read_calls",
        "get_location",
        "calendar_list",
        "list_background_tasks"
    )

    private val ALWAYS_CONFIRM_ACTIONS = setOf(
        "send_sms",
        "call_contact",
        "send_whatsapp",
        "reply_notification",
        "run_ui_task"
    )

    private val KNOWN_CLIENT_ACTIONS = SAFE_AUTO_ACTIONS + ALWAYS_CONFIRM_ACTIONS

    fun isKnownClientAction(name: String): Boolean = name in KNOWN_CLIENT_ACTIONS

    fun isSafeAutoAction(name: String): Boolean =
        name in SAFE_AUTO_ACTIONS && name !in ALWAYS_CONFIRM_ACTIONS

    fun isReadFollowUpAction(name: String): Boolean = name in READ_FOLLOWUP_ACTIONS

    fun wrapWithAndroidContext(
        userText: String,
        screenContext: ScreenContext? = null,
        accessibilityEnabled: Boolean = false,
        attachedImageNames: List<String> = emptyList(),
        locationLine: String? = null,
        lang: String = "en",
        now: ZonedDateTime = ZonedDateTime.now()
    ): String {
        val dateTimeStr = now.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm (EEEE, z)"))
        val sb = StringBuilder()
        sb.appendLine(CTX_OPEN)
        sb.appendLine("You are Olvie on the user's Android phone (Wannlabs Olvie Assistant). Local time: $dateTimeStr. Lang: $lang.")
        if (!locationLine.isNullOrBlank()) {
            sb.appendLine("User's live GPS location: $locationLine. Use this location automatically whenever they ask 'where am I', 'nearest ...', weather, local places, or directions.")
        } else {
            sb.appendLine("GPS location is currently unavailable (permission not granted yet). If the user asks 'where am I' or for nearby places, tell them they can enable Location under Settings -> Phone Permissions, or ask for their city.")
        }
        sb.appendLine("Be concise and helpful — responses may be spoken aloud or delivered as notifications.")
        sb.appendLine("BUILT-IN ANDROID VIEWERS & WANNLABS APPS:")
        sb.appendLine("- Live Code Runner: Whenever the user asks to create, run, or show code (apps, games, calculators, charts, animations, UI mockups, SVG art, or JS scripts), output a complete self-contained fenced code block (```html ... ```, ```svg ... ```, or ```javascript ... ```). The Olvie Android app automatically renders a 'Run & Show' button and runs it live on screen.")
        sb.appendLine("- All Wannlabs Apps: Use your server tools to create/edit/find files in Wannlabs Drive & Apps — create_document (Wannlabs Docs), create_presentation (Wannlabs Slides), create_spreadsheet (Wannlabs Sheets), create_vector (Wannlabs Vector), generate_image & edit_image (Wannlabs Image / Photo Lab), list_my_files / find_my_files / read_my_file (Wannlabs Drive). Always include the returned Wannlabs app link(s) as Markdown links; the Android app opens them directly in-app (Docs, Slides, Sheets, Image, Photo Lab, Vector, PDF, Drive, Builder, Design, Layout, Video, Effects, Audio, CAD, Forms, Mail, Calendar).")
        if (attachedImageNames.isNotEmpty()) {
            sb.appendLine("ATTACHED IMAGE(S): ${attachedImageNames.joinToString(", ")}. If visual analysis isn't already provided in the turn, call describe_image or ocr_image immediately instead of saying you cannot see images.")
        }
        if (screenContext != null && screenContext.hasContent()) {
            sb.appendLine("--- CURRENT PHONE SCREEN ---")
            if (screenContext.appLabel.isNotBlank() || screenContext.packageName.isNotBlank()) {
                sb.appendLine("Active app: ${screenContext.appLabel.ifBlank { screenContext.packageName }}")
            }
            if (screenContext.webUrl.isNotBlank()) {
                sb.appendLine("URL: ${screenContext.webUrl.take(300)}")
            }
            if (screenContext.extractedText.isNotBlank()) {
                sb.appendLine("Screen text: ${screenContext.extractedText.replace(Regex("\\s+"), " ").trim().take(1100)}")
            }
        }
        sb.appendLine("Android actions: when performing a phone action, reply in 1 short sentence, then end on its own line with:")
        sb.appendLine("""ACTION {"name": "<action>", "args": {...}}""")
        sb.appendLine("IMPORTANT: NEVER use ACTION for server tools like web_search, describe_image, generate_image, or Drive tools — call those using normal tool JSON {\"tool\": \"...\"} instead.")
        sb.appendLine("Available phone actions:")
        sb.appendLine("""- get_location {} (refresh live GPS address/coordinates)""")
        sb.appendLine("""- search_nearby {"query":"airports|coffee|gas station|..."} (search nearby places on Maps using user's GPS)""")
        sb.appendLine("""- read_sms {"contact":"optional","query":"optional","limit":10} (read user's SMS texts)""")
        sb.appendLine("""- read_notifications {"app":"optional e.g. WhatsApp|Mail","query":"optional","limit":12} (read recent app messages & notifications)""")
        sb.appendLine("""- reply_notification {"id":"reply_id from read_notifications","message":"..."} (direct-reply to WhatsApp/SMS/DM)""")
        sb.appendLine("""- read_calls {"limit":10,"missedOnly":false} (check recent or missed calls)""")
        sb.appendLine("""- schedule_task {"label":"...","prompt":"what Olvie should check/do","delayMinutes":30,"timeHHMM":"08:00","repeatDaily":false,"triggerKeyword":"optional sender/word to watch in incoming texts"}""")
        sb.appendLine("""- list_background_tasks {} | cancel_background_task {"id":"..."}""")
        sb.appendLine("""- set_alarm {"hour":0-23,"minute":0-59,"message":"..."} | set_timer {"seconds":300,"message":"..."}""")
        sb.appendLine("""- open_app {"app":"..."} | navigate {"destination":"..."} | play_media {"query":"..."}""")
        sb.appendLine("""- call_contact {"contact":"..."} | send_sms {"to":"...","message":"..."} | send_whatsapp {"to":"...","message":"..."} | compose_email {"to":"...","subject":"...","body":"..."}""")
        sb.appendLine("""- toggle_flashlight {"on":true|false} | device_control {"command":"volume_up|volume_down|mute|media_pause|media_next|dnd_on|dnd_off|wifi_panel|bluetooth|settings"} | open_url {"url":"https://..."}""")
        sb.appendLine("""- calendar_list {"days":7} | calendar_create {"title":"...","start":"ISO-8601","end":"ISO-8601","location":"...","addMeet":true|false}""")
        if (accessibilityEnabled) {
            sb.appendLine("""- run_ui_task {"goal":"step-by-step task inside third-party apps","app":"optional starting app"}""")
        }
        sb.appendLine("Only emit ACTION when one of the phone actions above is needed.")
        sb.appendLine(CTX_CLOSE)
        sb.append(userText)
        return sb.toString()
    }

    fun stripContextHeader(text: String): String {
        val trimmed = text.trimStart('\uFEFF')
        if (!trimmed.startsWith(CTX_OPEN)) return text
        val endIdx = trimmed.indexOf(CTX_CLOSE)
        if (endIdx < 0) return ""
        return trimmed.substring(endIdx + CTX_CLOSE.length).removePrefix("\n")
    }

    fun stripActionForStreaming(rawText: String): String = rawText
        .replace(FENCED_ACTION_REGEX, "")
        .replace(ACTION_LINE_REGEX, "")
        .replace(Regex("""(?m)^\s*ACTION\s+\{.*$"""), "")
        .trim()

    fun parseReply(reply: String): ParsedAssistantReply {
        val match = FENCED_ACTION_REGEX.find(reply) ?: ACTION_LINE_REGEX.find(reply)
            ?: return ParsedAssistantReply(visibleText = reply.trim(), action = null)

        val jsonStr = match.groupValues.getOrNull(1).orEmpty()
        val visible = reply.replace(match.value, "").trim()

        val parsed = runCatching { JSONObject(jsonStr) }.getOrNull()
            ?: return ParsedAssistantReply(visibleText = visible.ifBlank { reply.trim() }, action = null)

        val name = parsed.optString("name").trim()
        if (name.isBlank() || !isKnownClientAction(name)) {
            return ParsedAssistantReply(visibleText = visible.ifBlank { reply.trim() }, action = null)
        }

        val argsObj = parsed.optJSONObject("args") ?: JSONObject()
        val argsMap = buildMap {
            val keys = argsObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                put(k, argsObj.opt(k)?.toString().orEmpty())
            }
        }

        val origin = if (name == "run_ui_task") ActionOrigin.UI_AGENT else ActionOrigin.PHONE_ACTION
        val action = PendingAction(
            id = UUID.randomUUID().toString(),
            origin = origin,
            name = name,
            reason = describeAction(name, argsMap),
            args = argsMap,
            rawArgsJson = argsObj.toString()
        )
        return ParsedAssistantReply(
            visibleText = visible.ifBlank { action.reason },
            action = action
        )
    }

    fun describeAction(name: String, args: Map<String, String>): String = when (name) {
        "get_location" -> "Check current GPS location"
        "search_nearby" -> "Search nearby for \"${args["query"].orEmpty()}\""
        "read_sms" -> "Read SMS texts" + (args["contact"]?.takeIf { it.isNotBlank() }?.let { " from $it" } ?: "")
        "read_notifications" -> "Read recent notifications" + (args["app"]?.takeIf { it.isNotBlank() }?.let { " from $it" } ?: "")
        "reply_notification" -> "Send direct reply: \"${args["message"].orEmpty().take(80)}\""
        "read_calls" -> if (args["missedOnly"]?.lowercase() == "true") "Check missed calls" else "Check recent call log"
        "schedule_task" -> "Schedule background task: ${args["label"]?.ifBlank { args["prompt"] }?.take(60) ?: "routine"}"
        "list_background_tasks" -> "List active background tasks"
        "cancel_background_task" -> "Cancel background task ${args["id"].orEmpty()}"
        "set_alarm" -> "Set alarm for ${args["hour"]?.padStart(2, '0') ?: "07"}:${args["minute"]?.padStart(2, '0') ?: "00"}" +
            (args["message"]?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: "")
        "set_timer" -> {
            val secs = args["seconds"]?.toIntOrNull() ?: 60
            val label = if (secs >= 60 && secs % 60 == 0) "${secs / 60} min" else "${secs}s"
            "Start $label timer" + (args["message"]?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: "")
        }
        "open_app" -> "Open ${args["app"].orEmpty().ifBlank { "app" }}"
        "call_contact" -> "Call ${args["contact"].orEmpty()}"
        "send_sms" -> "Send SMS to ${args["to"].orEmpty()}: \"${args["message"].orEmpty().take(80)}\""
        "send_whatsapp" -> "Message ${args["to"].orEmpty()} on WhatsApp"
        "compose_email" -> "Draft email to ${args["to"].orEmpty()}"
        "navigate" -> "Navigate to ${args["destination"].orEmpty()}"
        "play_media" -> "Play \"${args["query"].orEmpty()}\""
        "toggle_flashlight" -> if (args["on"]?.lowercase() == "false") "Turn flashlight off" else "Turn flashlight on"
        "device_control" -> "Device control: ${args["command"].orEmpty().replace('_', ' ')}"
        "open_url" -> "Open link ${args["url"].orEmpty()}"
        "calendar_list" -> "Check Wannlabs Calendar schedule"
        "calendar_create" -> "Add \"${args["title"].orEmpty()}\" to Wannlabs Calendar"
        "run_ui_task" -> "Control screen to: ${args["goal"].orEmpty()}"
        else -> name.replace('_', ' ')
    }
}
