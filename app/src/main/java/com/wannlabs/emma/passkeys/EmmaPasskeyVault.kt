package com.wannlabs.emma.passkeys

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.net.URI
import java.nio.ByteBuffer
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.spec.ECGenParameterSpec
import java.util.Locale
import java.util.UUID
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.math.pow

@Serializable
data class VaultPasswordEntry(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val url: String = "",
    val domain: String = "",
    val username: String = "",
    val password: String = "",
    val totpSecret: String = "",
    val notes: String = "",
    val source: String = "emma", // "emma", "google_csv"
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Serializable
data class EmmaPasskeyRecord(
    val id: String = UUID.randomUUID().toString(),
    val rpId: String,
    val rpName: String,
    val userName: String,
    val displayName: String = "",
    val keyAlias: String = "",
    val publicKeyBase64: String = "",
    val createdAtMs: Long = System.currentTimeMillis(),
    val signCount: Int = 0
)

/**
 * Pure JVM-testable vault helpers: Google Password Manager CSV import/export,
 * domain matching for Android Autofill, and RFC 6238 TOTP 6-digit 2FA generator.
 */
object PasskeyVaultHelper {

    fun extractDomain(rawUrlOrHost: String): String {
        val trimmed = rawUrlOrHost.trim()
        if (trimmed.isBlank()) return ""
        val withScheme = if (trimmed.contains("://")) trimmed else "https://$trimmed"
        val host = runCatching { URI(withScheme).host }.getOrNull().orEmpty()
            .ifBlank { trimmed.substringBefore('/').substringBefore(':') }
        return host.lowercase(Locale.US).removePrefix("www.")
    }

    fun matchesDomainOrQuery(entry: VaultPasswordEntry, targetDomainOrPkg: String): Boolean {
        val target = targetDomainOrPkg.trim().lowercase(Locale.US).removePrefix("www.")
        if (target.isBlank()) return false
        val d = entry.domain.ifBlank { extractDomain(entry.url) }.lowercase(Locale.US)
        if (d.isNotBlank() && (d == target || target.endsWith(".$d") || d.endsWith(".$target"))) {
            return true
        }
        val titleLower = entry.title.lowercase(Locale.US)
        val pkgTail = target.substringAfterLast('.')
        return pkgTail.length >= 3 && (titleLower.contains(pkgTail) || d.contains(pkgTail))
    }

    /**
     * Parses real Google Password Manager / Chrome CSV exports:
     * Columns: name,url,username,password,note (handles quoted commas & escaped double-quotes).
     */
    fun parseGooglePasswordsCsv(csvText: String): List<VaultPasswordEntry> {
        val rows = parseCsvRows(csvText)
        if (rows.isEmpty()) return emptyList()
        val header = rows.first().map { it.trim().lowercase(Locale.US) }
        val nameIdx = header.indexOfFirst { it in listOf("name", "title", "service") }
        val urlIdx = header.indexOfFirst { it in listOf("url", "website", "origin", "login_uri") }
        val userIdx = header.indexOfFirst { it in listOf("username", "login_username", "email", "user") }
        val passIdx = header.indexOfFirst { it in listOf("password", "login_password", "pass") }
        val noteIdx = header.indexOfFirst { it in listOf("note", "notes", "extra") }
        val totpIdx = header.indexOfFirst { it in listOf("totp", "login_totp", "otp", "2fa") }

        val startRow = if (urlIdx >= 0 || userIdx >= 0 || passIdx >= 0) 1 else 0
        val out = mutableListOf<VaultPasswordEntry>()
        for (i in startRow until rows.size) {
            val cols = rows[i]
            val url = cols.getOrNull(if (urlIdx >= 0) urlIdx else 1).orEmpty().trim()
            val username = cols.getOrNull(if (userIdx >= 0) userIdx else 2).orEmpty().trim()
            val password = cols.getOrNull(if (passIdx >= 0) passIdx else 3).orEmpty().trim()
            val rawName = cols.getOrNull(if (nameIdx >= 0) nameIdx else 0).orEmpty().trim()
            val note = cols.getOrNull(if (noteIdx >= 0) noteIdx else 4).orEmpty().trim()
            val totp = if (totpIdx >= 0) cols.getOrNull(totpIdx).orEmpty().trim() else ""

            if (url.isBlank() && username.isBlank() && password.isBlank()) continue
            val domain = extractDomain(url.ifBlank { rawName })
            val title = rawName.ifBlank { domain.ifBlank { username.ifBlank { "Account" } } }
            out.add(
                VaultPasswordEntry(
                    title = title,
                    url = url,
                    domain = domain,
                    username = username,
                    password = password,
                    totpSecret = extractTotpSecret(totp),
                    notes = note,
                    source = "google_csv"
                )
            )
        }
        return out
    }

    fun exportToGoogleCsv(entries: List<VaultPasswordEntry>): String {
        val sb = StringBuilder("name,url,username,password,note\n")
        for (e in entries) {
            sb.append(csvEscape(e.title)).append(',')
                .append(csvEscape(e.url.ifBlank { if (e.domain.isNotBlank()) "https://${e.domain}" else "" })).append(',')
                .append(csvEscape(e.username)).append(',')
                .append(csvEscape(e.password)).append(',')
                .append(csvEscape(e.notes)).append('\n')
        }
        return sb.toString()
    }

    private fun csvEscape(value: String): String {
        val needsQuotes = value.contains(',') || value.contains('"') || value.contains('\n') || value.contains('\r')
        if (!needsQuotes) return value
        return "\"${value.replace("\"", "\"\"")}\""
    }

    private fun parseCsvRows(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') {
                        field.append('"')
                        i++
                    } else {
                        inQuotes = false
                    }
                } else {
                    field.append(ch)
                }
            } else {
                when (ch) {
                    '"' -> inQuotes = true
                    ',' -> {
                        row.add(field.toString())
                        field.setLength(0)
                    }
                    '\n' -> {
                        row.add(field.toString())
                        field.setLength(0)
                        if (row.any { it.isNotBlank() }) rows.add(row)
                        row = mutableListOf()
                    }
                    '\r' -> Unit
                    else -> field.append(ch)
                }
            }
            i++
        }
        row.add(field.toString())
        if (row.any { it.isNotBlank() }) rows.add(row)
        return rows
    }

    fun extractTotpSecret(raw: String): String {
        val t = raw.trim()
        if (t.startsWith("otpauth://", ignoreCase = true)) {
            val match = Regex("[?&]secret=([A-Za-z2-7=]+)", RegexOption.IGNORE_CASE).find(t)
            return match?.groupValues?.getOrNull(1).orEmpty().uppercase(Locale.US)
        }
        return t.replace(" ", "").replace("-", "").uppercase(Locale.US)
    }

    /**
     * Generates a standard RFC 6238 6-digit TOTP code (SHA1, 30s window).
     */
    fun generateTotpCode(base32Secret: String, epochSeconds: Long = System.currentTimeMillis() / 1000L): String? {
        val key = decodeBase32(extractTotpSecret(base32Secret)) ?: return null
        if (key.isEmpty()) return null
        val counter = epochSeconds / 30L
        val msg = ByteBuffer.allocate(8).putLong(counter).array()
        val mac = Mac.getInstance("HmacSHA1")
        mac.init(SecretKeySpec(key, "HmacSHA1"))
        val hash = mac.doFinal(msg)
        val offset = hash[hash.size - 1].toInt() and 0x0F
        val binary = ((hash[offset].toInt() and 0x7F) shl 24) or
            ((hash[offset + 1].toInt() and 0xFF) shl 16) or
            ((hash[offset + 2].toInt() and 0xFF) shl 8) or
            (hash[offset + 3].toInt() and 0xFF)
        val otp = binary % 10.0.pow(6).toInt()
        return String.format(Locale.US, "%06d", otp)
    }

    private fun decodeBase32(input: String): ByteArray? {
        val clean = input.trim().uppercase(Locale.US).replace("=", "").replace(" ", "")
        if (clean.isEmpty()) return null
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
        val out = ArrayList<Byte>(clean.length * 5 / 8)
        var buffer = 0
        var bitsLeft = 0
        for (c in clean) {
            val v = alphabet.indexOf(c)
            if (v < 0) return null
            buffer = (buffer shl 5) or v
            bitsLeft += 5
            if (bitsLeft >= 8) {
                out.add(((buffer shr (bitsLeft - 8)) and 0xFF).toByte())
                bitsLeft -= 8
            }
        }
        return out.toByteArray()
    }
}

