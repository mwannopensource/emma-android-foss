package com.wannlabs.emma.core

import android.content.Context
import android.content.Intent

/**
 * Ordered steps in Olvie's 1-Tap Default Suite activation flow.
 * Android requires per-role user confirmation for non-system apps, so chaining these
 * automatically back-to-back lets the user activate all Olvie apps right after setting
 * Olvie Home as their default launcher without hunting across Settings screens.
 */
enum class SuiteDefaultStep(
    val title: String,
    val subtitle: String,
    val restrictedCapability: RestrictedCapability?
) {
    HOME(
        title = "Olvie Home Launcher",
        subtitle = "Default Home screen & Wannlabs workspace",
        restrictedCapability = null
    ),
    DIALER(
        title = "Olvie Phone",
        subtitle = "Default Phone app & T9 dialer",
        restrictedCapability = RestrictedCapability.DEFAULT_DIALER
    ),
    CALL_SCREENING(
        title = "Olvie Call Screener",
        subtitle = "AI spam blocking & live call screening",
        restrictedCapability = RestrictedCapability.CALL_SCREENING
    ),
    SMS(
        title = "Olvie Messages",
        subtitle = "Default SMS & Rich MMS messenger",
        restrictedCapability = RestrictedCapability.DEFAULT_SMS
    ),
    ASSISTANT(
        title = "Olvie Digital Assistant",
        subtitle = "Power-button & corner-swipe AI assistant",
        restrictedCapability = null
    ),
    BROWSER(
        title = "Olvie Browser",
        subtitle = "Private anti-fingerprinting web browser",
        restrictedCapability = null
    ),
    OVERLAY(
        title = "Taskbar & Control Center",
        subtitle = "Floating taskbar & quick-settings shade overlay",
        restrictedCapability = RestrictedCapability.OVERLAY
    )
}

data class SuiteProgressSummary(
    val grantedCount: Int,
    val totalCount: Int,
    val pendingSteps: List<SuiteDefaultStep>
) {
    val allGranted: Boolean get() = pendingSteps.isEmpty()
}

/**
 * Pure JVM-testable planner + lightweight preference tracker for Olvie's automatic
 * post-launcher default-app suite activation flow.
 */
object DefaultSuiteActivator {

    private const val PREFS_NAME = "olvie_default_suite_prefs"
    private const val KEY_LAUNCHER_WAS_DEFAULT = "launcher_was_default"
    private const val KEY_HOME_PROMPT_DISMISSED = "home_suite_prompt_dismissed"

    fun allApplicableSteps(
        snapshot: DefaultRolesSnapshot,
        includeHome: Boolean = true,
        includeOverlay: Boolean = true,
        includeBrowser: Boolean = true
    ): List<SuiteDefaultStep> = buildList {
        if (includeHome) add(SuiteDefaultStep.HOME)
        add(SuiteDefaultStep.DIALER)
        add(SuiteDefaultStep.CALL_SCREENING)
        add(SuiteDefaultStep.SMS)
        add(SuiteDefaultStep.ASSISTANT)
        if (includeBrowser) add(SuiteDefaultStep.BROWSER)
        if (includeOverlay) add(SuiteDefaultStep.OVERLAY)
    }

    fun isStepGranted(snapshot: DefaultRolesSnapshot, step: SuiteDefaultStep): Boolean =
        when (step) {
            SuiteDefaultStep.HOME -> snapshot.isDefaultLauncher
            SuiteDefaultStep.DIALER -> snapshot.isDefaultDialer
            SuiteDefaultStep.CALL_SCREENING -> snapshot.isDefaultCallScreener
            SuiteDefaultStep.SMS -> snapshot.isDefaultSmsApp
            SuiteDefaultStep.ASSISTANT -> snapshot.isDefaultAssistant
            SuiteDefaultStep.BROWSER -> snapshot.isDefaultBrowser
            SuiteDefaultStep.OVERLAY -> snapshot.canDrawOverlays
        }

