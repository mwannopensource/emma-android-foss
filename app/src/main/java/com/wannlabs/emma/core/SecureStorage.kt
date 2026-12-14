package com.wannlabs.emma.core

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.wannlabs.emma.browser.BrowserBookmarkItem
import com.wannlabs.emma.browser.BrowserDataEngine
import com.wannlabs.emma.browser.BrowserHighlightItem
import com.wannlabs.emma.browser.BrowserHistoryItem
import com.wannlabs.emma.browser.BrowserSettingsConfig
import com.wannlabs.emma.browser.BrowserTabRecord
import com.wannlabs.emma.keyboard.ClipboardItem
import com.wannlabs.emma.launcher.LauncherCatalog
import com.wannlabs.emma.netguard.NetGuardConfig
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

/**
 * Android Keystore-backed AES-256-GCM encrypted storage for Wannlabs auth sessions and user settings.
 */
class SecureStorage(context: Context) {
    private val appContext: Context = context.applicationContext
    private val json = Json { ignoreUnknownKeys = true }

    private val prefs: SharedPreferences = runCatching {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }.getOrElse {
        // Fallback only if Keystore hardware is unavailable on an exotic emulator
        context.getSharedPreferences("${PREFS_NAME}_fallback", Context.MODE_PRIVATE)
    }

    fun getAccessToken(): String? = prefs.getString(KEY_ACCESS_TOKEN, null)
    fun setAccessToken(token: String?) = prefs.edit().putString(KEY_ACCESS_TOKEN, token).apply()

    fun getRefreshToken(): String? = prefs.getString(KEY_REFRESH_TOKEN, null)
    fun setRefreshToken(token: String?) = prefs.edit().putString(KEY_REFRESH_TOKEN, token).apply()

    fun getTokenExpiresAtMs(): Long = prefs.getLong(KEY_TOKEN_EXP, 0L)
    fun setTokenExpiresAtMs(ms: Long) = prefs.edit().putLong(KEY_TOKEN_EXP, ms).apply()

    fun getUser(): AuthUser? {
        val raw = prefs.getString(KEY_USER, null) ?: return null
        return runCatching { json.decodeFromString<AuthUser>(raw) }.getOrNull()
    }

    fun setUser(user: AuthUser?) {
        val raw = user?.let { json.encodeToString(it) }
        prefs.edit().putString(KEY_USER, raw).apply()
    }

    fun getActiveConversationId(): String? = prefs.getString(KEY_ACTIVE_CONV, null)
    fun setActiveConversationId(id: String?) = prefs.edit().putString(KEY_ACTIVE_CONV, id).apply()

    fun getSelectedModel(): String? = prefs.getString(KEY_MODEL, null)
    fun setSelectedModel(model: String?) = prefs.edit().putString(KEY_MODEL, model).apply()

    fun getLanguage(): String = prefs.getString(KEY_LANG, "en") ?: "en"
    fun setLanguage(lang: String) = prefs.edit().putString(KEY_LANG, lang).apply()

    fun getVoiceEngine(): VoiceEnginePreference {
        val raw = prefs.getString(KEY_VOICE_ENGINE, VoiceEnginePreference.WANNLABS_CLOUD.name)
        return runCatching { VoiceEnginePreference.valueOf(raw ?: "") }
            .getOrDefault(VoiceEnginePreference.WANNLABS_CLOUD)
    }

    fun setVoiceEngine(pref: VoiceEnginePreference) =
        prefs.edit().putString(KEY_VOICE_ENGINE, pref.name).apply()

    fun isAutoRunSafeActions(): Boolean = prefs.getBoolean(KEY_AUTO_SAFE_ACTIONS, true)
    fun setAutoRunSafeActions(enabled: Boolean) =
        prefs.edit().putBoolean(KEY_AUTO_SAFE_ACTIONS, enabled).apply()

    fun isSpeakRepliesInOverlay(): Boolean = prefs.getBoolean(KEY_SPEAK_OVERLAY, true)
    fun setSpeakRepliesInOverlay(enabled: Boolean) =
        prefs.edit().putBoolean(KEY_SPEAK_OVERLAY, enabled).apply()

    fun isBackgroundModeEnabled(): Boolean = prefs.getBoolean(KEY_BG_MODE, true)
    fun setBackgroundModeEnabled(enabled: Boolean) =
        prefs.edit().putBoolean(KEY_BG_MODE, enabled).apply()

