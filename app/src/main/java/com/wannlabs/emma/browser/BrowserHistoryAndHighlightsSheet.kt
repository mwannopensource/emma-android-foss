package com.wannlabs.emma.browser

import android.content.Intent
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BorderColor
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wannlabs.emma.ui.theme.EmmaColors
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class VaultTab(val label: String) {
    HISTORY("History"),
    BOOKMARKS("Bookmarks"),
    HIGHLIGHTS("Highlights")
}

/**
 * Encrypted local vault overlay for Private History, Bookmarks, and Saved Highlights.
 */
@Composable
fun BrowserVaultSheet(
    initialTab: VaultTab,
    history: List<BrowserHistoryItem>,
    bookmarks: List<BrowserBookmarkItem>,
    highlights: List<BrowserHighlightItem>,
    saveHistoryEnabled: Boolean,
    onSetSaveHistory: (Boolean) -> Unit,
    onOpenUrl: (url: String, inNewTab: Boolean, highlightId: String?) -> Unit,
    onDeleteHistoryItem: (String) -> Unit,
    onClearHistorySince: (Long) -> Unit,
    onDeleteBookmark: (String) -> Unit,
    onDeleteHighlight: (String) -> Unit,
    onUpdateHighlightNote: (id: String, note: String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var activeTab by remember(initialTab) { mutableStateOf(initialTab) }
    var searchQuery by remember { mutableStateOf("") }
    var showClearMenu by remember { mutableStateOf(false) }
    var editingNoteFor by remember { mutableStateOf<BrowserHighlightItem?>(null) }

    val filteredHistory = remember(history, searchQuery) {
        BrowserDataEngine.filterHistory(history, searchQuery)
    }
    val filteredBookmarks = remember(bookmarks, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) bookmarks else bookmarks.filter {
            it.title.lowercase().contains(q) || it.url.lowercase().contains(q)
        }
    }
    val filteredHighlights = remember(highlights, searchQuery) {
        BrowserDataEngine.filterHighlights(highlights, searchQuery)
    }

    Surface(modifier = Modifier.fillMaxSize(), color = EmmaColors.Background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(EmmaColors.Surface)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = when (activeTab) {
                        VaultTab.HISTORY -> "Private History"
                        VaultTab.BOOKMARKS -> "Bookmarks"
                        VaultTab.HIGHLIGHTS -> "Saved Highlights"
                    },
                    color = EmmaColors.TextPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.weight(1f)
                )
                if (activeTab == VaultTab.HIGHLIGHTS && highlights.isNotEmpty()) {
                    IconButton(
                        onClick = {
                            val md = BrowserDataEngine.exportHighlightsMarkdown(highlights)
                            runCatching {
                                context.startActivity(
                                    Intent.createChooser(
                                        Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_SUBJECT, "Olvie Browser Highlights")
                                            putExtra(Intent.EXTRA_TEXT, md)
                                        },
                                        "Export Highlights"
                                    )
                                )
                            }
                        },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(Icons.Rounded.Share, "Export Highlights", tint = EmmaColors.Amber, modifier = Modifier.size(19.dp))
                    }
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Rounded.Close, "Close", tint = EmmaColors.TextPrimary, modifier = Modifier.size(20.dp))
                }
            }

            // Tab Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                VaultTab.entries.forEach { tab ->
                    val sel = activeTab == tab
                    val count = when (tab) {
                        VaultTab.HISTORY -> history.size
                        VaultTab.BOOKMARKS -> bookmarks.size
                        VaultTab.HIGHLIGHTS -> highlights.size
                    }
                    Surface(
                        onClick = { activeTab = tab },
                        shape = RoundedCornerShape(999.dp),
                        color = if (sel) EmmaColors.Orange.copy(alpha = 0.2f) else EmmaColors.Surface,
                        border = BorderStroke(1.dp, if (sel) EmmaColors.Orange else EmmaColors.BorderSubtle),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = "${tab.label} ($count)",
                            color = if (sel) EmmaColors.Amber else EmmaColors.TextSecondary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
            }

            // Search bar
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                singleLine = true,
                placeholder = { Text("Search ${activeTab.label.lowercase()}…", fontSize = 13.sp) },
                leadingIcon = { Icon(Icons.Rounded.Search, null, tint = EmmaColors.TextSecondary, modifier = Modifier.size(18.dp)) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Rounded.Close, "Clear search", tint = EmmaColors.TextSecondary, modifier = Modifier.size(16.dp))
                        }
                    }
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = EmmaColors.Teal,
                    unfocusedBorderColor = EmmaColors.BorderSubtle,
                    focusedContainerColor = EmmaColors.Surface,
                    unfocusedContainerColor = EmmaColors.Surface,
                    focusedTextColor = EmmaColors.TextPrimary,
                    unfocusedTextColor = EmmaColors.TextPrimary
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
            )

            Spacer(Modifier.height(8.dp))

            // History Controls Row
            if (activeTab == VaultTab.HISTORY) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "AES-256 Local Encrypted History",
                            color = EmmaColors.TextPrimary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Never synced · Ghost tabs are never recorded",
                            color = EmmaColors.TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                    Switch(
                        checked = saveHistoryEnabled,
                        onCheckedChange = onSetSaveHistory,
                        colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = EmmaColors.Teal)
                    )
                    if (history.isNotEmpty()) {
                        OutlinedButton(
                            onClick = { showClearMenu = true },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, EmmaColors.Danger.copy(alpha = 0.55f)),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text("Clear", color = EmmaColors.Danger, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Content Lists
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when (activeTab) {
                    VaultTab.HISTORY -> {
                        if (filteredHistory.isEmpty()) {
                            item {
                                EmptyVaultState(
                                    icon = Icons.Rounded.History,
                                    title = "No browsing history",
                                    subtitle = "Sites you visit in regular tabs appear here locally (encrypted with Android Keystore)."
                                )
                            }
                        } else {
                            val grouped = groupHistoryByDay(filteredHistory)
                            grouped.forEach { (section, entries) ->
                                item(key = "sec_$section") {
                                    Text(
                                        text = section.uppercase(),
                                        color = EmmaColors.TextSecondary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
                                    )
                                }
                                items(entries, key = { it.id }) { item ->
                                    Surface(
                                        onClick = { onOpenUrl(item.url, false, null) },
                                        shape = RoundedCornerShape(14.dp),
                                        color = EmmaColors.Surface,
                                        border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = item.title,
                                                    color = EmmaColors.TextPrimary,
                                                    fontSize = 13.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "${formatTimeShort(item.visitedAtMs)} · ${item.url}",
                                                    color = EmmaColors.TextSecondary,
                                                    fontSize = 11.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            IconButton(
                                                onClick = { onOpenUrl(item.url, true, null) },
                                                modifier = Modifier.size(30.dp)
                                            ) {
                                                Icon(Icons.Rounded.Add, "Open in new tab", tint = EmmaColors.Teal, modifier = Modifier.size(18.dp))
                                            }
                                            IconButton(
                                                onClick = { onDeleteHistoryItem(item.id) },
                                                modifier = Modifier.size(30.dp)
                                            ) {
                                                Icon(Icons.Rounded.Delete, "Delete", tint = EmmaColors.TextSecondary, modifier = Modifier.size(17.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    VaultTab.BOOKMARKS -> {
                        if (filteredBookmarks.isEmpty()) {
                            item {
                                EmptyVaultState(
                                    icon = Icons.Rounded.Bookmark,
                                    title = "No bookmarks found",
                                    subtitle = "Bookmark any page from the browser menu for fast offline access."
                                )
                            }
                        } else {
                            items(filteredBookmarks, key = { it.id }) { bm ->
                                Surface(
                                    onClick = { onOpenUrl(bm.url, false, null) },
                                    shape = RoundedCornerShape(14.dp),
                                    color = EmmaColors.Surface,
                                    border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Rounded.Bookmark, null, tint = EmmaColors.Orange, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(bm.title, color = EmmaColors.TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(bm.url, color = EmmaColors.TextSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        IconButton(onClick = { onOpenUrl(bm.url, true, null) }, modifier = Modifier.size(30.dp)) {
                                            Icon(Icons.Rounded.Add, "Open in new tab", tint = EmmaColors.Teal, modifier = Modifier.size(18.dp))
                                        }
                                        IconButton(onClick = { onDeleteBookmark(bm.id) }, modifier = Modifier.size(30.dp)) {
                                            Icon(Icons.Rounded.Delete, "Remove", tint = EmmaColors.TextSecondary, modifier = Modifier.size(17.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }

                    VaultTab.HIGHLIGHTS -> {
                        if (filteredHighlights.isEmpty()) {
                            item {
                                EmptyVaultState(
                                    icon = Icons.Rounded.BorderColor,
                                    title = "No saved highlights yet",
                                    subtitle = "Tap the Highlighter icon in the toolbar or Reading Mode to save quotes and notes locally."
                                )
                            }
                        } else {
                            items(filteredHighlights, key = { it.id }) { hl ->
                                val hlColor = remember(hl.colorHex) {
                                    runCatching { Color(android.graphics.Color.parseColor(hl.colorHex)) }.getOrDefault(EmmaColors.Amber)
                                }
                                Surface(
                                    onClick = { onOpenUrl(hl.url, false, hl.id) },
                                    shape = RoundedCornerShape(14.dp),
                                    color = EmmaColors.Surface,
                                    border = BorderStroke(1.dp, hlColor.copy(alpha = 0.45f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Box(
                                                modifier = Modifier
                                                    .size(10.dp)
                                                    .background(hlColor, RoundedCornerShape(999.dp))
                                            )
                                            Spacer(Modifier.width(7.dp))
                                            Text(
                                                text = hl.pageTitle,
                                                color = EmmaColors.TextSecondary,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            IconButton(
                                                onClick = { clipboard.setText(AnnotatedString(hl.text)) },
                                                modifier = Modifier.size(26.dp)
                                            ) {
                                                Icon(Icons.Rounded.ContentCopy, "Copy", tint = EmmaColors.TextSecondary, modifier = Modifier.size(15.dp))
                                            }
                                            IconButton(
                                                onClick = { editingNoteFor = hl },
                                                modifier = Modifier.size(26.dp)
                                            ) {
                                                Icon(Icons.Rounded.Edit, "Note", tint = EmmaColors.Amber, modifier = Modifier.size(15.dp))
                                            }
                                            IconButton(
                                                onClick = { onDeleteHighlight(hl.id) },
                                                modifier = Modifier.size(26.dp)
                                            ) {
                                                Icon(Icons.Rounded.Delete, "Delete", tint = EmmaColors.TextSecondary, modifier = Modifier.size(15.dp))
                                            }
                                        }
                                        Text(
                                            text = "“${hl.text}”",
                                            color = EmmaColors.TextPrimary,
                                            fontSize = 13.sp,
                                            lineHeight = 18.sp
                                        )
                                        if (hl.note.isNotBlank()) {
                                            Text(
                                                text = "Note: ${hl.note}",
                                                color = EmmaColors.Teal,
                                                fontSize = 11.5.sp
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
    }

    if (showClearMenu) {
        val now = System.currentTimeMillis()
        val startOfToday = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        AlertDialog(
            onDismissRequest = { showClearMenu = false },
            containerColor = EmmaColors.Surface,
            title = { Text("Clear Private History", color = EmmaColors.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { onClearHistorySince(now - 3_600_000L); showClearMenu = false },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Clear Last Hour", color = EmmaColors.TextPrimary) }
                    OutlinedButton(
                        onClick = { onClearHistorySince(startOfToday); showClearMenu = false },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Clear Today", color = EmmaColors.TextPrimary) }
                    Button(
                        onClick = { onClearHistorySince(0L); showClearMenu = false },
                        colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Danger, contentColor = Color.White),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Clear All History", fontWeight = FontWeight.Bold) }
                }
            },
            confirmButton = {
                TextButton(onClick = { showClearMenu = false }) { Text("Cancel", color = EmmaColors.TextSecondary) }
            }
        )
    }

    editingNoteFor?.let { hl ->
        var draft by remember(hl.id) { mutableStateOf(hl.note) }
        AlertDialog(
            onDismissRequest = { editingNoteFor = null },
            containerColor = EmmaColors.Surface,
            title = { Text("Highlight Note", color = EmmaColors.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    placeholder = { Text("Add a note for this quote…") },
                    maxLines = 4,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = EmmaColors.Orange,
                        unfocusedBorderColor = EmmaColors.Border,
                        focusedTextColor = EmmaColors.TextPrimary,
                        unfocusedTextColor = EmmaColors.TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onUpdateHighlightNote(hl.id, draft)
                        editingNoteFor = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Orange, contentColor = EmmaColors.OnAccent)
                ) { Text("Save", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { editingNoteFor = null }) { Text("Cancel", color = EmmaColors.TextSecondary) }
            }
        )
    }
}

@Composable
private fun EmptyVaultState(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 48.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, null, tint = EmmaColors.TextSecondary, modifier = Modifier.size(36.dp))
        Spacer(Modifier.height(10.dp))
        Text(title, color = EmmaColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text(
            text = subtitle,
            color = EmmaColors.TextSecondary,
            fontSize = 12.sp,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
    }
}

private fun groupHistoryByDay(items: List<BrowserHistoryItem>): List<Pair<String, List<BrowserHistoryItem>>> {
    val cal = Calendar.getInstance()
    cal.set(Calendar.HOUR_OF_DAY, 0)
    cal.set(Calendar.MINUTE, 0)
    cal.set(Calendar.SECOND, 0)
    cal.set(Calendar.MILLISECOND, 0)
    val todayStart = cal.timeInMillis
    val yesterdayStart = todayStart - 86_400_000L

    val today = mutableListOf<BrowserHistoryItem>()
    val yesterday = mutableListOf<BrowserHistoryItem>()
    val earlier = mutableListOf<BrowserHistoryItem>()
    items.forEach { item ->
        when {
            item.visitedAtMs >= todayStart -> today.add(item)
            item.visitedAtMs >= yesterdayStart -> yesterday.add(item)
            else -> earlier.add(item)
        }
    }
    return buildList {
        if (today.isNotEmpty()) add("Today" to today)
        if (yesterday.isNotEmpty()) add("Yesterday" to yesterday)
        if (earlier.isNotEmpty()) add("Earlier" to earlier)
    }
}

private fun formatTimeShort(tsMs: Long): String =
    runCatching { SimpleDateFormat("h:mm a", Locale.US).format(Date(tsMs)) }.getOrDefault("")
