package com.wannlabs.emma.comms

import com.wannlabs.emma.core.AdaptiveReplyBundle
import com.wannlabs.emma.core.AdaptiveReplyOption
import com.wannlabs.emma.core.ContactAutoReplyRule
import com.wannlabs.emma.core.SecureStorage
import com.wannlabs.emma.core.WritingHabitProfileLocal
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.max
import kotlin.math.min

data class AppChannelContext(
    val channel: String,
    val defaultRegister: String,
    val appLabel: String
)

/**
 * Privacy-hardened local writing-habit learner and offline adaptive reply fallback
 * shared between Emma Keyboard (IME), SMS/Notification responder, and Settings.
 *
 * Strictly skips passwords, OTPs, PINs, card numbers, and secrets.
 */
class WritingHabitLearner(private val storage: SecureStorage) {

    private val _profile = MutableStateFlow(storage.getWritingHabitProfile())
    val profile: StateFlow<WritingHabitProfileLocal> = _profile.asStateFlow()

    fun current(): WritingHabitProfileLocal = _profile.value

    fun setLearningEnabled(enabled: Boolean): WritingHabitProfileLocal {
        val next = _profile.value.copy(learningEnabled = enabled, updatedAtMs = System.currentTimeMillis())
        persist(next)
        return next
    }

    fun setDefaultRegister(register: String): WritingHabitProfileLocal {
        val norm = if (register in listOf("auto", "professional", "non_professional")) register else "auto"
        val next = _profile.value.copy(defaultRegister = norm, updatedAtMs = System.currentTimeMillis())
        persist(next)
        return next
    }

    fun upsertContactRule(rule: ContactAutoReplyRule): WritingHabitProfileLocal {
        val normKey = rule.contactKey.trim().lowercase()
        if (normKey.isBlank()) return _profile.value
        val updatedRule = rule.copy(contactKey = normKey, updatedAtMs = System.currentTimeMillis())
        val filtered = _profile.value.contactRules.filterNot { it.contactKey.equals(normKey, ignoreCase = true) }
        val next = _profile.value.copy(
            contactRules = (listOf(updatedRule) + filtered).take(120),
            updatedAtMs = System.currentTimeMillis()
        )
        persist(next)
        return next
    }

    fun removeContactRule(contactKey: String): WritingHabitProfileLocal {
        val next = _profile.value.copy(
            contactRules = _profile.value.contactRules.filterNot { it.contactKey.equals(contactKey, ignoreCase = true) },
            updatedAtMs = System.currentTimeMillis()
        )
        persist(next)
        return next
    }

    fun findContactRule(senderOrKey: String): ContactAutoReplyRule? {
        val probe = senderOrKey.trim().lowercase()
        if (probe.isBlank()) return null
        return _profile.value.contactRules.firstOrNull { rule ->
            val key = rule.contactKey.lowercase()
            val name = rule.displayName.lowercase()
            probe == key || probe == name || probe.contains(key) || (name.length >= 2 && probe.contains(name))
        }
    }

    fun resetAllHabits(): WritingHabitProfileLocal {
        storage.clearWritingHabitProfile()
        val fresh = WritingHabitProfileLocal()
        _profile.value = fresh
        return fresh
    }

    /** Learn statistical writing habits from a single outgoing text (never stores raw message content). */
    fun recordOutgoingSample(rawText: String): Boolean {
        val cur = _profile.value
        if (!cur.learningEnabled) return false
        val text = rawText.trim()
        if (isSensitiveText(text)) return false

        val words = text.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.size < 2) return false

        val letters = text.filter { it.isLetter() }
        val upperCount = letters.count { it.isUpperCase() }
        val isLowercase = if (letters.length >= 6 && upperCount.toDouble() / letters.length < 0.05) 1.0 else 0.0

        val emojis = EMOJI_REGEX.findAll(text).count().coerceAtMost(5).toDouble()
        val exclamations = text.count { it == '!' }.coerceAtMost(4).toDouble()
        val formalHits = FORMAL_REGEX.findAll(text).count()
        val casualHits = CASUAL_REGEX.findAll(text).count()

        val formalitySample = (0.52 + formalHits * 0.14 - casualHits * 0.16 - isLowercase * 0.22 - min(emojis, 3.0) * 0.08)
            .coerceIn(0.05, 0.96)

