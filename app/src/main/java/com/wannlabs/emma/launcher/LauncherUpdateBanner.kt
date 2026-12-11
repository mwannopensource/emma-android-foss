package com.wannlabs.emma.launcher

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wannlabs.emma.core.ManagedAppUpdate
import com.wannlabs.emma.ui.theme.EmmaColors

data class LauncherUpdateUiState(
    val pendingUpdates: List<ManagedAppUpdate> = emptyList(),
    val checking: Boolean = false,
    val downloading: Boolean = false,
    val downloadProgress: Float = 0f,
    val readyToInstall: Boolean = false,
    val needsUnknownSources: Boolean = false,
    val statusText: String = ""
)

/**
 * Compact, glanceable Home Screen update banner shown when Emma Launcher detects
 * a newer Wannlabs APK (Emma, Wannlabs Mail, or Wannlabs Calendar).
 */
@Composable
fun LauncherUpdateBanner(
    state: LauncherUpdateUiState,
    onActionClick: (ManagedAppUpdate) -> Unit,
    onDismiss: (ManagedAppUpdate) -> Unit
) {
    val active = state.pendingUpdates.firstOrNull() ?: return
    val extraCount = (state.pendingUpdates.size - 1).coerceAtLeast(0)
    val title = buildString {
        append("${active.app.displayName} v${active.release.versionName}")
        if (extraCount > 0) append(" (+$extraCount more)")
    }
    val subtitle = state.statusText.ifBlank {
        active.release.notes.ifBlank { "Verified update ready to install" }
    }
    val actionLabel = when {
        state.downloading -> "${(state.downloadProgress * 100).toInt()}%"
        state.needsUnknownSources -> "Allow & Install"
        state.readyToInstall -> "Install"
        else -> "Update"
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = EmmaColors.Surface.copy(alpha = 0.94f),
        border = BorderStroke(
            1.dp,
            if (state.readyToInstall) EmmaColors.Teal.copy(alpha = 0.65f) else EmmaColors.Orange.copy(alpha = 0.6f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.SystemUpdate,
                    contentDescription = null,
                    tint = if (state.readyToInstall) EmmaColors.Teal else EmmaColors.Amber,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(9.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        color = EmmaColors.TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitle,
                        color = EmmaColors.TextSecondary,
                        fontSize = 11.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = { onActionClick(active) },
                    enabled = !state.downloading,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 11.dp, vertical = 5.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (state.readyToInstall) EmmaColors.Teal else EmmaColors.Orange,
                        contentColor = EmmaColors.OnAccent
                    )
                ) {
                    Text(actionLabel, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                }
                if (!state.downloading) {
                    IconButton(onClick = { onDismiss(active) }, modifier = Modifier.size(26.dp)) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Dismiss update banner",
                            tint = EmmaColors.TextSecondary,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }

            if (state.downloading) {
                Spacer(Modifier.height(7.dp))
                LinearProgressIndicator(
                    progress = { state.downloadProgress.coerceIn(0f, 1f) },
                    color = EmmaColors.Orange,
                    trackColor = EmmaColors.SurfaceElevated,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(999.dp))
                )
            }
        }
    }
}