/**
 * Hardware-backed Android Keystore Passkey & Encrypted Password Vault for Emma.
 */
class EmmaPasskeyVault(context: Context) {
    private val appContext = context.applicationContext
    private val json = Json { ignoreUnknownKeys = true }

    private val prefs: SharedPreferences = runCatching {
        val masterKey = MasterKey.Builder(appContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            appContext,
            PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }.getOrElse {
        appContext.getSharedPreferences("${PREFS_NAME}_fallback", Context.MODE_PRIVATE)
    }

    fun listPasswords(): List<VaultPasswordEntry> {
        val raw = prefs.getString(KEY_PASSWORDS, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<VaultPasswordEntry>>(raw) }
            .getOrDefault(emptyList())
            .sortedBy { it.title.lowercase(Locale.US) }
    }

    fun upsertPassword(entry: VaultPasswordEntry) {
        val clean = entry.copy(
            domain = entry.domain.ifBlank { PasskeyVaultHelper.extractDomain(entry.url.ifBlank { entry.title }) },
            updatedAtMs = System.currentTimeMillis()
        )
        val next = listPasswords().filterNot { it.id == clean.id } + clean
        prefs.edit().putString(KEY_PASSWORDS, json.encodeToString(next)).apply()
    }

    fun importPasswords(imported: List<VaultPasswordEntry>): Int {
        if (imported.isEmpty()) return 0
        val existing = listPasswords().toMutableList()
        var added = 0
        for (item in imported) {
            val duplicate = existing.any {
                it.domain.equals(item.domain, ignoreCase = true) &&
                    it.username.equals(item.username, ignoreCase = true) &&
                    it.password == item.password
            }
            if (!duplicate) {
                existing.add(item)
                added++
            }
        }
        prefs.edit().putString(KEY_PASSWORDS, json.encodeToString(existing)).apply()
        return added
    }

    fun deletePassword(id: String) {
        val next = listPasswords().filterNot { it.id == id }
        prefs.edit().putString(KEY_PASSWORDS, json.encodeToString(next)).apply()
    }

    fun findMatchesForDomainOrPackage(domainOrPkg: String): List<VaultPasswordEntry> =
        listPasswords().filter { PasskeyVaultHelper.matchesDomainOrQuery(it, domainOrPkg) }

    fun listPasskeys(): List<EmmaPasskeyRecord> {
        val raw = prefs.getString(KEY_PASSKEYS, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<EmmaPasskeyRecord>>(raw) }
            .getOrDefault(emptyList())
            .sortedByDescending { it.createdAtMs }
    }

    /**
     * Generates a real hardware-backed EC P-256 (secp256r1 / ES256) keypair inside AndroidKeyStore
     * for FIDO2 / WebAuthn passkey management in Emma Vault.
     */
    fun createHardwarePasskey(rpIdRaw: String, userName: String, displayName: String = ""): Result<EmmaPasskeyRecord> =
        runCatching {
            val rpId = PasskeyVaultHelper.extractDomain(rpIdRaw).ifBlank { rpIdRaw.trim().lowercase(Locale.US) }
            require(rpId.isNotBlank()) { "Site / domain is required" }
            require(userName.isNotBlank()) { "Account email or username is required" }

            val alias = "emma_pk_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val kpg = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore")
            val spec = KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY
            )
                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256)
                .build()
            kpg.initialize(spec)
            val pair = kpg.generateKeyPair()
            val pubB64 = Base64.encodeToString(pair.public.encoded, Base64.NO_WRAP)

            val record = EmmaPasskeyRecord(
                rpId = rpId,
                rpName = rpId.substringBefore('.').replaceFirstChar { it.uppercase() },
                userName = userName.trim(),
                displayName = displayName.trim().ifBlank { userName.trim() },
                keyAlias = alias,
                publicKeyBase64 = pubB64
            )
            val next = listPasskeys() + record
            prefs.edit().putString(KEY_PASSKEYS, json.encodeToString(next)).apply()
            record
        }

    fun deletePasskey(id: String) {
        val existing = listPasskeys()
        val target = existing.firstOrNull { it.id == id }
        if (target != null && target.keyAlias.isNotBlank()) {
            runCatching {
                val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
                if (ks.containsAlias(target.keyAlias)) ks.deleteEntry(target.keyAlias)
            }
        }
        val next = existing.filterNot { it.id == id }
        prefs.edit().putString(KEY_PASSKEYS, json.encodeToString(next)).apply()
    }

    companion object {
        private const val PREFS_NAME = "wannlabs_emma_passkey_vault"
        private const val KEY_PASSWORDS = "vault_passwords_v1"
        private const val KEY_PASSKEYS = "vault_passkeys_v1"
    }
}
