package com.wannlabs.emma.core

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings

/**
 * Capabilities guarded by Android 13-16 Enhanced Confirmation Mode (ECM) / Restricted Settings
 * on GrapheneOS and AOSP when an APK is sideloaded outside a system-allowlisted store.
 */
enum class RestrictedCapability(
    val title: String,
    val roleLabel: String
) {
    DEFAULT_SMS("Default SMS & MMS", "default SMS app"),
    DEFAULT_DIALER("Default Phone", "default Phone app"),
    CALL_SCREENING("Caller ID & Spam", "Caller ID & spam app"),
    NOTIFICATION_ACCESS("Notification Access", "Notification Access"),
    ACCESSIBILITY("UI Agent Accessibility", "Accessibility"),
    OVERLAY("Display Over Other Apps", "Display over other apps"),
    INSTALL_UNKNOWN_APPS("Install Unknown Apps", "Install unknown apps"),
    SMS_CALL_PERMISSIONS("SMS & Call Log Permissions", "SMS & Call Log permissions")
}

data class InstallProvenanceSnapshot(
    val apiLevel: Int,
    val installerPackage: String?,
    val packageSource: Int,
    val isLikelySideloaded: Boolean,
    val isGrapheneOrHardenedOs: Boolean
) {
    val isRestrictedSettingsApplicable: Boolean
        get() = apiLevel >= Build.VERSION_CODES.TIRAMISU && (isLikelySideloaded || isGrapheneOrHardenedOs)
}

/**
 * Inspects APK install provenance and builds sanctioned Android App Info / Default Apps intents
 * so users on GrapheneOS & Android 13-16 can unlock "Allow restricted settings" in one tap.
 */
object RestrictedSettingsHelper {

    const val SOURCE_UNSPECIFIED = 0
    const val SOURCE_OTHER = 1
    const val SOURCE_STORE = 2
    const val SOURCE_LOCAL_FILE = 3
    const val SOURCE_DOWNLOADED_FILE = 4

    private val PRELOADED_TRUSTED_STORES = setOf(
        "com.android.vending",
        "com.sec.android.app.samsungapps",
        "com.amazon.venezia"
    )

    private val GRAPHENE_MARKER_PACKAGES = listOf(
        "app.grapheneos.apps",
        "app.grapheneos.info",
        "app.grapheneos.camera",
        "app.vanadium.browser"
    )

    fun inspectProvenance(context: Context): InstallProvenanceSnapshot {
        val api = Build.VERSION.SDK_INT
        val pm = context.packageManager
        var installerPkg: String? = null
        var pkgSource = SOURCE_UNSPECIFIED

        runCatching {
            if (api >= Build.VERSION_CODES.R) {
                val info = pm.getInstallSourceInfo(context.packageName)
                installerPkg = info.installingPackageName ?: info.initiatingPackageName
                if (api >= Build.VERSION_CODES.TIRAMISU) {
                    pkgSource = info.packageSource
                }
            } else {
                @Suppress("DEPRECATION")
                installerPkg = pm.getInstallerPackageName(context.packageName)
            }
        }

        val graphene = detectGrapheneOs(context)
        val sideloaded = isSideloadedSource(api, installerPkg, pkgSource)
        return InstallProvenanceSnapshot(
            apiLevel = api,
            installerPackage = installerPkg,
            packageSource = pkgSource,
            isLikelySideloaded = sideloaded,
            isGrapheneOrHardenedOs = graphene
        )
    }

    fun isSideloadedSource(
        apiLevel: Int,
        installerPackage: String?,
        packageSource: Int
    ): Boolean {
        if (apiLevel < 33) return false
        if (packageSource == SOURCE_DOWNLOADED_FILE || packageSource == SOURCE_LOCAL_FILE) {
            return true
        }
        val normalized = installerPackage?.trim().orEmpty()
        if (normalized.isEmpty()) return true
        if (normalized in PRELOADED_TRUSTED_STORES && packageSource == SOURCE_STORE) {
            return false
        }
        return true
    }

