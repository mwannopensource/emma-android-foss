package com.wannlabs.emma.ar

import androidx.compose.ui.graphics.Color
import com.wannlabs.emma.core.IncomingNotificationItem
import com.wannlabs.emma.core.VoicePhase
import kotlinx.serialization.Serializable

/**
 * Optical rendering profiles for phone Glasses Simulator & optical see-through Android XR lenses.
 */
enum class ArDisplayOptics(val label: String, val shortLabel: String, val accentColor: Color, val tintColor: Color) {
    FULL_COLOR_OLED(
        label = "Micro-OLED Color",
        shortLabel = "OLED",
        accentColor = Color(0xFFFFA54C),
        tintColor = Color.Transparent
    ),
    WAVEGUIDE_GREEN(
        label = "Waveguide Emerald",
        shortLabel = "Waveguide",
        accentColor = Color(0xFF39FF88),
        tintColor = Color(0x2800FF66)
    ),
    SCOUTER_CRIMSON(
        label = "Scouter Crimson",
        shortLabel = "Scouter",
        accentColor = Color(0xFFFF4D5A),
        tintColor = Color(0x2EFF1F3A)
    ),
    EMBER_AMBER(
        label = "Olvie Ember HUD",
        shortLabel = "Ember",
        accentColor = Color(0xFFFF9F43),
        tintColor = Color(0x24FF7A3D)
    );

    fun next(): ArDisplayOptics {
        val all = entries
        return all[(ordinal + 1) % all.size]
    }
}

@Serializable
enum class ArLensCategory {
    GAME,
    ASSISTANT,
    UTILITY,
    CUSTOM
}

@Serializable
enum class ArReticleStyle {
    SCOUTER_LOCK,
    POKEDEX_FRAME,
    CROSSHAIR_MINIMAL,
    OCR_GRID,
    CUSTOM_RING
}

/**
 * Spatial AR callout pin anchored in normalized [0..1] viewfinder coordinates.
 */
@Serializable
data class ArSpatialCallout(
    val id: String,
    val label: String,
    val subtitle: String = "",
    val xNorm: Float = 0.5f,
    val yNorm: Float = 0.5f,
    val accentHex: String = "#FFA54C",
    val badge: String = ""
)

/**
 * Anime-inspired Battle Power Scouter readout produced by Olvie Vision + real-time local energy meter.
 */
@Serializable
data class ScouterReading(
    val targetName: String,
    val powerLevel: Long,
    val battleClass: String,
    val auraColor: String,
    val threatLevel: String,
    val isOver9000: Boolean,
    val scouterQuip: String,
    val distanceMeters: Float = 2.4f,
    val callouts: List<ArSpatialCallout> = emptyList(),
    val isAiVerified: Boolean = true
)

/**
 * MonsterDex real-world AR scanner entry & caught collection record.
 */
@Serializable
data class PokedexEntry(
    val id: String,
    val dexNumber: Int,
    val name: String,
    val species: String,
    val types: List<String>,
    val hp: Int,
    val atk: Int,
    val def: Int,
    val spd: Int,
    val ability: String,
    val weakness: String,
    val heightCm: Int,
    val weightKg: Float,
    val entryText: String,
    val rarity: String = "Rare",
    val caughtAtMs: Long = 0L
)

/**
 * Live OCR & Translation spatial overlay payload.
 */
@Serializable
data class OcrOverlayResult(
    val detectedLanguage: String,
    val targetLanguage: String,
    val summary: String,
    val callouts: List<ArSpatialCallout> = emptyList()
)

/**
 * Declarative Emma AR Mini-App ("Lens") specification.
 * Enables built-in apps, installable nerdy templates, JSON import/export, and AI-generated lenses.
 */
@Serializable
data class CustomLensManifest(
    val id: String,
    val name: String,
    val tagline: String,
    val iconGlyph: String,
    val category: ArLensCategory = ArLensCategory.CUSTOM,
    val accentHex: String = "#FFA54C",
    val reticleStyle: ArReticleStyle = ArReticleStyle.CUSTOM_RING,
    val systemPrompt: String,
    val metricLabel: String = "SCORE",
    val voicePersona: String = "concise AR assistant",
    val builtIn: Boolean = false
)

/**
 * Structured visual + spoken readout rendered by any declarative CustomLensManifest.
 */
@Serializable
data class CustomLensResult(
    val title: String,
    val primaryMetricLabel: String,
    val primaryMetricValue: String,
    val subtitle: String,
    val badges: List<String> = emptyList(),
    val spokenLine: String = "",
    val callouts: List<ArSpatialCallout> = emptyList()
)

/**
 * Connected Android XR Projected glasses telemetry and runtime mode.
 */
data class ArHardwareStatus(
    val projectedApiAvailable: Boolean = false,
    val glassesConnected: Boolean = false,
    val hasVisualDisplay: Boolean = false,
    val deviceName: String = "Phone AR Simulator",
    val batteryPercent: Int? = null,
    val isCharging: Boolean = false,
    val runningOnProjectedDisplay: Boolean = false
)

/**
 * Smoothed head/device IMU angular offset [-1f..1f] for subtle AR spatial HUD parallax.
 */
data class ArHeadPose(
    val yawOffset: Float = 0f,
    val pitchOffset: Float = 0f
)

/**
 * Unified immutable state for the Emma AR Platform host.
 */
data class ArPlatformUiState(
    val activeLensId: String = ArLensRegistry.LENS_SCOUTER,
    val installedLenses: List<CustomLensManifest> = ArLensRegistry.coreLenses(),
    val optics: ArDisplayOptics = ArDisplayOptics.FULL_COLOR_OLED,
    val glassesSimulatorMode: Boolean = true,
    val headPose: ArHeadPose = ArHeadPose(),
    val hardwareStatus: ArHardwareStatus = ArHardwareStatus(),
    val isScanning: Boolean = false,
    val scanStatusText: String = "",
    val liveScouterEnergy: Long = 1280L,
    val scouterReading: ScouterReading? = null,
    val pokedexEntry: PokedexEntry? = null,
    val caughtPokedex: List<PokedexEntry> = emptyList(),
    val lastCaughtFlashMs: Long = 0L,
    val visionAnswer: String = "",
    val visionPrompt: String = "",
    val ocrTargetLang: String = "English",
    val ocrResult: OcrOverlayResult? = null,
    val customLensResult: CustomLensResult? = null,
    val voicePhase: VoicePhase = VoicePhase.IDLE,
    val voiceAmplitude: Float = 0f,
    val liveCaptions: String = "",
    val continuousHandsFree: Boolean = false,
    val speakReadouts: Boolean = true,
    val latestNotification: IncomingNotificationItem? = null,
    val detectedQrHint: String? = null,
    val isSignedIn: Boolean = false,
    val isGeneratingLens: Boolean = false,
    val statusToast: String? = null
) {
    val activeLens: CustomLensManifest
        get() = installedLenses.firstOrNull { it.id == activeLensId } ?: ArLensRegistry.coreLenses().first()
}

fun parseHexColorOrDefault(hex: String, fallback: Color = Color(0xFFFFA54C)): Color {
    val clean = hex.trim().removePrefix("#")
    val parsed = when (clean.length) {
        6 -> clean.toLongOrNull(16)?.let { 0xFF000000L or it }
        8 -> clean.toLongOrNull(16)
        else -> null
    }
    return if (parsed != null) Color(parsed) else fallback
}
