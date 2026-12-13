package com.wannlabs.emma.api

import com.wannlabs.emma.auth.AuthRepository
import com.wannlabs.emma.core.AccountSnapshot
import com.wannlabs.emma.core.AttachmentRef
import com.wannlabs.emma.core.ChatMessage
import com.wannlabs.emma.core.ConversationSummary
import com.wannlabs.emma.core.EmmaConfig
import com.wannlabs.emma.core.MessageRole
import com.wannlabs.emma.core.ModelOption
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.UUID

sealed class StreamEvent {
    data object Thinking : StreamEvent()
    data class Waking(val text: String) : StreamEvent()
    data class Notice(val text: String) : StreamEvent()
    data class Step(val text: String) : StreamEvent()
    data class Delta(val text: String) : StreamEvent()
    data object Reset : StreamEvent()
    data class Confirm(val tool: String, val reason: String, val argsJson: String) : StreamEvent()
    data class Done(
        val id: String?,
        val attachments: List<String>,
        val model: String?
    ) : StreamEvent()
    data class Error(val message: String, val retryable: Boolean = false) : StreamEvent()
}

/**
 * Full Wannlabs Chat client talking to https://build.wannlabs.com/api/wlchat endpoints.
 * Supports live WebSocket streaming (/wlchat/ws) with automatic SSE fallback,
 * tool confirmations, private file attachments, and stateless completions for the UI Agent.
 */