        val firstLine = text.lineSequence().firstOrNull()?.trim().orEmpty()
        val greeting = GREETING_REGEX.find(firstLine)?.groupValues?.getOrNull(1)?.trim()
        val tail = text.lines().map { it.trim() }.filter { it.isNotBlank() }.takeLast(2).joinToString(" ")
        val signoff = SIGNOFF_REGEX.find(tail)?.groupValues?.getOrNull(1)?.trim()

        val nextCount = cur.sampleCount + 1
        val next = cur.copy(
            sampleCount = nextCount,
            formality = blend(cur.formality, formalitySample, nextCount),
            avgWords = blend(cur.avgWords.toDouble(), words.size.toDouble(), nextCount).toInt().coerceAtLeast(3),
            lowercaseRatio = blend(cur.lowercaseRatio, isLowercase, nextCount),
            emojiRate = blend(cur.emojiRate, emojis, nextCount),
            exclamationRate = blend(cur.exclamationRate, exclamations, nextCount),
            topGreetings = mergeTop(cur.topGreetings, greeting),
            topSignoffs = mergeTop(cur.topSignoffs, signoff),
            updatedAtMs = System.currentTimeMillis()
        )
        persist(next)
        return true
    }

    fun describeHabits(p: WritingHabitProfileLocal = _profile.value): String {
        if (p.sampleCount == 0) return "Learning your style automatically as you type"
        val tone = when {
            p.formality >= 0.7 -> "Polished & formal"
            p.formality <= 0.35 -> "Casual & conversational"
            else -> "Balanced & natural"
        }
        val casing = if (p.lowercaseRatio >= 0.45) ", lowercase" else ""
        return "$tone (~${p.avgWords} words$casing) · ${p.sampleCount} samples"
    }

    /** Instant offline/fallback habit-matched options so Emma Keyboard is always fast even without signal. */
    fun buildOfflineOptions(
        channel: String,
        register: String,
        incomingMessage: String,
        currentDraft: String,
        requestedTypeId: String? = null,
        language: String = "en"
    ): AdaptiveReplyBundle {
        val p = _profile.value
        val reg = when (register) {
            "professional", "non_professional" -> register
            else -> if (channel in setOf("email", "linkedin", "slack")) "professional" else "non_professional"
        }
        val isFr = language.lowercase().startsWith("fr")
        val draft = currentDraft.trim()
        val lower = incomingMessage.lowercase()

        val rawList = if (draft.isNotBlank()) {
            if (isFr) {
                listOf(
                    AdaptiveReplyOption("warm_professional", "Pro chaleureux", "professional", polishDraft(draft, true, p)),
                    AdaptiveReplyOption("crisp_direct", "Direct", "professional", polishDraft(draft, true, p)),
                    AdaptiveReplyOption("casual_friend", "Décontracté", "non_professional", polishDraft(draft, false, p))
                )
            } else {
                listOf(
                    AdaptiveReplyOption("warm_professional", "Warm Pro", "professional", polishDraft(draft, true, p)),
                    AdaptiveReplyOption("crisp_direct", "Crisp & Direct", "professional", polishDraft(draft, true, p)),
                    AdaptiveReplyOption("casual_friend", "Casual", "non_professional", polishDraft(draft, false, p))
                )
            }
        } else if (reg == "professional") {
            if (isFr) {
                listOf(
                    AdaptiveReplyOption("warm_professional", "Pro chaleureux", "professional", shape("Merci pour votre message. C'est bien noté et je reviens vers vous rapidement.", true, p, channel)),
                    AdaptiveReplyOption("crisp_direct", "Bref & direct", "professional", shape("Bien reçu — je m'en occupe et je vous confirme sous peu.", true, p, channel)),
                    AdaptiveReplyOption("scheduling_confirm", "Confirmer", "professional", shape("Ce créneau me convient parfaitement. C'est confirmé de mon côté.", true, p, channel)),
                    AdaptiveReplyOption("diplomatic_decline", "Refus poli", "professional", shape("Merci d'avoir pensé à moi. Je ne pourrai malheureusement pas donner suite pour le moment.", true, p, channel))
                )
            } else if (lower.contains("move") || lower.contains("reschedule") || lower.contains("friday") || lower.contains("meeting")) {
                listOf(
                    AdaptiveReplyOption("scheduling_confirm", "Confirm Slot", "professional", shape("That works on my end — let's lock it in and update the invite.", true, p, channel)),
                    AdaptiveReplyOption("warm_professional", "Warm Pro", "professional", shape("No problem at all — happy to move it. Let me know which slot works best for you.", true, p, channel)),
                    AdaptiveReplyOption("crisp_direct", "Crisp", "professional", shape("Works for me. Confirming now.", true, p, channel)),
                    AdaptiveReplyOption("casual_friend", "Casual", "non_professional", shape("No worries at all, that works for me!", false, p, channel))
                )
            } else {
                listOf(
                    AdaptiveReplyOption("warm_professional", "Warm Pro", "professional", shape("Thanks for reaching out — I've got this on my radar and will follow up shortly.", true, p, channel)),
                    AdaptiveReplyOption("crisp_direct", "Crisp & Direct", "professional", shape("Got it — reviewing now and will confirm shortly.", true, p, channel)),
                    AdaptiveReplyOption("polite_boundary", "Polite Boundary", "professional", shape("Thanks for sending this over. I'll take a proper look once my current sprint wraps and circle back.", true, p, channel)),
                    AdaptiveReplyOption("casual_friend", "Friendly", "non_professional", shape("Hey! Got your message, I'll circle back in a bit.", false, p, channel))
                )
            }
        } else {
            if (isFr) {
                listOf(
                    AdaptiveReplyOption("casual_friend", "Amical", "non_professional", shape("Ça marche pour moi ! On se reparle vite.", false, p, channel)),
                    AdaptiveReplyOption("rapid_fire_sms", "Rapide", "non_professional", shape("oui parfait, à tantôt !", false, p, channel)),
                    AdaptiveReplyOption("chill_decline", "Une autre fois", "non_professional", shape("Je dois passer mon tour ce soir, mais on se reprend bientôt !", false, p, channel)),
                    AdaptiveReplyOption("warm_professional", "Plus pro", "professional", shape("Merci pour ton message — je reviens vers toi rapidement.", true, p, channel))
                )
            } else if (lower.contains("where") || lower.contains("outside") || lower.contains("late") || lower.contains("eta")) {
                listOf(
                    AdaptiveReplyOption("running_late", "Running Late", "non_professional", shape("Almost there! Running a few mins behind in traffic, sorry!", false, p, channel)),
                    AdaptiveReplyOption("rapid_fire_sms", "Quick Text", "non_professional", shape("omw! 5 mins out", false, p, channel)),
                    AdaptiveReplyOption("playful_banter", "Playful", "non_professional", shape("Teleportation is broken today — pulling up in a few mins!", false, p, channel)),
                    AdaptiveReplyOption("crisp_direct", "Direct", "professional", shape("On my way — will be there in about 5 minutes.", true, p, channel))
                )
            } else {
                listOf(
                    AdaptiveReplyOption("casual_friend", "Like Me (Casual)", "non_professional", shape("Sounds good to me! I'll check back in a bit.", false, p, channel)),
                    AdaptiveReplyOption("rapid_fire_sms", "Quick Ack", "non_professional", shape("got it, sounds good!", false, p, channel)),
                    AdaptiveReplyOption("chill_decline", "Chill Raincheck", "non_professional", shape("Gonna sit this one out tonight, definitely down for a raincheck soon!", false, p, channel)),
                    AdaptiveReplyOption("warm_professional", "More Pro", "professional", shape("Thanks for the update — sounds good on my end.", true, p, channel))
                )
            }
        }

        val ordered = if (!requestedTypeId.isNullOrBlank()) {
            val match = rawList.filter { it.typeId == requestedTypeId }
            val rest = rawList.filterNot { it.typeId == requestedTypeId }
            match + rest
        } else {
            rawList
        }

        return AdaptiveReplyBundle(
            recommendedRegister = reg,
            habitSummary = describeHabits(p),
            options = ordered,
            fromCloud = false
        )
    }

    private fun polishDraft(draft: String, professional: Boolean, p: WritingHabitProfileLocal): String {
        var out = draft.trim()
        if (professional) {
            out = out.replace(Regex("\\bgonna\\b", RegexOption.IGNORE_CASE), "going to")
                .replace(Regex("\\bwanna\\b", RegexOption.IGNORE_CASE), "want to")
            if (out.isNotEmpty()) out = out[0].uppercaseChar() + out.substring(1)
            if (!out.endsWith(".") && !out.endsWith("!") && !out.endsWith("?")) out += "."
        } else if (p.lowercaseRatio >= 0.45) {
            out = out.lowercase().removeSuffix(".")
        }
        return out
    }

    private fun shape(text: String, isPro: Boolean, p: WritingHabitProfileLocal, channel: String): String {
        var out = text.trim()
        if (p.lowercaseRatio >= 0.45 && (!isPro || channel != "email")) {
            out = out.lowercase().removeSuffix(".")
        }
        if (p.exclamationRate < 0.12 && isPro) {
            out = out.replace("!", ".")
        }
        return out
    }

    private fun blend(prev: Double, next: Double, count: Int): Double {
        val alpha = if (count <= 1) 1.0 else max(0.14, 1.0 / min(count, 10))
        return ((prev * (1.0 - alpha) + next * alpha) * 1000.0).toInt() / 1000.0
    }

    private fun mergeTop(existing: List<String>, candidate: String?): List<String> {
        if (candidate.isNullOrBlank()) return existing.take(5)
        return (listOf(candidate) + existing.filterNot { it.equals(candidate, ignoreCase = true) }).take(5)
    }

    private fun persist(profile: WritingHabitProfileLocal) {
        _profile.value = profile
        storage.setWritingHabitProfile(profile)
    }

    companion object {
        private val SENSITIVE_REGEX = Regex(
            "(?:password\\s*[:=]|passcode|verification code|one-time|\\botp\\b|sk-[A-Za-z0-9_-]{16,}|eyJ[A-Za-z0-9_-]{12,}\\.|\\b(?:\\d[ -]*?){13,19}\\b)",
            RegexOption.IGNORE_CASE
        )
        private val EMOJI_REGEX = Regex("[\\uD83C-\\uDBFF\\uDC00-\\uDFFF]+")
        private val FORMAL_REGEX = Regex("\\b(dear|sincerely|kind regards|best regards|cordialement|regarding|please find|thank you for)\\b", RegexOption.IGNORE_CASE)
        private val CASUAL_REGEX = Regex("\\b(yo|hey|lol|haha|bro|dude|omw|gonna|wanna|chill|salut|all[oô]|tant[oô]t)\\b", RegexOption.IGNORE_CASE)
        private val GREETING_REGEX = Regex("^((?:dear|hello|hi|hey|bonjour|salut|good morning|good afternoon)\\b[^.!?\\n]{0,20}[,!]?)", RegexOption.IGNORE_CASE)
        private val SIGNOFF_REGEX = Regex("\\b(best regards,?|kind regards,?|warmly,?|cordialement,?|cheers,?|best,?|thanks[,!]?)$", RegexOption.IGNORE_CASE)

        fun isSensitiveText(text: String): Boolean {
            if (text.length < 2) return true
            if (SENSITIVE_REGEX.containsMatchIn(text)) return true
            return false
        }

        fun resolveAppChannel(packageName: String?): AppChannelContext {
            val pkg = packageName.orEmpty().lowercase()
            return when {
                pkg.contains("whatsapp") -> AppChannelContext("whatsapp", "non_professional", "WhatsApp")
                pkg.contains("messaging") || pkg.contains("mms") || pkg.contains("sms") || pkg.contains("signal") || pkg.contains("telegram") ->
                    AppChannelContext("sms", "non_professional", "Messages")
                pkg.contains("instagram") || pkg.contains("snapchat") || pkg.contains("tiktok") || pkg.contains("discord") || pkg.contains("orca") ->
                    AppChannelContext("instagram_dm", "non_professional", "Social DM")
                pkg.contains("wannlabs.mail") || pkg.contains("gmail") || pkg.contains("outlook") || pkg.contains("mail") ->
                    AppChannelContext("email", "professional", "Mail")
                pkg.contains("slack") || pkg.contains("teams") ->
                    AppChannelContext("slack", "professional", "Work Chat")
                pkg.contains("linkedin") ->
                    AppChannelContext("linkedin", "professional", "LinkedIn")
                else -> AppChannelContext("keyboard", "auto", "Olvie Keyboard")
            }
        }
    }
}
