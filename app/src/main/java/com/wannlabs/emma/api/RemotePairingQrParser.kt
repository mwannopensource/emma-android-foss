package com.wannlabs.emma.api

import org.json.JSONObject
import java.net.URI
import java.net.URLDecoder

data class ParsedPairingQr(
    val code: String,
    val candidateUrls: List<String>,
    val machineName: String? = null
)

/**
 * Pure parser for Emma Desktop pairing QR codes.
 *
 * Supports:
 * - Compact deep link URI: `emma://pair?v=1&c=166894&u=https%3A%2F%2F...&l=http%3A%2F%2F...&n=MacBook`
 * - Long query parameter aliases: `code`, `url`, `tunnel`, `lan`, `name`
 * - JSON fallback payload: `{"code":"166894","url":"https://...","lan":"http://...","name":"MacBook"}`
 */
object RemotePairingQrParser {

    private val SIX_DIGITS = Regex("^\\d{6}$")

    fun parse(raw: String?): ParsedPairingQr? {
        val text = raw?.trim().orEmpty()
        if (text.isBlank()) return null

        return when {
            text.startsWith("emma://", ignoreCase = true) -> parseDeepLink(text)
            text.startsWith("{") -> parseJson(text)
            else -> null
        }
    }

    private fun parseDeepLink(raw: String): ParsedPairingQr? {
        val uri = runCatching { URI(raw) }.getOrNull() ?: return null
        if (!uri.scheme.equals("emma", ignoreCase = true)) return null
        val host = uri.host?.lowercase().orEmpty()
        val path = uri.path?.lowercase().orEmpty()
        if (host != "pair" && path != "/pair") return null

        val params = parseQueryParams(uri.rawQuery.orEmpty())
        val code = firstNonBlank(params["c"], params["code"])?.filter { it.isDigit() }.orEmpty()
        if (!SIX_DIGITS.matches(code)) return null

        val urls = collectCandidateUrls(
            params["u"],
            params["url"],
            params["tunnel"],
            params["l"],
            params["lan"]
        )
        if (urls.isEmpty()) return null

        val name = cleanMachineName(firstNonBlank(params["n"], params["name"]))
        return ParsedPairingQr(code = code, candidateUrls = urls, machineName = name)
    }

    private fun parseJson(raw: String): ParsedPairingQr? {
        val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val code = firstNonBlank(obj.optString("code"), obj.optString("c"))
            ?.filter { it.isDigit() }
            .orEmpty()
        if (!SIX_DIGITS.matches(code)) return null

        val urls = collectCandidateUrls(
            obj.optString("url"),
            obj.optString("u"),
            obj.optString("tunnel"),
            obj.optString("lan"),
            obj.optString("l")
        )
        if (urls.isEmpty()) return null

        val name = cleanMachineName(firstNonBlank(obj.optString("name"), obj.optString("n")))
        return ParsedPairingQr(code = code, candidateUrls = urls, machineName = name)
    }

    private fun parseQueryParams(rawQuery: String): Map<String, String> {
        if (rawQuery.isBlank()) return emptyMap()
        val map = LinkedHashMap<String, String>()
        for (pair in rawQuery.split('&')) {
            if (pair.isBlank()) continue
            val idx = pair.indexOf('=')
            val rawKey = if (idx >= 0) pair.substring(0, idx) else pair
            val rawVal = if (idx >= 0) pair.substring(idx + 1) else ""
            val key = decodeComponent(rawKey).trim().lowercase()
            val value = decodeComponent(rawVal).trim()
            if (key.isNotEmpty() && !map.containsKey(key)) {
                map[key] = value
            }
        }
        return map
    }

    private fun decodeComponent(raw: String): String =
        runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw)

    private fun collectCandidateUrls(vararg rawCandidates: String?): List<String> {
        val result = ArrayList<String>(rawCandidates.size)
        for (candidate in rawCandidates) {
            val normalized = sanitizeCandidateUrl(candidate) ?: continue
            if (!result.contains(normalized)) {
                result.add(normalized)
            }
        }
        return result
    }

    internal fun sanitizeCandidateUrl(raw: String?): String? {
        val trimmed = raw?.trim()?.trimEnd('/').orEmpty()
        if (trimmed.isBlank()) return null
        if (!trimmed.startsWith("http://", ignoreCase = true) &&
            !trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return null
        }
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null
        val host = uri.host?.trim()?.lowercase().orEmpty()
        if (host.isBlank() || isUnreachableLocalHost(host)) return null
        val portPart = if (uri.port > 0) ":${uri.port}" else ""
        return "$scheme://$host$portPart"
    }

    private fun isUnreachableLocalHost(host: String): Boolean {
        if (host == "localhost" || host == "::1" || host == "0.0.0.0") return true
        if (host.startsWith("127.") || host.startsWith("169.254.")) return true
        return false
    }

    private fun cleanMachineName(raw: String?): String? {
        val cleaned = raw
            ?.trim()
            ?.removeSuffix(".local")
            ?.replace(Regex("\\s+"), " ")
            ?.trim()
            ?.take(60)
            .orEmpty()
        return cleaned.ifBlank { null }
    }

    private fun firstNonBlank(vararg values: String?): String? =
        values.firstOrNull { !it.isNullOrBlank() }?.trim()
}
