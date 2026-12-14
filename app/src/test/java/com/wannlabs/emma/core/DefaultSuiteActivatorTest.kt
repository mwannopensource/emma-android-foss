package com.wannlabs.emma.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DefaultSuiteActivatorTest {

    @Test
    fun computesPendingStepsSkippingAlreadyGrantedRoles() {
        val fresh = DefaultRolesSnapshot()
        val fullPending = DefaultSuiteActivator.computePendingSteps(
            snapshot = fresh,
            includeHome = true,
            includeOverlay = true,
            includeBrowser = true
        )
        assertEquals(
            listOf(
                SuiteDefaultStep.HOME,
                SuiteDefaultStep.DIALER,
                SuiteDefaultStep.CALL_SCREENING,
                SuiteDefaultStep.SMS,
                SuiteDefaultStep.ASSISTANT,
                SuiteDefaultStep.BROWSER,
                SuiteDefaultStep.OVERLAY
            ),
            fullPending
        )

        val partial = DefaultRolesSnapshot(
            isDefaultLauncher = true,
            isDefaultDialer = true,
            isDefaultBrowser = true
        )
        val remaining = DefaultSuiteActivator.computePendingSteps(
            snapshot = partial,
            includeHome = true,
            includeOverlay = true,
            includeBrowser = true
        )
        assertEquals(
            listOf(
                SuiteDefaultStep.CALL_SCREENING,
                SuiteDefaultStep.SMS,
                SuiteDefaultStep.ASSISTANT,
                SuiteDefaultStep.OVERLAY
            ),
            remaining
        )
    }

    @Test
    fun omitsBrowserRoleWhenNotEligible() {
        val snap = DefaultRolesSnapshot(isDefaultLauncher = true)
        val pending = DefaultSuiteActivator.computePendingSteps(
            snapshot = snap,
            includeHome = false,
            includeOverlay = true,
            includeBrowser = false
        )
        assertFalse(SuiteDefaultStep.BROWSER in pending)
        assertTrue(SuiteDefaultStep.SMS in pending)
    }

    @Test
    fun autoOpensSuiteModalOnlyOnFirstTransitionToDefaultLauncherWithPendingApps() {
        val launcherJustSet = DefaultRolesSnapshot(isDefaultLauncher = true)
        assertTrue(
            DefaultSuiteActivator.shouldAutoOpenSuiteModalOnHomeBecomeDefault(
                snapshot = launcherJustSet,
                wasLauncherDefaultBefore = false,
                bannerDismissed = false,
                includeBrowser = true
            )
        )
        assertTrue(
            DefaultSuiteActivator.shouldShowHomeSuiteBanner(
                snapshot = launcherJustSet,
                bannerDismissed = false,
                includeBrowser = true
            )
        )

        // Already triggered once -> don't re-pop modal, keep subtle banner until dismissed
        assertFalse(
            DefaultSuiteActivator.shouldAutoOpenSuiteModalOnHomeBecomeDefault(
                snapshot = launcherJustSet,
                wasLauncherDefaultBefore = true,
                bannerDismissed = false,
                includeBrowser = true
            )
        )

        // Banner dismissed -> neither modal nor banner shows
        assertFalse(
            DefaultSuiteActivator.shouldShowHomeSuiteBanner(
                snapshot = launcherJustSet,
                bannerDismissed = true,
                includeBrowser = true
            )
        )

        // All defaults active -> neither modal nor banner shows
        val allActive = DefaultRolesSnapshot(
            isDefaultLauncher = true,
            isDefaultDialer = true,
            isDefaultCallScreener = true,
            isDefaultSmsApp = true,
            isDefaultAssistant = true,
            isDefaultBrowser = true,
            canDrawOverlays = true
        )
        val summary = DefaultSuiteActivator.summarize(allActive, includeHome = true, includeOverlay = true, includeBrowser = true)
        assertTrue(summary.allGranted)
        assertEquals(7, summary.grantedCount)
        assertEquals(7, summary.totalCount)
        assertFalse(
            DefaultSuiteActivator.shouldShowHomeSuiteBanner(
                snapshot = allActive,
                bannerDismissed = false,
                includeBrowser = true
            )
        )
    }

    @Test
    fun marksEcmGuardedStepsForGraphenePauseResume() {
        assertEquals(RestrictedCapability.DEFAULT_DIALER, SuiteDefaultStep.DIALER.restrictedCapability)
        assertEquals(RestrictedCapability.CALL_SCREENING, SuiteDefaultStep.CALL_SCREENING.restrictedCapability)
        assertEquals(RestrictedCapability.DEFAULT_SMS, SuiteDefaultStep.SMS.restrictedCapability)
        assertEquals(RestrictedCapability.OVERLAY, SuiteDefaultStep.OVERLAY.restrictedCapability)
        assertEquals(null, SuiteDefaultStep.HOME.restrictedCapability)
        assertEquals(null, SuiteDefaultStep.ASSISTANT.restrictedCapability)
        assertEquals(null, SuiteDefaultStep.BROWSER.restrictedCapability)
    }
}