    fun isShareLocationEnabled(): Boolean = prefs.getBoolean(KEY_SHARE_LOCATION, true)
    fun setShareLocationEnabled(enabled: Boolean) =
        prefs.edit().putBoolean(KEY_SHARE_LOCATION, enabled).apply()

    fun getScheduledTasks(): List<ScheduledBackgroundTask> {
        val raw = prefs.getString(KEY_SCHEDULED_TASKS, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<ScheduledBackgroundTask>>(raw) }
            .getOrDefault(emptyList())
    }

    fun setScheduledTasks(tasks: List<ScheduledBackgroundTask>) {
        prefs.edit().putString(KEY_SCHEDULED_TASKS, json.encodeToString(tasks)).apply()
    }

    fun getRecentNotifications(): List<IncomingNotificationItem> {
        val raw = prefs.getString(KEY_RECENT_NOTIFS, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<IncomingNotificationItem>>(raw) }
            .getOrDefault(emptyList())
    }

    fun setRecentNotifications(items: List<IncomingNotificationItem>) {
        prefs.edit().putString(KEY_RECENT_NOTIFS, json.encodeToString(items.takeLast(80))).apply()
    }

    fun getRemoteDesktopUrl(): String? = prefs.getString(KEY_REMOTE_URL, null)
    fun setRemoteDesktopUrl(url: String?) = prefs.edit().putString(KEY_REMOTE_URL, url).apply()

    fun getRemoteDesktopToken(): String? = prefs.getString(KEY_REMOTE_TOKEN, null)
    fun setRemoteDesktopToken(token: String?) = prefs.edit().putString(KEY_REMOTE_TOKEN, token).apply()

    fun getRemoteDesktopName(): String = prefs.getString(KEY_REMOTE_NAME, "Olvie Desktop") ?: "Olvie Desktop"
    fun setRemoteDesktopName(name: String?) = prefs.edit().putString(KEY_REMOTE_NAME, name).apply()

    fun isRemoteModeEnabled(): Boolean = prefs.getBoolean(KEY_REMOTE_ENABLED, false)
    fun setRemoteModeEnabled(enabled: Boolean) = prefs.edit().putBoolean(KEY_REMOTE_ENABLED, enabled).apply()

    @Synchronized
    fun getOrCreateDeviceId(): String {
        val existing = prefs.getString(KEY_DEVICE_ID, null)?.trim()
        if (!existing.isNullOrBlank()) return existing
        val generated = UUID.randomUUID().toString()
        prefs.edit().putString(KEY_DEVICE_ID, generated).apply()
        return generated
    }

    fun hasPromptedInitialPermissions(): Boolean = prefs.getBoolean(KEY_PERMS_PROMPTED, false)
    fun setPromptedInitialPermissions(done: Boolean) = prefs.edit().putBoolean(KEY_PERMS_PROMPTED, done).apply()

    fun getWritingHabitProfile(): WritingHabitProfileLocal {
        val raw = prefs.getString(KEY_WRITING_PROFILE, null) ?: return WritingHabitProfileLocal()
        return runCatching { json.decodeFromString<WritingHabitProfileLocal>(raw) }
            .getOrDefault(WritingHabitProfileLocal())
    }

    fun setWritingHabitProfile(profile: WritingHabitProfileLocal) {
        prefs.edit().putString(KEY_WRITING_PROFILE, json.encodeToString(profile)).apply()
    }

    fun clearWritingHabitProfile() {
        prefs.edit().remove(KEY_WRITING_PROFILE).apply()
    }

