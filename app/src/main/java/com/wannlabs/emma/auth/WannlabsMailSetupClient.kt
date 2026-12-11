package com.wannlabs.emma.auth

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URLEncoder

sealed interface MailHandleCheckResult {
    data class Available(val address: String) : MailHandleCheckResult
    data class Unavailable(val reason: String) : MailHandleCheckResult
}

sealed interface MailClaimResult {
    data class Claimed(val address: String, val plan: String) : MailClaimResult
    data class PendingOrError(val message: String) : MailClaimResult
}

/**
 * Pure validator & live Wannlabs Mail client for claiming a free `name@wannlabs.com` email
 * during the Wannamia first-run Setup Wizard.
 */
object WannlabsMailSetupClient {

    private const val MAIL_API_BASE = "https://mail.wannlabs.com"
    private val HANDLE_REGEX = Regex("^[a-z0-9][a-z0-9._-]{1,28}[a-z0-9]$")

    fun normalizeHandle(raw: String): String =
        raw.trim().lowercase().substringBefore("@")

    fun validateHandle(raw: String): String? {
        val h = normalizeHandle(raw)
        if (h.length < 3) return "Use at least 3 characters (letters, numbers, dots or dashes)."
        if (h.length > 30) return "Keep your handle under 30 characters."
        if (h.contains("..")) return "Handle cannot contain consecutive dots."
        if (!HANDLE_REGEX.matches(h)) return "Use only lowercase letters, numbers, dots, underscores or dashes."
        return null
    }

    suspend fun checkHandleAvailability(
        http: OkHttpClient,
        accessToken: String,
        rawHandle: String
    ): MailHandleCheckResult = withContext(Dispatchers.IO) {
        val handle = normalizeHandle(rawHandle)
        validateHandle(handle)?.let { return@withContext MailHandleCheckResult.Unavailable(it) }

        runCatching {
            val enc = URLEncoder.encode(handle, "UTF-8")
            val req = Request.Builder()
                .url("$MAIL_API_BASE/api/names/check?name=$enc")
                .header("Authorization", "Bearer $accessToken")
                .header("x-wl-mail", "1")
                .get()
                .build()
            http.newCall(req).execute().use { res ->
                val obj = runCatching { JSONObject(res.body?.string().orEmpty()) }.getOrElse { JSONObject() }
                if (res.isSuccessful && obj.optBoolean("ok", false)) {
                    MailHandleCheckResult.Available(obj.optString("address", "$handle@wannlabs.com"))
                } else {
                    val reason = obj.optString("reason")
                        .ifBlank { obj.optString("error") }
                        .ifBlank { "Sign in first or try another handle." }
                    MailHandleCheckResult.Unavailable(reason)
                }
            }
        }.getOrElse {
            MailHandleCheckResult.Unavailable(it.message ?: "Network error checking handle.")
        }
    }

    suspend fun claimMailbox(
        http: OkHttpClient,
        accessToken: String,
        rawHandle: String
    ): MailClaimResult = withContext(Dispatchers.IO) {
        val handle = normalizeHandle(rawHandle)
        validateHandle(handle)?.let { return@withContext MailClaimResult.PendingOrError(it) }

        runCatching {
            val body = JSONObject().put("name", handle).toString()
                .toRequestBody("application/json; charset=utf-8".toMediaType())
            val req = Request.Builder()
                .url("$MAIL_API_BASE/api/mailbox/claim")
                .header("Authorization", "Bearer $accessToken")
                .header("x-wl-mail", "1")
                .post(body)
                .build()
            http.newCall(req).execute().use { res ->
                val obj = runCatching { JSONObject(res.body?.string().orEmpty()) }.getOrElse { JSONObject() }
                if (res.isSuccessful && obj.optBoolean("ok", false)) {
                    MailClaimResult.Claimed(
                        address = obj.optString("address", "$handle@wannlabs.com"),
                        plan = obj.optString("plan", "free")
                    )
                } else {
                    val msg = obj.optString("error")
                        .ifBlank { obj.optString("message") }
                        .ifBlank { "Handle saved! Complete activation at mail.wannlabs.com anytime." }
                    MailClaimResult.PendingOrError(msg)
                }
            }
        }.getOrElse {
            MailClaimResult.PendingOrError(it.message ?: "Could not reach Wannlabs Mail right now.")
        }
    }
}
