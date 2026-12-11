package com.wannlabs.emma.messaging

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class LinkPreviewData(
    val url: String,
    val domain: String,
    val title: String = "",
    val description: String = "",
    val imageUrl: String? = null,
    val siteName: String = "",
    val isDirectImage: Boolean = false,
    val failed: Boolean = false
)

/**
 * Fetches, parses, and caches rich OpenGraph / Twitter Card / direct-image link previews
 * for URLs inside Emma Messages bubbles & the Conversation Links vault.
 * Includes SSRF host protection, size caps, and explicit force-reload support.
 */
class LinkPreviewEngine(baseClient: OkHttpClient) {

    private val client: OkHttpClient = baseClient.newBuilder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val cache = ConcurrentHashMap<String, LinkPreviewData>()

    fun peekCached(url: String): LinkPreviewData? = cache[url]

    fun clearCache() = cache.clear()

    suspend fun fetchPreview(rawUrl: String, forceReload: Boolean = false): LinkPreviewData =
        withContext(Dispatchers.IO) {
            val url = normalizeUrl(rawUrl)
            if (!forceReload) {
                cache[url]?.let { return@withContext it }
            }

            val domain = extractDomain(url)
            if (!isSafePublicPreviewUrl(url)) {
                return@withContext LinkPreviewData(url = url, domain = domain, title = domain, failed = true)
            }

            if (isDirectImageUrl(url)) {
                val direct = LinkPreviewData(
                    url = url,
                    domain = domain,
                    title = url.substringAfterLast('/').substringBefore('?').ifBlank { domain },
                    imageUrl = url,
                    siteName = domain,
                    isDirectImage = true
                )
                cache[url] = direct
                return@withContext direct
            }

            val fetched = runCatching {
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", PREVIEW_UA)
                    .header("Accept", "text/html,application/xhtml+xml,image/*;q=0.8,*/*;q=0.5")
                    .header("DNT", "1")
                    .get()
                    .build()

                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                    val ct = resp.header("Content-Type").orEmpty().lowercase()
                    val finalUrl = resp.request.url.toString()
                    val finalDomain = extractDomain(finalUrl)
                    if (ct.startsWith("image/")) {
                        return@use LinkPreviewData(
                            url = finalUrl,
                            domain = finalDomain,
                            title = finalUrl.substringAfterLast('/').substringBefore('?').ifBlank { finalDomain },
                            imageUrl = finalUrl,
                            siteName = finalDomain,
                            isDirectImage = true
                        )
                    }
                    val bodyStream = resp.body?.byteStream() ?: error("Empty body")
                    val buf = ByteArray(72 * 1024)
                    var total = 0
                    val sb = StringBuilder()
                    while (total < buf.size) {
                        val n = bodyStream.read(buf, total, buf.size - total)
                        if (n <= 0) break
                        total += n
                    }
                    sb.append(String(buf, 0, total, Charsets.UTF_8))
                    parseHtmlPreview(finalUrl, sb.toString())
                }
            }.getOrElse {
                LinkPreviewData(url = url, domain = domain, title = domain, failed = true)
            }

