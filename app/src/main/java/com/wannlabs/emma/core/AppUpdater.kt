package com.wannlabs.emma.core

import android.app.PendingIntent
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

data class AppUpdateRelease(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val sha256: String,
    val notes: String
)

data class ManagedWannlabsApp(
    val key: String,
    val displayName: String,
    val packageName: String,
    val manifestUrl: String
)

data class ManagedAppUpdate(
    val app: ManagedWannlabsApp,
    val installedVersionCode: Long,
    val installedVersionName: String,
    val release: AppUpdateRelease
) {
    fun uniqueVersionKey(): String = "${app.key}:${release.versionCode}"
}

sealed interface UpdateCheckResult {
    data class Available(val release: AppUpdateRelease) : UpdateCheckResult
    data class UpToDate(val currentVersionName: String) : UpdateCheckResult
    data class Error(val message: String) : UpdateCheckResult
}

sealed interface UpdateDownloadResult {
    data class Ready(val apkFile: File, val fromCache: Boolean) : UpdateDownloadResult
    data class Error(val message: String) : UpdateDownloadResult
}

sealed interface UpdateInstallResult {
    data object LaunchedInstaller : UpdateInstallResult
    data object NeedsUnknownSourcesPermission : UpdateInstallResult
    data class Error(val message: String) : UpdateInstallResult
}

/**
 * Direct HTTPS self-updater & multi-app Wannlabs APK update manager (zero Play Store required).
 * - Checks Emma Android + any installed Wannlabs native apps (Wannlabs Mail, Wannlabs Calendar)
 * - Streams APKs atomically to cacheDir/updates with SHA-256 verification and cache reuse
 * - Launches Android's native package installer via FileProvider (with Unknown Sources helper)
 */