    fun isSecureBrowserEnabled(): Boolean = prefs.getBoolean(KEY_SECURE_BROWSER_ENABLED, true)
    fun setSecureBrowserEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SECURE_BROWSER_ENABLED, enabled).apply()
        val cur = getBrowserSettingsRaw()
        if (cur != null && cur.shieldEnabled != enabled) {
            saveBrowserSettingsRaw(cur.copy(shieldEnabled = enabled))
        }
    }

    fun isSecureBrowserAntiFingerprint(): Boolean = prefs.getBoolean(KEY_SECURE_BROWSER_ANTI_FP, true)
    fun setSecureBrowserAntiFingerprint(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SECURE_BROWSER_ANTI_FP, enabled).apply()
        val cur = getBrowserSettingsRaw()
        if (cur != null && cur.antiFingerprinting != enabled) {
            saveBrowserSettingsRaw(cur.copy(antiFingerprinting = enabled))
        }
    }

    fun isSecureBrowserBlockTrackers(): Boolean = prefs.getBoolean(KEY_SECURE_BROWSER_BLOCK_TRACKERS, true)
    fun setSecureBrowserBlockTrackers(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SECURE_BROWSER_BLOCK_TRACKERS, enabled).apply()
        val cur = getBrowserSettingsRaw()
        if (cur != null && cur.blockTrackers != enabled) {
            saveBrowserSettingsRaw(cur.copy(blockTrackers = enabled))
        }
    }

    private fun getBrowserSettingsRaw(): BrowserSettingsConfig? {
        val raw = prefs.getString(KEY_BROWSER_SETTINGS, null) ?: return null
        return runCatching { json.decodeFromString<BrowserSettingsConfig>(raw) }.getOrNull()
    }

    private fun saveBrowserSettingsRaw(cfg: BrowserSettingsConfig) {
        prefs.edit().putString(KEY_BROWSER_SETTINGS, json.encodeToString(cfg)).apply()
    }

    fun getBrowserSettings(): BrowserSettingsConfig {
        val stored = getBrowserSettingsRaw()
        if (stored != null) {
            return stored.copy(
                defaultZoomPercent = stored.defaultZoomPercent.coerceIn(50, 250),
                readerFontSizeSp = stored.readerFontSizeSp.coerceIn(13, 30)
            )
        }
        return BrowserSettingsConfig(
            shieldEnabled = isSecureBrowserEnabled(),
            antiFingerprinting = isSecureBrowserAntiFingerprint(),
            blockTrackers = isSecureBrowserBlockTrackers(),
            searchEngine = getWebSearchEngine()
        )
    }

    fun setBrowserSettings(config: BrowserSettingsConfig) {
        val clean = config.copy(
            defaultZoomPercent = config.defaultZoomPercent.coerceIn(50, 250),
            readerFontSizeSp = config.readerFontSizeSp.coerceIn(13, 30)
        )
        prefs.edit()
            .putString(KEY_BROWSER_SETTINGS, json.encodeToString(clean))
            .putBoolean(KEY_SECURE_BROWSER_ENABLED, clean.shieldEnabled)
            .putBoolean(KEY_SECURE_BROWSER_ANTI_FP, clean.antiFingerprinting)
            .putBoolean(KEY_SECURE_BROWSER_BLOCK_TRACKERS, clean.blockTrackers)
            .apply()
    }

    fun getBrowserHistory(): List<BrowserHistoryItem> {
        val raw = prefs.getString(KEY_BROWSER_HISTORY, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<BrowserHistoryItem>>(raw) }
            .getOrDefault(emptyList())
    }

    fun setBrowserHistory(items: List<BrowserHistoryItem>) {
        prefs.edit()
            .putString(KEY_BROWSER_HISTORY, json.encodeToString(items.take(BrowserDataEngine.MAX_HISTORY_ITEMS)))
            .apply()
    }

    fun getBrowserBookmarks(): List<BrowserBookmarkItem> {
        val raw = prefs.getString(KEY_BROWSER_BOOKMARKS, null)
            ?: return BrowserDataEngine.DEFAULT_BOOKMARKS
        return runCatching { json.decodeFromString<List<BrowserBookmarkItem>>(raw) }
            .getOrDefault(BrowserDataEngine.DEFAULT_BOOKMARKS)
    }

    fun setBrowserBookmarks(items: List<BrowserBookmarkItem>) {
        prefs.edit()
            .putString(KEY_BROWSER_BOOKMARKS, json.encodeToString(items.take(BrowserDataEngine.MAX_BOOKMARKS)))
            .apply()
    }

    fun getBrowserHighlights(): List<BrowserHighlightItem> {
        val raw = prefs.getString(KEY_BROWSER_HIGHLIGHTS, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<BrowserHighlightItem>>(raw) }
            .getOrDefault(emptyList())
    }

    fun setBrowserHighlights(items: List<BrowserHighlightItem>) {
        prefs.edit()
            .putString(KEY_BROWSER_HIGHLIGHTS, json.encodeToString(items.take(BrowserDataEngine.MAX_HIGHLIGHTS)))
            .apply()
    }

    fun getBrowserTabs(): List<BrowserTabRecord> {
        val raw = prefs.getString(KEY_BROWSER_TABS, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<BrowserTabRecord>>(raw) }
            .getOrDefault(emptyList())
    }

    fun setBrowserTabs(tabs: List<BrowserTabRecord>, activeTabId: String?) {
        val safe = BrowserDataEngine.sanitizeTabsForPersistence(tabs)
        prefs.edit()
            .putString(KEY_BROWSER_TABS, json.encodeToString(safe))
            .putString(KEY_BROWSER_ACTIVE_TAB_ID, activeTabId)
            .apply()
    }

    fun getBrowserActiveTabId(): String? = prefs.getString(KEY_BROWSER_ACTIVE_TAB_ID, null)

    fun getNetGuardConfig(): NetGuardConfig {
        val raw = prefs.getString(KEY_NETGUARD_CONFIG, null) ?: return NetGuardConfig()
        return runCatching { json.decodeFromString<NetGuardConfig>(raw) }.getOrDefault(NetGuardConfig())
    }

    fun setNetGuardConfig(config: NetGuardConfig) {
        prefs.edit().putString(KEY_NETGUARD_CONFIG, json.encodeToString(config)).apply()
    }

    fun getSecureBrowserTrustedDomains(): List<String> {
        val raw = prefs.getString(KEY_SECURE_BROWSER_TRUSTED_DOMAINS, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<String>>(raw) }
            .getOrDefault(emptyList())
            .mapNotNull { SecureBrowserPolicy.sanitizeTrustedDomain(it) }
            .distinct()
    }

    fun setSecureBrowserTrustedDomains(domains: List<String>) {
        val cleaned = domains.mapNotNull { SecureBrowserPolicy.sanitizeTrustedDomain(it) }.distinct().take(40)
        prefs.edit().putString(KEY_SECURE_BROWSER_TRUSTED_DOMAINS, json.encodeToString(cleaned)).apply()
    }

    fun getClipboardHistory(): List<ClipboardItem> {
        val raw = prefs.getString(KEY_CLIPBOARD_HISTORY, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<ClipboardItem>>(raw) }.getOrDefault(emptyList())
    }

    fun setClipboardHistory(items: List<ClipboardItem>) {
        prefs.edit().putString(KEY_CLIPBOARD_HISTORY, json.encodeToString(items.filter { !it.sensitive })).apply()
    }

    // --- Phone Dialer & Emma Call Screening ---

    fun getCallScreeningMode(): CallScreeningMode {
        val raw = prefs.getString(KEY_CALL_SCREENING_MODE, CallScreeningMode.SPAM_ONLY.name)
        return runCatching { CallScreeningMode.valueOf(raw ?: "") }.getOrDefault(CallScreeningMode.SPAM_ONLY)
    }

    fun setCallScreeningMode(mode: CallScreeningMode) {
        prefs.edit().putString(KEY_CALL_SCREENING_MODE, mode.name).apply()
    }

    fun getCallScreeningGreeting(): String {
        val custom = prefs.getString(KEY_CALL_SCREENING_GREETING, null)?.trim()
        if (!custom.isNullOrBlank()) return custom
        val firstName = getUser()?.name?.trim()?.substringBefore(" ")?.takeIf { it.isNotBlank() }
        return if (firstName != null) {
            "Hi, this is Olvie, $firstName's AI assistant. Who's calling and what is this regarding?"
        } else {
            "Hi, this is Olvie, an AI call screening assistant. May I ask who's calling and why?"
        }
    }

    fun setCallScreeningGreeting(greeting: String) {
        prefs.edit().putString(KEY_CALL_SCREENING_GREETING, greeting.trim()).apply()
    }

    fun getBlockedNumbers(): List<String> {
        val raw = prefs.getString(KEY_BLOCKED_NUMBERS, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<String>>(raw) }.getOrDefault(emptyList())
    }

    fun setBlockedNumbers(numbers: List<String>) {
        val cleaned = numbers.map { it.trim() }.filter { it.isNotBlank() }.distinct().take(500)
        prefs.edit().putString(KEY_BLOCKED_NUMBERS, json.encodeToString(cleaned)).apply()
    }

    fun getVipNumbers(): List<String> {
        val raw = prefs.getString(KEY_VIP_NUMBERS, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<String>>(raw) }.getOrDefault(emptyList())
    }

    fun setVipNumbers(numbers: List<String>) {
        val cleaned = numbers.map { it.trim() }.filter { it.isNotBlank() }.distinct().take(200)
        prefs.edit().putString(KEY_VIP_NUMBERS, json.encodeToString(cleaned)).apply()
    }

    fun getScreenedCalls(): List<ScreenedCallRecord> {
        val raw = prefs.getString(KEY_SCREENED_CALLS, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<ScreenedCallRecord>>(raw) }.getOrDefault(emptyList())
    }

    fun setScreenedCalls(records: List<ScreenedCallRecord>) {
        prefs.edit().putString(KEY_SCREENED_CALLS, json.encodeToString(records.take(100))).apply()
    }

    // --- Emma Search Bar ---

    fun getDefaultSearchMode(): EmmaSearchMode {
        val raw = prefs.getString(KEY_SEARCH_MODE, EmmaSearchMode.EMMA_AI.name)
        return runCatching { EmmaSearchMode.valueOf(raw ?: "") }.getOrDefault(EmmaSearchMode.EMMA_AI)
    }

    fun setDefaultSearchMode(mode: EmmaSearchMode) {
        prefs.edit().putString(KEY_SEARCH_MODE, mode.name).apply()
    }

    fun getWebSearchEngine(): WebSearchEngine {
        val raw = prefs.getString(KEY_WEB_SEARCH_ENGINE, WebSearchEngine.DUCKDUCKGO.name)
        return runCatching { WebSearchEngine.valueOf(raw ?: "") }.getOrDefault(WebSearchEngine.DUCKDUCKGO)
    }

    fun setWebSearchEngine(engine: WebSearchEngine) {
        prefs.edit().putString(KEY_WEB_SEARCH_ENGINE, engine.name).apply()
    }

    fun getRecentSearches(): List<RecentSearchItem> {
        val raw = prefs.getString(KEY_RECENT_SEARCHES, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<RecentSearchItem>>(raw) }.getOrDefault(emptyList())
    }

    fun setRecentSearches(items: List<RecentSearchItem>) {
        prefs.edit().putString(KEY_RECENT_SEARCHES, json.encodeToString(items.take(30))).apply()
    }

    // --- Emma Home Launcher ---

    /**
     * Pinned shortcut keys on Emma Home Screen:
     * - "builtin:<key>" for built-in Emma apps (e.g., "builtin:camera", "builtin:files")
     * - "wl:<key>" for Wannlabs apps (e.g., "wl:mail", "wl:calendar", "wl:drive", "wl:docs")
     * - "cmp:<pkg>/<activity>" or legacy "pkg:<packageName>" for installed Android apps
     */
    fun getLauncherPinnedShortcuts(): List<String> {
        val raw = prefs.getString(KEY_LAUNCHER_PINNED, null)
        if (raw == null) {
            if (!prefs.getBoolean(KEY_LAUNCHER_PINNED_MIGRATED_CAM_FILES, false)) {
                prefs.edit().putBoolean(KEY_LAUNCHER_PINNED_MIGRATED_CAM_FILES, true).apply()
            }
            return LauncherCatalog.DEFAULT_PINNED_SHORTCUTS
        }
        val saved = runCatching { json.decodeFromString<List<String>>(raw) }.getOrDefault(emptyList()).distinct()
        val migrated = prefs.getBoolean(KEY_LAUNCHER_PINNED_MIGRATED_CAM_FILES, false)
        val (updated, didMigrate) = LauncherCatalog.ensureCoreBuiltinsPinned(saved, migrated)
        val deduped = updated.distinct()
        if (didMigrate) {
            prefs.edit()
                .putString(KEY_LAUNCHER_PINNED, json.encodeToString(deduped))
                .putBoolean(KEY_LAUNCHER_PINNED_MIGRATED_CAM_FILES, true)
                .apply()
        }
        return deduped
    }

    fun setLauncherPinnedShortcuts(keys: List<String>) {
        prefs.edit().putString(KEY_LAUNCHER_PINNED, json.encodeToString(keys.distinct().take(24))).apply()
    }

    fun getLauncherConfig(): LauncherConfig {
        val raw = prefs.getString(KEY_LAUNCHER_CONFIG, null) ?: return LauncherConfig()
        return runCatching { json.decodeFromString<LauncherConfig>(raw) }.getOrDefault(LauncherConfig())
    }

    fun setLauncherConfig(config: LauncherConfig) {
        prefs.edit().putString(KEY_LAUNCHER_CONFIG, json.encodeToString(config)).apply()
    }

    fun getLockScreenConfig(): LockScreenConfig {
        val raw = prefs.getString(KEY_LOCK_SCREEN_CONFIG, null) ?: return LockScreenConfig()
        return runCatching { json.decodeFromString<LockScreenConfig>(raw) }.getOrDefault(LockScreenConfig())
    }

    fun setLockScreenConfig(config: LockScreenConfig) {
        prefs.edit().putString(KEY_LOCK_SCREEN_CONFIG, json.encodeToString(config)).apply()
    }

    fun getTaskbarConfig(): TaskbarConfig {
        val raw = prefs.getString(KEY_TASKBAR_CONFIG, null) ?: return TaskbarConfig()
        return runCatching { json.decodeFromString<TaskbarConfig>(raw) }.getOrDefault(TaskbarConfig())
    }

    fun setTaskbarConfig(config: TaskbarConfig) {
        prefs.edit().putString(KEY_TASKBAR_CONFIG, json.encodeToString(config)).apply()
    }

    fun getScreenSaverConfig(): ScreenSaverConfig {
        val raw = prefs.getString(KEY_SCREEN_SAVER_CONFIG, null) ?: return ScreenSaverConfig()
        return runCatching { json.decodeFromString<ScreenSaverConfig>(raw) }.getOrDefault(ScreenSaverConfig())
    }

    fun setScreenSaverConfig(config: ScreenSaverConfig) {
        prefs.edit().putString(KEY_SCREEN_SAVER_CONFIG, json.encodeToString(config)).apply()
    }

    fun getControlCenterConfig(): ControlCenterConfig {
        val isWannamiaOs = WannamiaOsRuntime.inspect(appContext).isWannamiaOs
        val defaultCfg = if (isWannamiaOs) {
            ControlCenterConfig(
                enabled = true,
                edgeSwipeEnabled = true,
                edgeZone = "full",
                replaceNativeShade = true,
                suppressNativeScreenshotUi = true
            )
        } else {
            ControlCenterConfig()
        }
        val raw = prefs.getString(KEY_CONTROL_CENTER_CONFIG, null) ?: return defaultCfg
        val parsed = runCatching { json.decodeFromString<ControlCenterConfig>(raw) }.getOrDefault(defaultCfg)
        if (!isWannamiaOs && !prefs.getBoolean(KEY_STABILITY_MIGRATION_V16, false)) {
            val migrated = parsed.copy(
                edgeZone = if (parsed.edgeZone == "full") "right" else parsed.edgeZone,
                replaceNativeShade = false,
                suppressNativeScreenshotUi = false
            )
            prefs.edit()
                .putString(KEY_CONTROL_CENTER_CONFIG, json.encodeToString(migrated))
                .putBoolean(KEY_STABILITY_MIGRATION_V16, true)
                .apply()
            return migrated
        }
        return parsed
    }

    fun setControlCenterConfig(config: ControlCenterConfig) {
        prefs.edit()
            .putString(KEY_CONTROL_CENTER_CONFIG, json.encodeToString(config))
            .putBoolean(KEY_STABILITY_MIGRATION_V16, true)
            .apply()
    }

    fun getMessagesConfig(): MessagesConfig {
        val raw = prefs.getString(KEY_MESSAGES_CONFIG, null) ?: return MessagesConfig()
        return runCatching { json.decodeFromString<MessagesConfig>(raw) }.getOrDefault(MessagesConfig())
    }

    fun setMessagesConfig(config: MessagesConfig) {
        prefs.edit().putString(KEY_MESSAGES_CONFIG, json.encodeToString(config)).apply()
    }

    fun getMessageDraft(threadKey: String): String {
        if (threadKey.isBlank()) return ""
        return getMessagesConfig().draftsByThreadKey[threadKey].orEmpty()
    }

    fun setMessageDraft(threadKey: String, text: String) {
        if (threadKey.isBlank()) return
        val cfg = getMessagesConfig()
        val nextMap = cfg.draftsByThreadKey.toMutableMap()
        if (text.isBlank()) {
            nextMap.remove(threadKey)
        } else {
            nextMap[threadKey] = text.take(4_000)
        }
        // Cap persisted drafts to 40 most recent entries
        val trimmed = if (nextMap.size > 40) {
            nextMap.entries.toList().takeLast(40).associate { it.key to it.value }
        } else nextMap
        setMessagesConfig(cfg.copy(draftsByThreadKey = trimmed))
    }

    fun getKeyboardPreferences(): KeyboardPreferences {
        val raw = prefs.getString(KEY_KEYBOARD_PREFS, null) ?: return KeyboardPreferences()
        return runCatching { json.decodeFromString<KeyboardPreferences>(raw) }.getOrDefault(KeyboardPreferences())
    }

    fun setKeyboardPreferences(prefsModel: KeyboardPreferences) {
        prefs.edit().putString(KEY_KEYBOARD_PREFS, json.encodeToString(prefsModel)).apply()
    }

    fun hasCompletedIntro(): Boolean = prefs.getBoolean(KEY_INTRO_COMPLETED, false)
    fun setCompletedIntro(done: Boolean) = prefs.edit().putBoolean(KEY_INTRO_COMPLETED, done).apply()

    fun getLastActiveMessagesThreadId(): Long = prefs.getLong(KEY_LAST_MSG_THREAD_ID, -1L)
    fun setLastActiveMessagesThreadId(threadId: Long) = prefs.edit().putLong(KEY_LAST_MSG_THREAD_ID, threadId).apply()

    fun getLastAutoUpdateCheckMs(): Long = prefs.getLong(KEY_LAST_AUTO_UPDATE_CHECK_MS, 0L)
    fun setLastAutoUpdateCheckMs(ms: Long) = prefs.edit().putLong(KEY_LAST_AUTO_UPDATE_CHECK_MS, ms).apply()

    fun getAutoPromptedUpdateKeys(): Set<String> {
        val raw = prefs.getString(KEY_AUTO_PROMPTED_UPDATES, null) ?: return emptySet()
        return runCatching { json.decodeFromString<List<String>>(raw).toSet() }.getOrDefault(emptySet())
    }

    fun markUpdateAutoPrompted(key: String) {
        val updated = (getAutoPromptedUpdateKeys() + key).toList().takeLast(24)
        prefs.edit().putString(KEY_AUTO_PROMPTED_UPDATES, json.encodeToString(updated)).apply()
    }

    // --- Emma AR Platform storage (loosely coupled JSON blobs so AR can be extracted cleanly) ---
    fun getArConversationId(): String? = prefs.getString(KEY_AR_CONV_ID, null)
    fun setArConversationId(id: String?) = prefs.edit().putString(KEY_AR_CONV_ID, id).apply()

    fun getArCustomLensesJson(): String? = prefs.getString(KEY_AR_CUSTOM_LENSES, null)
    fun setArCustomLensesJson(rawJson: String) = prefs.edit().putString(KEY_AR_CUSTOM_LENSES, rawJson).apply()

    fun getArPokedexJson(): String? = prefs.getString(KEY_AR_POKEDEX, null)
    fun setArPokedexJson(rawJson: String) = prefs.edit().putString(KEY_AR_POKEDEX, rawJson).apply()

    fun getArActiveLensId(): String = prefs.getString(KEY_AR_ACTIVE_LENS, "scouter") ?: "scouter"
    fun setArActiveLensId(id: String) = prefs.edit().putString(KEY_AR_ACTIVE_LENS, id).apply()

    fun getArOpticsMode(): String = prefs.getString(KEY_AR_OPTICS_MODE, "FULL_COLOR_OLED") ?: "FULL_COLOR_OLED"
    fun setArOpticsMode(mode: String) = prefs.edit().putString(KEY_AR_OPTICS_MODE, mode).apply()

    fun isArGlassesSimEnabled(): Boolean = prefs.getBoolean(KEY_AR_GLASSES_SIM, true)
    fun setArGlassesSimEnabled(enabled: Boolean) = prefs.edit().putBoolean(KEY_AR_GLASSES_SIM, enabled).apply()

    fun clearRemoteDesktop() {
        prefs.edit()
            .remove(KEY_REMOTE_URL)
            .remove(KEY_REMOTE_TOKEN)
            .remove(KEY_REMOTE_NAME)
            .putBoolean(KEY_REMOTE_ENABLED, false)
            .apply()
    }

    fun clearAuth() {
        prefs.edit()
            .remove(KEY_ACCESS_TOKEN)
            .remove(KEY_REFRESH_TOKEN)
            .remove(KEY_TOKEN_EXP)
            .remove(KEY_USER)
            .remove(KEY_ACTIVE_CONV)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "wannlabs_emma_secure"
        private const val KEY_ACCESS_TOKEN = "access_token"
        private const val KEY_REFRESH_TOKEN = "refresh_token"
        private const val KEY_TOKEN_EXP = "token_exp_ms"
        private const val KEY_USER = "user_profile"
        private const val KEY_ACTIVE_CONV = "active_conv_id"
        private const val KEY_MODEL = "selected_model"
        private const val KEY_LANG = "ui_lang"
        private const val KEY_VOICE_ENGINE = "voice_engine"
        private const val KEY_AUTO_SAFE_ACTIONS = "auto_safe_actions"
        private const val KEY_SPEAK_OVERLAY = "speak_overlay"
        private const val KEY_BG_MODE = "background_mode_enabled"
        private const val KEY_SHARE_LOCATION = "share_location_enabled"
        private const val KEY_SCHEDULED_TASKS = "scheduled_bg_tasks"
        private const val KEY_RECENT_NOTIFS = "recent_notifications_buf"
        private const val KEY_REMOTE_URL = "remote_desktop_url"
        private const val KEY_REMOTE_TOKEN = "remote_desktop_token"
        private const val KEY_REMOTE_NAME = "remote_desktop_name"
        private const val KEY_REMOTE_ENABLED = "remote_mode_enabled"
        private const val KEY_DEVICE_ID = "emma_device_id"
        private const val KEY_PERMS_PROMPTED = "initial_perms_prompted"
        private const val KEY_WRITING_PROFILE = "writing_habit_profile_v1"
        private const val KEY_SECURE_BROWSER_ENABLED = "secure_browser_enabled"
        private const val KEY_SECURE_BROWSER_ANTI_FP = "secure_browser_anti_fp"
        private const val KEY_SECURE_BROWSER_BLOCK_TRACKERS = "secure_browser_block_trackers"
        private const val KEY_SECURE_BROWSER_TRUSTED_DOMAINS = "secure_browser_trusted_domains"
        private const val KEY_BROWSER_SETTINGS = "olvie_browser_settings_v1"
        private const val KEY_BROWSER_HISTORY = "olvie_browser_history_v1"
        private const val KEY_BROWSER_BOOKMARKS = "olvie_browser_bookmarks_v1"
        private const val KEY_BROWSER_HIGHLIGHTS = "olvie_browser_highlights_v1"
        private const val KEY_BROWSER_TABS = "olvie_browser_tabs_v1"
        private const val KEY_BROWSER_ACTIVE_TAB_ID = "olvie_browser_active_tab_id_v1"
        private const val KEY_NETGUARD_CONFIG = "olvie_netguard_config_v1"
        private const val KEY_CLIPBOARD_HISTORY = "clipboard_history_v1"
        private const val KEY_CALL_SCREENING_MODE = "call_screening_mode_v1"
        private const val KEY_CALL_SCREENING_GREETING = "call_screening_greeting_v1"
        private const val KEY_BLOCKED_NUMBERS = "blocked_numbers_v1"
        private const val KEY_VIP_NUMBERS = "vip_numbers_v1"
        private const val KEY_SCREENED_CALLS = "screened_calls_v1"
        private const val KEY_SEARCH_MODE = "search_mode_v1"
        private const val KEY_WEB_SEARCH_ENGINE = "web_search_engine_v1"
        private const val KEY_RECENT_SEARCHES = "recent_searches_v1"
        private const val KEY_LAUNCHER_PINNED = "launcher_pinned_shortcuts_v1"
        private const val KEY_LAUNCHER_PINNED_MIGRATED_CAM_FILES = "launcher_pinned_migrated_cam_files_settings_v2"
        private const val KEY_LAUNCHER_CONFIG = "launcher_config_v1"
        private const val KEY_LOCK_SCREEN_CONFIG = "lock_screen_config_v1"
        private const val KEY_TASKBAR_CONFIG = "taskbar_config_v1"
        private const val KEY_SCREEN_SAVER_CONFIG = "screen_saver_config_v1"
        private const val KEY_CONTROL_CENTER_CONFIG = "control_center_config_v1"
        private const val KEY_STABILITY_MIGRATION_V16 = "stability_migration_v16_done"
        private const val KEY_MESSAGES_CONFIG = "messages_config_v1"
        private const val KEY_KEYBOARD_PREFS = "keyboard_prefs_v1"
        private const val KEY_INTRO_COMPLETED = "intro_slides_completed_v1"
        private const val KEY_LAST_MSG_THREAD_ID = "last_messages_thread_id_v1"
        private const val KEY_LAST_AUTO_UPDATE_CHECK_MS = "last_auto_update_check_ms_v1"
        private const val KEY_AUTO_PROMPTED_UPDATES = "auto_prompted_updates_v1"
        private const val KEY_AR_CONV_ID = "ar_vision_conv_id_v1"
        private const val KEY_AR_CUSTOM_LENSES = "ar_custom_lenses_v1"
        private const val KEY_AR_POKEDEX = "ar_pokedex_collection_v1"
        private const val KEY_AR_ACTIVE_LENS = "ar_active_lens_id_v1"
        private const val KEY_AR_OPTICS_MODE = "ar_optics_mode_v1"
        private const val KEY_AR_GLASSES_SIM = "ar_glasses_sim_enabled_v1"
    }
}
