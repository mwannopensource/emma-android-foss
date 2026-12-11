package com.wannlabs.emma.api

import com.wannlabs.emma.auth.AuthRepository
import com.wannlabs.emma.comms.WritingHabitLearner
import com.wannlabs.emma.core.AdaptiveReplyBundle
import com.wannlabs.emma.core.AdaptiveReplyOption
import com.wannlabs.emma.core.AutoReplyEvaluation
import com.wannlabs.emma.core.ContactAutoReplyRule
import com.wannlabs.emma.core.EmmaConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * HTTP client for Emma's unified Writing-Habit & Adaptive Response Engine on build.wannlabs.com.
 * Automatically falls back to WritingHabitLearner's instant local options when offline.
 */
class EmmaWritingStyleClient(
    private val auth: AuthRepository,
    private val http: OkHttpClient,
    private val learner: WritingHabitLearner
) {
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val fastHttp: OkHttpClient = http.newBuilder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .build()

    suspend fun generateResponses(
        channel: String,
        incomingMessage: String = "",
        currentDraft: String = "",
        instruction: String = "",
        senderName: String = "",
        contactKey: String = "",
        register: String = "auto",
        responseTypeId: String? = null,
        optionCount: Int = 4,
        language: String = "en"
    ): AdaptiveReplyBundle = withContext(Dispatchers.IO) {
        val token = auth.getValidAccessToken()
        if (!token.isNullOrBlank()) {
            val payload = JSONObject().apply {
                put("channel", channel)
                if (incomingMessage.isNotBlank()) put("incomingMessage", incomingMessage.take(3500))
                if (currentDraft.isNotBlank()) put("currentDraft", currentDraft.take(3500))
                if (instruction.isNotBlank()) put("instruction", instruction.take(400))
                if (senderName.isNotBlank()) put("senderName", senderName.take(100))
                if (contactKey.isNotBlank()) put("contactKey", contactKey.take(120))
                put("register", register)
                if (!responseTypeId.isNullOrBlank()) put("responseTypeId", responseTypeId)
                put("optionCount", optionCount.coerceIn(1, 6))
                put("language", if (language.lowercase().startsWith("fr")) "fr" else "en")
                put("app", "chat")
            }

            val req = Request.Builder()
                .url("${EmmaConfig.API_BASE_URL}/v1/emma/responses/generate")
                .header("Authorization", "Bearer $token")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()

            val cloud = runCatching {
                fastHttp.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) return@use null
                    val body = JSONObject(res.body?.string().orEmpty())
                    val arr = body.optJSONArray("options") ?: JSONArray()
                    val opts = buildList {
                        for (i in 0 until arr.length()) {
                            val o = arr.optJSONObject(i) ?: continue
                            val reply = o.optString("reply").trim()
                            if (reply.isBlank()) continue
                            add(
                                AdaptiveReplyOption(
                                    typeId = o.optString("typeId", "custom_$i"),
                                    label = o.optString("label", "Suggested"),
                                    register = o.optString("register", "professional"),
                                    reply = reply,
                                    confidence = o.optDouble("confidence", 0.88)
                                )
                            )
                        }
                    }
                    if (opts.isEmpty()) return@use null
                    AdaptiveReplyBundle(
                        recommendedRegister = body.optString("recommendedRegister", "professional"),
                        habitSummary = body.optString("habitSummary", learner.describeHabits()),
                        options = opts,
                        fromCloud = true
                    )
                }
            }.getOrNull()

            if (cloud != null) return@withContext cloud
        }

        learner.buildOfflineOptions(
            channel = channel,
            register = register,
            incomingMessage = incomingMessage,
            currentDraft = currentDraft,
            requestedTypeId = responseTypeId,
            language = language
        )
    }

    suspend fun evaluateAutoReply(
        channel: String,
        incomingMessage: String,
        senderName: String,
        contactKey: String,
        language: String = "en"
    ): AutoReplyEvaluation = withContext(Dispatchers.IO) {
        val token = auth.getValidAccessToken()
        if (!token.isNullOrBlank()) {
            val payload = JSONObject().apply {
                put("channel", channel)
                put("incomingMessage", incomingMessage.take(3500))
                put("senderName", senderName.take(100))
                put("contactKey", contactKey.take(120))
                put("language", if (language.lowercase().startsWith("fr")) "fr" else "en")
            }
            val req = Request.Builder()
                .url("${EmmaConfig.API_BASE_URL}/v1/emma/responses/auto-evaluate")
                .header("Authorization", "Bearer $token")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()

            val cloud = runCatching {
                fastHttp.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) return@use null
                    val body = JSONObject(res.body?.string().orEmpty())
                    val flags = mutableListOf<String>()
                    val fArr = body.optJSONArray("riskFlags")
                    if (fArr != null) {
                        for (i in 0 until fArr.length()) flags.add(fArr.optString(i))
                    }
                    val opts = mutableListOf<AdaptiveReplyOption>()
                    val oArr = body.optJSONArray("options")
                    if (oArr != null) {
                        for (i in 0 until oArr.length()) {
                            val o = oArr.optJSONObject(i) ?: continue
                            opts.add(
                                AdaptiveReplyOption(
                                    typeId = o.optString("typeId"),
                                    label = o.optString("label"),
                                    register = o.optString("register"),
                                    reply = o.optString("reply"),
                                    confidence = o.optDouble("confidence", 0.85)
                                )
                            )
                        }
                    }
                    val selObj = body.optJSONObject("selectedOption")
                    val selected = selObj?.let {
                        AdaptiveReplyOption(
                            typeId = it.optString("typeId"),
                            label = it.optString("label"),
                            register = it.optString("register"),
                            reply = it.optString("reply"),
                            confidence = it.optDouble("confidence", 0.85)
                        )
                    }
                    AutoReplyEvaluation(
                        decision = body.optString("decision", "draft_and_notify"),
                        reason = body.optString("reason", ""),
                        riskFlags = flags,
                        selectedOption = selected,
                        options = opts
                    )
                }
            }.getOrNull()
            if (cloud != null) return@withContext cloud
        }

        val rule = learner.findContactRule(contactKey) ?: learner.findContactRule(senderName)
        val offline = learner.buildOfflineOptions(
            channel = channel,
            register = rule?.preferredRegister ?: "auto",
            incomingMessage = incomingMessage,
            currentDraft = "",
            language = language
        )
        val risky = WritingHabitLearner.isSensitiveText(incomingMessage) ||
            Regex("\\b(wire transfer|send money|bank account|emergency|911|lawsuit|lawyer|unacceptable)\\b", RegexOption.IGNORE_CASE)
                .containsMatchIn(incomingMessage)

        val decision = when {
            risky -> "draft_and_notify"
            rule?.autoReplyMode == "auto_reply_all" || rule?.autoReplyMode == "auto_reply_safe" -> "auto_reply"
            else -> "draft_and_notify"
        }
        AutoReplyEvaluation(
            decision = decision,
            reason = if (risky) "Held for your approval (sensitive/urgent message)." else "Evaluated using local contact rule.",
            riskFlags = if (risky) listOf("sensitive_or_urgent") else emptyList(),
            selectedOption = offline.options.firstOrNull(),
            options = offline.options
        )
    }

    suspend fun syncLearnedSample(
        text: String,
        channel: String,
        contactKey: String? = null,
        contactName: String? = null
    ) = withContext(Dispatchers.IO) {
        if (!learner.current().learningEnabled || WritingHabitLearner.isSensitiveText(text)) return@withContext
        val token = auth.getValidAccessToken() ?: return@withContext
        val sample = JSONObject().apply {
            put("text", text.take(2500))
            put("channel", channel)
            if (!contactKey.isNullOrBlank()) put("contactKey", contactKey.take(120))
            if (!contactName.isNullOrBlank()) put("contactName", contactName.take(100))
            put("direction", "outgoing")
        }
        val payload = JSONObject().put("samples", JSONArray().put(sample))
        val req = Request.Builder()
            .url("${EmmaConfig.API_BASE_URL}/v1/emma/writing-profile/learn")
            .header("Authorization", "Bearer $token")
            .post(payload.toString().toRequestBody(jsonMedia))
            .build()
        runCatching { fastHttp.newCall(req).execute().close() }
    }

    suspend fun syncContactRule(rule: ContactAutoReplyRule) = withContext(Dispatchers.IO) {
        val token = auth.getValidAccessToken() ?: return@withContext
        val contactRule = JSONObject().apply {
            put("contactKey", rule.contactKey)
            put("displayName", rule.displayName)
            put("relationship", rule.relationship)
            if (rule.preferredRegister in listOf("professional", "non_professional")) {
                put("preferredRegister", rule.preferredRegister)
            }
            put("autoReplyMode", rule.autoReplyMode)
        }
        val req = Request.Builder()
            .url("${EmmaConfig.API_BASE_URL}/v1/emma/writing-profile")
            .header("Authorization", "Bearer $token")
            .patch(JSONObject().put("contactRule", contactRule).toString().toRequestBody(jsonMedia))
            .build()
        runCatching { fastHttp.newCall(req).execute().close() }
    }

    suspend fun deleteCloudProfile() = withContext(Dispatchers.IO) {
        val token = auth.getValidAccessToken() ?: return@withContext
        val req = Request.Builder()
            .url("${EmmaConfig.API_BASE_URL}/v1/emma/writing-profile")
            .header("Authorization", "Bearer $token")
            .delete()
            .build()
        runCatching { fastHttp.newCall(req).execute().close() }
    }

    suspend fun reportOutcome(
        source: String,
        outcome: String,
        reason: String,
        prompt: String,
        output: String,
        metadata: Map<String, String> = emptyMap()
    ) = withContext(Dispatchers.IO) {
        if (WritingHabitLearner.isSensitiveText(prompt) || WritingHabitLearner.isSensitiveText(output)) {
            return@withContext
        }
        val cleanPrompt = prompt.trim().take(2000)
        val cleanOutput = output.trim().take(2000)
        if (cleanPrompt.length < 8 || cleanOutput.length < 8) return@withContext
        val token = auth.getValidAccessToken() ?: return@withContext
        val payload = JSONObject().apply {
            put("source", source)
            put("outcome", outcome)
            put("reason", reason.take(80))
            put("prompt", cleanPrompt)
            put("output", cleanOutput)
            if (metadata.isNotEmpty()) {
                val metaObj = JSONObject()
                metadata.forEach { (k, v) -> metaObj.put(k.take(32), v.take(120)) }
                put("metadata", metaObj)
            }
        }
        val req = Request.Builder()
            .url("${EmmaConfig.API_BASE_URL}/v1/emma/outcomes")
            .header("Authorization", "Bearer $token")
            .post(payload.toString().toRequestBody(jsonMedia))
            .build()
        runCatching { fastHttp.newCall(req).execute().close() }
    }
}
