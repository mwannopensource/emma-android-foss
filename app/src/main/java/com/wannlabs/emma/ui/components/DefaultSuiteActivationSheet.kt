package com.wannlabs.emma.ui.components

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wannlabs.emma.background.EmmaBackgroundService
import com.wannlabs.emma.core.DefaultRoleHelper
import com.wannlabs.emma.core.DefaultSuiteActivator
import com.wannlabs.emma.core.EmmaApp
import com.wannlabs.emma.core.RestrictedSettingsHelper
import com.wannlabs.emma.core.SuiteDefaultStep
import com.wannlabs.emma.core.SuiteProgressSummary
import com.wannlabs.emma.launcher.EmmaTaskbarController
import com.wannlabs.emma.ui.theme.EmmaColors

@Stable
class DefaultSuiteController(
    private val onStart: (includeHome: Boolean) -> Unit,
    val isRunningProvider: () -> Boolean,
    val activeStepProvider: () -> SuiteDefaultStep?
) {
    val isRunning: Boolean get() = isRunningProvider()
    val activeStep: SuiteDefaultStep? get() = activeStepProvider()
    fun startSuite(includeHome: Boolean = true) = onStart(includeHome)
}

/**
 * Reusable Compose state driver that chains Android system default prompts (Home, Phone,
 * Call Screener, Messages, Assistant, Browser, Overlay) back-to-back automatically after one tap.
 * If GrapheneOS / Android 15+ Enhanced Confirmation Mode blocks a restricted role, it pauses,
 * offers 1-tap App Info unlock, and resumes right where it left off.
 */