            cache[url] = fetched
            fetched
        }

    companion object {
        private const val PREVIEW_UA =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

        private val URL_REGEX = Regex(
            """(?i)\b((?:https?://|www\.)[^\s<>"')\]}]+)""",
            RegexOption.IGNORE_CASE
        )

        private val IMAGE_EXT_REGEX = Regex("""\.(jpg|jpeg|png|webp|gif|bmp|avif)(\?.*)?$""", RegexOption.IGNORE_CASE)
        private val META_TAG_REGEX = Regex("""<meta\b[^>]*>""", RegexOption.IGNORE_CASE)
        private val ATTR_REGEX = Regex("""([a-zA-Z0-9:_-]+)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))""")
        private val TITLE_TAG_REGEX = Regex("""<title[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

        fun extractUrls(text: String): List<String> {
            if (text.isBlank()) return emptyList()
            return URL_REGEX.findAll(text)
                .map { m ->
                    val raw = m.groupValues[1].trimEnd('.', ',', ';', '!', '?', ':', ')')
                    normalizeUrl(raw)
                }
                .filter { it.isNotBlank() }
                .distinct()
                .toList()
        }

        fun normalizeUrl(raw: String): String {
            val trimmed = raw.trim()
            return if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
                trimmed
            } else {
                "https://$trimmed"
            }
        }

        fun extractDomain(rawUrl: String): String = runCatching {
            URI(rawUrl).host?.removePrefix("www.").orEmpty()
        }.getOrDefault(rawUrl)

        fun isDirectImageUrl(url: String): Boolean = IMAGE_EXT_REGEX.containsMatchIn(url.trim())

        fun isSafePublicPreviewUrl(rawUrl: String): Boolean {
            val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return false
            val scheme = uri.scheme?.lowercase() ?: return false
            if (scheme != "http" && scheme != "https") return false
            val host = uri.host?.lowercase()?.trim() ?: return false
            if (host.isBlank() || host == "localhost" || host.endsWith(".local") || host.endsWith(".internal")) {
                return false
            }
            if (host == "127.0.0.1" || host == "::1" || host == "0.0.0.0" ||
                host.startsWith("10.") || host.startsWith("192.168.") || host.startsWith("169.254.") ||
                Regex("^172\\.(1[6-9]|2\\d|3[0-1])\\.").containsMatchIn(host)
            ) {
                return false
            }
            return host.contains('.')
        }

        fun parseHtmlPreview(pageUrl: String, html: String): LinkPreviewData {
            val domain = extractDomain(pageUrl)
            val meta = mutableMapOf<String, String>()

            META_TAG_REGEX.findAll(html).forEach { m ->
                val tag = m.value
                var key = ""
                var content = ""
                ATTR_REGEX.findAll(tag).forEach { a ->
                    val attrName = a.groupValues[1].lowercase()
                    val attrVal = a.groupValues[2].ifEmpty { a.groupValues[3] }.ifEmpty { a.groupValues[4] }
                    when (attrName) {
                        "property", "name" -> if (key.isBlank()) key = attrVal.lowercase()
                        "content" -> content = attrVal
                    }
                }
                if (key.isNotBlank() && content.isNotBlank() && !meta.containsKey(key)) {
                    meta[key] = decodeHtmlEntities(content).trim()
                }
            }

            val htmlTitle = TITLE_TAG_REGEX.find(html)?.groupValues?.getOrNull(1)
                ?.let { decodeHtmlEntities(it).replace(Regex("\\s+"), " ").trim() }
                .orEmpty()

            val title = (meta["og:title"] ?: meta["twitter:title"] ?: htmlTitle).ifBlank { domain }
            val desc = (meta["og:description"] ?: meta["twitter:description"] ?: meta["description"]).orEmpty()
            val rawImg = meta["og:image"] ?: meta["og:image:secure_url"] ?: meta["twitter:image"] ?: meta["twitter:image:src"]
            val resolvedImg = rawImg?.let { resolveRelativeUrl(pageUrl, it) }
            val siteName = (meta["og:site_name"] ?: domain).ifBlank { domain }

            return LinkPreviewData(
                url = pageUrl,
                domain = domain,
                title = title.take(160),
                description = desc.take(240),
                imageUrl = resolvedImg,
                siteName = siteName.take(60),
                isDirectImage = false,
                failed = false
            )
        }

        fun resolveRelativeUrl(baseUrl: String, candidate: String): String? {
            val trimmed = candidate.trim()
            if (trimmed.isBlank()) return null
            return runCatching {
                val resolved = URI(baseUrl).resolve(trimmed).toString()
                if (resolved.startsWith("http://", true) || resolved.startsWith("https://", true)) resolved else null
            }.getOrNull()
        }

        fun decodeHtmlEntities(raw: String): String = raw
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
    }
}
