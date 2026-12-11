package com.wannlabs.emma.auth

import com.wannlabs.emma.core.AuthResult
import com.wannlabs.emma.core.AuthUser
import com.wannlabs.emma.core.EmmaConfig
import com.wannlabs.emma.core.SecureStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Base64

data class ParsedOAuthCallback(
    val accessToken: String? = null,
    val refreshToken: String? = null,
    val expiresInSec: Long = 3600L,
    val error: String? = null
)

/**
 * Pure JVM-testable parser for Supabase OAuth callback URIs (emma://auth-callback#access_token=...&refresh_token=...).
 */
object OAuthCallbackParser {
    fun buildGoogleAuthorizeUrl(redirectTo: String = EmmaConfig.OAUTH_CALLBACK_WEB_URL): String {
        val enc = URLEncoder.encode(redirectTo, "UTF-8")
        return "${EmmaConfig.SUPABASE_URL}/auth/v1/authorize?provider=google&redirect_to=$enc"
    }

    fun parse(uriString: String?): ParsedOAuthCallback? {
        val raw = uriString?.trim().orEmpty()
        if (raw.isBlank()) return null
        val params = LinkedHashMap<String, String>()
        val fragment = raw.substringAfter('#', "")
        val query = raw.substringBefore('#').substringAfter('?', "")
        listOf(query, fragment).forEach { part ->
            if (part.isNotBlank()) {
                part.split('&').forEach { pair ->
                    val eq = pair.indexOf('=')
                    if (eq > 0) {
                        val k = runCatching { URLDecoder.decode(pair.substring(0, eq), "UTF-8") }.getOrDefault(pair.substring(0, eq))
                        val v = runCatching { URLDecoder.decode(pair.substring(eq + 1), "UTF-8") }.getOrDefault(pair.substring(eq + 1))
                        params[k] = v
                    }
                }
            }
        }
        val err = params["error_description"]?.ifBlank { null } ?: params["error"]?.ifBlank { null }
        val access = params["access_token"]?.ifBlank { null }
        val refresh = params["refresh_token"]?.ifBlank { null }
        val exp = params["expires_in"]?.toLongOrNull() ?: 3600L
        if (access == null && err == null) return null
        return ParsedOAuthCallback(
            accessToken = access,
            refreshToken = refresh,
            expiresInSec = exp,
            error = err
        )
    }
}

/**
 * Wannlabs Supabase authentication with Email+Password, MFA TOTP challenge/verify,
 * Email OTP sign-in, and single-flight JWT refresh.
 */