class AppUpdater(
    private val httpClient: OkHttpClient,
    private val manifestUrl: String = DEFAULT_MANIFEST_URL
) {

    fun canRequestPackageInstalls(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    fun openUnknownSourcesSettings(context: Context): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
        true
    }.getOrDefault(false)

    suspend fun checkForUpdate(
        currentVersionCode: Int,
        currentVersionName: String,
        targetManifestUrl: String = manifestUrl
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("$targetManifestUrl?t=${System.currentTimeMillis()}")
                .header("Cache-Control", "no-cache")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext UpdateCheckResult.Error("Update check failed (HTTP ${resp.code})")
                }
                val body = resp.body?.string().orEmpty()
                val release = parseManifest(body)
                    ?: return@withContext UpdateCheckResult.Error("Invalid update manifest")
                if (release.versionCode > currentVersionCode) {
                    UpdateCheckResult.Available(release)
                } else {
                    UpdateCheckResult.UpToDate(currentVersionName)
                }
            }
        }.getOrElse { err ->
            UpdateCheckResult.Error(err.message ?: "Network unavailable")
        }
    }

    /**
     * Checks Emma itself plus every installed native Wannlabs app (Mail, Calendar) for newer releases.
     */
    suspend fun checkAllManagedUpdates(context: Context): List<ManagedAppUpdate> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val found = mutableListOf<ManagedAppUpdate>()
        for (app in MANAGED_WANNLABS_APPS) {
            val pkgInfo = runCatching { pm.getPackageInfo(app.packageName, 0) }.getOrNull() ?: continue
            val installedCode = PackageInfoCompat.getLongVersionCode(pkgInfo)
            val installedName = pkgInfo.versionName ?: installedCode.toString()
            val res = checkForUpdate(
                currentVersionCode = installedCode.toInt(),
                currentVersionName = installedName,
                targetManifestUrl = app.manifestUrl
            )
            if (res is UpdateCheckResult.Available && res.release.versionCode.toLong() > installedCode) {
                found.add(ManagedAppUpdate(app, installedCode, installedName, res.release))
            }
        }
        found
    }

    /**
     * Downloads and SHA-256 verifies an APK into cacheDir/updates (reusing an already-verified
     * cached file when present). Never launches UI so it is safe for silent background pre-download.
     */
    suspend fun downloadVerifiedApk(
        context: Context,
        release: AppUpdateRelease,
        appKey: String = "emma",
        onProgress: (Float) -> Unit = {}
    ): UpdateDownloadResult = withContext(Dispatchers.IO) {
        if (!release.apkUrl.startsWith("https://")) {
            return@withContext UpdateDownloadResult.Error("Refusing non-HTTPS APK URL")
        }

        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        val safeKey = appKey.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val safeVer = release.versionName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val apkFile = File(updatesDir, "${safeKey}-update-${safeVer}.apk")

        // Reuse verified cached APK if already downloaded
        if (apkFile.isFile && apkFile.length() > 1024L && verifyFileSha256(apkFile, release.sha256)) {
            withContext(Dispatchers.Main) { onProgress(1f) }
            return@withContext UpdateDownloadResult.Ready(apkFile, fromCache = true)
        }

        // Remove older cached APKs for the same app key
        updatesDir.listFiles()?.forEach { old ->
            if (old.name.startsWith("${safeKey}-update-") && old.absolutePath != apkFile.absolutePath) {
                runCatching { old.delete() }
            }
        }

        val tmpFile = File(updatesDir, "${safeKey}-update-${safeVer}.apk.tmp")
        runCatching {
            val req = Request.Builder().url(release.apkUrl).build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Download failed (HTTP ${resp.code})")
                val body = resp.body ?: error("Empty response body")
                val total = body.contentLength()
                val digest = MessageDigest.getInstance("SHA-256")
                var readTotal = 0L
                val buf = ByteArray(16 * 1024)

                body.byteStream().use { input ->
                    FileOutputStream(tmpFile).use { output ->
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            output.write(buf, 0, n)
                            digest.update(buf, 0, n)
                            readTotal += n
                            if (total > 0L) {
                                val pct = (readTotal.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                                withContext(Dispatchers.Main) { onProgress(pct) }
                            }
                        }
                    }
                }

                val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
                if (release.sha256.isNotBlank() && !actualSha.equals(release.sha256.trim(), ignoreCase = true)) {
                    tmpFile.delete()
                    error("APK checksum verification failed")
                }
                if (apkFile.exists()) apkFile.delete()
                if (!tmpFile.renameTo(apkFile)) {
                    tmpFile.copyTo(apkFile, overwrite = true)
                    tmpFile.delete()
                }
            }
            withContext(Dispatchers.Main) { onProgress(1f) }
            UpdateDownloadResult.Ready(apkFile, fromCache = false)
        }.getOrElse { err ->
            runCatching { tmpFile.delete() }
            UpdateDownloadResult.Error(err.message ?: "Download failed")
        }
    }

    /**
     * Installs a verified cached APK using Android's modern [PackageInstaller.Session] API
     * (reliable on Android 12–16 / targetSdk 35, avoids FileProvider staging bugs, enables
     * zero-tap silent updates once Emma is Installer of Record via USER_ACTION_NOT_REQUIRED,
     * and falls back cleanly to FileProvider ACTION_VIEW if Session creation fails).
     */
    suspend fun installVerifiedApk(
        context: Context,
        apkFile: File,
        appLabel: String = "Olvie",
        targetPackageName: String? = null,
        promptUnknownSourcesSettings: Boolean = true
    ): UpdateInstallResult = withContext(Dispatchers.IO) {
        if (!canRequestPackageInstalls(context)) {
            if (promptUnknownSourcesSettings) {
                withContext(Dispatchers.Main) { openUnknownSourcesSettings(context) }
            }
            return@withContext UpdateInstallResult.NeedsUnknownSourcesPermission
        }
        if (!apkFile.isFile || apkFile.length() <= 0L) {
            return@withContext UpdateInstallResult.Error("Downloaded APK is missing")
        }

        // Primary path: Android PackageInstaller.Session (sanctioned API for Android 12-16)
        val sessionResult = runCatching {
            val installer = context.packageManager.packageInstaller
            // Abandon stale uncommitted sessions left from interrupted attempts
            runCatching {
                installer.mySessions.forEach { info ->
                    if (!info.isActive) runCatching { installer.abandonSession(info.sessionId) }
                }
            }
            val archivePackageName = runCatching {
                @Suppress("DEPRECATION")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    context.packageManager.getPackageArchiveInfo(
                        apkFile.absolutePath,
                        PackageManager.PackageInfoFlags.of(0)
                    )?.packageName
                } else {
                    context.packageManager.getPackageArchiveInfo(apkFile.absolutePath, 0)?.packageName
                }
            }.getOrNull()
            val resolvedPackageName = resolveSessionPackageName(archivePackageName, targetPackageName)
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setSize(apkFile.length())
                if (!resolvedPackageName.isNullOrBlank()) {
                    setAppPackageName(resolvedPackageName)
                }
                setInstallReason(PackageManager.INSTALL_REASON_USER)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    setPackageSource(PackageInstaller.PACKAGE_SOURCE_STORE)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    runCatching { setRequestUpdateOwnership(true) }
                }
            }
            val sessionId = installer.createSession(params)
            installer.openSession(sessionId).use { session ->
                apkFile.inputStream().use { input ->
                    session.openWrite("base.apk", 0, apkFile.length()).use { output ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            output.write(buf, 0, n)
                        }
                        session.fsync(output)
                    }
                }
                // Explicit BroadcastReceiver intent required with FLAG_MUTABLE on Android 14+ (API 34+)
                val callbackIntent = Intent(context, UpdateInstallResultReceiver::class.java).apply {
                    action = UpdateInstallResultReceiver.ACTION_INSTALL_RESULT
                    putExtra(UpdateInstallResultReceiver.EXTRA_APP_LABEL, appLabel)
                }
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
                val pi = PendingIntent.getBroadcast(context, sessionId, callbackIntent, flags)
                session.commit(pi.intentSender)
            }
            UpdateInstallResult.LaunchedInstaller
        }

        if (sessionResult.isSuccess) {
            return@withContext sessionResult.getOrThrow()
        }

        // Fallback path if OEM ROM rejects PackageInstaller.Session
        withContext(Dispatchers.Main) {
            runCatching {
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
                val installIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/vnd.android.package-archive")
                    clipData = ClipData.newRawUri("apk", uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(installIntent)
                UpdateInstallResult.LaunchedInstaller
            }.getOrElse { err ->
                UpdateInstallResult.Error(
                    sessionResult.exceptionOrNull()?.message ?: err.message ?: "Could not open installer"
                )
            }
        }
    }

    suspend fun downloadAndInstall(
        context: Context,
        release: AppUpdateRelease,
        appKey: String = "emma",
        appLabel: String = "Olvie",
        targetPackageName: String? = context.packageName,
        promptUnknownSourcesSettings: Boolean = true,
        onProgress: (Float) -> Unit
    ): UpdateInstallResult {
        if (!canRequestPackageInstalls(context) && promptUnknownSourcesSettings) {
            withContext(Dispatchers.Main) { openUnknownSourcesSettings(context) }
            return UpdateInstallResult.NeedsUnknownSourcesPermission
        }
        return when (val dl = downloadVerifiedApk(context, release, appKey, onProgress)) {
            is UpdateDownloadResult.Error -> UpdateInstallResult.Error(dl.message)
            is UpdateDownloadResult.Ready -> installVerifiedApk(
                context = context,
                apkFile = dl.apkFile,
                appLabel = appLabel,
                targetPackageName = targetPackageName,
                promptUnknownSourcesSettings = promptUnknownSourcesSettings
            )
        }
    }

    companion object {
        const val DEFAULT_MANIFEST_URL = "https://wannlabs.com/downloads/emma-android-update.json"
        const val MAIL_MANIFEST_URL = "https://wannlabs.com/downloads/mail-android-update.json"
        const val CALENDAR_MANIFEST_URL = "https://wannlabs.com/downloads/calendar-android-update.json"
        const val DEFAULT_AUTO_CHECK_INTERVAL_MS = 15L * 60L * 1000L

        val MANAGED_WANNLABS_APPS: List<ManagedWannlabsApp> = listOf(
            ManagedWannlabsApp("emma", "Olvie", "com.wannlabs.emma", DEFAULT_MANIFEST_URL),
            ManagedWannlabsApp("mail", "Wannlabs Mail", EmmaConfig.WANNLABS_MAIL_PACKAGE, MAIL_MANIFEST_URL),
            ManagedWannlabsApp("calendar", "Wannlabs Calendar", EmmaConfig.WANNLABS_CALENDAR_PACKAGE, CALENDAR_MANIFEST_URL)
        )

        fun shouldCheckForUpdates(
            nowMs: Long,
            lastCheckedMs: Long,
            minIntervalMs: Long = DEFAULT_AUTO_CHECK_INTERVAL_MS,
            force: Boolean = false
        ): Boolean = force || lastCheckedMs <= 0L || (nowMs - lastCheckedMs) >= minIntervalMs

        fun verifyFileSha256(file: File, expectedSha256: String): Boolean {
            if (expectedSha256.isBlank()) return file.isFile && file.length() > 0L
            return runCatching {
                val digest = MessageDigest.getInstance("SHA-256")
                file.inputStream().use { input ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        digest.update(buf, 0, n)
                    }
                }
                val actual = digest.digest().joinToString("") { "%02x".format(it) }
                actual.equals(expectedSha256.trim(), ignoreCase = true)
            }.getOrDefault(false)
        }

        fun resolveSessionPackageName(
            archivePackageName: String?,
            fallbackTargetPackageName: String?
        ): String? {
            val fromArchive = archivePackageName?.trim()?.takeIf { it.isNotEmpty() }
            if (fromArchive != null) return fromArchive
            val fallback = fallbackTargetPackageName?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            // Avoid INSTALL_FAILED_INVALID_APK when a .debug build installs a release APK
            return if (fallback.endsWith(".debug")) null else fallback
        }

        fun formatInstallFailure(status: Int, rawMessage: String): String = when (status) {
            PackageInstaller.STATUS_FAILURE_BLOCKED ->
                "Install blocked by device policy — on GrapheneOS / Android 15+, open App Info → ⋮ → Allow restricted settings"
            PackageInstaller.STATUS_FAILURE_ABORTED -> "Update cancelled"
            PackageInstaller.STATUS_FAILURE_INVALID -> "Invalid APK package"
            PackageInstaller.STATUS_FAILURE_CONFLICT -> "Signing conflict — uninstall older conflicting build first"
            PackageInstaller.STATUS_FAILURE_STORAGE -> "Not enough free storage space"
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> "Incompatible with this Android version"
            else -> rawMessage.trim().ifBlank { "Install failed (code $status)" }
        }

        fun parseManifest(rawJson: String): AppUpdateRelease? {
            return runCatching {
                val obj = JSONObject(rawJson)
                val code = obj.optInt("versionCode", 0)
                val name = obj.optString("versionName", "").trim()
                val url = obj.optString("apkUrl", "").trim()
                val sha = obj.optString("sha256", "").trim()
                val notes = obj.optString("notes", "").trim()
                if (code <= 0 || name.isEmpty() || url.isEmpty()) return null
                AppUpdateRelease(code, name, url, sha, notes)
            }.getOrNull()
        }
    }
}
