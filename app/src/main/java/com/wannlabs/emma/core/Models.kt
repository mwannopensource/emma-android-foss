package com.wannlabs.emma.core

import kotlinx.serialization.Serializable

@Serializable
data class AuthUser(
    val id: String,
    val email: String,
    val name: String = "",
    val isSuperAdmin: Boolean = false
)

sealed class AuthResult {
    data class Success(val user: AuthUser) : AuthResult()
    data class NeedsMfa(val factorId: String, val accessToken: String) : AuthResult()
    data class Failure(val message: String) : AuthResult()
}

data class ConversationSummary(
    val id: String,
    val title: String,
    val updatedAt: String
)

data class ModelOption(
    val id: String,
    val label: String,
    val provider: String = "wannlabs",
    val isByok: Boolean = false
)

data class AccountSnapshot(
    val emmaLane: String = "standard",
    val points: Int? = null,
    val unlimited: Boolean = false,
    val outOfPoints: Boolean = false,
    val tools: List<String> = emptyList(),
    val models: List<ModelOption> = listOf(ModelOption("wannlabs", "Olvie (Wannlabs)"))
)

enum class MessageRole { USER, ASSISTANT, SYSTEM }

data class AttachmentRef(
    val ref: String,
    val name: String,
    val localUri: String? = null,
    val mimeType: String? = null
)

data class ActionExecutionBadge(
    val name: String,
    val summary: String,
    val success: Boolean
)

data class ChatMessage(
    val id: String,
    val role: MessageRole,
    val content: String,
    val createdAt: String = "",
    val attachments: List<AttachmentRef> = emptyList(),
    val isStreaming: Boolean = false,
    val statusLine: String? = null,
    val executedActions: List<ActionExecutionBadge> = emptyList(),
    val modelLabel: String? = null
)

enum class ActionOrigin { SERVER_TOOL, PHONE_ACTION, UI_AGENT }

data class PendingAction(
    val id: String,
    val origin: ActionOrigin,
    val name: String,
    val reason: String,
    val args: Map<String, String>,
    val rawArgsJson: String = "{}"
)

data class DeviceActionResult(
    val ok: Boolean,
    val message: String,
    val followUpData: String? = null
)

data class UiNodeSnapshot(
    val index: Int,
    val text: String,
    val contentDesc: String,
    val className: String,
    val viewId: String,
    val clickable: Boolean,
    val editable: Boolean,
    val scrollable: Boolean,
    val checked: Boolean?,
    val centerX: Int,
    val centerY: Int
)

data class ScreenContext(
    val packageName: String = "",
    val appLabel: String = "",
    val webUrl: String = "",
    val extractedText: String = "",
    val uiNodes: List<UiNodeSnapshot> = emptyList(),
    val screenshotPath: String? = null,
    val capturedAtMs: Long = System.currentTimeMillis()
) {
    fun hasContent(): Boolean =
        extractedText.isNotBlank() || webUrl.isNotBlank() || uiNodes.isNotEmpty() || screenshotPath != null
}

enum class VoicePhase {
    IDLE,
    LISTENING,
    TRANSCRIBING,
    THINKING,
    ACTING,
    SPEAKING,
    ERROR
}

enum class VoiceEnginePreference {
    WANNLABS_CLOUD,
    ANDROID_ON_DEVICE
}

data class UiAgentState(
    val running: Boolean = false,
    val goal: String = "",
    val stepNumber: Int = 0,
    val maxSteps: Int = 12,
    val statusText: String = "",
    val awaitingConfirmation: PendingAction? = null,
    val log: List<String> = emptyList()
)

data class CalendarEventItem(
    val id: String,
    val title: String,
    val startIso: String,
    val endIso: String?,
    val location: String?,
    val meetUrl: String?,
    val notes: String?
)

@Serializable
data class IncomingNotificationItem(
    val id: String,
    val packageName: String,
    val appName: String,
    val sender: String,
    val text: String,
    val timestampMs: Long,
    val canDirectReply: Boolean = false,
    val systemKey: String = "",
    val isSilent: Boolean = false,
    val isOngoing: Boolean = false
)

@Serializable
data class ScheduledBackgroundTask(
    val id: String,
    val label: String,
    val prompt: String,
    val nextRunAtMs: Long,
    val repeatDaily: Boolean = false,
    val repeatIntervalMinutes: Int = 0,
    val triggerKeyword: String = "",
    val enabled: Boolean = true,
    val lastRunAtMs: Long = 0L,
    val lastResultPreview: String = ""
)

