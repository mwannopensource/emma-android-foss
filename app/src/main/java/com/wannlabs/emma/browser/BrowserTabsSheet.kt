package com.wannlabs.emma.browser

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wannlabs.emma.ui.theme.EmmaColors
import java.net.URI

data class TabCardItem(
    val id: String,
    val title: String,
    val url: String,
    val isGhost: Boolean,
    val desktopMode: Boolean,
    val zoomPercent: Int,
    val blockedTrackers: Int,
    val shieldPaused: Boolean,
    val loading: Boolean
)

/**
 * Full-screen Tab Switcher supporting Regular tabs and isolated Ghost (ephemeral) tabs.
 */
@Composable
fun BrowserTabsSheet(
    tabs: List<TabCardItem>,
    activeTabId: String,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onDuplicateTab: (String) -> Unit,
    onNewTab: () -> Unit,
    onNewGhostTab: () -> Unit,
    onCloseAllTabs: (ghostOnly: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var showGhostOnly by remember { mutableStateOf(false) }
    val regularCount = tabs.count { !it.isGhost }
    val ghostCount = tabs.count { it.isGhost }
    val visibleTabs = if (showGhostOnly) tabs.filter { it.isGhost } else tabs

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = EmmaColors.Background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(EmmaColors.Surface)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Tabs (${tabs.size})",
                    color = EmmaColors.TextPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = { onCloseAllTabs(showGhostOnly) },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        Icons.Rounded.DeleteSweep,
                        contentDescription = "Close all tabs",
                        tint = EmmaColors.TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = "Done",
                        tint = EmmaColors.TextPrimary,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }

            // Filter Pills (All vs Ghost)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TabFilterChip(
                    label = "All Tabs ($regularCount + $ghostCount)",
                    selected = !showGhostOnly,
                    accent = EmmaColors.Teal,
                    onClick = { showGhostOnly = false }
                )
                TabFilterChip(
                    label = "Ghost ($ghostCount)",
                    selected = showGhostOnly,
                    accent = Color(0xFFA78BFA),
                    onClick = { showGhostOnly = true }
                )
            }

            if (visibleTabs.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            Icons.Rounded.VisibilityOff,
                            null,
                            tint = Color(0xFFA78BFA),
                            modifier = Modifier.size(36.dp)
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "No Ghost Tabs open",
                            color = EmmaColors.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Ghost tabs never save history and wipe cookies when closed.",
                            color = EmmaColors.TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(visibleTabs, key = { it.id }) { tab ->
                        val isActive = tab.id == activeTabId
                        val cardAccent = when {
                            tab.isGhost -> Color(0xFFA78BFA)
                            isActive -> EmmaColors.Orange
                            else -> EmmaColors.Teal
                        }
                        val host = remember(tab.url) {
                            runCatching { URI(tab.url).host?.removePrefix("www.") }.getOrNull().orEmpty()
                        }
                        Surface(
                            onClick = { onSelectTab(tab.id) },
                            shape = RoundedCornerShape(16.dp),
                            color = if (tab.isGhost) Color(0xFF1A1526) else EmmaColors.Surface,
                            border = BorderStroke(
                                width = if (isActive) 2.dp else 1.dp,
                                color = if (isActive) cardAccent else EmmaColors.BorderSubtle
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(11.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(
                                        imageVector = if (tab.isGhost) Icons.Rounded.VisibilityOff else Icons.Rounded.Shield,
                                        contentDescription = null,
                                        tint = cardAccent,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        text = tab.title.ifBlank { "New Tab" },
                                        color = EmmaColors.TextPrimary,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = { onCloseTab(tab.id) },
                                        modifier = Modifier.size(24.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.Close,
                                            contentDescription = "Close tab",
                                            tint = EmmaColors.TextSecondary,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = host.ifBlank { if (tab.url.isBlank()) "Start Page" else tab.url },
                                    color = EmmaColors.TextSecondary,
                                    fontSize = 11.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    minLines = 2
                                )
                                Spacer(Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        if (tab.isGhost) {
                                            MiniBadge("GHOST", Color(0xFFA78BFA))
                                        }
                                        if (tab.desktopMode) {
                                            Icon(
                                                Icons.Rounded.DesktopWindows,
                                                contentDescription = "Desktop view",
                                                tint = EmmaColors.Amber,
                                                modifier = Modifier.size(13.dp)
                                            )
                                        }
                                        if (tab.blockedTrackers > 0) {
                                            MiniBadge("${tab.blockedTrackers} blk", EmmaColors.Teal)
                                        }
                                    }
                                    if (tab.url.isNotBlank()) {
                                        IconButton(
                                            onClick = { onDuplicateTab(tab.id) },
                                            modifier = Modifier.size(22.dp)
                                        ) {
                                            Icon(
                                                Icons.Rounded.ContentCopy,
                                                contentDescription = "Duplicate tab",
                                                tint = EmmaColors.TextSecondary,
                                                modifier = Modifier.size(13.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Bottom Action Bar (+ New Tab / + Ghost Tab)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(EmmaColors.Surface)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onNewTab,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = EmmaColors.Orange,
                        contentColor = EmmaColors.OnAccent
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("New Tab", fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                }
                OutlinedButton(
                    onClick = onNewGhostTab,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, Color(0xFFA78BFA).copy(alpha = 0.65f)),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.VisibilityOff, null, tint = Color(0xFFA78BFA), modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Ghost Tab", color = Color(0xFFA78BFA), fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                }
            }
        }
    }
}

@Composable
private fun TabFilterChip(
    label: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = if (selected) accent.copy(alpha = 0.18f) else EmmaColors.Surface,
        border = BorderStroke(1.dp, if (selected) accent else EmmaColors.BorderSubtle)
    ) {
        Text(
            text = label,
            color = if (selected) accent else EmmaColors.TextSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun MiniBadge(text: String, color: Color) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = color.copy(alpha = 0.16f)
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
        )
    }
}