@Composable
fun rememberDefaultSuiteController(
    onRolesUpdated: () -> Unit
): DefaultSuiteController {
    val context = LocalContext.current
    val provenance = remember { RestrictedSettingsHelper.inspectProvenance(context) }
    var activeStep by remember { mutableStateOf<SuiteDefaultStep?>(null) }
    var remainingQueue by remember { mutableStateOf<List<SuiteDefaultStep>>(emptyList()) }
    var pausedRestrictedStep by remember { mutableStateOf<SuiteDefaultStep?>(null) }
    var currentIncludeHome by remember { mutableStateOf(true) }

    lateinit var launchStep: (SuiteDefaultStep, List<SuiteDefaultStep>) -> Unit

    fun finishQueue() {
        activeStep = null
        remainingQueue = emptyList()
        val snap = DefaultRoleHelper.snapshot(context)
        val browserEligible = DefaultSuiteActivator.isBrowserRoleEligible(context)
        val summary = DefaultSuiteActivator.summarize(
            snap,
            includeHome = currentIncludeHome,
            includeOverlay = true,
            includeBrowser = browserEligible
        )
        if (summary.allGranted) {
            DefaultSuiteActivator.setHomeSuitePromptDismissed(context, true)
            Toast.makeText(context, "All Olvie apps are now set as default ✓", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(
                context,
                "Olvie defaults updated (${summary.grantedCount}/${summary.totalCount} active)",
                Toast.LENGTH_SHORT
            ).show()
        }
        onRolesUpdated()
    }

    fun advanceQueue(queue: List<SuiteDefaultStep>) {
        val snap = DefaultRoleHelper.snapshot(context)
        val nextIdx = queue.indexOfFirst { !DefaultSuiteActivator.isStepGranted(snap, it) }
        if (nextIdx < 0) {
            finishQueue()
        } else {
            launchStep(queue[nextIdx], queue.drop(nextIdx + 1))
        }
    }

    val roleLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        val finishedStep = activeStep
        val tail = remainingQueue
        if (finishedStep == null) {
            onRolesUpdated()
            return@rememberLauncherForActivityResult
        }
        val snap = DefaultRoleHelper.snapshot(context)
        if (finishedStep == SuiteDefaultStep.HOME && snap.isDefaultLauncher) {
            DefaultSuiteActivator.recordLauncherIsDefault(context)
        }
        if (finishedStep == SuiteDefaultStep.OVERLAY && snap.canDrawOverlays) {
            val storage = EmmaApp.containerOf(context).storage
            val nextCfg = storage.getTaskbarConfig().copy(enabled = true)
            storage.setTaskbarConfig(nextCfg)
            EmmaTaskbarController.updateConfig(nextCfg)
            EmmaBackgroundService.ensureRunning(context)
        }
        onRolesUpdated()

        val granted = DefaultSuiteActivator.isStepGranted(snap, finishedStep)
        val restrictedCap = finishedStep.restrictedCapability
        if (!granted && restrictedCap != null &&
            RestrictedSettingsHelper.shouldShowUnlockDialogAfterDenial(
                apiLevel = provenance.apiLevel,
                capability = restrictedCap,
                isGrantedNow = false,
                installerPackage = provenance.installerPackage,
                packageSource = provenance.packageSource,
                isGrapheneOs = provenance.isGrapheneOrHardenedOs
            )
        ) {
            pausedRestrictedStep = finishedStep
            return@rememberLauncherForActivityResult
        }
        advanceQueue(tail)
    }

    launchStep = { step, tail ->
        activeStep = step
        remainingQueue = tail
        val intent = DefaultSuiteActivator.createIntentForStep(context, step)
        runCatching { roleLauncher.launch(intent) }.onFailure {
            advanceQueue(tail)
        }
    }

    pausedRestrictedStep?.let { blockedStep ->
        val cap = blockedStep.restrictedCapability
        if (cap != null) {
            RestrictedSettingsDialog(
                capability = cap,
                isGrapheneOs = provenance.isGrapheneOrHardenedOs,
                onOpenAppInfo = { RestrictedSettingsHelper.openAppInfo(context) },
                onOpenDefaultApps = { RestrictedSettingsHelper.openDefaultAppsSettings(context) },
                onRetry = {
                    val tail = remainingQueue
                    pausedRestrictedStep = null
                    launchStep(blockedStep, tail)
                },
                onDismiss = {
                    val tail = remainingQueue
                    pausedRestrictedStep = null
                    advanceQueue(tail)
                }
            )
        }
    }

    return remember {
        DefaultSuiteController(
            onStart = { includeHome ->
                currentIncludeHome = includeHome
                val snap = DefaultRoleHelper.snapshot(context)
                val browserEligible = DefaultSuiteActivator.isBrowserRoleEligible(context)
                val pending = DefaultSuiteActivator.computePendingSteps(
                    snapshot = snap,
                    includeHome = includeHome,
                    includeOverlay = true,
                    includeBrowser = browserEligible
                )
                if (pending.isEmpty()) {
                    Toast.makeText(context, "All Olvie apps are already set as default ✓", Toast.LENGTH_SHORT).show()
                    onRolesUpdated()
                } else {
                    launchStep(pending.first(), pending.drop(1))
                }
            },
            isRunningProvider = { activeStep != null },
            activeStepProvider = { activeStep }
        )
    }
}

/**
 * Compact 1-tap banner displayed on Olvie Home once Olvie is the default launcher and
 * companion Olvie apps (Phone, Messages, Call Screener, Assistant, Browser, Taskbar) are unset.
 */
@Composable
fun LauncherDefaultSuiteBanner(
    pendingSteps: List<SuiteDefaultStep>,
    onActivateAll: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val previewNames = pendingSteps.take(3).joinToString(", ") { it.title.removePrefix("Olvie ") }
    val suffix = if (pendingSteps.size > 3) " +${pendingSteps.size - 3} more" else ""
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = EmmaColors.Surface.copy(alpha = 0.94f),
        border = BorderStroke(1.dp, EmmaColors.Orange.copy(alpha = 0.65f)),
        modifier = modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.AutoAwesome, null, tint = EmmaColors.Amber, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Set All Olvie Apps as Default",
                    color = EmmaColors.TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "$previewNames$suffix",
                    color = EmmaColors.TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(6.dp))
            Button(
                onClick = onActivateAll,
                shape = RoundedCornerShape(999.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = EmmaColors.Orange,
                    contentColor = EmmaColors.OnAccent
                )
            ) {
                Text("Activate", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
            IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Rounded.Close, "Dismiss", tint = EmmaColors.TextSecondary, modifier = Modifier.size(16.dp))
            }
        }
    }
}