    fun isCapabilityGuardedByEcm(apiLevel: Int, capability: RestrictedCapability): Boolean =
        when (capability) {
            RestrictedCapability.ACCESSIBILITY,
            RestrictedCapability.NOTIFICATION_ACCESS -> apiLevel >= 33
            RestrictedCapability.DEFAULT_SMS,
            RestrictedCapability.DEFAULT_DIALER,
            RestrictedCapability.CALL_SCREENING,
            RestrictedCapability.OVERLAY,
            RestrictedCapability.INSTALL_UNKNOWN_APPS,
            RestrictedCapability.SMS_CALL_PERMISSIONS -> apiLevel >= 35
        }

    fun shouldShowUnlockDialogAfterDenial(
        apiLevel: Int,
        capability: RestrictedCapability,
        isGrantedNow: Boolean,
        installerPackage: String?,
        packageSource: Int,
        isGrapheneOs: Boolean = false
    ): Boolean {
        if (isGrantedNow || apiLevel < 33) return false
        val sideloaded = isSideloadedSource(apiLevel, installerPackage, packageSource)
        if (!sideloaded && !isGrapheneOs) return false
        return isCapabilityGuardedByEcm(apiLevel, capability) || isGrapheneOs || apiLevel >= 33
    }

    fun shouldShowInlineRestrictedHint(
        snapshot: InstallProvenanceSnapshot,
        capability: RestrictedCapability,
        isGrantedNow: Boolean
    ): Boolean {
        if (isGrantedNow || !snapshot.isRestrictedSettingsApplicable) return false
        return isCapabilityGuardedByEcm(snapshot.apiLevel, capability) || snapshot.isGrapheneOrHardenedOs
    }

    fun unlockStepsFor(
        capability: RestrictedCapability,
        isGrapheneOs: Boolean
    ): List<String> {
        val osLabel = if (isGrapheneOs) "GrapheneOS" else "Android"
        return listOf(
            "Tap \"Open Olvie App Info\" below to jump straight to Olvie's system App info screen.",
            "Tap the ⋮ menu (top-right) → \"Allow restricted settings\" — or scroll down and turn on \"Allow restricted settings\" — then confirm your PIN/fingerprint.",
            "Return to Olvie and tap \"Try Again\" to set Olvie as your ${capability.roleLabel}. ($osLabel keeps this unlocked permanently once allowed.)"
        )
    }

    fun createAppInfoIntent(context: Context): Intent =
        Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun createDefaultAppsSettingsIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun openAppInfo(context: Context): Boolean =
        runCatching {
            context.startActivity(createAppInfoIntent(context))
            true
        }.getOrDefault(false)

    fun openDefaultAppsSettings(context: Context): Boolean =
        runCatching {
            context.startActivity(createDefaultAppsSettingsIntent())
            true
        }.getOrDefault(false)

    /**
     * Resolves the sanctioned Android 13+ PackageInstaller package source for store/managed sessions.
     */
    fun resolveManagedInstallPackageSource(apiLevel: Int): Int =
        if (apiLevel >= Build.VERSION_CODES.TIRAMISU) {
            PackageInstaller.PACKAGE_SOURCE_STORE
        } else {
            SOURCE_UNSPECIFIED
        }

    private fun detectGrapheneOs(context: Context): Boolean {
        val fingerprintText = listOf(Build.DISPLAY, Build.FINGERPRINT, Build.HOST, Build.TAGS)
            .joinToString(" ")
            .lowercase()
        if (fingerprintText.contains("graphene")) return true
        val pm = context.packageManager
        return GRAPHENE_MARKER_PACKAGES.any { pkg ->
            runCatching {
                pm.getPackageInfo(pkg, 0)
                true
            }.getOrDefault(false)
        }
    }
}
