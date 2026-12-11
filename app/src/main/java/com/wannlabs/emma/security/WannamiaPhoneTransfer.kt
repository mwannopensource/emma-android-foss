package com.wannlabs.emma.security

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import androidx.core.content.FileProvider
import com.wannlabs.emma.core.EmmaApp
import com.wannlabs.emma.core.WannamiaOsRuntime
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class TransferExportResult(
    val file: File,
    val pairingPin: String,
    val sha256Short: String,
    val bytesWritten: Int
)

data class TransferPayloadSummary(
    val sourceModel: String,
    val sourceOs: String,
    val exportedAtMs: Long,
    val wannlabsEmail: String,
    val themeAccent: String,
    val controlCenterEnabled: Boolean
)

/**
 * End-to-end AES-256-GCM encrypted Phone-to-Phone migration for Wannamia OS.
 * Zero Google Cloud / zero Google One dependency: exports an authenticated PBKDF2 + AES-256-GCM
 * `.wannamia-transfer` bundle protected by a 6-digit Pairing PIN that transfers over USB-C,
 * Local Wi-Fi / LAN, Bluetooth, or Nearby Share.
 */
object WannamiaPhoneTransfer {

    private const val MAGIC = 0x574D5431 // "WMT1"
    private const val SALT_LEN = 16
    private const val IV_LEN = 12
    private const val PBKDF2_ITERS = 120_000
    private const val KEY_BITS = 256
    private const val GCM_TAG_BITS = 128

    fun generatePairingPin(): String {
        val n = SecureRandom().nextInt(900_000) + 100_000
        return n.toString()
    }

    fun exportEncryptedBundle(context: Context, pin: String = generatePairingPin()): Result<TransferExportResult> = runCatching {
        require(pin.length >= 6) { "Pairing PIN must be at least 6 digits" }
        val container = EmmaApp.containerOf(context.applicationContext)
        val storage = container.storage
        val launcherCfg = storage.getLauncherConfig()
        val shadeCfg = storage.getControlCenterConfig()
        val osInfo = WannamiaOsRuntime.inspect(context)

        val payload = JSONObject().apply {
            put("schema", "wannamia-transfer-v1")
            put("exportedAtMs", System.currentTimeMillis())
            put("sourceModel", "${Build.MANUFACTURER} ${Build.MODEL}".trim())
            put("sourceOs", WannamiaOsRuntime.formatOsVersionLabel(osInfo, Build.VERSION.RELEASE, Build.VERSION.SDK_INT))
            put("wannlabsEmail", storage.getUser()?.email.orEmpty())
            put("themeAccent", launcherCfg.accentTheme)
            put("iconShape", launcherCfg.iconShape)
            put("controlCenterEnabled", shadeCfg.enabled)
            put("replaceNativeShade", shadeCfg.replaceNativeShade)
            put("edgeZone", shadeCfg.edgeZone)
            put("defaultStoreRepo", "https://store.wannlabs.com/stores/official/index.json")
        }

        val encrypted = encryptTransferPayload(payload.toString().toByteArray(Charsets.UTF_8), pin)
        val outDir = File(
            context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: context.filesDir,
            "WannamiaTransfer"
        ).apply { mkdirs() }
        val outFile = File(outDir, "wannamia-phone-backup-${System.currentTimeMillis()}.wannamia-transfer")
        outFile.writeBytes(encrypted)

        val digest = MessageDigest.getInstance("SHA-256").digest(encrypted)
        val shortHash = digest.take(6).joinToString("") { "%02x".format(it) }

        TransferExportResult(
            file = outFile,
            pairingPin = pin,
            sha256Short = shortHash,
            bytesWritten = encrypted.size
        )
    }

    fun importEncryptedBundle(context: Context, encryptedBytes: ByteArray, pin: String): Result<TransferPayloadSummary> = runCatching {
        val plain = decryptTransferPayload(encryptedBytes, pin)
        val json = JSONObject(String(plain, Charsets.UTF_8))
        require(json.optString("schema") == "wannamia-transfer-v1") { "Unsupported transfer archive version" }

        val storage = EmmaApp.containerOf(context.applicationContext).storage
        val curLauncher = storage.getLauncherConfig()
        val curShade = storage.getControlCenterConfig()
        storage.setLauncherConfig(
            curLauncher.copy(
                accentTheme = json.optString("themeAccent", curLauncher.accentTheme),
                iconShape = json.optString("iconShape", curLauncher.iconShape)
            )
        )
        storage.setControlCenterConfig(
            curShade.copy(
                enabled = json.optBoolean("controlCenterEnabled", curShade.enabled),
                replaceNativeShade = json.optBoolean("replaceNativeShade", curShade.replaceNativeShade),
                edgeZone = json.optString("edgeZone", curShade.edgeZone)
            )
        )

        TransferPayloadSummary(
            sourceModel = json.optString("sourceModel", "Previous Phone"),
            sourceOs = json.optString("sourceOs", "Android"),
            exportedAtMs = json.optLong("exportedAtMs", 0L),
            wannlabsEmail = json.optString("wannlabsEmail", ""),
            themeAccent = json.optString("themeAccent", "ember"),
            controlCenterEnabled = json.optBoolean("controlCenterEnabled", true)
        )
    }

    fun listExportedBundles(context: Context): List<File> {
        val outDir = File(
            context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: context.filesDir,
            "WannamiaTransfer"
        )
        return outDir.listFiles()
            ?.filter { it.isFile && it.name.endsWith(".wannamia-transfer") }
            ?.sortedByDescending { it.lastModified() }
            .orEmpty()
    }

    fun shareBundle(context: Context, file: File): Boolean = runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val share = Intent(Intent.ACTION_SEND).apply {
            type = "application/octet-stream"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Wannamia Encrypted Phone Transfer")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(share, "Send Encrypted Phone Backup").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    }.getOrDefault(false)

    /** Pure JVM-testable PBKDF2-HMAC-SHA256 + AES-256-GCM transfer envelope encryption. */
    fun encryptTransferPayload(plaintext: ByteArray, pin: String): ByteArray {
        require(pin.isNotBlank()) { "PIN required" }
        val rng = SecureRandom()
        val salt = ByteArray(SALT_LEN).also { rng.nextBytes(it) }
        val iv = ByteArray(IV_LEN).also { rng.nextBytes(it) }
        val key = deriveKey(pin, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val ciphertext = cipher.doFinal(plaintext)

        val out = ByteBuffer.allocate(4 + SALT_LEN + IV_LEN + ciphertext.size)
        out.putInt(MAGIC)
        out.put(salt)
        out.put(iv)
        out.put(ciphertext)
        return out.array()
    }

    /** Pure JVM-testable PBKDF2-HMAC-SHA256 + AES-256-GCM transfer envelope decryption. */
    fun decryptTransferPayload(envelope: ByteArray, pin: String): ByteArray {
        require(envelope.size > 4 + SALT_LEN + IV_LEN + 16) { "Invalid transfer file size" }
        val buf = ByteBuffer.wrap(envelope)
        require(buf.int == MAGIC) { "Not a Wannamia encrypted transfer file" }
        val salt = ByteArray(SALT_LEN).also { buf.get(it) }
        val iv = ByteArray(IV_LEN).also { buf.get(it) }
        val ciphertext = ByteArray(buf.remaining()).also { buf.get(it) }
        val key = deriveKey(pin, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(ciphertext)
    }

    private fun deriveKey(pin: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(pin.toCharArray(), salt, PBKDF2_ITERS, KEY_BITS)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val raw = factory.generateSecret(spec).encoded
        return SecretKeySpec(raw, "AES")
    }
}
