package com.wannlabs.emma.security

import android.app.KeyguardManager
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.nio.ByteBuffer
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class DeviceEncryptionStatus(
    val fbeState: String,
    val fbeType: String,
    val contentsCipher: String,
    val filenamesCipher: String,
    val metadataEncrypted: Boolean,
    val deviceLockSecured: Boolean,
    val strongBoxAvailable: Boolean,
    val dpmEncryptionStatus: Int,
    val vaultReady: Boolean,
    val vaultFileCount: Int,
    val vaultTotalBytes: Long
) {
    val isHardwareEncrypted: Boolean
        get() = fbeState.equals("encrypted", ignoreCase = true) ||
            dpmEncryptionStatus == DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE ||
            dpmEncryptionStatus == DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE_PER_USER ||
            dpmEncryptionStatus == DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE_DEFAULT_KEY

    val summaryLabel: String
        get() = when {
            isHardwareEncrypted && deviceLockSecured -> "Hardware FBE Encrypted · PIN/Biometric Bound"
            isHardwareEncrypted -> "Hardware FBE Active · Set Lock PIN to Bind Key"
            vaultReady -> "AES-256-GCM Storage Vault Active"
            else -> "Storage Encryption Pending Setup"
        }
}

data class VaultEntryInfo(
    val name: String,
    val sizeBytes: Long,
    val updatedAtMs: Long
)

/**
 * Hardware File-Based Encryption (FBE v2) auditor & StrongBox/TEE-backed
 * AES-256-GCM Encrypted Storage Vault for Wannamia OS.
 */
object WannamiaStorageEncryption {

    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val VAULT_KEY_ALIAS = "wannamia_storage_vault_aes256_v1"
    private const val VAULT_DIR_NAME = "wannamia_encrypted_vault"
    private const val VAULT_MAGIC = 0x574D5631 // "WMV1"
    private const val GCM_IV_LEN = 12
    private const val GCM_TAG_BITS = 128

    fun inspect(context: Context): DeviceEncryptionStatus {
        val dpm = context.getSystemService(DevicePolicyManager::class.java)
        val km = context.getSystemService(KeyguardManager::class.java)
        val fbeState = getProp("ro.crypto.state").ifBlank { "unknown" }
        val fbeType = getProp("ro.crypto.type").ifBlank { "file" }
        val contentsCipher = getProp("ro.crypto.volume.contents_mode").ifBlank { "aes-256-xts" }
        val filenamesCipher = getProp("ro.crypto.volume.filenames_mode").ifBlank { "aes-256-cts" }
        val dmDefaultKey = getProp("ro.crypto.dm_default_key.options_format.version").isNotBlank() ||
            getProp("ro.crypto.metadata.enabled").equals("true", ignoreCase = true)
        val strongBox = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_STRONGBOX_KEYSTORE)
        val dpmStatus = runCatching { dpm?.storageEncryptionStatus ?: DevicePolicyManager.ENCRYPTION_STATUS_UNSUPPORTED }
            .getOrDefault(DevicePolicyManager.ENCRYPTION_STATUS_UNSUPPORTED)
        val lockSecured = runCatching { km?.isDeviceSecure == true }.getOrDefault(false)

        val entries = listVaultEntries(context)
        val vaultReady = runCatching { hasOrCreateHardwareKey(strongBox) != null }.getOrDefault(false)