    fun computePendingSteps(
        snapshot: DefaultRolesSnapshot,
        includeHome: Boolean = false,
        includeOverlay: Boolean = true,
        includeBrowser: Boolean = true
    ): List<SuiteDefaultStep> =
        allApplicableSteps(
            snapshot,
            includeHome = includeHome,
            includeOverlay = includeOverlay,
            includeBrowser = includeBrowser
        ).filterNot { isStepGranted(snapshot, it) }

    fun summarize(
        snapshot: DefaultRolesSnapshot,
        includeHome: Boolean = true,
        includeOverlay: Boolean = true,
        includeBrowser: Boolean = true
    ): SuiteProgressSummary {
        val all = allApplicableSteps(
            snapshot,
            includeHome = includeHome,
            includeOverlay = includeOverlay,
            includeBrowser = includeBrowser
        )
        val pending = all.filterNot { isStepGranted(snapshot, it) }
        return SuiteProgressSummary(
            grantedCount = all.size - pending.size,
            totalCount = all.size,
            pendingSteps = pending
        )
    }

    fun isBrowserRoleEligible(context: Context): Boolean {
        val probe = Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://example.com"))
            .addCategory(Intent.CATEGORY_BROWSABLE)
            .setPackage(context.packageName)
        return runCatching {
            context.packageManager.resolveActivity(probe, 0) != null
        }.getOrDefault(false)
    }

    /**
     * Shows the sleek post-launcher banner on Olvie Home once Olvie Home is the default launcher
     * and one or more companion Olvie default apps (Phone, Call Screener, Messages, Assistant,
     * Browser, Overlay) are still unassigned.
     */
    fun shouldShowHomeSuiteBanner(
        snapshot: DefaultRolesSnapshot,
        bannerDismissed: Boolean,
        includeBrowser: Boolean = true
    ): Boolean {
        if (!snapshot.isDefaultLauncher || bannerDismissed) return false
        return computePendingSteps(
            snapshot,
            includeHome = false,
            includeOverlay = true,
            includeBrowser = includeBrowser
        ).isNotEmpty()
    }

    /**
     * Automatically pops the 1-tap activation modal the very first time Olvie Home transitions
     * into being the default launcher while companion Olvie apps still need default roles.
     */
    fun shouldAutoOpenSuiteModalOnHomeBecomeDefault(
        snapshot: DefaultRolesSnapshot,
        wasLauncherDefaultBefore: Boolean,
        bannerDismissed: Boolean,
        includeBrowser: Boolean = true
    ): Boolean {
        if (wasLauncherDefaultBefore || bannerDismissed || !snapshot.isDefaultLauncher) return false
        return computePendingSteps(
            snapshot,
            includeHome = false,
            includeOverlay = true,
            includeBrowser = includeBrowser
        ).isNotEmpty()
    }

    fun createIntentForStep(context: Context, step: SuiteDefaultStep): Intent =
        when (step) {
            SuiteDefaultStep.HOME -> DefaultRoleHelper.createRequestHomeIntent(context)
            SuiteDefaultStep.DIALER -> DefaultRoleHelper.createRequestDialerIntent(context)
            SuiteDefaultStep.CALL_SCREENING -> DefaultRoleHelper.createRequestCallScreeningIntent(context)
            SuiteDefaultStep.SMS -> DefaultRoleHelper.createRequestSmsIntent(context)
            SuiteDefaultStep.ASSISTANT -> DefaultRoleHelper.createRequestAssistantIntent(context)
            SuiteDefaultStep.BROWSER -> DefaultRoleHelper.createRequestBrowserIntent(context)
            SuiteDefaultStep.OVERLAY -> DefaultRoleHelper.createRequestOverlayPermissionIntent(context)
        }

    fun isStepGrantedLive(context: Context, step: SuiteDefaultStep): Boolean =
        isStepGranted(DefaultRoleHelper.snapshot(context), step)

    fun wasLauncherDefaultBefore(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_LAUNCHER_WAS_DEFAULT, false)

    fun recordLauncherIsDefault(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_LAUNCHER_WAS_DEFAULT, true)
            .apply()
    }

    fun isHomeSuitePromptDismissed(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_HOME_PROMPT_DISMISSED, false)

    fun setHomeSuitePromptDismissed(context: Context, dismissed: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_HOME_PROMPT_DISMISSED, dismissed)
            .apply()
    }
}