@Serializable
data class ContactAutoReplyRule(
    val contactKey: String,
    val displayName: String,
    val relationship: String = "unknown",
    val preferredRegister: String = "auto",
    val autoReplyMode: String = "suggest_only",
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Serializable
data class WritingHabitProfileLocal(
    val learningEnabled: Boolean = true,
    val defaultRegister: String = "auto",
    val sampleCount: Int = 0,
    val formality: Double = 0.52,
    val avgWords: Int = 18,
    val lowercaseRatio: Double = 0.12,
    val emojiRate: Double = 0.15,
    val exclamationRate: Double = 0.25,
    val topGreetings: List<String> = emptyList(),
    val topSignoffs: List<String> = emptyList(),
    val contactRules: List<ContactAutoReplyRule> = emptyList(),
    val updatedAtMs: Long = System.currentTimeMillis()
)

data class AdaptiveReplyOption(
    val typeId: String,
    val label: String,
    val register: String,
    val reply: String,
    val confidence: Double = 0.85
)

data class AdaptiveReplyBundle(
    val recommendedRegister: String,
    val habitSummary: String,
    val options: List<AdaptiveReplyOption>,
    val fromCloud: Boolean = true
)

data class AutoReplyEvaluation(
    val decision: String,
    val reason: String,
    val riskFlags: List<String>,
    val selectedOption: AdaptiveReplyOption?,
    val options: List<AdaptiveReplyOption>
)

data class SmsMessageRecord(
    val id: String,
    val address: String,
    val contactName: String,
    val body: String,
    val timestampMs: Long,
    val isIncoming: Boolean
)

data class CallLogRecord(
    val number: String,
    val contactName: String,
    val typeLabel: String,
    val durationSec: Long,
    val timestampMs: Long
)

@Serializable
enum class CallScreeningMode {
    OFF,
    SPAM_ONLY,
    AUTO_SCREEN_UNKNOWN,
    AUTO_SCREEN_ALL
}

@Serializable
enum class CallScreeningVerdict {
    UNKNOWN,
    LEGITIMATE,
    DELIVERY_OR_APPOINTMENT,
    SALES_OR_TELEMARKETER,
    LIKELY_SPAM,
    URGENT,
    BLOCKED
}

@Serializable
data class ScreenedCallTranscriptEntry(
    val speaker: String, // "Olvie" or "Caller"
    val text: String,
    val timestampMs: Long = System.currentTimeMillis()
)

@Serializable
data class ScreenedCallRecord(
    val id: String,
    val number: String,
    val contactName: String,
    val timestampMs: Long,
    val verdict: CallScreeningVerdict = CallScreeningVerdict.UNKNOWN,
    val summary: String = "",
    val transcript: List<ScreenedCallTranscriptEntry> = emptyList(),
    val actionTaken: String = "screened", // "screened", "picked_up", "blocked", "declined", "silenced"
    val stirVerification: String = "unverified", // "passed", "failed", "unverified"
    val riskScore: Int = 0
)

@Serializable
enum class EmmaSearchMode {
    EMMA_AI,
    PRIVATE_WEB,
    DEVICE
}

@Serializable
enum class WebSearchEngine(val label: String, val searchUrlTemplate: String) {
    DUCKDUCKGO("DuckDuckGo", "https://duckduckgo.com/?q=%s"),
    BRAVE("Brave Search", "https://search.brave.com/search?q=%s"),
    STARTPAGE("Startpage", "https://www.startpage.com/sp/search?query=%s"),
    GOOGLE("Google", "https://www.google.com/search?q=%s")
}

@Serializable
data class RecentSearchItem(
    val query: String,
    val mode: EmmaSearchMode = EmmaSearchMode.EMMA_AI,
    val timestampMs: Long = System.currentTimeMillis()
)

@Serializable
data class LauncherConfig(
    val gridColumns: Int = 4,
    val iconSizeDp: Int = 54,
    val iconShape: String = "rounded", // "rounded", "circle", "squircle"
    val showLabels: Boolean = true,
    val wallpaperDimAlpha: Float = 0.45f,
    val accentTheme: String = "ember", // "ember", "teal", "gold", "coral", "violet"
    val clockStyle: String = "large", // "large", "compact", "minimal", "hidden"
    val use24HourClock: Boolean = false,
    val showAtAGlance: Boolean = true,
    val showWannlabsPage: Boolean = true,
    val searchBarPosition: String = "bottom", // "bottom", "top", "hidden"
    val showDock: Boolean = true,
    val dockSlots: List<String> = DEFAULT_DOCK_SLOTS,
    val autoCheckUpdates: Boolean = true,
    val autoDownloadAndInstallUpdates: Boolean = false
) {
    companion object {
        val DEFAULT_DOCK_SLOTS: List<String> = listOf(
            "builtin:phone",
            "builtin:messages",
            "builtin:emma",
            "builtin:browser",
            "builtin:apps"
        )
    }
}

@Serializable
data class LockScreenConfig(
    val enabled: Boolean = false,
    val clockStyle: String = "stacked", // "stacked", "large", "minimal"
    val use24HourClock: Boolean = false,
    val accentTheme: String = "ember",
    val wallpaperDimAlpha: Float = 0.55f,
    val showCalendarEvent: Boolean = true,
    val showNotifications: Boolean = true,
    val hideSensitiveNotifications: Boolean = false,
    val showBatteryStatus: Boolean = true,
    val leftQuickAction: String = "flashlight", // "flashlight", "emma", "phone", "none"
    val rightQuickAction: String = "camera", // "camera", "emma", "messages", "none"
    val customTagline: String = "",
    val allowSwipeDismiss: Boolean = true,
    val showClearAllButton: Boolean = true,
    val notificationStyle: String = "detailed", // "detailed", "compact", "icons"
    val maxNotifications: Int = 6,
    val mutedPackages: List<String> = emptyList()
)

@Serializable
data class ScreenSaverConfig(
    val clockStyle: String = "stacked", // "stacked", "large", "minimal", "hidden"
    val use24HourClock: Boolean = false,
    val accentTheme: String = "ember",
    val nightDimMode: Boolean = false,
    val brightnessAlpha: Float = 0.85f, // 0.25f..1.0f
    val burnInShiftEnabled: Boolean = true,
    val showPhotoBackground: Boolean = false,
    val showCalendarEvent: Boolean = true,
    val showBatteryStatus: Boolean = true,
    val showNotifications: Boolean = true,
    val hideSensitiveNotifications: Boolean = false,
    val allowSwipeDismiss: Boolean = true,
    val showClearAllButton: Boolean = true,
    val notificationStyle: String = "detailed", // "detailed", "compact", "icons"
    val maxNotifications: Int = 4,
    val mutedPackages: List<String> = emptyList(),
    val customTagline: String = ""
)

@Serializable
data class TaskbarConfig(
    val enabled: Boolean = false,
    val autoCollapseSeconds: Int = 5, // 0 = always open, 4, 5, 8
    val hideWhenKeyboardOpen: Boolean = true,
    val hideOnHomeScreen: Boolean = true,
    val showAllAppsButton: Boolean = true,
    val showRecentApps: Boolean = true,
    val showControlCenterButton: Boolean = true,
    val slots: List<String> = DEFAULT_TASKBAR_SLOTS
) {
    companion object {
        val DEFAULT_TASKBAR_SLOTS: List<String> = listOf(
            "builtin:phone",
            "builtin:messages",
            "builtin:camera",
            "builtin:files",
            "wl:mail",
            "builtin:emma"
        )
    }
}

@Serializable
data class ControlCenterConfig(
    val enabled: Boolean = true,
    val edgeSwipeEnabled: Boolean = true,
    val edgeZone: String = "right", // "right" (safe default), "center", "full"
    val replaceNativeShade: Boolean = false, // Opt-in only so Android SystemUI is never fought by default
    val doubleTapScreenshotEnabled: Boolean = false,
    val suppressNativeScreenshotUi: Boolean = false,
    val showBrightnessSlider: Boolean = true,
    val showVolumeSlider: Boolean = true,
    val showSilentNotifications: Boolean = true,
    val mutedPackages: List<String> = emptyList()
)

@Serializable
data class MessagesConfig(
    val notificationsEnabled: Boolean = true,
    val notifyWhenNotDefaultSms: Boolean = true,
    val backgroundSyncEnabled: Boolean = true,
    val autoDownloadMms: Boolean = true,
    val groupMmsEnabled: Boolean = true,
    val deliveryReportsEnabled: Boolean = false,
    val smartRepliesEnabled: Boolean = true,
    val richLinkPreviewsEnabled: Boolean = true,
    val spamFilterEnabled: Boolean = true,
    val rcsRichMmsFallbackEnabled: Boolean = true,
    val pinnedThreadIds: List<Long> = emptyList(),
    val archivedThreadIds: List<Long> = emptyList(),
    val mutedThreadIds: List<Long> = emptyList(),
    val blockedAddresses: List<String> = emptyList(),
    val draftsByThreadKey: Map<String, String> = emptyMap()
)

@Serializable
data class KeyboardPreferences(
    val layoutMode: String = "auto", // "auto" (split on unfolded >=580dp), "split", "full"
    val showNumberRowInCompact: Boolean = true,
    val keyPopupEnabled: Boolean = true,
    val hapticFeedbackEnabled: Boolean = true,
    val soundOnKeypress: Boolean = false,
    val keyHeightScale: Float = 1.0f // 0.9f..1.2f
)