/**
 * Auto-shown modal the first time Olvie Home becomes default launcher so the user can approve
 * all remaining Olvie apps (Phone, Call Screener, Messages, Assistant, Browser, Taskbar) back-to-back.
 */
@Composable
fun LauncherDefaultSuiteModal(
    summary: SuiteProgressSummary,
    isRestrictedSideload: Boolean,
    isGrapheneOs: Boolean,
    onOpenAppInfo: () -> Unit,
    onActivateAll: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = EmmaColors.Surface,
        icon = {
            Icon(Icons.Rounded.AutoAwesome, null, tint = EmmaColors.Amber, modifier = Modifier.size(28.dp))
        },
        title = {
            Text(
                text = "Olvie Home is Default — Activate All Olvie Apps",
                color = EmmaColors.TextPrimary,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 16.5.sp
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Android asks once per system role. Tap below to step straight through your remaining Olvie apps automatically without hunting in Settings:",
                    color = EmmaColors.TextSecondary,
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp
                )
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = EmmaColors.SurfaceElevated,
                    border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        summary.pendingSteps.forEach { step ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Rounded.RadioButtonUnchecked,
                                    null,
                                    tint = EmmaColors.Amber,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(step.title, color = EmmaColors.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                                    Text(step.subtitle, color = EmmaColors.TextSecondary, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
                if (isRestrictedSideload) {
                    OutlinedButton(
                        onClick = onOpenAppInfo,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        border = BorderStroke(1.dp, EmmaColors.Amber.copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, tint = EmmaColors.Amber, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (isGrapheneOs) "GrapheneOS Tip: Allow Restricted Settings First" else "Sideload Tip: Allow Restricted Settings First",
                            color = EmmaColors.Amber,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onActivateAll,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = EmmaColors.Orange,
                    contentColor = EmmaColors.OnAccent
                )
            ) {
                Text("Set All Default (${summary.pendingSteps.size})", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Later", color = EmmaColors.TextSecondary)
            }
        }
    )
}

/**
 * 1-Tap Hero Card shown at the top of Settings -> Phone OS and Setup Wizard Step 4.
 */
@Composable
fun DefaultSuiteHeroCard(
    summary: SuiteProgressSummary,
    onActivateAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    val allDone = summary.allGranted
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (allDone) EmmaColors.Surface else EmmaColors.Orange.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, if (allDone) EmmaColors.Teal.copy(alpha = 0.55f) else EmmaColors.Orange.copy(alpha = 0.7f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (allDone) Icons.Rounded.CheckCircle else Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = if (allDone) EmmaColors.Teal else EmmaColors.Amber,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (allDone) "Full Olvie Phone Suite Active ✓" else "1-Tap Full Olvie Phone Setup",
                    color = EmmaColors.TextPrimary,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 15.sp,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "${summary.grantedCount}/${summary.totalCount}",
                    color = if (allDone) EmmaColors.Teal else EmmaColors.Amber,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.5.sp
                )
            }
            Text(
                text = if (allDone) {
                    "Olvie Home, Phone, Call Screener, Messages, Assistant, Browser & Taskbar are all set as default."
                } else {
                    "Automatically steps through Home Launcher plus every remaining Olvie app back-to-back (${summary.pendingSteps.joinToString(", ") { it.title.removePrefix("Olvie ") }})."
                },
                color = EmmaColors.TextSecondary,
                fontSize = 12.sp,
                lineHeight = 16.5.sp
            )
            if (!allDone) {
                Button(
                    onClick = onActivateAll,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 11.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = EmmaColors.Orange,
                        contentColor = EmmaColors.OnAccent
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.AutoAwesome, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Set All Olvie Apps as Default (${summary.pendingSteps.size})",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
            }
        }
    }
}
