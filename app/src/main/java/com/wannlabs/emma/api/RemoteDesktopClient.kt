package com.wannlabs.emma.api

import android.os.Build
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
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.TimeUnit

data class DiscoveredDesktop(
    val name: String,
    val url: String,
    val autoPair: Boolean = false
)

data class RemotePairResult(
    val token: String,
    val machineName: String,
    val workspacePath: String
)

sealed class RemoteChatEvent {
    data class Step(val text: String) : RemoteChatEvent()
    data class Tool(val tool: String, val result: String) : RemoteChatEvent()
    data class Delta(val text: String) : RemoteChatEvent()
    data object Reset : RemoteChatEvent()
    data class Done(val text: String) : RemoteChatEvent()
    data class Error(val message: String) : RemoteChatEvent()
}

/**
 * Connects Emma Android in Remote Mode to a Standalone Desktop Emma instance
 * over LAN, Tailscale, or HTTPS tunnel (default port 4747).
 */
class RemoteDesktopClient(
    private val storage: SecureStorage,
    private val http: OkHttpClient
) {
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val pairMutex = Mutex()
    private val pairingHttp: OkHttpClient by lazy {
        http.newBuilder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .callTimeout(12, TimeUnit.SECONDS)
            .build()
    }

    /**
     * Checks the user's Wannlabs cloud account metadata for an active Emma Desktop
     * Remote Mode session — works on 5G, any Wi-Fi, and behind any desktop firewall!
     */
    suspend fun discoverCloudDesktop(wannlabsToken: String): DiscoveredDesktop? =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url("${EmmaConfig.SUPABASE_URL}/auth/v1/user")
                    .header("apikey", EmmaConfig.SUPABASE_ANON_KEY)
                    .header("Authorization", "Bearer $wannlabsToken")
                    .get()
                    .build()
                http.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) return@use null
                    val obj = JSONObject(res.body?.string().orEmpty())
                    val meta = obj.optJSONObject("user_metadata") ?: return@use null
                    val remote = meta.optJSONObject("emma_desktop_remote") ?: return@use null
                    if (!remote.optBoolean("enabled", false)) return@use null
                    val url = remote.optString("url").trim()
                    if (!url.startsWith("https://")) return@use null
                    val name = remote.optString("name").ifBlank { "Olvie Desktop" }
                    DiscoveredDesktop(name = name, url = url, autoPair = true)
                }
            }.getOrNull()
        }

    /**
     * Broadcasts a UDP discovery beacon on the local Wi-Fi network to find Standalone
     * Desktop Emma automatically without requiring the user to type an IP address.
     */
    suspend fun discoverLocalDesktop(timeoutMs: Int = 1800): DiscoveredDesktop? =
        withContext(Dispatchers.IO) {
            runCatching {
                DatagramSocket().use { socket ->
                    socket.broadcast = true
                    socket.soTimeout = timeoutMs
                    val probe = "EMMA_DISCOVER_V1".toByteArray(Charsets.UTF_8)
                    val packet = DatagramPacket(
                        probe,
                        probe.size,
                        InetAddress.getByName("255.255.255.255"),
                        4748
                    )
                    socket.send(packet)

                    val buf = ByteArray(1024)
                    val reply = DatagramPacket(buf, buf.size)
                    socket.receive(reply)
                    val json = JSONObject(String(reply.data, 0, reply.length, Charsets.UTF_8))
                    if (json.optString("type") != "EMMA_DESKTOP_HERE") return@use null
                    val host = reply.address.hostAddress ?: return@use null
                    val port = json.optInt("port", 4747)
                    val name = json.optString("name").ifBlank { "Olvie Desktop" }
                    val autoPair = json.optBoolean("autoPair", false)
                    DiscoveredDesktop(name = name, url = "http://$host:$port", autoPair = autoPair)
                }
            }.getOrNull()
        }

    suspend fun autoPairWithAccount(
        rawUrl: String,
        wannlabsToken: String,
        deviceName: String = defaultDeviceName()
    ): Result<RemotePairResult> = pairMutex.withLock {
        withContext(Dispatchers.IO) {
            runCatching {
                val baseUrl = normalizeHostUrl(rawUrl) ?: error("Invalid desktop address.")
                val body = buildAutoPairBody(
                    wannlabsToken = wannlabsToken,
                    deviceName = deviceName,
                    deviceId = storage.getOrCreateDeviceId(),
                    previousToken = storage.getRemoteDesktopToken()
                )
                val req = Request.Builder()
                    .url("$baseUrl/api/remote/auto-pair")
                    .post(body.toString().toRequestBody(jsonMedia))
                    .build()
                http.newCall(req).execute().use { res ->
                    val raw = res.body?.string().orEmpty()
                    val obj = runCatching { JSONObject(raw) }.getOrElse { JSONObject() }
                    if (!res.isSuccessful) {
                        error(obj.optString("error").ifBlank { "Auto-connect failed (HTTP ${res.code})" })
                    }
                    val token = obj.optString("token").ifBlank { error("No token returned.") }
                    val machineName = obj.optString("machineName").ifBlank { "Olvie Desktop" }
                    val workspace = obj.optString("workspacePath")
                    storage.setRemoteDesktopUrl(baseUrl)
                    storage.setRemoteDesktopToken(token)
                    storage.setRemoteDesktopName(machineName)
                    storage.setRemoteModeEnabled(true)
                    RemotePairResult(token, machineName, workspace)
                }
            }
        }
    }

    suspend fun pair(
        rawUrl: String,
        code: String,
        deviceName: String = defaultDeviceName()
    ): Result<RemotePairResult> = pairWithCandidates(listOf(rawUrl), code, deviceName)

    /**
     * Pairs with Desktop Emma by trying one or more prioritized candidate URLs
     * (for example, Anywhere HTTPS tunnel first, then local Wi-Fi LAN fallback).
     * Stops immediately on explicit HTTP 403 rejection (invalid/expired code or remote disabled).
     */
    suspend fun pairWithCandidates(
        candidateUrls: List<String>,
        code: String,
        deviceName: String = defaultDeviceName()
    ): Result<RemotePairResult> = pairMutex.withLock {
        withContext(Dispatchers.IO) {
            runCatching {
                val urls = normalizeCandidateUrls(candidateUrls)
                if (urls.isEmpty()) {
                    error("Enter a valid Olvie Desktop address (e.g. http://192.168.1.42:4747).")
                }
                val cleanCode = code.filter { it.isDigit() }
                if (cleanCode.length != 6) {
                    error("Enter the 6-digit pairing code shown in Olvie Desktop.")
                }

                val body = buildManualPairBody(
                    code = cleanCode,
                    deviceName = deviceName,
                    deviceId = storage.getOrCreateDeviceId(),
                    previousToken = storage.getRemoteDesktopToken()
                )

                var lastError = "Couldn't reach Olvie Desktop."
                for (baseUrl in urls) {
                    val attempt = tryPairEndpoint(baseUrl, body)
                    if (attempt.result != null) {
                        val res = attempt.result
                        storage.setRemoteDesktopUrl(baseUrl)
                        storage.setRemoteDesktopToken(res.token)
                        storage.setRemoteDesktopName(res.machineName)
                        storage.setRemoteModeEnabled(true)
                        return@runCatching res
                    }
                    lastError = attempt.errorMessage ?: lastError
                    if (attempt.terminal) {
                        error(lastError)
                    }
                }
                error(lastError)
            }
        }
    }

    private data class PairAttempt(
        val result: RemotePairResult? = null,
        val errorMessage: String? = null,
        val terminal: Boolean = false
    )

    private fun tryPairEndpoint(baseUrl: String, body: JSONObject): PairAttempt {
        return try {
            val req = Request.Builder()
                .url("$baseUrl/api/remote/pair")
                .post(body.toString().toRequestBody(jsonMedia))
                .build()
            pairingHttp.newCall(req).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                val obj = runCatching { JSONObject(raw) }.getOrElse { JSONObject() }
                if (!res.isSuccessful) {
                    val msg = obj.optString("error").ifBlank { "Pairing failed (HTTP ${res.code})" }
                    return PairAttempt(errorMessage = msg, terminal = res.code == 403)
                }
                val token = obj.optString("token").ifBlank {
                    return PairAttempt(errorMessage = "Desktop returned no token.")
                }
                val machineName = obj.optString("machineName")
                    .removeSuffix(".local")
                    .ifBlank { "Olvie Desktop" }
                val workspace = obj.optString("workspacePath")
                PairAttempt(result = RemotePairResult(token, machineName, workspace))
            }
        } catch (e: Exception) {
            PairAttempt(errorMessage = "Couldn't reach Olvie Desktop: ${e.message ?: "network error"}")
        }
    }

    suspend fun notifyUnpair(rawUrl: String?, token: String?): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val baseUrl = rawUrl?.let { normalizeHostUrl(it) } ?: return@runCatching
                val cleanToken = token?.trim()?.ifBlank { null } ?: return@runCatching
                val body = JSONObject().put("deviceId", storage.getOrCreateDeviceId())
                val req = Request.Builder()
                    .url("$baseUrl/api/remote/unpair")
                    .header("Authorization", "Bearer $cleanToken")
                    .post(body.toString().toRequestBody(jsonMedia))
                    .build()
                http.newCall(req).execute().use { /* best-effort revocation on desktop */ }
            }
        }

    suspend fun runCommand(command: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = storage.getRemoteDesktopUrl()?.ifBlank { null } ?: error("Not paired with Olvie Desktop.")
            val token = storage.getRemoteDesktopToken()?.ifBlank { null } ?: error("Not paired with Olvie Desktop.")
            val req = Request.Builder()
                .url("$baseUrl/api/remote/exec")
                .header("Authorization", "Bearer $token")
                .post(JSONObject().put("command", command).toString().toRequestBody(jsonMedia))
                .build()
            http.newCall(req).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                val obj = runCatching { JSONObject(raw) }.getOrElse { JSONObject() }
                if (!res.isSuccessful) error(obj.optString("error").ifBlank { "HTTP ${res.code}" })
                val stdout = obj.optString("stdout")
                val stderr = obj.optString("stderr")
                val code = obj.optInt("exitCode", 0)
                buildString {
                    if (stdout.isNotBlank()) appendLine(stdout.trimEnd())
                    if (stderr.isNotBlank()) appendLine(stderr.trimEnd())
                    if (isBlank()) append("Command exited with code $code.")
                }.trim()
            }
        }
    }

    suspend fun streamRemoteChat(
        prompt: String,
        wannlabsToken: String?,
        model: String?,
        onEvent: (RemoteChatEvent) -> Unit
    ) = withContext(Dispatchers.IO) {
        val baseUrl = storage.getRemoteDesktopUrl()?.ifBlank { null }
        val token = storage.getRemoteDesktopToken()?.ifBlank { null }
        if (baseUrl == null || token == null) {
            onEvent(RemoteChatEvent.Error("Not paired with Olvie Desktop. Tap the Desktop icon to pair."))
            return@withContext
        }

        val body = JSONObject()
            .put("prompt", prompt)
            .apply {
                if (!wannlabsToken.isNullOrBlank()) put("wannlabsToken", wannlabsToken)
                if (!model.isNullOrBlank() && model != "wannlabs") put("model", model)
            }

        val req = Request.Builder()
            .url("$baseUrl/api/remote/chat")
            .header("Authorization", "Bearer $token")
            .header("Accept", "text/event-stream")
            .post(body.toString().toRequestBody(jsonMedia))
            .build()

        try {
            http.newCall(req).execute().use { res ->
                if (!res.isSuccessful || res.body == null) {
                    val raw = res.body?.string().orEmpty()
                    val msg = runCatching { JSONObject(raw).optString("error") }.getOrNull()?.ifBlank { null }
                        ?: "Olvie Desktop unreachable (HTTP ${res.code})."
                    onEvent(RemoteChatEvent.Error(msg))
                    return@withContext
                }
                val reader = BufferedReader(InputStreamReader(res.body!!.byteStream(), Charsets.UTF_8))
                var eventName = ""
                val dataBuf = StringBuilder()

                while (true) {
                    val line = reader.readLine() ?: break
                    when {
                        line.startsWith("event:") -> eventName = line.removePrefix("event:").trim()
                        line.startsWith("data:") -> {
                            if (dataBuf.isNotEmpty()) dataBuf.append('\n')
                            dataBuf.append(line.removePrefix("data:").trim())
                        }
                        line.isBlank() -> {
                            if (eventName.isNotBlank() && dataBuf.isNotEmpty()) {
                                val obj = runCatching { JSONObject(dataBuf.toString()) }.getOrElse { JSONObject() }
                                when (eventName) {
                                    "step" -> onEvent(RemoteChatEvent.Step(obj.optString("text")))
                                    "tool" -> onEvent(RemoteChatEvent.Tool(obj.optString("tool"), obj.optString("result")))
                                    "delta" -> onEvent(RemoteChatEvent.Delta(obj.optString("text")))
                                    "reset" -> onEvent(RemoteChatEvent.Reset)
                                    "done" -> onEvent(RemoteChatEvent.Done(obj.optString("text")))
                                    "error" -> onEvent(RemoteChatEvent.Error(obj.optString("message", "Desktop error")))
                                }
                            }
                            eventName = ""
                            dataBuf.setLength(0)
                        }
                    }
                }
            }
        } catch (e: Exception) {
            onEvent(RemoteChatEvent.Error("Couldn't reach Olvie Desktop: ${e.message}"))
        }
    }

    companion object {
        fun normalizeHostUrl(raw: String): String? {
            val trimmed = raw.trim().trimEnd('/')
            if (trimmed.isBlank()) return null
            val withScheme = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                trimmed
            } else {
                "http://$trimmed"
            }
            return if (withScheme.startsWith("http://") || withScheme.startsWith("https://")) withScheme else null
        }

        fun normalizeCandidateUrls(rawUrls: List<String>): List<String> {
            val seen = LinkedHashSet<String>()
            for (raw in rawUrls) {
                val normalized = normalizeHostUrl(raw) ?: continue
                seen.add(normalized)
            }
            return seen.toList()
        }

        fun formatDeviceName(manufacturer: String?, model: String?): String {
            val cleanModel = model?.trim().orEmpty()
            val cleanMfg = manufacturer?.trim().orEmpty()
            if (cleanModel.isBlank() && cleanMfg.isBlank()) return "Olvie Android"
            val combined = when {
                cleanModel.isBlank() -> cleanMfg
                cleanMfg.isBlank() -> cleanModel
                cleanModel.startsWith(cleanMfg, ignoreCase = true) -> cleanModel
                else -> "${cleanMfg.replaceFirstChar { it.uppercase() }} $cleanModel"
            }
            return combined.replace(Regex("\\s+"), " ").trim().take(60).ifBlank { "Olvie Android" }
        }

        fun defaultDeviceName(): String = formatDeviceName(Build.MANUFACTURER, Build.MODEL)

        internal fun buildAutoPairBody(
            wannlabsToken: String,
            deviceName: String,
            deviceId: String,
            previousToken: String?
        ): JSONObject = JSONObject()
            .put("wannlabsToken", wannlabsToken)
            .put("deviceName", deviceName)
            .put("deviceId", deviceId)
            .apply {
                if (!previousToken.isNullOrBlank()) put("previousToken", previousToken)
            }

        internal fun buildManualPairBody(
            code: String,
            deviceName: String,
            deviceId: String,
            previousToken: String?
        ): JSONObject = JSONObject()
            .put("code", code)
            .put("deviceName", deviceName)
            .put("deviceId", deviceId)
            .apply {
                if (!previousToken.isNullOrBlank()) put("previousToken", previousToken)
            }
    }
}