class AuthRepository(
    private val storage: SecureStorage,
    private val http: OkHttpClient
) {
    private val refreshMutex = Mutex()
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    fun isSignedIn(): Boolean =
        !storage.getAccessToken().isNullOrBlank() || !storage.getRefreshToken().isNullOrBlank()

    fun currentUser(): AuthUser? = storage.getUser()

    suspend fun signInWithPassword(email: String, password: String): AuthResult = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("email", email.trim())
            .put("password", password)
            .toString()
            .toRequestBody(jsonMedia)

        val req = Request.Builder()
            .url("${EmmaConfig.SUPABASE_URL}/auth/v1/token?grant_type=password")
            .header("apikey", EmmaConfig.SUPABASE_ANON_KEY)
            .post(body)
            .build()

        runCatching {
            http.newCall(req).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                val obj = runCatching { JSONObject(raw) }.getOrElse { JSONObject() }
                if (!res.isSuccessful) {
                    val err = obj.optString("error_description")
                        .ifBlank { obj.optString("msg") }
                        .ifBlank { obj.optString("message") }
                        .ifBlank { "Invalid email or password." }
                    return@withContext AuthResult.Failure(err)
                }

                val accessToken = obj.optString("access_token")
                val refreshToken = obj.optString("refresh_token").ifBlank { null }
                val expiresIn = obj.optLong("expires_in", 3600L)
                val userObj = obj.optJSONObject("user") ?: JSONObject()
                val factors = userObj.optJSONArray("factors") ?: JSONArray()
                val verifiedTotpId = findVerifiedTotpFactor(factors)
                val aal = obj.optString("aal").ifBlank { decodeJwtClaim(accessToken, "aal").orEmpty() }

                if (verifiedTotpId != null && aal != "aal2") {
                    storage.setAccessToken(accessToken)
                    if (refreshToken != null) storage.setRefreshToken(refreshToken)
                    storage.setTokenExpiresAtMs(computeExpiryMs(accessToken, expiresIn))
                    return@withContext AuthResult.NeedsMfa(verifiedTotpId, accessToken)
                }

                val user = parseUser(userObj)
                persistSession(accessToken, refreshToken, expiresIn, user)
                AuthResult.Success(user)
            }
        }.getOrElse { e ->
            AuthResult.Failure(e.message ?: "Network error signing in.")
        }
    }

    suspend fun verifyMfaTotp(factorId: String, code: String, tempAccessToken: String? = null): AuthResult =
        withContext(Dispatchers.IO) {
            val token = tempAccessToken ?: storage.getAccessToken()
                ?: return@withContext AuthResult.Failure("Session expired. Please sign in again.")

            val cleanCode = code.filter { it.isDigit() }
            if (cleanCode.length != 6) {
                return@withContext AuthResult.Failure("Enter all 6 digits from your authenticator app.")
            }

            runCatching {
                val challengeReq = Request.Builder()
                    .url("${EmmaConfig.SUPABASE_URL}/auth/v1/factors/$factorId/challenge")
                    .header("apikey", EmmaConfig.SUPABASE_ANON_KEY)
                    .header("Authorization", "Bearer $token")
                    .post("{}".toRequestBody(jsonMedia))
                    .build()

                val challengeId = http.newCall(challengeReq).execute().use { res ->
                    val obj = runCatching { JSONObject(res.body?.string().orEmpty()) }.getOrElse { JSONObject() }
                    if (!res.isSuccessful) {
                        val msg = obj.optString("message").ifBlank { "Could not start 2FA challenge." }
                        return@withContext AuthResult.Failure(msg)
                    }
                    obj.optString("id")
                }

                if (challengeId.isBlank()) {
                    return@withContext AuthResult.Failure("Could not create 2FA challenge.")
                }

                val verifyBody = JSONObject()
                    .put("challenge_id", challengeId)
                    .put("code", cleanCode)
                    .toString()
                    .toRequestBody(jsonMedia)

                val verifyReq = Request.Builder()
                    .url("${EmmaConfig.SUPABASE_URL}/auth/v1/factors/$factorId/verify")
                    .header("apikey", EmmaConfig.SUPABASE_ANON_KEY)
                    .header("Authorization", "Bearer $token")
                    .post(verifyBody)
                    .build()

                http.newCall(verifyReq).execute().use { res ->
                    val obj = runCatching { JSONObject(res.body?.string().orEmpty()) }.getOrElse { JSONObject() }
                    val access = obj.optString("access_token")
                    if (!res.isSuccessful || access.isBlank()) {
                        val msg = obj.optString("error_description")
                            .ifBlank { obj.optString("message") }
                            .ifBlank { "That 6-digit code didn't work. Try the newest code." }
                        return@withContext AuthResult.Failure(msg)
                    }
                    val refresh = obj.optString("refresh_token").ifBlank { storage.getRefreshToken() }
                    val expiresIn = obj.optLong("expires_in", 3600L)
                    val user = parseUser(obj.optJSONObject("user") ?: JSONObject())
                    persistSession(access, refresh, expiresIn, user)
                    AuthResult.Success(user)
                }
            }.getOrElse { e ->
                AuthResult.Failure(e.message ?: "2FA verification failed.")
            }
        }

    suspend fun sendEmailOtp(email: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject()
                .put("email", email.trim())
                .put("create_user", false)
                .toString()
                .toRequestBody(jsonMedia)
            val req = Request.Builder()
                .url("${EmmaConfig.SUPABASE_URL}/auth/v1/otp")
                .header("apikey", EmmaConfig.SUPABASE_ANON_KEY)
                .post(body)
                .build()
            http.newCall(req).execute().use { res ->
                if (!res.isSuccessful) {
                    val obj = runCatching { JSONObject(res.body?.string().orEmpty()) }.getOrElse { JSONObject() }
                    error(obj.optString("error_description").ifBlank { "Could not send login code." })
                }
            }
        }
    }

    suspend fun verifyEmailOtp(email: String, code: String): AuthResult = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject()
                .put("type", "email")
                .put("email", email.trim())
                .put("token", code.trim())
                .toString()
                .toRequestBody(jsonMedia)
            val req = Request.Builder()
                .url("${EmmaConfig.SUPABASE_URL}/auth/v1/verify")
                .header("apikey", EmmaConfig.SUPABASE_ANON_KEY)
                .post(body)
                .build()
            http.newCall(req).execute().use { res ->
                val obj = runCatching { JSONObject(res.body?.string().orEmpty()) }.getOrElse { JSONObject() }
                val access = obj.optString("access_token")
                if (!res.isSuccessful || access.isBlank()) {
                    return@withContext AuthResult.Failure(
                        obj.optString("error_description").ifBlank { "Invalid or expired code." }
                    )
                }
                val refresh = obj.optString("refresh_token").ifBlank { null }
                val expiresIn = obj.optLong("expires_in", 3600L)
                val user = parseUser(obj.optJSONObject("user") ?: JSONObject())
                persistSession(access, refresh, expiresIn, user)
                AuthResult.Success(user)
            }
        }.getOrElse { e ->
            AuthResult.Failure(e.message ?: "Code verification failed.")
        }
    }

    suspend fun signUpWithPassword(email: String, password: String): AuthResult = withContext(Dispatchers.IO) {
        val cleanEmail = email.trim()
        if (cleanEmail.isBlank() || !cleanEmail.contains("@")) {
            return@withContext AuthResult.Failure("Enter a valid email address.")
        }
        if (password.length < 8) {
            return@withContext AuthResult.Failure("Use a password of at least 8 characters.")
        }
        val body = JSONObject()
            .put("email", cleanEmail)
            .put("password", password)
            .toString()
            .toRequestBody(jsonMedia)
        val req = Request.Builder()
            .url("${EmmaConfig.SUPABASE_URL}/auth/v1/signup")
            .header("apikey", EmmaConfig.SUPABASE_ANON_KEY)
            .post(body)
            .build()

        runCatching {
            http.newCall(req).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                val obj = runCatching { JSONObject(raw) }.getOrElse { JSONObject() }
                if (!res.isSuccessful) {
                    val err = obj.optString("error_description")
                        .ifBlank { obj.optString("msg") }
                        .ifBlank { obj.optString("message") }
                        .ifBlank { "Could not create account." }
                    return@withContext AuthResult.Failure(err)
                }
                val access = obj.optString("access_token")
                if (access.isBlank()) {
                    return@withContext AuthResult.Failure("Account created! Check your email to confirm, then sign in.")
                }
                val refresh = obj.optString("refresh_token").ifBlank { null }
                val expiresIn = obj.optLong("expires_in", 3600L)
                val user = parseUser(obj.optJSONObject("user") ?: obj)
                persistSession(access, refresh, expiresIn, user)
                AuthResult.Success(user)
            }
        }.getOrElse { e ->
            AuthResult.Failure(e.message ?: "Network error creating account.")
        }
    }

    /**
     * Completes a "Continue with Google" OAuth deep-link callback (emma://auth-callback#access_token=...)
     * by fetching the verified user profile from Supabase /auth/v1/user and persisting the session.
     */
    suspend fun completeOAuthCallback(uriString: String): AuthResult = withContext(Dispatchers.IO) {
        val parsed = OAuthCallbackParser.parse(uriString)
            ?: return@withContext AuthResult.Failure("Could not read Google sign-in response. Please try again.")
        if (!parsed.error.isNullOrBlank()) {
            return@withContext AuthResult.Failure(parsed.error)
        }
        val accessToken = parsed.accessToken
            ?: return@withContext AuthResult.Failure("Google sign-in did not return a session token.")

        runCatching {
            val req = Request.Builder()
                .url("${EmmaConfig.SUPABASE_URL}/auth/v1/user")
                .header("apikey", EmmaConfig.SUPABASE_ANON_KEY)
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()
            http.newCall(req).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                val obj = runCatching { JSONObject(raw) }.getOrElse { JSONObject() }
                if (!res.isSuccessful) {
                    return@withContext AuthResult.Failure(
                        obj.optString("message").ifBlank { "Could not verify Google account session." }
                    )
                }
                val user = parseUser(obj)
                persistSession(accessToken, parsed.refreshToken, parsed.expiresInSec, user)
                AuthResult.Success(user)
            }
        }.getOrElse { e ->
            AuthResult.Failure(e.message ?: "Network error completing Google sign-in.")
        }
    }

    suspend fun getValidAccessToken(forceRefresh: Boolean = false): String? {
        val token = storage.getAccessToken()
        val jwtExp = decodeJwtExpiryMs(token)
        val effectiveExp = if (jwtExp > 0L) jwtExp else storage.getTokenExpiresAtMs()
        val needsRefresh = forceRefresh ||
            token.isNullOrBlank() ||
            effectiveExp <= 0L ||
            System.currentTimeMillis() > effectiveExp - REFRESH_MARGIN_MS

        if (needsRefresh) {
            val ok = refreshSession()
            if (ok) return storage.getAccessToken()
            if (effectiveExp > 0L && System.currentTimeMillis() >= effectiveExp) {
                return null
            }
        }
        return token
    }

    suspend fun refreshSession(): Boolean = refreshMutex.withLock {
        withContext(Dispatchers.IO) {
            val refresh = storage.getRefreshToken() ?: return@withContext false
            runCatching {
                val body = JSONObject()
                    .put("refresh_token", refresh)
                    .toString()
                    .toRequestBody(jsonMedia)
                val req = Request.Builder()
                    .url("${EmmaConfig.SUPABASE_URL}/auth/v1/token?grant_type=refresh_token")
                    .header("apikey", EmmaConfig.SUPABASE_ANON_KEY)
                    .post(body)
                    .build()
                http.newCall(req).execute().use { res ->
                    val obj = runCatching { JSONObject(res.body?.string().orEmpty()) }.getOrElse { JSONObject() }
                    val access = obj.optString("access_token")
                    if (!res.isSuccessful || access.isBlank()) return@withContext false
                    val nextRefresh = obj.optString("refresh_token").ifBlank { refresh }
                    val expiresIn = obj.optLong("expires_in", 3600L)
                    val existing = storage.getUser()
                    val user = obj.optJSONObject("user")?.let { parseUser(it) } ?: existing
                    persistSession(access, nextRefresh, expiresIn, user)
                    true
                }
            }.getOrDefault(false)
        }
    }

    suspend fun signOut() = withContext(Dispatchers.IO) {
        val token = storage.getAccessToken()
        if (!token.isNullOrBlank()) {
            runCatching {
                val req = Request.Builder()
                    .url("${EmmaConfig.SUPABASE_URL}/auth/v1/logout?scope=local")
                    .header("apikey", EmmaConfig.SUPABASE_ANON_KEY)
                    .header("Authorization", "Bearer $token")
                    .post("{}".toRequestBody(jsonMedia))
                    .build()
                http.newCall(req).execute().close()
            }
        }
        storage.clearAuth()
        runCatching {
            val cm = android.webkit.CookieManager.getInstance()
            cm.setCookie("https://wannlabs.com", WannlabsWebViewSso.CLEAR_SIGNED_IN_COOKIE)
            cm.flush()
        }
    }

    private fun persistSession(
        accessToken: String,
        refreshToken: String?,
        expiresInSec: Long,
        user: AuthUser?
    ) {
        storage.setAccessToken(accessToken)
        if (!refreshToken.isNullOrBlank()) storage.setRefreshToken(refreshToken)
        storage.setTokenExpiresAtMs(computeExpiryMs(accessToken, expiresInSec))
        if (user != null) storage.setUser(user)
    }

    private fun computeExpiryMs(jwt: String, fallbackSec: Long): Long {
        val exp = decodeJwtExpiryMs(jwt)
        return if (exp > 0L) exp else System.currentTimeMillis() + fallbackSec * 1000L
    }

    private fun findVerifiedTotpFactor(factors: JSONArray): String? {
        for (i in 0 until factors.length()) {
            val f = factors.optJSONObject(i) ?: continue
            if (f.optString("factor_type") == "totp" && f.optString("status") == "verified") {
                return f.optString("id").ifBlank { null }
            }
        }
        return null
    }

    private fun parseUser(obj: JSONObject): AuthUser {
        val email = obj.optString("email")
        val meta = obj.optJSONObject("user_metadata") ?: JSONObject()
        val name = meta.optString("full_name")
            .ifBlank { meta.optString("name") }
            .ifBlank { email.substringBefore("@", "User") }
        return AuthUser(
            id = obj.optString("id").ifBlank { "user" },
            email = email,
            name = name
        )
    }

    companion object {
        private const val REFRESH_MARGIN_MS = 180_000L

        fun decodeJwtPayload(token: String?): JSONObject? {
            if (token.isNullOrBlank()) return null
            val parts = token.split(".")
            if (parts.size != 3) return null
            return runCatching {
                val decoded = Base64.getUrlDecoder().decode(parts[1])
                JSONObject(String(decoded, Charsets.UTF_8))
            }.getOrNull()
        }

        fun decodeJwtExpiryMs(token: String?): Long {
            val expSec = decodeJwtPayload(token)?.optLong("exp", 0L) ?: 0L
            return if (expSec > 0L) expSec * 1000L else 0L
        }

        fun decodeJwtClaim(token: String?, key: String): String? =
            decodeJwtPayload(token)?.optString(key)?.ifBlank { null }
    }
}
