package com.wannlabs.emma.dialer

import com.wannlabs.emma.core.CallScreeningMode
import com.wannlabs.emma.core.CallScreeningVerdict
import com.wannlabs.emma.core.ScreenedCallTranscriptEntry
import org.json.JSONObject

enum class ScreeningAction {
    ALLOW,
    BLOCK_REJECT,
    SILENCE_AND_AUTO_SCREEN,
    ALLOW_WITH_SCREEN_BUTTON
}

data class CallScreeningDecision(
    val action: ScreeningAction,
    val riskScore: Int,
    val verdict: CallScreeningVerdict,
    val reason: String,
    val shouldAutoAnswerScreen: Boolean = false
)

data class AiScreeningAnalysis(
    val verdict: CallScreeningVerdict,
    val summary: String,
    val riskScore: Int,
    val suggestedReplies: List<String>
)

/**
 * Pure, unit-testable engine for Emma AI Call Screening:
 * - Phone number canonicalization & matching (handles +1, spaces, punctuation)
 * - Pre-ring risk evaluation (blocked list, VIP allowlist, contacts, STIR/SHAKEN, spam heuristics)
 * - Live caller transcript analysis (LLM JSON parser + fast on-device fallback classifier)
 */
object CallScreeningEngine {

    val QUICK_SCREEN_PROMPTS: List<Pair<String, String>> = listOf(
        "Ask more details" to "Could you share a few more details about what you're calling regarding?",
        "Call back later" to "Thanks for letting me know. They're unavailable right now and will call you back soon.",
        "Leave a message" to "Please go ahead and leave a quick message, and I'll pass it right along.",
        "Not interested" to "Thanks, we're not interested. Please remove this number from your calling list. Goodbye."
    )

    val QUICK_DECLINE_SMS_PRESETS: List<String> = listOf(
        "Can't talk right now. What's up?",
        "I'll call you right back.",
        "In a meeting — can you text me instead?",
        "On my way, I'll call shortly."
    )

    private val SPAM_KEYWORDS = listOf(
        "extended warranty", "car warranty", "social security", "irs", "cra",
        "arrest warrant", "gift card", "bitcoin", "crypto investment", "free vacation",
        "timeshare", "duct cleaning", "air duct", "solar panel", "medicare",
        "student loan forgiveness", "press 1", "press 2", "final notice",
        "account suspended", "unauthorized purchase", "confirm your bank",
        "sweepstakes", "congratulations you won", "limited time offer", "telemarketing"
    )

    private val SALES_KEYWORDS = listOf(
        "promotion", "special offer", "calling on behalf of", "marketing",
        "subscription renewal", "insurance quote", "lower your rate", "credit card rate",
        "business funding", "merchant services", "real estate cash offer"
    )

    private val DELIVERY_APPOINTMENT_KEYWORDS = listOf(
        "delivery", "package", "courier", "uber", "doordash", "instacart", "fedex", "ups",
        "purolator", "canada post", "amazon", "driver", "outside", "front door", "buzzer",
        "appointment", "dentist", "doctor", "clinic", "pharmacy", "prescription",
        "reservation", "confirming your", "mechanic", "service center", "school", "daycare"
    )

    private val URGENT_KEYWORDS = listOf(
        "emergency", "urgent", "hospital", "accident", "911", "important right away", "call me back asap"
    )

    /**
     * Normalizes a phone number into a comparable digit key (last 10 digits for North American +1 numbers).
     */
    fun normalizePhoneKey(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val digits = raw.filter { it.isDigit() }
        if (digits.isEmpty()) return ""
        return if (digits.length == 11 && digits.startsWith("1")) {
            digits.substring(1)
        } else {
            digits
        }
    }

    fun numbersMatch(a: String?, b: String?): Boolean {
        val ka = normalizePhoneKey(a)
        val kb = normalizePhoneKey(b)
        if (ka.isEmpty() || kb.isEmpty()) return false
        return ka == kb || (ka.length >= 7 && kb.length >= 7 && (ka.endsWith(kb) || kb.endsWith(ka)))
    }

