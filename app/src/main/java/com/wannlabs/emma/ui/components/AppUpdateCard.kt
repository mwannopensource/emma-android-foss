package com.wannlabs.emma.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wannlabs.emma.BuildConfig
import com.wannlabs.emma.core.AppUpdateRelease
import com.wannlabs.emma.core.EmmaApp
import com.wannlabs.emma.core.PackageInstallEvent
import com.wannlabs.emma.core.UpdateCheckResult
import com.wannlabs.emma.core.UpdateInstallEvents
import com.wannlabs.emma.core.UpdateInstallResult
import com.wannlabs.emma.ui.theme.EmmaColors
import kotlinx.coroutines.launch

/**
 * Direct in-app APK updater card (HTTPS + SHA-256 verified, zero Play Store required).
 */
@Composable
fun AppUpdateCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val updater = remember { EmmaApp.containerOf(context).appUpdater }

    var checking by remember { mutableStateOf(false) }
    var downloading by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var availableRelease by remember { mutableStateOf<AppUpdateRelease?>(null) }
    var statusText by remember { mutableStateOf("Installed: v${BuildConfig.VERSION_NAME} (Direct updates enabled)") }

    fun runCheck() {
        if (checking || downloading) return
        checking = true
        statusText = "Checking Wannlabs releases…"
        scope.launch {
            when (val res = updater.checkForUpdate(BuildConfig.VERSION_CODE, BuildConfig.VERSION_NAME)) {
                is UpdateCheckResult.Available -> {
                    availableRelease = res.release
                    statusText = "v${res.release.versionName} available · ${res.release.notes.ifBlank { "Ready to install" }}"
                }
                is UpdateCheckResult.UpToDate -> {
                    availableRelease = null
                    statusText = "Up to date (v${res.currentVersionName})"
                }
                is UpdateCheckResult.Error -> {
                    statusText = res.message
                }
            }
            checking = false
        }
    }

    LaunchedEffect(Unit) { runCheck() }

    LaunchedEffect(Unit) {
        UpdateInstallEvents.events.collect { ev ->
            when (ev) {
                is PackageInstallEvent.PendingUserAction -> {
                    statusText = "Tap Update in Android's installer prompt to finish."
                }
                is PackageInstallEvent.Success -> {
                    availableRelease = null
                    statusText = "Updated successfully!"
                }
                is PackageInstallEvent.Failure -> {
                    statusText = ev.message
                }
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = EmmaColors.Surface,
        border = BorderStroke(
            1.dp,
            if (availableRelease != null) EmmaColors.Orange.copy(alpha = 0.65f) else EmmaColors.BorderSubtle
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Rounded.SystemUpdate,
                    contentDescription = null,
                    tint = if (availableRelease != null) EmmaColors.Orange else EmmaColors.Teal,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (availableRelease != null) "Update Available · v${availableRelease!!.versionName}" else "In-App Updates (No Play Store)",
                        color = EmmaColors.TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                    Text(
                        text = statusText,
                        color = EmmaColors.TextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 16.sp
                    )
                }
            }

            if (downloading) {
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth(),
                    color = EmmaColors.Orange,
                    trackColor = EmmaColors.SurfaceElevated
                )
            }

            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                val rel = availableRelease
                if (rel != null) {
                    Button(
                        onClick = {
                            if (downloading) return@Button
                            downloading = true
                            progress = 0f
                            statusText = "Downloading & verifying SHA-256…"
                            scope.launch {
                                when (val res = updater.downloadAndInstall(context, rel) { p -> progress = p }) {
                                    UpdateInstallResult.LaunchedInstaller -> {
                                        statusText = "Installer opened — tap Update to finish."
                                    }
                                    UpdateInstallResult.NeedsUnknownSourcesPermission -> {
                                        statusText = "Allow 'Install unknown apps' for Olvie once, then tap Update again."
                                    }
                                    is UpdateInstallResult.Error -> {
                                        statusText = res.message
                                    }
                                }
                                downloading = false
                            }
                        },
                        enabled = !downloading,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = EmmaColors.Orange,
                            contentColor = EmmaColors.TextPrimary
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            if (downloading) "Downloading ${(progress * 100).toInt()}%…" else "Update to v${rel.versionName}",
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.5.sp
                        )
                    }
                }
                OutlinedButton(
                    onClick = { runCheck() },
                    enabled = !checking && !downloading,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
                    modifier = if (rel == null) Modifier.fillMaxWidth() else Modifier
                ) {
                    Text(
                        if (checking) "Checking…" else "Check for Updates",
                        color = EmmaColors.TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp
                    )
                }
            }
        }
    }
}