class EmmaChatClient(
    private val auth: AuthRepository,
    private val http: OkHttpClient
) {
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    @Volatile
    private var activeCallCancel: (() -> Unit)? = null

    fun abortActiveTurn() {
        activeCallCancel?.invoke()
        activeCallCancel = null
    }

    suspend fun getAccountSnapshot(): Result<AccountSnapshot> = withContext(Dispatchers.IO) {
        runCatching {
            val obj = authedJson("GET", "/wlchat/me?app=chat")
            val tools = mutableListOf<String>()
            val tArr = obj.optJSONArray("tools") ?: JSONArray()
            for (i in 0 until tArr.length()) tools.add(tArr.optString(i))

            val models = mutableListOf(ModelOption("wannlabs", "Olvie (Wannlabs)", "wannlabs", false))
            val picker = obj.optJSONObject("picker")
            val opts = picker?.optJSONArray("options") ?: JSONArray()
            for (i in 0 until opts.length()) {
                val o = opts.optJSONObject(i) ?: continue
                val id = o.optString("id").ifBlank { continue }
                if (id == "wannlabs") continue
                models.add(
                    ModelOption(
                        id = id,
                        label = o.optString("label").ifBlank { id },
                        provider = o.optString("provider", "byok"),
                        isByok = true
                    )
                )
            }

            AccountSnapshot(
                emmaLane = obj.optString("emmaLane", "standard"),
                points = if (obj.isNull("points")) null else obj.optInt("points"),
                unlimited = obj.optBoolean("unlimited", false),
                outOfPoints = obj.optBoolean("outOfPoints", false),
                tools = tools,
                models = models
            )
        }
    }

    suspend fun listConversations(limit: Int = 40): Result<List<ConversationSummary>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val obj = authedJson("GET", "/wlchat/conversations?limit=$limit")
                val arr = obj.optJSONArray("conversations") ?: JSONArray()
                buildList {
                    for (i in 0 until arr.length()) {
                        val c = arr.optJSONObject(i) ?: continue
                        add(
                            ConversationSummary(
                                id = c.optString("id"),
                                title = c.optString("title").ifBlank { "New chat" },
                                updatedAt = c.optString("updatedAt")
                            )
                        )
                    }
                }
            }
        }

    suspend fun createConversation(): Result<ConversationSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val obj = authedJson("POST", "/wlchat/conversations", JSONObject())
            ConversationSummary(
                id = obj.optString("id"),
                title = obj.optString("title").ifBlank { "New chat" },
                updatedAt = obj.optString("updatedAt")
            )
        }
    }

    suspend fun deleteConversation(convId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            authedJson("DELETE", "/wlchat/conversations/$convId")
            Unit
        }
    }

    suspend fun getMessages(convId: String, limit: Int = 60): Result<List<ChatMessage>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val obj = authedJson("GET", "/wlchat/conversations/$convId/messages?limit=$limit")
                val arr = obj.optJSONArray("messages") ?: JSONArray()
                buildList {
                    for (i in 0 until arr.length()) {
                        val m = arr.optJSONObject(i) ?: continue
                        val role = when (m.optString("role")) {
                            "user" -> MessageRole.USER
                            "assistant" -> MessageRole.ASSISTANT
                            else -> MessageRole.SYSTEM
                        }
                        val attArr = m.optJSONArray("attachments") ?: JSONArray()
                        val atts = buildList {
                            for (j in 0 until attArr.length()) {
                                val ref = attArr.optString(j)
                                if (ref.isNotBlank()) {
                                    add(AttachmentRef(ref = ref, name = ref.substringAfter("/", ref)))
                                }
                            }
                        }
                        add(
                            ChatMessage(
                                id = m.optString("id").ifBlank { UUID.randomUUID().toString() },
                                role = role,
                                content = m.optString("content"),
                                createdAt = m.optString("createdAt"),
                                attachments = atts,
                                modelLabel = m.optString("model").ifBlank { null }
                            )
                        )
                    }
                }
            }
        }

    suspend fun uploadAttachment(
        fileName: String,
        mimeType: String,
        bytes: ByteArray
    ): Result<AttachmentRef> = withContext(Dispatchers.IO) {
        runCatching {
            val token = auth.getValidAccessToken() ?: error("Please sign in first.")
            val reqBody = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart(
                    "file",
                    fileName,
                    bytes.toRequestBody(mimeType.toMediaType())
                )
                .build()

            val req = Request.Builder()
                .url("${EmmaConfig.API_BASE_URL}/me/attachments")
                .header("Authorization", "Bearer $token")
                .post(reqBody)
                .build()

            http.newCall(req).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                val obj = runCatching { JSONObject(raw) }.getOrElse { JSONObject() }
                if (!res.isSuccessful) {
                    error(obj.optString("error").ifBlank { "Upload failed (HTTP ${res.code})" })
                }
                AttachmentRef(
                    ref = obj.optString("ref"),
                    name = obj.optString("name", fileName),
                    mimeType = mimeType
                )
            }
        }
    }

    /**
     * Streams a message turn over /wlchat/ws for lowest latency; falls back cleanly to SSE POST
     * if WebSocket handshake/connection fails.
     */
    suspend fun streamMessage(
        convId: String,
        text: String,
        attachments: List<String> = emptyList(),
        model: String? = null,
        lang: String = "en",
        onEvent: (StreamEvent) -> Unit
    ) = withContext(Dispatchers.IO) {
        val token = auth.getValidAccessToken()
        if (token.isNullOrBlank()) {
            onEvent(StreamEvent.Error("Please sign in to talk to Olvie."))
            return@withContext
        }

        val clientId = UUID.randomUUID().toString()
        val wsOk = runCatching {
            streamViaWebSocket(token, convId, text, attachments, model, lang, clientId, onEvent)
        }.getOrDefault(false)

        if (!wsOk) {
            val body = JSONObject()
                .put("text", text)
                .put("attachments", JSONArray(attachments))
                .put("app", "chat")
                .put("lang", lang)
                .put("clientId", clientId)
                .apply { if (!model.isNullOrBlank() && model != "wannlabs") put("model", model) }
            streamViaSse(token, "/wlchat/conversations/$convId/messages", body, onEvent)
        }
    }

    suspend fun confirmServerTool(
        convId: String,
        approve: Boolean,
        model: String? = null,
        lang: String = "en",
        onEvent: (StreamEvent) -> Unit
    ) = withContext(Dispatchers.IO) {
        val token = auth.getValidAccessToken()
        if (token.isNullOrBlank()) {
            onEvent(StreamEvent.Error("Please sign in first."))
            return@withContext
        }
        val body = JSONObject()
            .put("approve", approve)
            .put("app", "chat")
            .put("lang", lang)
            .apply { if (!model.isNullOrBlank() && model != "wannlabs") put("model", model) }
        streamViaSse(token, "/wlchat/conversations/$convId/confirm", body, onEvent)
    }

    /**
     * Stateless completion used by the Accessibility UI Agent loop so screen-step planning
     * never clutters the user's main conversation history.
     */
    suspend fun completeStateless(
        systemPrompt: String,
        userPrompt: String,
        model: String? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject()
                .put("system", systemPrompt)
                .put("prompt", userPrompt)
                .put("app", "chat")
                .apply { if (!model.isNullOrBlank() && model != "wannlabs") put("model", model) }
            val obj = authedJson("POST", "/wlchat/complete", body)
            obj.optString("text")
        }
    }

    private suspend fun streamViaWebSocket(
        token: String,
        convId: String,
        text: String,
        attachments: List<String>,
        model: String?,
        lang: String,
        clientId: String,
        onEvent: (StreamEvent) -> Unit
    ): Boolean {
        val turnId = UUID.randomUUID().toString()
        val finished = CompletableDeferred<Boolean>()
        var receivedAnyTurnEvent = false
        var socketRef: WebSocket? = null

        val req = Request.Builder().url(EmmaConfig.CHAT_WS_URL).build()
        val listener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                socketRef = webSocket
                val authFrame = JSONObject()
                    .put("type", "auth")
                    .put("token", token)
                    .toString()
                webSocket.send(authFrame)
            }

            override fun onMessage(webSocket: WebSocket, textMsg: String) {
                val obj = runCatching { JSONObject(textMsg) }.getOrNull() ?: return
                when (obj.optString("type")) {
                    "ping" -> webSocket.send(JSONObject().put("type", "pong").toString())
                    "ready" -> {
                        val sendFrame = JSONObject()
                            .put("type", "send")
                            .put("conv", convId)
                            .put("turn", turnId)
                            .put("text", text)
                            .put("attachments", JSONArray(attachments))
                            .put("app", "chat")
                            .put("lang", lang)
                            .put("clientId", clientId)
                            .apply { if (!model.isNullOrBlank() && model != "wannlabs") put("model", model) }
                        webSocket.send(sendFrame.toString())
                    }
                    "ev" -> {
                        receivedAnyTurnEvent = true
                        val evName = obj.optString("event")
                        val data = obj.optJSONObject("data") ?: JSONObject()
                        dispatchEvent(evName, data, onEvent)
                        if (evName == "done" || evName == "end" || evName == "error" || evName == "confirm") {
                            webSocket.close(1000, "turn_complete")
                            finished.complete(true)
                        }
                    }
                    "reject" -> {
                        receivedAnyTurnEvent = true
                        onEvent(StreamEvent.Error(obj.optString("error").ifBlank { "Request rejected." }))
                        webSocket.close(1000, "rejected")
                        finished.complete(true)
                    }
                    "error" -> {
                        if (receivedAnyTurnEvent) {
                            onEvent(StreamEvent.Error(obj.optString("error").ifBlank { "Connection error." }))
                            finished.complete(true)
                        } else {
                            finished.complete(false)
                        }
                        webSocket.close(1000, "err")
                    }
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (!finished.isCompleted) {
                    finished.complete(receivedAnyTurnEvent)
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (!finished.isCompleted) {
                    finished.complete(receivedAnyTurnEvent)
                }
            }
        }

        val ws = http.newWebSocket(req, listener)
        activeCallCancel = {
            runCatching {
                ws.send(JSONObject().put("type", "stop").put("turn", turnId).toString())
                ws.close(1000, "user_stop")
            }
            if (!finished.isCompleted) finished.complete(true)
        }

        return try {
            finished.await()
        } finally {
            activeCallCancel = null
            runCatching { socketRef?.close(1000, "done") }
        }
    }

    private fun streamViaSse(
        token: String,
        path: String,
        body: JSONObject,
        onEvent: (StreamEvent) -> Unit
    ) {
        val req = Request.Builder()
            .url("${EmmaConfig.API_BASE_URL}$path")
            .header("Authorization", "Bearer $token")
            .header("Accept", "text/event-stream")
            .post(body.toString().toRequestBody(jsonMedia))
            .build()

        val call = http.newCall(req)
        activeCallCancel = { call.cancel() }
        try {
            call.execute().use { res ->
                if (!res.isSuccessful || res.body == null) {
                    val raw = res.body?.string().orEmpty()
                    val msg = runCatching { JSONObject(raw).optString("error") }.getOrNull()
                        ?.ifBlank { null } ?: "Olvie couldn't respond (HTTP ${res.code})."
                    onEvent(StreamEvent.Error(msg))
                    return
                }
                val reader = BufferedReader(InputStreamReader(res.body!!.byteStream(), Charsets.UTF_8))
                var currentEvent = ""
                val dataBuf = StringBuilder()

                while (true) {
                    val line = reader.readLine() ?: break
                    when {
                        line.startsWith("event:") -> currentEvent = line.removePrefix("event:").trim()
                        line.startsWith("data:") -> {
                            if (dataBuf.isNotEmpty()) dataBuf.append('\n')
                            dataBuf.append(line.removePrefix("data:").trim())
                        }
                        line.isBlank() -> {
                            if (currentEvent.isNotBlank() && dataBuf.isNotEmpty()) {
                                val data = runCatching { JSONObject(dataBuf.toString()) }
                                    .getOrElse { JSONObject() }
                                dispatchEvent(currentEvent, data, onEvent)
                            }
                            currentEvent = ""
                            dataBuf.setLength(0)
                        }
                    }
                }
            }
        } catch (e: Exception) {
            if (!call.isCanceled()) {
                onEvent(StreamEvent.Error(e.message ?: "Stream interrupted.", retryable = true))
            }
        } finally {
            activeCallCancel = null
        }
    }

    private fun dispatchEvent(event: String, data: JSONObject, onEvent: (StreamEvent) -> Unit) {
        when (event) {
            "thinking" -> onEvent(StreamEvent.Thinking)
            "waking" -> onEvent(StreamEvent.Waking(data.optString("text", "Waking up Olvie…")))
            "notice" -> onEvent(StreamEvent.Notice(data.optString("text")))
            "step" -> onEvent(StreamEvent.Step(data.optString("text")))
            "delta" -> onEvent(StreamEvent.Delta(data.optString("text")))
            "reset" -> onEvent(StreamEvent.Reset)
            "confirm" -> onEvent(
                StreamEvent.Confirm(
                    tool = data.optString("tool"),
                    reason = data.optString("reason"),
                    argsJson = data.optJSONObject("args")?.toString() ?: "{}"
                )
            )
            "done" -> {
                val arr = data.optJSONArray("attachments") ?: JSONArray()
                val atts = buildList {
                    for (i in 0 until arr.length()) {
                        val ref = arr.optString(i)
                        if (ref.isNotBlank()) add(ref)
                    }
                }
                onEvent(
                    StreamEvent.Done(
                        id = data.optString("id").ifBlank { null },
                        attachments = atts,
                        model = data.optString("model").ifBlank { null }
                    )
                )
            }
            "error" -> onEvent(
                StreamEvent.Error(
                    message = data.optString("error").ifBlank { "Something went wrong." },
                    retryable = data.optBoolean("retry", false)
                )
            )
        }
    }

    private suspend fun authedJson(method: String, path: String, body: JSONObject? = null): JSONObject {
        suspend fun execute(token: String): Response {
            val builder = Request.Builder()
                .url("${EmmaConfig.API_BASE_URL}$path")
                .header("Authorization", "Bearer $token")
            when (method) {
                "GET" -> builder.get()
                "DELETE" -> builder.delete()
                "POST" -> builder.post((body ?: JSONObject()).toString().toRequestBody(jsonMedia))
                "PATCH" -> builder.patch((body ?: JSONObject()).toString().toRequestBody(jsonMedia))
            }
            return http.newCall(builder.build()).execute()
        }

        var token = auth.getValidAccessToken() ?: error("Sign in required.")
        var res = execute(token)
        if (res.code == 401) {
            res.close()
            token = auth.getValidAccessToken(forceRefresh = true) ?: error("Session expired. Please sign in again.")
            res = execute(token)
        }
        res.use { r ->
            val raw = r.body?.string().orEmpty()
            val obj = runCatching { JSONObject(raw) }.getOrElse { JSONObject() }
            if (!r.isSuccessful) {
                error(obj.optString("error").ifBlank { "HTTP ${r.code}" })
            }
            return obj
        }
    }

    fun rawAttachmentUrl(ref: String): String =
        "${EmmaConfig.API_BASE_URL}/me/attachments/raw?ref=${java.net.URLEncoder.encode(ref, "UTF-8")}"
}
