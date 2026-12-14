package com.wannlabs.emma.browser

import com.wannlabs.emma.core.WebSearchEngine
import kotlinx.serialization.Serializable

/**
 * Identity masking profile applied to all external (non-trusted) sites.
 * - STEALTH: Masks device type (hides Android/mobile/phone model/touch/sensors/GPU/screen)
 *   and real browser (hides Olvie/Android WebView) by blending into a standard desktop crowd.
 * - GENERIC_MOBILE: Uniform generic mobile bucket (hides phone model, Android version, WebView,
 *   GPU/Canvas/Audio/WebRTC) for legacy sites requiring mobile UA.
 * - STRICT_MINIMAL: Bare minimal UA ("Mozilla/5.0"), empty client hints, strict WebRTC/sensor lockdown.
 */
@Serializable
enum class FingerprintProfile(val label: String, val shortLabel: String, val summary: String) {
    STEALTH(
        label = "Stealth (Hide Device & Browser)",
        shortLabel = "Stealth",
        summary = "Hides phone/Android device type, hardware specs, sensors, WebView & real browser identity."
    ),
    GENERIC_MOBILE(
        label = "Generic Mobile",
        shortLabel = "Generic Mobile",
        summary = "Uniform generic mobile profile — hides phone model, OS build, GPU, Canvas, Audio & WebView."
    ),
    STRICT_MINIMAL(
        label = "Minimal / Blank UA",
        shortLabel = "Minimal",
        summary = "Strips OS & browser tokens to bare Mozilla/5.0, clears Client Hints & blocks WebRTC completely."
    )
}

@Serializable
enum class ReaderTheme(val label: String) {
    DARK("Dark"),
    AMOLED("AMOLED"),
    SEPIA("Sepia"),
    LIGHT("Paper")
}

@Serializable
enum class ReaderFontFamily(val label: String) {
    SERIF("Serif"),
    SANS("Sans"),
    MONO("Mono")
}

@Serializable
data class BrowserSettingsConfig(
    val shieldEnabled: Boolean = true,
    val antiFingerprinting: Boolean = true,
    val fingerprintProfile: FingerprintProfile = FingerprintProfile.STEALTH,
    val blockTrackers: Boolean = true,
    val blockWebRtcLeaks: Boolean = true,
    val spoofTimezoneUtc: Boolean = true,
    val stripTrackingParams: Boolean = true,
    val httpsOnlyUpgrade: Boolean = true,
    val blockThirdPartyCookies: Boolean = true,
    val blockJavaScriptOnUntrusted: Boolean = false,
    val saveHistory: Boolean = true,
    val persistTabs: Boolean = true,
    val defaultDesktopMode: Boolean = false,
    val defaultZoomPercent: Int = 100,
    val searchEngine: WebSearchEngine = WebSearchEngine.DUCKDUCKGO,
    val homepageUrl: String = "",
    val readerFontSizeSp: Int = 18,
    val readerTheme: ReaderTheme = ReaderTheme.DARK,
    val readerFontFamily: ReaderFontFamily = ReaderFontFamily.SERIF,
    val clearCookiesOnExit: Boolean = false,
    val showTabStrip: Boolean = false
)

@Serializable
data class BrowserTabRecord(
    val id: String,
    val url: String = "",
    val title: String = "New Tab",
    val isGhost: Boolean = false,
    val desktopMode: Boolean = false,
    val zoomPercent: Int = 100,
    val shieldPaused: Boolean = false,
    val lastActiveMs: Long = System.currentTimeMillis()
)

@Serializable
data class BrowserHistoryItem(
    val id: String,
    val url: String,
    val title: String,
    val visitedAtMs: Long = System.currentTimeMillis()
)

@Serializable
data class BrowserBookmarkItem(
    val id: String,
    val url: String,
    val title: String,
    val createdAtMs: Long = System.currentTimeMillis()
)

@Serializable
data class BrowserHighlightItem(
    val id: String,
    val url: String,
    val pageTitle: String,
    val text: String,
    val colorHex: String = "#FFA54C",
    val note: String = "",
    val createdAtMs: Long = System.currentTimeMillis()
)

enum class ConsoleLogLevel(val badge: String) {
    LOG("LOG"),
    INFO("INF"),
    WARN("WRN"),
    ERROR("ERR"),
    CMD("IN"),
    RESULT("OUT")
}

data class ConsoleLogEntry(
    val id: Long,
    val level: ConsoleLogLevel,
    val message: String,
    val source: String = "",
    val lineNumber: Int = 0,
    val timestampMs: Long = System.currentTimeMillis()
)

data class NetworkLogEntry(
    val id: Long,
    val url: String,
    val host: String,
    val method: String = "GET",
    val blocked: Boolean = false,
    val reason: String = "",
    val timestampMs: Long = System.currentTimeMillis()
)

data class ReaderBlock(
    val tag: String, // "h1", "h2", "h3", "p", "blockquote", "pre", "li"
    val text: String
)

data class ReaderArticle(
    val url: String,
    val title: String,
    val byline: String = "",
    val siteName: String = "",
    val readTimeMinutes: Int = 1,
    val blocks: List<ReaderBlock> = emptyList()
)

data class FingerprintAuditReport(
    val userAgent: String = "",
    val platform: String = "",
    val vendor: String = "",
    val uaDataPlatform: String = "",
    val uaDataMobile: String = "",
    val uaDataModel: String = "",
    val hardwareConcurrency: String = "",
    val deviceMemory: String = "",
    val maxTouchPoints: String = "",
    val screenSummary: String = "",
    val dpr: String = "",
    val webglVendor: String = "",
    val webglRenderer: String = "",
    val timezone: String = "",
    val languages: String = "",
    val dnt: String = "",
    val gpc: String = "",
    val hasBatteryApi: Boolean = false,
    val hasConnectionApi: Boolean = false,
    val hasSensors: Boolean = false,
    val voicesCount: Int = 0,
    val mediaDevicesCount: Int = 0,
    val cookiesCount: Int = 0,
    val localStorageKeys: Int = 0,
    val sessionStorageKeys: Int = 0,
    val shieldSeed: String = ""
)

data class HighlightColorPreset(
    val name: String,
    val hex: String,
    val argb: Long
)

object HighlightColors {
    val ALL: List<HighlightColorPreset> = listOf(
        HighlightColorPreset("Amber", "#FFA54C", 0xFFFFA54C),
        HighlightColorPreset("Teal", "#2DD4BF", 0xFF2DD4BF),
        HighlightColorPreset("Coral", "#FF7A3D", 0xFFFF7A3D),
        HighlightColorPreset("Violet", "#A78BFA", 0xFFA78BFA),
        HighlightColorPreset("Lime", "#A3E635", 0xFFA3E635)
    )
}