    /**
     * Evaluates an incoming call before/during ring based on user screening mode,
     * contact status, STIR/SHAKEN attestation, and block/VIP lists.
     *
     * @param stirVerification "passed", "failed", or "unverified"
     */
    fun evaluateIncomingCall(
        rawNumber: String?,
        isKnownContact: Boolean,
        stirVerification: String,
        mode: CallScreeningMode,
        blockedNumbers: List<String>,
        vipNumbers: List<String>
    ): CallScreeningDecision {
        val cleaned = rawNumber?.trim().orEmpty()
        val key = normalizePhoneKey(cleaned)

        // 1. Always respect explicit user Block List regardless of mode
        if (key.isNotEmpty() && blockedNumbers.any { numbersMatch(it, cleaned) }) {
            return CallScreeningDecision(
                action = ScreeningAction.BLOCK_REJECT,
                riskScore = 100,
                verdict = CallScreeningVerdict.BLOCKED,
                reason = "Blocked by your Olvie Call Guard list"
            )
        }

        // 2. Always let VIP numbers ring straight through
        if (key.isNotEmpty() && vipNumbers.any { numbersMatch(it, cleaned) }) {
            return CallScreeningDecision(
                action = ScreeningAction.ALLOW,
                riskScore = 0,
                verdict = CallScreeningVerdict.LEGITIMATE,
                reason = "VIP contact — bypassed call screening"
            )
        }

        // Compute pre-ring risk score (0..100)
        var risk = 0
        val reasons = mutableListOf<String>()

        if (cleaned.isBlank() || key.isEmpty()) {
            risk += 45
            reasons += "Hidden / Private caller ID"
        } else if (key.length < 7 && key.length != 3) {
            risk += 35
            reasons += "Unusual short caller number"
        }

        when (stirVerification.lowercase()) {
            "failed" -> {
                risk += 70
                reasons += "Caller ID failed carrier STIR/SHAKEN verification (likely spoofed)"
            }
            "unverified" -> {
                if (!isKnownContact) risk += 15
            }
            "passed" -> {
                risk = (risk - 10).coerceAtLeast(0)
            }
        }

        if (!isKnownContact) {
            risk += 20
            reasons += "Not in your contacts"
        }

        // Repeated identical digits (e.g., 5555555555 or 0000000000)
        if (key.length >= 7 && key.toSet().size <= 2) {
            risk += 45
            reasons += "Synthetic / spoofed number pattern"
        }

        risk = risk.coerceIn(0, 100)
        val preVerdict = when {
            risk >= 70 -> CallScreeningVerdict.LIKELY_SPAM
            isKnownContact -> CallScreeningVerdict.LEGITIMATE
            else -> CallScreeningVerdict.UNKNOWN
        }
        val summaryReason = reasons.joinToString(" · ").ifBlank {
            if (isKnownContact) "Known contact" else "Incoming call"
        }

        return when (mode) {
            CallScreeningMode.OFF -> CallScreeningDecision(
                action = ScreeningAction.ALLOW_WITH_SCREEN_BUTTON,
                riskScore = risk,
                verdict = preVerdict,
                reason = summaryReason
            )

            CallScreeningMode.SPAM_ONLY -> {
                if (risk >= 75) {
                    CallScreeningDecision(
                        action = ScreeningAction.BLOCK_REJECT,
                        riskScore = risk,
                        verdict = CallScreeningVerdict.LIKELY_SPAM,
                        reason = "Auto-blocked high-risk spoofed/spam call: $summaryReason"
                    )
                } else {
                    CallScreeningDecision(
                        action = ScreeningAction.ALLOW_WITH_SCREEN_BUTTON,
                        riskScore = risk,
                        verdict = preVerdict,
                        reason = summaryReason
                    )
                }
            }

            CallScreeningMode.AUTO_SCREEN_UNKNOWN -> {
                when {
                    risk >= 80 -> CallScreeningDecision(
                        action = ScreeningAction.BLOCK_REJECT,
                        riskScore = risk,
                        verdict = CallScreeningVerdict.LIKELY_SPAM,
                        reason = "Auto-blocked spoofed spam call: $summaryReason"
                    )
                    !isKnownContact -> CallScreeningDecision(
                        action = ScreeningAction.SILENCE_AND_AUTO_SCREEN,
                        riskScore = risk,
                        verdict = preVerdict,
                        reason = "Unknown caller — Olvie AI screening automatically",
                        shouldAutoAnswerScreen = true
                    )
                    else -> CallScreeningDecision(
                        action = ScreeningAction.ALLOW_WITH_SCREEN_BUTTON,
                        riskScore = risk,
                        verdict = CallScreeningVerdict.LEGITIMATE,
                        reason = "Known contact"
                    )
                }
            }

            CallScreeningMode.AUTO_SCREEN_ALL -> {
                if (risk >= 85) {
                    CallScreeningDecision(
                        action = ScreeningAction.BLOCK_REJECT,
                        riskScore = risk,
                        verdict = CallScreeningVerdict.LIKELY_SPAM,
                        reason = "Auto-blocked spoofed spam call: $summaryReason"
                    )
                } else {
                    CallScreeningDecision(
                        action = ScreeningAction.SILENCE_AND_AUTO_SCREEN,
                        riskScore = risk,
                        verdict = preVerdict,
                        reason = "Olvie AI auto-screening call",
                        shouldAutoAnswerScreen = true
                    )
                }
            }
        }
    }

