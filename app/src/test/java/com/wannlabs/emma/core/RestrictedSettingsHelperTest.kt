package com.wannlabs.emma.core

import android.content.pm.PackageInstaller
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RestrictedSettingsHelperTest {

    @Test
    fun detectsSideloadedInstallSourcesAcrossAndroidVersions() {
        // Android 12 and below did not enforce Restricted Settings
        assertFalse(
            RestrictedSettingsHelper.isSideloadedSource(
                apiLevel = 32,
                installerPackage = "com.android.packageinstaller",
                packageSource = RestrictedSettingsHelper.SOURCE_DOWNLOADED_FILE
            )
        )

        // Browser / Files sideload on Android 13-16 & GrapheneOS
        assertTrue(
            RestrictedSettingsHelper.isSideloadedSource(
                apiLevel = 35,
                installerPackage = "com.android.packageinstaller",
                packageSource = RestrictedSettingsHelper.SOURCE_DOWNLOADED_FILE
            )
        )
        assertTrue(
            RestrictedSettingsHelper.isSideloadedSource(
                apiLevel = 36,
                installerPackage = null,
                packageSource = RestrictedSettingsHelper.SOURCE_LOCAL_FILE
            )
        )
        assertTrue(
            RestrictedSettingsHelper.isSideloadedSource(
                apiLevel = 36,
                installerPackage = "com.wannlabs.wannamia.store",
                packageSource = RestrictedSettingsHelper.SOURCE_STORE
            )
        )

        // Preloaded Play Store with PACKAGE_SOURCE_STORE is not treated as sideloaded
        assertFalse(
            RestrictedSettingsHelper.isSideloadedSource(
                apiLevel = 35,
                installerPackage = "com.android.vending",
                packageSource = RestrictedSettingsHelper.SOURCE_STORE
            )
        )
    }

    @Test
    fun guardsRolesAndSpecialPermissionsAccordingToAndroidEcmRules() {
        assertFalse(RestrictedSettingsHelper.isCapabilityGuardedByEcm(32, RestrictedCapability.ACCESSIBILITY))
        assertTrue(RestrictedSettingsHelper.isCapabilityGuardedByEcm(33, RestrictedCapability.ACCESSIBILITY))
        assertTrue(RestrictedSettingsHelper.isCapabilityGuardedByEcm(33, RestrictedCapability.NOTIFICATION_ACCESS))

        // ROLE_SMS, ROLE_DIALER, ROLE_CALL_SCREENING, OVERLAY became ECM-guarded in Android 15 (API 35)
        assertFalse(RestrictedSettingsHelper.isCapabilityGuardedByEcm(34, RestrictedCapability.DEFAULT_SMS))
        assertTrue(RestrictedSettingsHelper.isCapabilityGuardedByEcm(35, RestrictedCapability.DEFAULT_SMS))
        assertTrue(RestrictedSettingsHelper.isCapabilityGuardedByEcm(36, RestrictedCapability.DEFAULT_DIALER))
        assertTrue(RestrictedSettingsHelper.isCapabilityGuardedByEcm(36, RestrictedCapability.CALL_SCREENING))
        assertTrue(RestrictedSettingsHelper.isCapabilityGuardedByEcm(35, RestrictedCapability.OVERLAY))
    }

    @Test
    fun showsUnlockDialogAfterDenialOnlyWhenStillDeniedAndApplicable() {
        // Sideloaded on GrapheneOS / Android 16 and still not default SMS -> show guided unlock dialog
        assertTrue(
            RestrictedSettingsHelper.shouldShowUnlockDialogAfterDenial(
                apiLevel = 36,
                capability = RestrictedCapability.DEFAULT_SMS,
                isGrantedNow = false,
                installerPackage = "com.android.packageinstaller",
                packageSource = RestrictedSettingsHelper.SOURCE_DOWNLOADED_FILE,
                isGrapheneOs = true
            )
        )

        // Already granted -> never show dialog
        assertFalse(
            RestrictedSettingsHelper.shouldShowUnlockDialogAfterDenial(
                apiLevel = 36,
                capability = RestrictedCapability.DEFAULT_SMS,
                isGrantedNow = true,
                installerPackage = "com.android.packageinstaller",
                packageSource = RestrictedSettingsHelper.SOURCE_DOWNLOADED_FILE,
                isGrapheneOs = true
            )
        )

        // Non-Graphene Play Store install -> do not show restricted settings prompt
        assertFalse(
            RestrictedSettingsHelper.shouldShowUnlockDialogAfterDenial(
                apiLevel = 35,
                capability = RestrictedCapability.DEFAULT_SMS,
                isGrantedNow = false,
                installerPackage = "com.android.vending",
                packageSource = RestrictedSettingsHelper.SOURCE_STORE,
                isGrapheneOs = false
            )
        )
    }

    @Test
    fun buildsInlineHintStepsAndPackageSourceCorrectly() {
        val grapheneSnapshot = InstallProvenanceSnapshot(
            apiLevel = 36,
            installerPackage = "com.android.packageinstaller",
            packageSource = RestrictedSettingsHelper.SOURCE_DOWNLOADED_FILE,
            isLikelySideloaded = true,
            isGrapheneOrHardenedOs = true
        )
        assertTrue(
            RestrictedSettingsHelper.shouldShowInlineRestrictedHint(
                snapshot = grapheneSnapshot,
                capability = RestrictedCapability.DEFAULT_SMS,
                isGrantedNow = false
            )
        )
        assertFalse(
            RestrictedSettingsHelper.shouldShowInlineRestrictedHint(
                snapshot = grapheneSnapshot,
                capability = RestrictedCapability.DEFAULT_SMS,
                isGrantedNow = true
            )
        )

        val steps = RestrictedSettingsHelper.unlockStepsFor(RestrictedCapability.DEFAULT_SMS, isGrapheneOs = true)
        assertEquals(3, steps.size)
        assertTrue(steps.any { it.contains("Allow restricted settings", ignoreCase = true) })
        assertTrue(steps.any { it.contains("GrapheneOS") })

        assertEquals(
            RestrictedSettingsHelper.SOURCE_UNSPECIFIED,
            RestrictedSettingsHelper.resolveManagedInstallPackageSource(32)
        )
        assertEquals(
            RestrictedSettingsHelper.SOURCE_STORE,
            RestrictedSettingsHelper.resolveManagedInstallPackageSource(35)
        )
        assertTrue(
            AppUpdater.formatInstallFailure(PackageInstaller.STATUS_FAILURE_BLOCKED, "")
                .contains("Allow restricted settings", ignoreCase = true)
        )
    }
}
