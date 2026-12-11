package com.wannlabs.emma.api

import com.wannlabs.emma.auth.AuthRepository
import com.wannlabs.emma.core.CalendarEventItem
import com.wannlabs.emma.core.EmmaConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

/**
 * Direct Wannlabs Calendar v1 API client so Emma can inspect schedule & create events/Meet links.
 */
class WannlabsCalendarClient(
    private val auth: AuthRepository,
    private val http: OkHttpClient
) {
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    suspend fun listItems(fromIso: String, toIso: String): Result<List<CalendarEventItem>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val token = auth.getValidAccessToken() ?: error("Sign in first.")
                val url = "${EmmaConfig.CALENDAR_BASE_URL}/items?from=${
                    URLEncoder.encode(fromIso, "UTF-8")
                }&to=${URLEncoder.encode(toIso, "UTF-8")}"
                val req = Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer $token")
                    .get()
                    .build()
                http.newCall(req).execute().use { res ->
                    val raw = res.body?.string().orEmpty()
                    val obj = runCatching { JSONObject(raw) }.getOrElse { JSONObject() }
                    if (!res.isSuccessful) error(obj.optString("error").ifBlank { "HTTP ${res.code}" })
                    val arr = obj.optJSONArray("items") ?: JSONArray()
                    buildList {
                        for (i in 0 until arr.length()) {
                            val it = arr.optJSONObject(i) ?: continue
                            add(
                                CalendarEventItem(
                                    id = it.optString("id"),
                                    title = it.optString("title", "Untitled"),
                                    startIso = it.optString("start"),
                                    endIso = it.optString("end").ifBlank { null },
                                    location = it.optString("location").ifBlank { null },
                                    meetUrl = it.optString("meetUrl").ifBlank { null },
                                    notes = it.optString("notes").ifBlank { null }
                                )
                            )
                        }
                    }
                }
            }
        }

    suspend fun createEvent(
        title: String,
        startIso: String,
        endIso: String? = null,
        location: String? = null,
        notes: String? = null,
        addMeet: Boolean = false
    ): Result<CalendarEventItem> = withContext(Dispatchers.IO) {
        runCatching {
            val token = auth.getValidAccessToken() ?: error("Sign in first.")
            val body = JSONObject()
                .put("kind", "event")
                .put("title", title)
                .put("start", startIso)
                .put("addMeet", addMeet)
                .apply {
                    if (!endIso.isNullOrBlank()) put("end", endIso)
                    if (!location.isNullOrBlank()) put("location", location)
                    if (!notes.isNullOrBlank()) put("notes", notes)
                }
            val req = Request.Builder()
                .url("${EmmaConfig.CALENDAR_BASE_URL}/items")
                .header("Authorization", "Bearer $token")
                .post(body.toString().toRequestBody(jsonMedia))
                .build()
            http.newCall(req).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                val obj = runCatching { JSONObject(raw) }.getOrElse { JSONObject() }
                if (!res.isSuccessful) error(obj.optString("error").ifBlank { "HTTP ${res.code}" })
                val item = obj.optJSONObject("item") ?: obj
                CalendarEventItem(
                    id = item.optString("id"),
                    title = item.optString("title", title),
                    startIso = item.optString("start", startIso),
                    endIso = item.optString("end").ifBlank { endIso },
                    location = item.optString("location").ifBlank { location },
                    meetUrl = item.optString("meetUrl").ifBlank { null },
                    notes = item.optString("notes").ifBlank { notes }
                )
            }
        }
    }
}