    /**
     * Fast, zero-latency local classifier for caller speech while cloud Emma analysis runs or when offline.
     */
    fun classifyCallerSpeechLocal(callerSpeech: String, isKnownContact: Boolean = false): AiScreeningAnalysis {
        val text = callerSpeech.trim()
        val lower = text.lowercase()
        if (text.isBlank()) {
            return AiScreeningAnalysis(
                verdict = CallScreeningVerdict.UNKNOWN,
                summary = "Caller hasn't stated their reason yet.",
                riskScore = if (isKnownContact) 10 else 40,
                suggestedReplies = listOf(
                    "Could you share who's calling and what this is regarding?",
                    "Please leave a quick message and I'll pass it along."
                )
            )
        }

        if (URGENT_KEYWORDS.any { lower.contains(it) }) {
            return AiScreeningAnalysis(
                verdict = CallScreeningVerdict.URGENT,
                summary = "Urgent call: \"${text.take(110)}\"",
                riskScore = 5,
                suggestedReplies = listOf(
                    "Hold on one moment, I'm connecting you right now."
                )
            )
        }

        if (SPAM_KEYWORDS.any { lower.contains(it) }) {
            return AiScreeningAnalysis(
                verdict = CallScreeningVerdict.LIKELY_SPAM,
                summary = "Likely spam/scam: \"${text.take(110)}\"",
                riskScore = 92,
                suggestedReplies = listOf(
                    "We're not interested. Please remove this number from your list. Goodbye."
                )
            )
        }

        if (DELIVERY_APPOINTMENT_KEYWORDS.any { lower.contains(it) }) {
            return AiScreeningAnalysis(
                verdict = CallScreeningVerdict.DELIVERY_OR_APPOINTMENT,
                summary = "Delivery / Appointment: \"${text.take(110)}\"",
                riskScore = 10,
                suggestedReplies = listOf(
                    "Thanks! Please leave it at the front door.",
                    "Hold on a second, connecting you now.",
                    "Got it, I'll pass that confirmation right along."
                )
            )
        }

        if (SALES_KEYWORDS.any { lower.contains(it) }) {
            return AiScreeningAnalysis(
                verdict = CallScreeningVerdict.SALES_OR_TELEMARKETER,
                summary = "Sales / Telemarketer: \"${text.take(110)}\"",
                riskScore = 76,
                suggestedReplies = listOf(
                    "Thanks, we're not interested right now. Please take us off your list.",
                    "Please email the details instead of calling."
                )
            )
        }

        return AiScreeningAnalysis(
            verdict = if (isKnownContact) CallScreeningVerdict.LEGITIMATE else CallScreeningVerdict.UNKNOWN,
            summary = "Caller said: \"${text.take(120)}\"",
            riskScore = if (isKnownContact) 12 else 30,
            suggestedReplies = listOf(
                "Got it — hold on one second while I see if they can pick up.",
                "They can't come to the phone right now. Can I take a callback number?",
                "Could you share a little more detail?"
            )
        )
    }

    fun buildCloudScreeningPrompt(
        callerNumber: String,
        callerName: String,
        transcript: List<ScreenedCallTranscriptEntry>
    ): String = buildString {
        appendLine("Analyze this live phone call screening transcript and return ONLY valid JSON:")
        appendLine("""{"verdict":"LEGITIMATE|DELIVERY_OR_APPOINTMENT|SALES_OR_TELEMARKETER|LIKELY_SPAM|URGENT|UNKNOWN","riskScore":0-100,"summary":"1 concise sentence explaining who called and why","suggestedReplies":["short spoken reply 1","short spoken reply 2"]}""")
        appendLine("Caller: $callerName ($callerNumber)")
        appendLine("Transcript:")
        transcript.takeLast(8).forEach { entry ->
            appendLine("${entry.speaker}: ${entry.text}")
        }
    }

    fun parseCloudScreeningResponse(raw: String, fallbackSpeech: String): AiScreeningAnalysis {
        val jsonStart = raw.indexOf('{')
        val jsonEnd = raw.lastIndexOf('}')
        if (jsonStart >= 0 && jsonEnd > jsonStart) {
            val parsed = runCatching { JSONObject(raw.substring(jsonStart, jsonEnd + 1)) }.getOrNull()
            if (parsed != null) {
                val verdictStr = parsed.optString("verdict", "UNKNOWN").uppercase().trim()
                val verdict = runCatching { CallScreeningVerdict.valueOf(verdictStr) }
                    .getOrDefault(CallScreeningVerdict.UNKNOWN)
                val summary = parsed.optString("summary", "").trim()
                val risk = parsed.optInt("riskScore", 35).coerceIn(0, 100)
                val repliesArr = parsed.optJSONArray("suggestedReplies")
                val replies = buildList {
                    if (repliesArr != null) {
                        for (i in 0 until repliesArr.length()) {
                            val r = repliesArr.optString(i).trim()
                            if (r.isNotBlank()) add(r)
                        }
                    }
                }
                if (summary.isNotBlank()) {
                    return AiScreeningAnalysis(
                        verdict = verdict,
                        summary = summary,
                        riskScore = risk,
                        suggestedReplies = replies.ifEmpty {
                            listOf("Hold on one moment, I'll check if they can take your call.")
                        }
                    )
                }
            }
        }
        return classifyCallerSpeechLocal(fallbackSpeech)
    }
}
