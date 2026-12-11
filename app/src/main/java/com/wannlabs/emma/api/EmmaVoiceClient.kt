package com.wannlabs.emma.api

import com.wannlabs.emma.auth.AuthRepository
import com.wannlabs.emma.core.EmmaConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.Base64

/**
 * Wannlabs Voice Pool client (Whisper STT + Kokoro TTS via build.wannlabs.com/api/voice endpoints).
 */
class EmmaVoiceClient(
    private val auth: AuthRepository,
    private val http: OkHttpClient
) {
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    suspend fun transcribe(audioBytes: ByteArray, lang: String = "en"): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val token = auth.getValidAccessToken() ?: error("Sign in first.")
                val b64 = Base64.getEncoder().encodeToString(audioBytes)
                val body = JSONObject()
                    .put("audio", b64)
                    .put("lang", lang)
                    .toString()
                    .toRequestBody(jsonMedia)
                val req = Request.Builder()
                    .url("${EmmaConfig.API_BASE_URL}/voice/transcribe")
                    .header("Authorization", "Bearer $token")
                    .post(body)
                    .build()
                http.newCall(req).execute().use { res ->
                    val raw = res.body?.string().orEmpty()
                    val obj = runCatching { JSONObject(raw) }.getOrElse { JSONObject() }
                    if (!res.isSuccessful) {
                        error(obj.optString("error").ifBlank { "Voice transcription failed." })
                    }
                    obj.optString("text").trim()
                }
            }
        }

    suspend fun synthesizeSpeech(text: String, lang: String = "en"): Result<ByteArray> =
        withContext(Dispatchers.IO) {
            runCatching {
                val token = auth.getValidAccessToken() ?: error("Sign in first.")
                val cleaned = stripMarkdownForSpeech(text).take(1150)
                if (cleaned.isBlank()) error("Nothing to read.")
                val body = JSONObject()
                    .put("text", cleaned)
                    .put("lang", lang)
                    .toString()
                    .toRequestBody(jsonMedia)
                val req = Request.Builder()
                    .url("${EmmaConfig.API_BASE_URL}/voice/speak")
                    .header("Authorization", "Bearer $token")
                    .post(body)
                    .build()
                http.newCall(req).execute().use { res ->
                    val raw = res.body?.string().orEmpty()
                    val obj = runCatching { JSONObject(raw) }.getOrElse { JSONObject() }
                    if (!res.isSuccessful) {
                        error(obj.optString("error").ifBlank { "Voice synthesis unavailable." })
                    }
                    val audioB64 = obj.optString("audio")
                    if (audioB64.isBlank()) error("Empty audio payload.")
                    Base64.getDecoder().decode(audioB64)
                }
            }
        }

    suspend fun warmUp() = withContext(Dispatchers.IO) {
        val token = auth.getValidAccessToken() ?: return@withContext
        runCatching {
            val req = Request.Builder()
                .url("${EmmaConfig.API_BASE_URL}/voice/warm")
                .header("Authorization", "Bearer $token")
                .post("{}".toRequestBody(jsonMedia))
                .build()
            http.newCall(req).execute().close()
        }
    }

    companion object {
        fun stripMarkdownForSpeech(text: String): String = text
            .replace(Regex("```[\\s\\S]*?```"), " code block ")
            .replace(Regex("\\[([^\\]]+)]\\([^)]+\\)"), "$1")
            .replace(Regex("[#*_`>~]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