        return DeviceEncryptionStatus(
            fbeState = fbeState,
            fbeType = fbeType,
            contentsCipher = contentsCipher,
            filenamesCipher = filenamesCipher,
            metadataEncrypted = dmDefaultKey,
            deviceLockSecured = lockSecured,
            strongBoxAvailable = strongBox,
            dpmEncryptionStatus = dpmStatus,
            vaultReady = vaultReady,
            vaultFileCount = entries.size,
            vaultTotalBytes = entries.sumOf { it.sizeBytes }
        )
    }

    /**
     * Launches Android's native Device Lock PIN / Hardware Encryption key-binding flow.
     * On FBE devices (Android 10-16), setting a Lock Screen PIN/Password binds the hardware
     * Credential-Encrypted (CE) /data/user/0 key to the user's secret in TEE/StrongBox.
     */
    fun openDeviceEncryptionOrLockSetup(context: Context): Boolean {
        val intents = listOf(
            Intent(DevicePolicyManager.ACTION_SET_NEW_PASSWORD),
            Intent(DevicePolicyManager.ACTION_START_ENCRYPTION),
            Intent(Settings.ACTION_SECURITY_SETTINGS)
        )
        for (intent in intents) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { context.startActivity(intent); true }.getOrDefault(false)) {
                return true
            }
        }
        return false
    }

    fun vaultDirectory(context: Context): File =
        File(context.filesDir, VAULT_DIR_NAME).apply { mkdirs() }

    fun listVaultEntries(context: Context): List<VaultEntryInfo> {
        val dir = vaultDirectory(context)
        return dir.listFiles()
            ?.filter { it.isFile && it.name.endsWith(".wvault") }
            ?.sortedByDescending { it.lastModified() }
            ?.map {
                VaultEntryInfo(
                    name = it.name.removeSuffix(".wvault"),
                    sizeBytes = it.length(),
                    updatedAtMs = it.lastModified()
                )
            }
            .orEmpty()
    }

    fun encryptToVault(context: Context, entryName: String, plaintext: ByteArray): Result<File> = runCatching {
        val safeName = sanitizeName(entryName)
        val strongBox = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_STRONGBOX_KEYSTORE)
        val key = hasOrCreateHardwareKey(strongBox)
            ?: error("Hardware AndroidKeyStore AES-256 key unavailable")
        val encrypted = encryptWithKey(key, plaintext)
        val target = File(vaultDirectory(context), "$safeName.wvault")
        target.writeBytes(encrypted)
        target
    }

    fun decryptFromVault(context: Context, entryName: String): Result<ByteArray> = runCatching {
        val safeName = sanitizeName(entryName)
        val target = File(vaultDirectory(context), "$safeName.wvault")
        require(target.isFile) { "Vault entry not found: $safeName" }
        val strongBox = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_STRONGBOX_KEYSTORE)
        val key = hasOrCreateHardwareKey(strongBox)
            ?: error("Hardware AndroidKeyStore AES-256 key unavailable")
        decryptWithKey(key, target.readBytes())
    }

    fun deleteVaultEntry(context: Context, entryName: String): Boolean {
        val safeName = sanitizeName(entryName)
        val target = File(vaultDirectory(context), "$safeName.wvault")
        if (!target.isFile) return false
        // Overwrite ciphertext before unlink
        runCatching { target.writeBytes(ByteArray(target.length().toInt().coerceAtMost(65_536))) }
        return target.delete()
    }

    /** Pure JVM-testable AES-256-GCM envelope encoder (`WMV1` magic + 12-byte IV + ciphertext+tag). */
    fun encryptWithKey(key: SecretKey, plaintext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        // Use caller-supplied IV only for non-AndroidKeyStore keys; AndroidKeyStore generates IV internally
        val iv: ByteArray
        val ciphertext: ByteArray
        if (key.encoded != null) {
            iv = ByteArray(GCM_IV_LEN).also { SecureRandom().nextBytes(it) }
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            ciphertext = cipher.doFinal(plaintext)
        } else {
            cipher.init(Cipher.ENCRYPT_MODE, key)
            iv = cipher.iv
            ciphertext = cipher.doFinal(plaintext)
        }
        require(iv.size == GCM_IV_LEN) { "Unexpected GCM IV length: ${iv.size}" }
        val out = ByteBuffer.allocate(4 + GCM_IV_LEN + ciphertext.size)
        out.putInt(VAULT_MAGIC)
        out.put(iv)
        out.put(ciphertext)
        return out.array()
    }

    /** Pure JVM-testable AES-256-GCM envelope decoder with authentication tag verification. */
    fun decryptWithKey(key: SecretKey, envelope: ByteArray): ByteArray {
        require(envelope.size > 4 + GCM_IV_LEN + 16) { "Corrupted or truncated vault payload" }
        val buf = ByteBuffer.wrap(envelope)
        val magic = buf.int
        require(magic == VAULT_MAGIC) { "Invalid Wannamia vault header" }
        val iv = ByteArray(GCM_IV_LEN)
        buf.get(iv)
        val ciphertext = ByteArray(buf.remaining())
        buf.get(ciphertext)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(ciphertext)
    }

    private fun hasOrCreateHardwareKey(tryStrongBox: Boolean): SecretKey? {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        (ks.getKey(VAULT_KEY_ALIAS, null) as? SecretKey)?.let { return it }

        fun generate(useStrongBox: Boolean): SecretKey {
            val kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
            val spec = KeyGenParameterSpec.Builder(
                VAULT_KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setKeySize(256)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .apply {
                    if (useStrongBox && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        setIsStrongBoxBacked(true)
                    }
                }
                .build()
            kg.init(spec)
            return kg.generateKey()
        }

        return if (tryStrongBox) {
            runCatching { generate(true) }.getOrElse { generate(false) }
        } else {
            generate(false)
        }
    }

    private fun sanitizeName(raw: String): String =
        raw.trim().replace(Regex("[^a-zA-Z0-9._-]"), "_").take(80).ifBlank { "vault_item" }

    private fun getProp(key: String): String = runCatching {
        val cls = Class.forName("android.os.SystemProperties")
        val method = cls.getMethod("get", String::class.java, String::class.java)
        (method.invoke(null, key, "") as? String).orEmpty().trim()
    }.getOrDefault("")
}
