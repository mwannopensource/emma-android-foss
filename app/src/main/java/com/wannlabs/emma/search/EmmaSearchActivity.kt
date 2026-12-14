package com.wannlabs.emma.search

import android.Manifest
import android.app.SearchManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Message
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import com.wannlabs.emma.MainActivity
import com.wannlabs.emma.core.EmmaApp
import com.wannlabs.emma.core.EmmaSearchMode
import com.wannlabs.emma.core.RecentSearchItem
import com.wannlabs.emma.core.VoicePhase
import com.wannlabs.emma.core.WebSearchEngine
import com.wannlabs.emma.dialer.DialerContact
import com.wannlabs.emma.messaging.EmmaMessagesActivity
import com.wannlabs.emma.ui.components.SecureBrowserDialog
import com.wannlabs.emma.ui.components.WannlabsAppInfo
import com.wannlabs.emma.ui.theme.EmmaColors
import com.wannlabs.emma.ui.theme.EmmaTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SearchableAppItem(
    val packageName: String,
    val activityName: String,
    val label: String,
    val icon: ImageBitmap?
)

/**
 * Full Google Search replacement ("Olvie Search"):
 * - Handles ACTION_WEB_SEARCH, ACTION_SEARCH, GLOBAL_SEARCH, PROCESS_TEXT ("Search with Olvie"),
 *   and home-screen Emma Search Bar / Emma Home Launcher search taps.
 * - Combines Emma AI Answers, Anti-Fingerprinting Private Web Search (DuckDuckGo/Brave/Startpage/Google),
 *   Wannlabs Apps, Installed Android Apps, Contacts, Instant Math, and Visual Search.
 */
class EmmaSearchActivity : ComponentActivity() {

    private var incomingQuery = mutableStateOf("")
    private var autoVoice = mutableStateOf(false)
    private var autoVisual = mutableStateOf(false)
    private var forceAiMode = mutableStateOf(false)
    private var pickedVisualUri = mutableStateOf<Uri?>(null)

