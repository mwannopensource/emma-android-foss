package com.wannlabs.emma.browser

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BorderColor
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wannlabs.emma.ui.theme.EmmaColors
import java.net.URI

/**
 * Olvie Private Browser New Tab / Speed Dial Start Page.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BrowserStartPage(
    isGhost: Boolean,
    settings: BrowserSettingsConfig,
    totalTrackersBlocked: Int,
    bookmarks: List<BrowserBookmarkItem>,
    recentHistory: List<BrowserHistoryItem>,
    highlightsCount: Int,
    onNavigate: (String) -> Unit,
    onNewGhostTab: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenHighlights: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenShieldInfo: () -> Unit
) {
    var searchDraft by remember { mutableStateOf("") }
    val accent = if (isGhost) Color(0xFFA78BFA) else EmmaColors.Teal

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        if (isGhost) Color(0xFF120F1C) else EmmaColors.Background,
                        EmmaColors.Background
                    )
                )
            ),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isGhost) Icons.Rounded.VisibilityOff else Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(30.dp)
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = if (isGhost) "Ghost Tab · Ephemeral" else "Olvie Private Browser",
                    color = EmmaColors.TextPrimary,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (isGhost) {
                        "Zero history saved · Isolated cookies & storage wiped on close"
                    } else {
                        "Device & browser fingerprint masked · Local encrypted history"
                    },
                    color = EmmaColors.TextSecondary,
                    fontSize = 12.5.sp
                )
            }
        }

        // Quick Search / URL Field
        item {
            OutlinedTextField(
                value = searchDraft,
                onValueChange = { searchDraft = it },
                singleLine = true,
                placeholder = {
                    Text(
                        "Search ${settings.searchEngine.label} or enter URL…",
                        color = EmmaColors.TextSecondary,
                        fontSize = 14.sp
                    )
                },
                leadingIcon = {
                    Icon(Icons.Rounded.Search, null, tint = accent, modifier = Modifier.size(20.dp))
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(
                    onGo = {
                        if (searchDraft.isNotBlank()) {
                            onNavigate(searchDraft)
                            searchDraft = ""
                        }
                    }
                ),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = accent,
                    unfocusedBorderColor = EmmaColors.Border,
                    focusedContainerColor = EmmaColors.Surface,
                    unfocusedContainerColor = EmmaColors.Surface,
                    focusedTextColor = EmmaColors.TextPrimary,
                    unfocusedTextColor = EmmaColors.TextPrimary
                ),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Active Privacy Shield Status Card
        item {
            Surface(
                onClick = onOpenShieldInfo,
                shape = RoundedCornerShape(16.dp),
                color = accent.copy(alpha = 0.10f),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(Icons.Rounded.Shield, null, tint = accent, modifier = Modifier.size(22.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (settings.shieldEnabled) {
                                "Anti-Fingerprint Shield · ${settings.fingerprintProfile.shortLabel}"
                            } else {
                                "Anti-Fingerprint Shield Paused"
                            },
                            color = EmmaColors.TextPrimary,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = buildString {
                                append("X-Requested-With stripped · Client Hints masked")
                                if (totalTrackersBlocked > 0) append(" · $totalTrackersBlocked trackers blocked")
                            },
                            color = EmmaColors.TextSecondary,
                            fontSize = 11.5.sp
                        )
                    }
                }
            }
        }

        // Quick Actions Row
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StartQuickPill(
                    icon = Icons.Rounded.VisibilityOff,
                    label = "Ghost Tab",
                    tint = Color(0xFFA78BFA),
                    onClick = onNewGhostTab,
                    modifier = Modifier.weight(1f)
                )
                StartQuickPill(
                    icon = Icons.Rounded.History,
                    label = "History",
                    tint = EmmaColors.Teal,
                    onClick = onOpenHistory,
                    modifier = Modifier.weight(1f)
                )
                StartQuickPill(
                    icon = Icons.Rounded.BorderColor,
                    label = if (highlightsCount > 0) "Notes ($highlightsCount)" else "Highlights",
                    tint = EmmaColors.Amber,
                    onClick = onOpenHighlights,
                    modifier = Modifier.weight(1f)
                )
                StartQuickPill(
                    icon = Icons.Rounded.Settings,
                    label = "Settings",
                    tint = EmmaColors.TextSecondary,
                    onClick = onOpenSettings,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Bookmarks / Speed Dial
        if (bookmarks.isNotEmpty()) {
            item {
                Text(
                    text = "BOOKMARKS & SPEED DIAL",
                    color = EmmaColors.TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    bookmarks.take(12).forEach { bm ->
                        val host = remember(bm.url) {
                            runCatching { URI(bm.url).host?.removePrefix("www.") }.getOrNull().orEmpty()
                        }
                        Surface(
                            onClick = { onNavigate(bm.url) },
                            shape = RoundedCornerShape(14.dp),
                            color = EmmaColors.Surface,
                            border = BorderStroke(1.dp, EmmaColors.BorderSubtle)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.Bookmark,
                                    null,
                                    tint = EmmaColors.Orange,
                                    modifier = Modifier.size(15.dp)
                                )
                                Column {
                                    Text(
                                        text = bm.title,
                                        color = EmmaColors.TextPrimary,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (host.isNotBlank()) {
                                        Text(
                                            text = host,
                                            color = EmmaColors.TextSecondary,
                                            fontSize = 10.5.sp,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Recent History (hidden on Ghost tabs for clean privacy)
        if (!isGhost && recentHistory.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "RECENT PRIVATE HISTORY",
                        color = EmmaColors.TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "View All",
                        color = EmmaColors.Amber,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable(onClick = onOpenHistory)
                    )
                }
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    recentHistory.take(6).forEach { entry ->
                        Surface(
                            onClick = { onNavigate(entry.url) },
                            shape = RoundedCornerShape(12.dp),
                            color = EmmaColors.Surface,
                            border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Rounded.Public,
                                    null,
                                    tint = EmmaColors.TextSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = entry.title,
                                        color = EmmaColors.TextPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = entry.url,
                                        color = EmmaColors.TextSecondary,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StartQuickPill(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = EmmaColors.Surface,
        border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(19.dp))
            Text(
                text = label,
                color = EmmaColors.TextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
