package com.wannlabs.emma.dialer

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Message
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wannlabs.emma.MainActivity
import com.wannlabs.emma.core.DefaultRoleHelper
import com.wannlabs.emma.core.EmmaApp
import com.wannlabs.emma.core.RestrictedCapability
import com.wannlabs.emma.core.RestrictedSettingsHelper
import com.wannlabs.emma.messaging.EmmaMessagesActivity
import com.wannlabs.emma.ui.components.RestrictedSettingsDialog
import com.wannlabs.emma.ui.theme.EmmaColors
import com.wannlabs.emma.ui.theme.EmmaTheme
import kotlinx.coroutines.launch

/**
 * Full Default Phone & Dialer App ("Olvie Phone") replacing the system Phone app.
 * Handles tel: intents, T9 Keypad, Recents with Emma Call Screening transcripts,
 * Contacts, and Emma Call Guard settings.
 */
class EmmaDialerActivity : ComponentActivity() {

    private var initialDialNumber = mutableStateOf("")
    private var initialTab = mutableIntStateOf(0)
    private var roleRefreshNonce = mutableIntStateOf(0)
    private var pendingRoleCapability: RestrictedCapability? = null
    private var restrictedRoleDialog = mutableStateOf<RestrictedCapability?>(null)

    private val roleLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        roleRefreshNonce.intValue += 1
        val cap = pendingRoleCapability
        pendingRoleCapability = null
        if (cap != null) {
            val granted = when (cap) {
                RestrictedCapability.DEFAULT_DIALER -> DefaultRoleHelper.isDefaultDialer(this)
                RestrictedCapability.CALL_SCREENING -> DefaultRoleHelper.isDefaultCallScreener(this)
                else -> true
            }
            val provenance = RestrictedSettingsHelper.inspectProvenance(this)
            if (RestrictedSettingsHelper.shouldShowUnlockDialogAfterDenial(
                    apiLevel = provenance.apiLevel,
                    capability = cap,
                    isGrantedNow = granted,
                    installerPackage = provenance.installerPackage,
                    packageSource = provenance.packageSource,
                    isGrapheneOs = provenance.isGrapheneOrHardenedOs
                )
            ) {
                restrictedRoleDialog.value = cap
            }
        }
    }

    private fun launchRoleRequest(capability: RestrictedCapability, intent: Intent) {
        pendingRoleCapability = capability
        roleLauncher.launch(intent)
    }

    private val permLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        roleRefreshNonce.intValue += 1
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        consumeIntent(intent)

        val container = EmmaApp.containerOf(this)
        val repo = container.dialerRepository
        val screeningStore = container.callScreeningStore

        if (!repo.hasCallLogPermission() || !repo.hasContactsPermission() || !repo.hasCallPhonePermission()) {
            permLauncher.launch(
                arrayOf(
                    Manifest.permission.CALL_PHONE,
                    Manifest.permission.READ_CALL_LOG,
                    Manifest.permission.WRITE_CALL_LOG,
                    Manifest.permission.READ_CONTACTS,
                    Manifest.permission.READ_PHONE_STATE,
                    Manifest.permission.ANSWER_PHONE_CALLS,
                    Manifest.permission.RECORD_AUDIO
                )
            )
        }

        setContent {
            EmmaTheme {
                val scope = rememberCoroutineScope()
                var activeTab by remember { mutableIntStateOf(initialTab.intValue) }
                var dialNumber by remember { mutableStateOf(initialDialNumber.value) }
                var recentCalls by remember { mutableStateOf<List<DialerCallEntry>>(emptyList()) }
                var contacts by remember { mutableStateOf<List<DialerContact>>(emptyList()) }

                val screeningMode by screeningStore.mode.collectAsState()
                val greeting by screeningStore.greeting.collectAsState()
                val blockedNumbers by screeningStore.blockedNumbers.collectAsState()
                val screenedRecords by screeningStore.screenedCalls.collectAsState()
                val activeCall by CallManager.state.collectAsState()

                val refreshKey = roleRefreshNonce.intValue
                val roles = remember(refreshKey) { DefaultRoleHelper.snapshot(this@EmmaDialerActivity) }

                LaunchedEffect(initialDialNumber.value) {
                    if (initialDialNumber.value.isNotBlank()) {
                        dialNumber = initialDialNumber.value
                        activeTab = 0
                    }
                }

                LaunchedEffect(refreshKey, activeTab) {
                    contacts = repo.loadContacts()
                    recentCalls = repo.loadRecentCalls()
                    if (activeTab == 1) repo.markMissedCallsRead()
                }

                Scaffold(
                    containerColor = EmmaColors.Background,
                    topBar = {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(EmmaColors.Background)
                                .statusBarsPadding()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.Shield, null, tint = EmmaColors.Amber, modifier = Modifier.size(22.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Olvie Phone",
                                    color = EmmaColors.TextPrimary,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(onClick = {
                                    startActivity(Intent(this@EmmaDialerActivity, EmmaMessagesActivity::class.java))
                                }) {
                                    Icon(Icons.AutoMirrored.Rounded.Message, "Olvie Messages", tint = EmmaColors.Teal)
                                }
                                IconButton(onClick = {
                                    startActivity(Intent(this@EmmaDialerActivity, MainActivity::class.java))
                                }) {
                                    Icon(Icons.Rounded.AutoAwesome, "Olvie AI", tint = EmmaColors.Amber)
                                }
                            }

                            if (activeCall.hasCall) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = Color(0xFF16A34A),
                                    onClick = {
                                        startActivity(Intent(this@EmmaDialerActivity, InCallActivity::class.java))
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = "Return to ongoing call · ${activeCall.displayName}",
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                    )
                                }
                            } else if (!roles.isDefaultDialer) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = EmmaColors.Orange.copy(alpha = 0.16f),
                                    border = BorderStroke(1.dp, EmmaColors.Orange.copy(alpha = 0.5f)),
                                    onClick = {
                                        launchRoleRequest(
                                            RestrictedCapability.DEFAULT_DIALER,
                                            DefaultRoleHelper.createRequestDialerIntent(this@EmmaDialerActivity)
                                        )
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = "Tap to set Olvie Phone as your Default Phone app →",
                                        color = EmmaColors.Amber,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                    )
                                }
                            }
                        }
                    },
                    bottomBar = {
                        NavigationBar(
                            containerColor = EmmaColors.Surface,
                            modifier = Modifier.navigationBarsPadding()
                        ) {
                            val navItems = listOf(
                                Triple("Keypad", Icons.Rounded.Dialpad, 0),
                                Triple("Recents", Icons.Rounded.History, 1),
                                Triple("Contacts", Icons.Rounded.Contacts, 2),
                                Triple("Screening", Icons.Rounded.Shield, 3)
                            )
                            navItems.forEach { (label, icon, idx) ->
                                NavigationBarItem(
                                    selected = activeTab == idx,
                                    onClick = { activeTab = idx },
                                    icon = { Icon(icon, contentDescription = label) },
                                    label = { Text(label, fontSize = 11.sp) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = EmmaColors.Amber,
                                        selectedTextColor = EmmaColors.Amber,
                                        unselectedIconColor = EmmaColors.TextSecondary,
                                        unselectedTextColor = EmmaColors.TextSecondary,
                                        indicatorColor = EmmaColors.Orange.copy(alpha = 0.2f)
                                    )
                                )
                            }
                        }
                    }
                ) { inner ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(inner)
                    ) {
                        when (activeTab) {
                            0 -> DialerKeypadTab(
                                number = dialNumber,
                                contacts = contacts,
                                onNumberChange = { dialNumber = it },
                                onCall = { num ->
                                    if (!repo.placeCall(num)) {
                                        Toast.makeText(this@EmmaDialerActivity, "Couldn't start call.", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                onMessage = ::openMessagesForNumber
                            )

                            1 -> DialerRecentsTab(
                                calls = recentCalls,
                                screenedRecords = screenedRecords,
                                blockedNumbers = blockedNumbers,
                                onCall = { repo.placeCall(it) },
                                onMessage = ::openMessagesForNumber,
                                onToggleBlock = { num, block ->
                                    if (block) {
                                        screeningStore.blockNumber(num)
                                        Toast.makeText(this@EmmaDialerActivity, "Blocked $num", Toast.LENGTH_SHORT).show()
                                    } else {
                                        screeningStore.unblockNumber(num)
                                        Toast.makeText(this@EmmaDialerActivity, "Unblocked $num", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                onDeleteCall = { id ->
                                    scope.launch {
                                        repo.deleteCallEntry(id)
                                        recentCalls = repo.loadRecentCalls()
                                    }
                                }
                            )

                            2 -> DialerContactsTab(
                                contacts = contacts,
                                onCall = { repo.placeCall(it) },
                                onMessage = ::openMessagesForNumber
                            )

                            3 -> DialerScreeningTab(
                                mode = screeningMode,
                                greeting = greeting,
                                blockedNumbers = blockedNumbers,
                                screenedRecords = screenedRecords,
                                isDefaultDialer = roles.isDefaultDialer,
                                isDefaultCallScreener = roles.isDefaultCallScreener,
                                onRequestDefaultDialer = {
                                    launchRoleRequest(
                                        RestrictedCapability.DEFAULT_DIALER,
                                        DefaultRoleHelper.createRequestDialerIntent(this@EmmaDialerActivity)
                                    )
                                },
                                onRequestDefaultScreener = {
                                    launchRoleRequest(
                                        RestrictedCapability.CALL_SCREENING,
                                        DefaultRoleHelper.createRequestCallScreeningIntent(this@EmmaDialerActivity)
                                    )
                                },
                                onSetMode = screeningStore::setMode,
                                onSaveGreeting = {
                                    screeningStore.setGreeting(it)
                                    Toast.makeText(this@EmmaDialerActivity, "Saved Olvie screening greeting.", Toast.LENGTH_SHORT).show()
                                },
                                onAddBlocked = {
                                    screeningStore.blockNumber(it)
                                    Toast.makeText(this@EmmaDialerActivity, "Blocked $it", Toast.LENGTH_SHORT).show()
                                },
                                onRemoveBlocked = screeningStore::unblockNumber,
                                onCall = { repo.placeCall(it) },
                                onMessage = ::openMessagesForNumber
                            )
                        }
                    }
                }

                restrictedRoleDialog.value?.let { cap ->
                    val alreadyGranted = when (cap) {
                        RestrictedCapability.DEFAULT_DIALER -> roles.isDefaultDialer
                        RestrictedCapability.CALL_SCREENING -> roles.isDefaultCallScreener
                        else -> false
                    }
                    if (!alreadyGranted) {
                        val provenance = remember { RestrictedSettingsHelper.inspectProvenance(this@EmmaDialerActivity) }
                        RestrictedSettingsDialog(
                            capability = cap,
                            isGrapheneOs = provenance.isGrapheneOrHardenedOs,
                            onOpenAppInfo = { RestrictedSettingsHelper.openAppInfo(this@EmmaDialerActivity) },
                            onOpenDefaultApps = { RestrictedSettingsHelper.openDefaultAppsSettings(this@EmmaDialerActivity) },
                            onRetry = {
                                restrictedRoleDialog.value = null
                                val retryIntent = when (cap) {
                                    RestrictedCapability.CALL_SCREENING -> DefaultRoleHelper.createRequestCallScreeningIntent(this@EmmaDialerActivity)
                                    else -> DefaultRoleHelper.createRequestDialerIntent(this@EmmaDialerActivity)
                                }
                                launchRoleRequest(cap, retryIntent)
                            },
                            onDismiss = { restrictedRoleDialog.value = null }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        consumeIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        roleRefreshNonce.intValue += 1
    }

    private fun consumeIntent(intent: Intent?) {
        if (intent == null) return
        val data = intent.data
        if (data?.scheme.equals("tel", ignoreCase = true)) {
            val number = data?.schemeSpecificPart.orEmpty().trim()
            if (number.isNotBlank()) {
                initialDialNumber.value = number
                initialTab.intValue = 0
            }
        }
        if (intent.getBooleanExtra(EXTRA_OPEN_SCREENING, false)) {
            initialTab.intValue = 3
        }
    }

    private fun openMessagesForNumber(number: String) {
        val intent = Intent(this, EmmaMessagesActivity::class.java).apply {
            action = Intent.ACTION_SENDTO
            data = Uri.parse("smsto:${Uri.encode(number)}")
        }
        startActivity(intent)
    }

    companion object {
        const val EXTRA_OPEN_SCREENING = "extra_open_screening"
    }
}