    private val visualPicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) pickedVisualUri.value = uri
    }

    private val micPermLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) autoVoice.value = true
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        consumeIntent(intent)

        val container = EmmaApp.containerOf(this)
        val storage = container.storage

        setContent {
            EmmaTheme {
                val scope = rememberCoroutineScope()
                val focusRequester = remember { FocusRequester() }
                val voicePhase by container.voiceController.phase.collectAsState()

                var query by remember { mutableStateOf(incomingQuery.value) }
                var searchMode by remember {
                    mutableStateOf(
                        if (forceAiMode.value) EmmaSearchMode.EMMA_AI else storage.getDefaultSearchMode()
                    )
                }
                var webEngine by remember { mutableStateOf(storage.getWebSearchEngine()) }
                var engineMenuOpen by remember { mutableStateOf(false) }

                var installedApps by remember { mutableStateOf<List<SearchableAppItem>>(emptyList()) }
                var contacts by remember { mutableStateOf<List<DialerContact>>(emptyList()) }
                var recentSearches by remember { mutableStateOf(storage.getRecentSearches()) }

                var aiAnswer by remember { mutableStateOf<String?>(null) }
                var aiLoading by remember { mutableStateOf(false) }
                var browserState by remember { mutableStateOf<Pair<String, String>?>(null) }

                fun saveRecent(q: String, mode: EmmaSearchMode) {
                    val updated = EmmaSearchEngine.recordRecentSearch(recentSearches, q, mode)
                    recentSearches = updated
                    storage.setRecentSearches(updated)
                }

                fun openPrivateWeb(rawQuery: String, title: String = "Olvie Private Search") {
                    val url = EmmaSearchEngine.buildWebSearchUrl(rawQuery, webEngine)
                    saveRecent(rawQuery, EmmaSearchMode.PRIVATE_WEB)
                    com.wannlabs.emma.browser.OlvieBrowserActivity.launch(this@EmmaSearchActivity, url)
                }

                fun runEmmaAiSearch(rawQuery: String) {
                    val clean = rawQuery.trim()
                    if (clean.isBlank() || aiLoading) return
                    saveRecent(clean, EmmaSearchMode.EMMA_AI)
                    if (!container.authRepository.isSignedIn()) {
                        aiAnswer = "Sign in to Olvie to get instant AI answers — or tap Private Web below to search with ${webEngine.label}."
                        return
                    }
                    aiLoading = true
                    aiAnswer = null
                    scope.launch {
                        val res = container.chatClient.completeStateless(
                            systemPrompt = "You are Olvie Search, Wannlabs' instant Android search assistant. Give a direct, accurate, concise answer (2-5 sentences or crisp bullets).",
                            userPrompt = clean,
                            model = storage.getSelectedModel()
                        )
                        aiAnswer = res.getOrElse { "Couldn't reach Olvie AI: ${it.message}" }
                        aiLoading = false
                    }
                }

                fun submitQuery(raw: String) {
                    val clean = raw.trim()
                    if (clean.isBlank()) return
                    when (val intentType = EmmaSearchEngine.classifyQuery(clean)) {
                        is QuickQueryIntent.DirectUrl -> openPrivateWeb(intentType.url, intentType.hostLabel)
                        is QuickQueryIntent.PhoneNumber -> {
                            container.dialerRepository.placeCall(intentType.number)
                        }
                        else -> {
                            when (searchMode) {
                                EmmaSearchMode.EMMA_AI -> runEmmaAiSearch(clean)
                                EmmaSearchMode.PRIVATE_WEB -> openPrivateWeb(clean, "${webEngine.label} · $clean")
                                EmmaSearchMode.DEVICE -> {
                                    // Launch top matching app if exact/single match, else run Emma AI
                                    val firstApp = installedApps.firstOrNull {
                                        it.label.contains(clean, ignoreCase = true)
                                    }
                                    if (firstApp != null) {
                                        launchApp(firstApp)
                                    } else {
                                        runEmmaAiSearch(clean)
                                    }
                                }
                            }
                        }
                    }
                }

                fun triggerVoiceSearch() {
                    if (ContextCompat.checkSelfPermission(this@EmmaSearchActivity, Manifest.permission.RECORD_AUDIO) !=
                        PackageManager.PERMISSION_GRANTED
                    ) {
                        micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        return
                    }
                    container.voiceController.startListening(
                        engine = storage.getVoiceEngine(),
                        lang = storage.getLanguage(),
                        onTranscript = { spoken ->
                            query = spoken
                            submitQuery(spoken)
                        },
                        onError = { err ->
                            Toast.makeText(this@EmmaSearchActivity, err, Toast.LENGTH_SHORT).show()
                        }
                    )
                }

                LaunchedEffect(Unit) {
                    runCatching { focusRequester.requestFocus() }
                    installedApps = loadInstalledApps()
                    contacts = container.dialerRepository.loadContacts(250)
                    if (incomingQuery.value.isNotBlank()) {
                        query = incomingQuery.value
                        submitQuery(incomingQuery.value)
                        incomingQuery.value = ""
                    }
                }

                LaunchedEffect(autoVoice.value) {
                    if (autoVoice.value) {
                        autoVoice.value = false
                        triggerVoiceSearch()
                    }
                }

                LaunchedEffect(autoVisual.value) {
                    if (autoVisual.value) {
                        autoVisual.value = false
                        visualPicker.launch("image/*")
                    }
                }

                LaunchedEffect(pickedVisualUri.value) {
                    val uri = pickedVisualUri.value ?: return@LaunchedEffect
                    pickedVisualUri.value = null
                    // Hand visual search image straight into Emma Main Chat for multimodal vision analysis
                    com.wannlabs.emma.assistant.ScreenContextHolder.setSharedPayload(
                        com.wannlabs.emma.assistant.SharedPayload(
                            text = "Identify and search for what is in this image.",
                            uri = uri,
                            fileName = "visual_search.jpg"
                        )
                    )
                    startActivity(
                        Intent(this@EmmaSearchActivity, MainActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                            putExtra(MainActivity.EXTRA_HAS_SHARED_PAYLOAD, true)
                        }
                    )
                    finish()
                }

                val quickIntent = remember(query) { EmmaSearchEngine.classifyQuery(query) }
                val matchingBuiltins = remember(query) {
                    val q = query.trim()
                    if (q.isBlank()) emptyList() else com.wannlabs.emma.launcher.LauncherCatalog.filterBuiltinApps(q)
                }
                val matchingWannlabs = remember(query) { EmmaSearchEngine.filterWannlabsApps(query) }
                val matchingApps = remember(query, installedApps) {
                    val q = query.trim()
                    if (q.isBlank()) emptyList()
                    else installedApps.filter { it.label.contains(q, ignoreCase = true) }.take(8)
                }
                val matchingContacts = remember(query, contacts) {
                    val q = query.trim()
                    if (q.length < 2) emptyList()
                    else contacts.filter {
                        it.displayName.contains(q, ignoreCase = true) ||
                            it.phoneNumber.contains(q, ignoreCase = true)
                    }.take(5)
                }

                EmmaSearchScreen(
                    query = query,
                    searchMode = searchMode,
                    webEngine = webEngine,
                    engineMenuOpen = engineMenuOpen,
                    voiceListening = voicePhase == VoicePhase.LISTENING,
                    quickIntent = quickIntent,
                    aiAnswer = aiAnswer,
                    aiLoading = aiLoading,
                    matchingBuiltins = matchingBuiltins,
                    matchingWannlabs = matchingWannlabs,
                    matchingApps = matchingApps,
                    matchingContacts = matchingContacts,
                    recentSearches = recentSearches,
                    focusRequester = focusRequester,
                    onQueryChange = {
                        query = it
                        aiAnswer = null
                    },
                    onSubmit = { submitQuery(query) },
                    onModeChange = {
                        searchMode = it
                        storage.setDefaultSearchMode(it)
                    },
                    onEngineMenuToggle = { engineMenuOpen = it },
                    onEngineSelect = {
                        webEngine = it
                        storage.setWebSearchEngine(it)
                        engineMenuOpen = false
                    },
                    onVoiceClick = ::triggerVoiceSearch,
                    onVisualClick = { visualPicker.launch("image/*") },
                    onOpenWeb = { q -> openPrivateWeb(q, "${webEngine.label} · $q") },
                    onAskAi = { q -> runEmmaAiSearch(q) },
                    onOpenBuiltinApp = { key ->
                        com.wannlabs.emma.launcher.TaskbarSlotLauncher.launchSlot(this@EmmaSearchActivity, key, scope)
                        finish()
                    },
                    onOpenWannlabsApp = { app ->
                        com.wannlabs.emma.launcher.WannlabsAppActivity.launch(
                            this@EmmaSearchActivity,
                            app.key,
                            app.name,
                            app.url
                        )
                    },
                    onLaunchAndroidApp = ::launchApp,
                    onCallContact = { num -> container.dialerRepository.placeCall(num) },
                    onMessageContact = { num ->
                        startActivity(
                            Intent(this@EmmaSearchActivity, EmmaMessagesActivity::class.java).apply {
                                action = Intent.ACTION_SENDTO
                                data = Uri.parse("smsto:${Uri.encode(num)}")
                            }
                        )
                    },
                    onPickRecent = { item ->
                        query = item.query
                        searchMode = item.mode
                        submitQuery(item.query)
                    },
                    onClearRecents = {
                        recentSearches = emptyList()
                        storage.setRecentSearches(emptyList())
                    },
                    onContinueInEmmaChat = {
                        val prompt = query.trim()
                        if (prompt.isNotBlank()) {
                            com.wannlabs.emma.assistant.ScreenContextHolder.setSharedPayload(
                                com.wannlabs.emma.assistant.SharedPayload(text = prompt)
                            )
                        }
                        startActivity(
                            Intent(this@EmmaSearchActivity, MainActivity::class.java).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                putExtra(MainActivity.EXTRA_HAS_SHARED_PAYLOAD, prompt.isNotBlank())
                            }
                        )
                        finish()
                    },
                    onBack = { finish() }
                )

                browserState?.let { (title, url) ->
                    androidx.compose.runtime.key(title, url) {
                        SecureBrowserDialog(
                            title = title,
                            initialUrl = url,
                            secureBrowserEnabled = storage.isSecureBrowserEnabled(),
                            antiFingerprinting = storage.isSecureBrowserAntiFingerprint(),
                            blockTrackers = storage.isSecureBrowserBlockTrackers(),
                            trustedDomains = storage.getSecureBrowserTrustedDomains(),
                            appMode = com.wannlabs.emma.auth.WannlabsWebViewSso.isEligibleSsoTarget(url),
                            onDismiss = { browserState = null }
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

    private fun consumeIntent(intent: Intent?) {
        if (intent == null) return
        val q = when (intent.action) {
            Intent.ACTION_PROCESS_TEXT -> intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
            Intent.ACTION_WEB_SEARCH, Intent.ACTION_SEARCH -> intent.getStringExtra(SearchManager.QUERY)
            else -> intent.getStringExtra(SearchManager.QUERY) ?: intent.getStringExtra(EXTRA_INITIAL_QUERY)
        }?.trim().orEmpty()
        if (q.isNotBlank()) incomingQuery.value = q
        if (intent.getBooleanExtra(EXTRA_VOICE_SEARCH, false)) autoVoice.value = true
        if (intent.getBooleanExtra(EXTRA_VISUAL_SEARCH, false)) autoVisual.value = true
        if (intent.getBooleanExtra(EXTRA_FORCE_AI_MODE, false)) forceAiMode.value = true
    }

    private suspend fun loadInstalledApps(): List<SearchableAppItem> = withContext(Dispatchers.IO) {
        val pm = packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        runCatching {
            pm.queryIntentActivities(mainIntent, 0)
                .mapNotNull { ri ->
                    val pkg = ri.activityInfo?.packageName ?: return@mapNotNull null
                    val act = ri.activityInfo?.name ?: return@mapNotNull null
                    val label = ri.loadLabel(pm)?.toString()?.trim().orEmpty()
                    if (label.isBlank()) return@mapNotNull null
                    val bmp = runCatching { ri.loadIcon(pm).toBitmap(96, 96).asImageBitmap() }.getOrNull()
                    SearchableAppItem(pkg, act, label, bmp)
                }
                .distinctBy { "${it.packageName}:${it.activityName}" }
                .sortedBy { it.label.lowercase() }
        }.getOrDefault(emptyList())
    }

    private fun launchApp(app: SearchableAppItem) {
        val mainIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
            component = ComponentName(app.packageName, app.activityName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        }
        val launched = runCatching { startActivity(mainIntent); true }.getOrDefault(false)
        if (launched) {
            finish()
            return
        }
        val fallback = packageManager.getLaunchIntentForPackage(app.packageName)
        if (fallback != null) {
            fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { startActivity(fallback) }
            finish()
        }
    }

    companion object {
        const val EXTRA_INITIAL_QUERY = "extra_initial_query"
        const val EXTRA_VOICE_SEARCH = "extra_voice_search"
        const val EXTRA_VISUAL_SEARCH = "extra_visual_search"
        const val EXTRA_FORCE_AI_MODE = "extra_force_ai_mode"
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmmaSearchScreen(
    query: String,
    searchMode: EmmaSearchMode,
    webEngine: WebSearchEngine,
    engineMenuOpen: Boolean,
    voiceListening: Boolean,
    quickIntent: QuickQueryIntent,
    aiAnswer: String?,
    aiLoading: Boolean,
    matchingBuiltins: List<com.wannlabs.emma.launcher.BuiltinLauncherApp>,
    matchingWannlabs: List<WannlabsAppInfo>,
    matchingApps: List<SearchableAppItem>,
    matchingContacts: List<DialerContact>,
    recentSearches: List<RecentSearchItem>,
    focusRequester: FocusRequester,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onModeChange: (EmmaSearchMode) -> Unit,
    onEngineMenuToggle: (Boolean) -> Unit,
    onEngineSelect: (WebSearchEngine) -> Unit,
    onVoiceClick: () -> Unit,
    onVisualClick: () -> Unit,
    onOpenWeb: (String) -> Unit,
    onAskAi: (String) -> Unit,
    onOpenBuiltinApp: (String) -> Unit,
    onOpenWannlabsApp: (WannlabsAppInfo) -> Unit,
    onLaunchAndroidApp: (SearchableAppItem) -> Unit,
    onCallContact: (String) -> Unit,
    onMessageContact: (String) -> Unit,
    onPickRecent: (RecentSearchItem) -> Unit,
    onClearRecents: () -> Unit,
    onContinueInEmmaChat: () -> Unit,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(EmmaColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        // Top Search Pill
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            IconButton(onClick = onBack, modifier = Modifier.size(38.dp)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = EmmaColors.TextPrimary)
            }
            Spacer(Modifier.width(4.dp))
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = {
                    Text(
                        if (voiceListening) "Listening…" else "Search web, apps, contacts, or ask Olvie…",
                        color = EmmaColors.TextSecondary,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(26.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { onQueryChange("") }, modifier = Modifier.size(34.dp)) {
                                Icon(Icons.Rounded.Close, "Clear", tint = EmmaColors.TextSecondary, modifier = Modifier.size(18.dp))
                            }
                        }
                        IconButton(onClick = onVoiceClick, modifier = Modifier.size(34.dp)) {
                            Icon(
                                Icons.Rounded.Mic,
                                "Voice Search",
                                tint = if (voiceListening) EmmaColors.Orange else EmmaColors.Amber,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(onClick = onVisualClick, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Rounded.CameraAlt, "Visual Search", tint = EmmaColors.Teal, modifier = Modifier.size(19.dp))
                        }
                    }
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = EmmaColors.Orange,
                    unfocusedBorderColor = EmmaColors.Border,
                    focusedContainerColor = EmmaColors.Surface,
                    unfocusedContainerColor = EmmaColors.Surface,
                    focusedTextColor = EmmaColors.TextPrimary,
                    unfocusedTextColor = EmmaColors.TextPrimary
                ),
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focusRequester)
            )
        }

        Spacer(Modifier.height(10.dp))

        // Mode & Private Engine Strip
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(
                Triple(EmmaSearchMode.EMMA_AI, "Olvie AI", Icons.Rounded.AutoAwesome),
                Triple(EmmaSearchMode.PRIVATE_WEB, "Private Web", Icons.Rounded.Shield),
                Triple(EmmaSearchMode.DEVICE, "On Device", Icons.Rounded.Search)
            ).forEach { (m, label, icon) ->
                val selected = searchMode == m
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (selected) EmmaColors.Orange.copy(alpha = 0.2f) else EmmaColors.SurfaceElevated,
                    border = BorderStroke(1.dp, if (selected) EmmaColors.Orange else EmmaColors.BorderSubtle),
                    onClick = { onModeChange(m) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(icon, null, tint = if (selected) EmmaColors.Amber else EmmaColors.TextSecondary, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(label, color = if (selected) EmmaColors.Amber else EmmaColors.TextSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            Spacer(Modifier.weight(1f))

            Box {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = EmmaColors.Teal.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, EmmaColors.Teal.copy(alpha = 0.4f)),
                    onClick = { onEngineMenuToggle(true) }
                ) {
                    Text(
                        text = webEngine.label.substringBefore(" "),
                        color = EmmaColors.Teal,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                    )
                }
                DropdownMenu(
                    expanded = engineMenuOpen,
                    onDismissRequest = { onEngineMenuToggle(false) },
                    containerColor = EmmaColors.SurfaceElevated
                ) {
                    WebSearchEngine.entries.forEach { eng ->
                        DropdownMenuItem(
                            text = { Text(eng.label, color = EmmaColors.TextPrimary) },
                            onClick = { onEngineSelect(eng) }
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        LazyColumn(
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f)
        ) {
            // Instant Smart Intent Cards (Math / URL / Phone)
            when (quickIntent) {
                is QuickQueryIntent.MathResult -> item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = EmmaColors.SurfaceElevated,
                        border = BorderStroke(1.dp, EmmaColors.Teal.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Calculate, null, tint = EmmaColors.Teal)
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(quickIntent.expression, color = EmmaColors.TextSecondary, fontSize = 12.sp)
                                Text("= ${quickIntent.formattedResult}", color = EmmaColors.TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                            }
                        }
                    }
                }

                is QuickQueryIntent.DirectUrl -> item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = EmmaColors.Teal.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, EmmaColors.Teal.copy(alpha = 0.45f)),
                        onClick = { onOpenWeb(quickIntent.url) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.OpenInBrowser, null, tint = EmmaColors.Teal)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Open ${quickIntent.hostLabel}", color = EmmaColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                                Text("Opens in Olvie Anti-Fingerprinting Browser", color = EmmaColors.Teal, fontSize = 11.5.sp)
                            }
                        }
                    }
                }

                is QuickQueryIntent.PhoneNumber -> item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = EmmaColors.Surface,
                        border = BorderStroke(1.dp, EmmaColors.Border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(quickIntent.number, color = EmmaColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.weight(1f))
                            IconButton(onClick = { onMessageContact(quickIntent.number) }) {
                                Icon(Icons.AutoMirrored.Rounded.Message, "Text", tint = EmmaColors.Teal)
                            }
                            IconButton(onClick = { onCallContact(quickIntent.number) }) {
                                Icon(Icons.Rounded.Call, "Call", tint = Color(0xFF16A34A))
                            }
                        }
                    }
                }

                QuickQueryIntent.GeneralQuery -> Unit
            }

            // Instant Action Strip when query is typed
            if (query.isNotBlank()) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = EmmaColors.Orange.copy(alpha = 0.18f),
                            border = BorderStroke(1.dp, EmmaColors.Orange.copy(alpha = 0.5f)),
                            onClick = { onAskAi(query) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.AutoAwesome, null, tint = EmmaColors.Amber, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Ask Olvie AI", color = EmmaColors.Amber, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = EmmaColors.Teal.copy(alpha = 0.15f),
                            border = BorderStroke(1.dp, EmmaColors.Teal.copy(alpha = 0.45f)),
                            onClick = { onOpenWeb(query) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.Public, null, tint = EmmaColors.Teal, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Search ${webEngine.label.substringBefore(" ")}", color = EmmaColors.Teal, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                            }
                        }
                    }
                }
            }

            // Live Emma AI Answer Card
            if (aiLoading || !aiAnswer.isNullOrBlank()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = EmmaColors.Surface,
                        border = BorderStroke(1.dp, EmmaColors.Orange.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.AutoAwesome, null, tint = EmmaColors.Amber, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Olvie Answer", color = EmmaColors.Amber, fontWeight = FontWeight.Bold, fontSize = 13.5.sp, modifier = Modifier.weight(1f))
                                if (aiLoading) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), color = EmmaColors.Amber, strokeWidth = 2.dp)
                                }
                            }
                            Text(
                                text = if (aiLoading) "Searching and thinking…" else aiAnswer.orEmpty(),
                                color = EmmaColors.TextPrimary,
                                fontSize = 14.sp,
                                lineHeight = 20.sp
                            )
                            if (!aiLoading) {
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(
                                        text = "Continue in Olvie Chat →",
                                        color = EmmaColors.Amber,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.clickable(onClick = onContinueInEmmaChat)
                                    )
                                    Text(
                                        text = "Open in ${webEngine.label} →",
                                        color = EmmaColors.Teal,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.clickable { onOpenWeb(query) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Matching Built-in Emma Apps (Files, Camera, Phone, Messages, Search, Emma AI)
            if (matchingBuiltins.isNotEmpty()) {
                item {
                    Text("EMMA APPS", color = EmmaColors.Teal, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                item {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        matchingBuiltins.forEach { app ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = app.accent.copy(alpha = 0.16f),
                                border = BorderStroke(1.dp, app.accent.copy(alpha = 0.5f)),
                                onClick = { onOpenBuiltinApp(app.key) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(app.icon, null, tint = app.accent, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(7.dp))
                                    Column {
                                        Text("Olvie ${app.label}", color = EmmaColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                        Text(app.subtitle, color = EmmaColors.TextSecondary, fontSize = 10.5.sp, maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Matching Wannlabs Apps
            if (matchingWannlabs.isNotEmpty()) {
                item {
                    Text("WANNLABS APPS", color = EmmaColors.Amber, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                item {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        matchingWannlabs.forEach { app ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = EmmaColors.SurfaceElevated,
                                border = BorderStroke(1.dp, EmmaColors.Border),
                                onClick = { onOpenWannlabsApp(app) }
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                    Text(app.name.removePrefix("Wannlabs "), color = EmmaColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    Text(app.category, color = EmmaColors.Amber, fontSize = 10.5.sp)
                                }
                            }
                        }
                    }
                }
            }

            // Matching Installed Android Apps
            if (matchingApps.isNotEmpty()) {
                item {
                    Text("APPS ON THIS PHONE", color = EmmaColors.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                item {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        matchingApps.forEach { app ->
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .width(72.dp)
                                    .clickable { onLaunchAndroidApp(app) }
                            ) {
                                if (app.icon != null) {
                                    Image(
                                        bitmap = app.icon,
                                        contentDescription = app.label,
                                        modifier = Modifier.size(46.dp).clip(RoundedCornerShape(12.dp))
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier.size(46.dp).clip(CircleShape).background(EmmaColors.SurfaceElevated),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(app.label.take(1).uppercase(), color = EmmaColors.Amber, fontWeight = FontWeight.Bold)
                                    }
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(app.label, color = EmmaColors.TextPrimary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }

            // Matching Contacts
            if (matchingContacts.isNotEmpty()) {
                item {
                    Text("CONTACTS", color = EmmaColors.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                items(matchingContacts, key = { it.id }) { c ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = EmmaColors.Surface,
                        border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(c.displayName, color = EmmaColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                Text(c.phoneNumber, color = EmmaColors.TextSecondary, fontSize = 11.5.sp)
                            }
                            IconButton(onClick = { onMessageContact(c.phoneNumber) }) {
                                Icon(Icons.AutoMirrored.Rounded.Message, "Text", tint = EmmaColors.Teal, modifier = Modifier.size(19.dp))
                            }
                            IconButton(onClick = { onCallContact(c.phoneNumber) }) {
                                Icon(Icons.Rounded.Call, "Call", tint = Color(0xFF16A34A), modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }
            }

            // Recent Searches (when input is empty)
            if (query.isBlank() && recentSearches.isNotEmpty()) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text("RECENT SEARCHES", color = EmmaColors.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Text(
                            text = "Clear",
                            color = EmmaColors.Amber,
                            fontSize = 12.sp,
                            modifier = Modifier.clickable(onClick = onClearRecents)
                        )
                    }
                }
                items(recentSearches, key = { "${it.query}_${it.timestampMs}" }) { rec ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = EmmaColors.Surface,
                        onClick = { onPickRecent(rec) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.History, null, tint = EmmaColors.TextSecondary, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(rec.query, color = EmmaColors.TextPrimary, fontSize = 14.sp, modifier = Modifier.weight(1f))
                            Text(
                                text = if (rec.mode == EmmaSearchMode.PRIVATE_WEB) "Web" else "AI",
                                color = if (rec.mode == EmmaSearchMode.PRIVATE_WEB) EmmaColors.Teal else EmmaColors.Amber,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }
        }
    }
}
