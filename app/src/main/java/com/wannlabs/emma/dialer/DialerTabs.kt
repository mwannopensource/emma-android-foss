package com.wannlabs.emma.dialer

import android.content.Intent
import android.provider.CallLog
import android.provider.ContactsContract
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.automirrored.rounded.CallMade
import androidx.compose.material.icons.automirrored.rounded.CallMissed
import androidx.compose.material.icons.automirrored.rounded.CallReceived
import androidx.compose.material.icons.automirrored.rounded.Message
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wannlabs.emma.core.CallScreeningMode
import com.wannlabs.emma.core.ScreenedCallRecord
import com.wannlabs.emma.ui.theme.EmmaColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DialerKeypadTab(
    number: String,
    contacts: List<DialerContact>,
    onNumberChange: (String) -> Unit,
    onCall: (String) -> Unit,
    onMessage: (String) -> Unit
) {
    val matches = remember(number, contacts) { DialerRepository.matchT9Contacts(number, contacts) }
    val keys = listOf(
        listOf("1" to "", "2" to "ABC", "3" to "DEF"),
        listOf("4" to "GHI", "5" to "JKL", "6" to "MNO"),
        listOf("7" to "PQRS", "8" to "TUV", "9" to "WXYZ"),
        listOf("*" to "", "0" to "+", "#" to "")
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // T9 live matches
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (matches.isEmpty() && number.isBlank()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 40.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Dial a number or type T9 letters to find a contact",
                            color = EmmaColors.TextSecondary,
                            fontSize = 13.sp
                        )
                    }
                }
            } else {
                items(matches, key = { it.id }) { contact ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = EmmaColors.Surface,
                        border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
                        onClick = { onCall(contact.phoneNumber) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(contact.displayName, color = EmmaColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text(contact.phoneNumber, color = EmmaColors.TextSecondary, fontSize = 12.sp)
                            }
                            IconButton(onClick = { onMessage(contact.phoneNumber) }) {
                                Icon(Icons.AutoMirrored.Rounded.Message, "Text", tint = EmmaColors.Teal, modifier = Modifier.size(19.dp))
                            }
                            IconButton(onClick = { onCall(contact.phoneNumber) }) {
                                Icon(Icons.Rounded.Call, "Call", tint = EmmaColors.Amber, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }
            }
        }

        // Number display bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Spacer(Modifier.width(40.dp))
            Text(
                text = number.ifBlank { " " },
                color = EmmaColors.TextPrimary,
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (number.isNotEmpty()) {
                IconButton(onClick = { onNumberChange(number.dropLast(1)) }) {
                    Icon(Icons.AutoMirrored.Rounded.Backspace, "Backspace", tint = EmmaColors.TextSecondary)
                }
            } else {
                Spacer(Modifier.width(40.dp))
            }
        }

        // 4x3 Dialpad Grid
        keys.forEach { row ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                row.forEach { (digit, letters) ->
                    Surface(
                        shape = CircleShape,
                        color = EmmaColors.SurfaceElevated,
                        border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
                        onClick = { onNumberChange(number + digit) },
                        modifier = Modifier.size(68.dp)
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(digit, color = EmmaColors.TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                            if (letters.isNotEmpty()) {
                                Text(letters, color = EmmaColors.TextSecondary, fontSize = 9.sp, letterSpacing = 1.sp)
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 14.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = { if (number.isNotBlank()) onMessage(number) },
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(EmmaColors.SurfaceElevated)
            ) {
                Icon(Icons.AutoMirrored.Rounded.Message, "Send Text", tint = EmmaColors.Teal)
            }

            Box(
                modifier = Modifier
                    .size(66.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF16A34A))
                    .clickable { if (number.isNotBlank()) onCall(number) },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Call, "Place Call", tint = Color.White, modifier = Modifier.size(28.dp))
            }

            IconButton(
                onClick = { onNumberChange(if (number.endsWith("0")) number.dropLast(1) + "+" else "$number+") },
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(EmmaColors.SurfaceElevated)
            ) {
                Text("+", color = EmmaColors.Amber, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun DialerRecentsTab(
    calls: List<DialerCallEntry>,
    screenedRecords: List<ScreenedCallRecord>,
    blockedNumbers: List<String>,
    onCall: (String) -> Unit,
    onMessage: (String) -> Unit,
    onToggleBlock: (String, Boolean) -> Unit,
    onDeleteCall: (String) -> Unit
) {
    var filter by remember { mutableStateOf("ALL") } // ALL, MISSED, SCREENED
    var expandedId by remember { mutableStateOf<String?>(null) }
    val timeFmt = remember { SimpleDateFormat("MMM d, h:mm a", Locale.US) }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
        Row(
            modifier = Modifier.padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("ALL" to "All", "MISSED" to "Missed", "SCREENED" to "Olvie Screened").forEach { (key, label) ->
                val selected = filter == key
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (selected) EmmaColors.Orange.copy(alpha = 0.2f) else EmmaColors.SurfaceElevated,
                    border = BorderStroke(1.dp, if (selected) EmmaColors.Orange else EmmaColors.BorderSubtle),
                    onClick = { filter = key }
                ) {
                    Text(
                        text = label,
                        color = if (selected) EmmaColors.Amber else EmmaColors.TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            }
        }

        if (filter == "SCREENED") {
            LazyColumn(
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (screenedRecords.isEmpty()) {
                    item {
                        Text(
                            text = "No calls screened by Olvie yet. Tap 'Screen Call with Olvie AI' when an incoming call rings, or turn on Auto-Screen in the Screening tab.",
                            color = EmmaColors.TextSecondary,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                } else {
                    items(screenedRecords, key = { it.id }) { rec ->
                        ScreenedCallCard(rec, timeFmt, onCall, onMessage)
                    }
                }
            }
            return
        }

        val visible = remember(calls, filter) {
            if (filter == "MISSED") calls.filter { it.type == CallLog.Calls.MISSED_TYPE } else calls
        }

        LazyColumn(
            contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (visible.isEmpty()) {
                item {
                    Text(
                        text = "No call history found. Make sure Call Log permission is granted.",
                        color = EmmaColors.TextSecondary,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else {
                items(visible, key = { it.id }) { entry ->
                    val screened = screenedRecords.firstOrNull { CallScreeningEngine.numbersMatch(it.number, entry.number) }
                    val isBlocked = blockedNumbers.any { CallScreeningEngine.numbersMatch(it, entry.number) }
                    val isExpanded = expandedId == entry.id

                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = EmmaColors.Surface,
                        border = BorderStroke(
                            1.dp,
                            if (screened != null) EmmaColors.Teal.copy(alpha = 0.35f) else EmmaColors.BorderSubtle
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { expandedId = if (isExpanded) null else entry.id }
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                val (icon, iconColor) = when (entry.type) {
                                    CallLog.Calls.MISSED_TYPE -> Icons.AutoMirrored.Rounded.CallMissed to EmmaColors.Danger
                                    CallLog.Calls.OUTGOING_TYPE -> Icons.AutoMirrored.Rounded.CallMade to EmmaColors.Teal
                                    else -> Icons.AutoMirrored.Rounded.CallReceived to EmmaColors.Amber
                                }
                                Icon(icon, contentDescription = null, tint = iconColor, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = entry.displayName,
                                        color = if (entry.type == CallLog.Calls.MISSED_TYPE) EmmaColors.Danger else EmmaColors.TextPrimary,
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val durStr = if (entry.durationSec > 0) " · ${entry.durationSec}s" else ""
                                    Text(
                                        text = "${timeFmt.format(Date(entry.timestampMs))}$durStr",
                                        color = EmmaColors.TextSecondary,
                                        fontSize = 11.5.sp
                                    )
                                    if (screened != null) {
                                        Text(
                                            text = "Olvie Screened: ${screened.summary.take(65)}",
                                            color = EmmaColors.Teal,
                                            fontSize = 11.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                IconButton(onClick = { onCall(entry.number) }) {
                                    Icon(Icons.Rounded.Call, "Call back", tint = Color(0xFF16A34A))
                                }
                            }

                            if (isExpanded) {
                                Spacer(Modifier.height(10.dp))
                                if (screened != null && screened.transcript.isNotEmpty()) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = EmmaColors.SurfaceElevated,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(modifier = Modifier.padding(10.dp)) {
                                            Text("Olvie Screening Transcript", color = EmmaColors.Amber, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                            screened.transcript.take(6).forEach { line ->
                                                Text(
                                                    text = "${line.speaker}: ${line.text}",
                                                    color = EmmaColors.TextPrimary,
                                                    fontSize = 12.sp,
                                                    modifier = Modifier.padding(top = 3.dp)
                                                )
                                            }
                                        }
                                    }
                                    Spacer(Modifier.height(8.dp))
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    SmallActionPill(Icons.AutoMirrored.Rounded.Message, "Text", EmmaColors.Teal) {
                                        onMessage(entry.number)
                                    }
                                    SmallActionPill(
                                        Icons.Rounded.Block,
                                        if (isBlocked) "Unblock" else "Block",
                                        if (isBlocked) EmmaColors.Amber else EmmaColors.Danger
                                    ) { onToggleBlock(entry.number, !isBlocked) }
                                    SmallActionPill(Icons.Rounded.DeleteOutline, "Delete", EmmaColors.TextSecondary) {
                                        onDeleteCall(entry.id)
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

@Composable
fun DialerContactsTab(
    contacts: List<DialerContact>,
    onCall: (String) -> Unit,
    onMessage: (String) -> Unit
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    val filtered = remember(contacts, query) {
        if (query.isBlank()) contacts
        else contacts.filter {
            it.displayName.contains(query, ignoreCase = true) ||
                it.phoneNumber.contains(query, ignoreCase = true)
        }
    }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search contacts…", color = EmmaColors.TextSecondary, fontSize = 14.sp) },
                leadingIcon = { Icon(Icons.Rounded.Search, null, tint = EmmaColors.TextSecondary) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = EmmaColors.Orange,
                    unfocusedBorderColor = EmmaColors.BorderSubtle,
                    focusedContainerColor = EmmaColors.Surface,
                    unfocusedContainerColor = EmmaColors.Surface,
                    focusedTextColor = EmmaColors.TextPrimary,
                    unfocusedTextColor = EmmaColors.TextPrimary
                ),
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            IconButton(
                onClick = {
                    val addIntent = Intent(ContactsContract.Intents.Insert.ACTION).apply {
                        type = ContactsContract.RawContacts.CONTENT_TYPE
                    }
                    runCatching { context.startActivity(addIntent) }
                },
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(EmmaColors.Orange.copy(alpha = 0.2f))
            ) {
                Icon(Icons.Rounded.PersonAdd, "Add Contact", tint = EmmaColors.Amber)
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(filtered, key = { it.id }) { c ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = EmmaColors.Surface,
                    border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(EmmaColors.SurfaceElevated),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = c.displayName.firstOrNull()?.uppercase() ?: "?",
                                color = EmmaColors.Amber,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = c.displayName,
                                    color = EmmaColors.TextPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (c.starred) {
                                    Spacer(Modifier.width(4.dp))
                                    Icon(Icons.Rounded.Star, null, tint = EmmaColors.Amber, modifier = Modifier.size(14.dp))
                                }
                            }
                            Text(c.phoneNumber, color = EmmaColors.TextSecondary, fontSize = 12.sp)
                        }
                        IconButton(onClick = { onMessage(c.phoneNumber) }) {
                            Icon(Icons.AutoMirrored.Rounded.Message, "Text", tint = EmmaColors.Teal, modifier = Modifier.size(19.dp))
                        }
                        IconButton(onClick = { onCall(c.phoneNumber) }) {
                            Icon(Icons.Rounded.Call, "Call", tint = Color(0xFF16A34A), modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DialerScreeningTab(
    mode: CallScreeningMode,
    greeting: String,
    blockedNumbers: List<String>,
    screenedRecords: List<ScreenedCallRecord>,
    isDefaultDialer: Boolean,
    isDefaultCallScreener: Boolean,
    onRequestDefaultDialer: () -> Unit,
    onRequestDefaultScreener: () -> Unit,
    onSetMode: (CallScreeningMode) -> Unit,
    onSaveGreeting: (String) -> Unit,
    onAddBlocked: (String) -> Unit,
    onRemoveBlocked: (String) -> Unit,
    onCall: (String) -> Unit,
    onMessage: (String) -> Unit
) {
    var greetingDraft by remember(greeting) { mutableStateOf(greeting) }
    var blockInput by remember { mutableStateOf("") }
    val timeFmt = remember { SimpleDateFormat("MMM d, h:mm a", Locale.US) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Role activation status card
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = EmmaColors.Surface,
            border = BorderStroke(1.dp, EmmaColors.Border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.AutoAwesome, null, tint = EmmaColors.Amber)
                    Spacer(Modifier.width(8.dp))
                    Text("Olvie Phone & Call Guard Roles", color = EmmaColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onRequestDefaultDialer,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isDefaultDialer) EmmaColors.SurfaceElevated else EmmaColors.Orange,
                            contentColor = if (isDefaultDialer) EmmaColors.Teal else EmmaColors.OnAccent
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (isDefaultDialer) "Default Phone ✓" else "Set Default Phone", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = onRequestDefaultScreener,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isDefaultCallScreener) EmmaColors.SurfaceElevated else EmmaColors.Teal,
                            contentColor = if (isDefaultCallScreener) EmmaColors.Teal else EmmaColors.OnAccent
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (isDefaultCallScreener) "Call Screener ✓" else "Enable Screener", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Screening Mode Selector
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = EmmaColors.Surface,
            border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Olvie Call Screening Mode", color = EmmaColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                val modes = listOf(
                    Triple(CallScreeningMode.SPAM_ONLY, "Auto-Block Spam + Manual Screen Button", "Blocks high-risk/spoofed spam automatically; tap 'Screen with Olvie' on any ringing call."),
                    Triple(CallScreeningMode.AUTO_SCREEN_UNKNOWN, "Auto-Screen Unknown Callers", "Olvie automatically answers unknown numbers, asks who's calling, and shows live transcript."),
                    Triple(CallScreeningMode.AUTO_SCREEN_ALL, "Auto-Screen All Calls (Except VIP)", "Olvie screens every call first before you decide whether to pick up."),
                    Triple(CallScreeningMode.OFF, "Manual Screening Only", "Never auto-block or auto-answer; 'Screen with Olvie' button stays available on incoming calls.")
                )
                modes.forEach { (m, title, desc) ->
                    val selected = mode == m
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) EmmaColors.Orange.copy(alpha = 0.16f) else EmmaColors.SurfaceElevated,
                        border = BorderStroke(1.dp, if (selected) EmmaColors.Orange else EmmaColors.BorderSubtle),
                        onClick = { onSetMode(m) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(title, color = if (selected) EmmaColors.Amber else EmmaColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                            Text(desc, color = EmmaColors.TextSecondary, fontSize = 11.5.sp, lineHeight = 16.sp)
                        }
                    }
                }
            }
        }

        // Custom Emma Greeting
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = EmmaColors.Surface,
            border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Olvie Screening Greeting", color = EmmaColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                OutlinedTextField(
                    value = greetingDraft,
                    onValueChange = { greetingDraft = it },
                    maxLines = 3,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = EmmaColors.Orange,
                        unfocusedBorderColor = EmmaColors.BorderSubtle,
                        focusedTextColor = EmmaColors.TextPrimary,
                        unfocusedTextColor = EmmaColors.TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = { onSaveGreeting(greetingDraft) },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Orange, contentColor = EmmaColors.OnAccent)
                ) {
                    Text("Save Greeting", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }
        }

        // Blocked Numbers Manager
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = EmmaColors.Surface,
            border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Shield, null, tint = EmmaColors.Danger, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Blocked Numbers (${blockedNumbers.size})", color = EmmaColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = blockInput,
                        onValueChange = { blockInput = it },
                        placeholder = { Text("+1 555 010 9999", color = EmmaColors.TextSecondary, fontSize = 13.sp) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    IconButton(
                        onClick = {
                            if (blockInput.isNotBlank()) {
                                onAddBlocked(blockInput.trim())
                                blockInput = ""
                            }
                        },
                        modifier = Modifier.clip(CircleShape).background(EmmaColors.Danger)
                    ) {
                        Icon(Icons.Rounded.Add, "Block", tint = Color.White)
                    }
                }
                blockedNumbers.forEach { num ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(num, color = EmmaColors.TextPrimary, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        IconButton(onClick = { onRemoveBlocked(num) }, modifier = Modifier.size(30.dp)) {
                            Icon(Icons.Rounded.DeleteOutline, "Unblock", tint = EmmaColors.TextSecondary, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }

        // Recent Screened Calls
        if (screenedRecords.isNotEmpty()) {
            Text("RECENTLY SCREENED BY EMMA", color = EmmaColors.Amber, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
            screenedRecords.take(15).forEach { rec ->
                ScreenedCallCard(rec, timeFmt, onCall, onMessage)
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun ScreenedCallCard(
    rec: ScreenedCallRecord,
    timeFmt: SimpleDateFormat,
    onCall: (String) -> Unit,
    onMessage: (String) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = EmmaColors.Surface,
        border = BorderStroke(1.dp, EmmaColors.Teal.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(rec.contactName, color = EmmaColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.weight(1f))
                Text(rec.verdict.name.replace('_', ' '), color = EmmaColors.Teal, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
            }
            Text("${rec.number} · ${timeFmt.format(Date(rec.timestampMs))} · ${rec.actionTaken}", color = EmmaColors.TextSecondary, fontSize = 11.sp)
            if (rec.summary.isNotBlank()) {
                Text(rec.summary, color = EmmaColors.Peach, fontSize = 12.5.sp, lineHeight = 17.sp)
            }
            rec.transcript.take(4).forEach { line ->
                Text("${line.speaker}: ${line.text}", color = EmmaColors.TextSecondary, fontSize = 11.5.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                SmallActionPill(Icons.Rounded.Call, "Call Back", Color(0xFF16A34A)) { onCall(rec.number) }
                SmallActionPill(Icons.AutoMirrored.Rounded.Message, "Message", EmmaColors.Teal) { onMessage(rec.number) }
            }
        }
    }
}

@Composable
private fun SmallActionPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = tint.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.4f)),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(4.dp))
            Text(label, color = tint, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}
