package com.wannlabs.emma.ar

import com.wannlabs.emma.core.SecureStorage
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Olvie AR Mini-App ("Lens") Registry & Store.
 * Manages core native lenses (Power Scouter, MonsterDex AR, Olvie Vision, OCR/Translate),
 * installable original sci-fi/gaming starter lenses, user-created Olvie AI lenses,
 * and caught MonsterDex collection records.
 */
object ArLensRegistry {

    const val LENS_SCOUTER = "scouter"
    const val LENS_POKEDEX = "monsterdex"
    const val LENS_EMMA_VISION = "olvie_vision"
    const val LENS_OCR_TRANSLATE = "ocr_translate"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    fun coreLenses(): List<CustomLensManifest> = listOf(
        CustomLensManifest(
            id = LENS_SCOUTER,
            name = "Power Scouter",
            tagline = "Scan power levels, aura & Over-9000 threats",
            iconGlyph = "⚡",
            category = ArLensCategory.GAME,
            accentHex = "#FF4D5A",
            reticleStyle = ArReticleStyle.SCOUTER_LOCK,
            systemPrompt = "Analyze the subject like an anime Battle Power Scouter.",
            metricLabel = "POWER LEVEL",
            voicePersona = "dramatic anime battle scouter computer",
            builtIn = true
        ),
        CustomLensManifest(
            id = LENS_POKEDEX,
            name = "MonsterDex AR",
            tagline = "Scan pets, objects & cards into stats and types",
            iconGlyph = "🔴",
            category = ArLensCategory.GAME,
            accentHex = "#FF6B6B",
            reticleStyle = ArReticleStyle.POKEDEX_FRAME,
            systemPrompt = "Scan the target and build a witty MonsterDex field entry with elemental types and stats.",
            metricLabel = "BASE STATS",
            voicePersona = "classic electronic field-encyclopedia voice",
            builtIn = true
        ),
        CustomLensManifest(
            id = LENS_EMMA_VISION,
            name = "Olvie Vision",
            tagline = "Hands-free 'See what I see' live AI assistant",
            iconGlyph = "✨",
            category = ArLensCategory.ASSISTANT,
            accentHex = "#FFA54C",
            reticleStyle = ArReticleStyle.CROSSHAIR_MINIMAL,
            systemPrompt = "Act as Olvie on smart glasses: concise, glanceable, voice-friendly answers.",
            metricLabel = "VISION AI",
            voicePersona = "warm concise Olvie AI assistant",
            builtIn = true
        ),
        CustomLensManifest(
            id = LENS_OCR_TRANSLATE,
            name = "OCR & Translate",
            tagline = "Pin live translations & text callouts in AR",
            iconGlyph = "🌐",
            category = ArLensCategory.UTILITY,
            accentHex = "#2DD4BF",
            reticleStyle = ArReticleStyle.OCR_GRID,
            systemPrompt = "Read visible signs, labels, menus, or screens and pin translated callouts.",
            metricLabel = "TRANSLATE",
            voicePersona = "clear instant translator",
            builtIn = true
        )
    )

    /**
     * One-tap installable original starter lenses showcasing the Olvie AR Mini-App Platform.
     */
    fun catalogStarterLenses(): List<CustomLensManifest> = listOf(
        CustomLensManifest(
            id = "tacs_scanner",
            name = "T.A.C.S. Analyzer",
            tagline = "Retro green CRT target breakdown & crit odds",
            iconGlyph = "🎯",
            category = ArLensCategory.GAME,
            accentHex = "#39FF88",
            reticleStyle = ArReticleStyle.SCOUTER_LOCK,
            systemPrompt = "Analyze the subject like a retro-futuristic green CRT tactical targeting computer. Identify weak points, durability, loot tier, and playful crit-chance callouts.",
            metricLabel = "CRIT ODDS",
            voicePersona = "retro tactical HUD computer"
        ),
        CustomLensManifest(
            id = "aegis_hud",
            name = "A.E.G.I.S. Tech HUD",
            tagline = "Exo-suit cyan schematics & material diagnostics",
            iconGlyph = "🦾",
            category = ArLensCategory.GAME,
            accentHex = "#38BDF8",
            reticleStyle = ArReticleStyle.CUSTOM_RING,
            systemPrompt = "Inspect objects and tech in view like an advanced armored exo-suit HUD. Call out materials, engineering specs, structural integrity, and clever tactical notes.",
            metricLabel = "INTEGRITY",
            voicePersona = "composed high-tech flight-suit AI"
        ),
        CustomLensManifest(
            id = "card_forge",
            name = "Card Forge AR",
            tagline = "Turn real-world items or TCG cards into battle cards",
            iconGlyph = "🃏",
            category = ArLensCategory.GAME,
            accentHex = "#C084FC",
            reticleStyle = ArReticleStyle.POKEDEX_FRAME,
            systemPrompt = "Transform the main subject in the image into an original collectible battle card with Star Level, Elemental Attribute, ATK/DEF rating, and a hilarious special effect ability.",
            metricLabel = "ATK / DEF",
            voicePersona = "hype tabletop arena announcer"
        ),
        CustomLensManifest(
            id = "nutri_scan",
            name = "NutriScan AR",
            tagline = "Glanceable calories, protein & meal breakdown",
            iconGlyph = "🥗",
            category = ArLensCategory.UTILITY,
            accentHex = "#4ADE80",
            reticleStyle = ArReticleStyle.CUSTOM_RING,
            systemPrompt = "Estimate calories, protein, carbs, and fat for visible food or drinks. Pin spatial callouts on each food item and keep guidance concise.",
            metricLabel = "EST. KCAL",
            voicePersona = "concise smart nutrition coach"
        )
    )

    fun loadInstalledLenses(storage: SecureStorage): List<CustomLensManifest> {
        val savedCustom = decodeCustomLenses(storage.getArCustomLensesJson())
        val coreIds = coreLenses().map { it.id }.toSet()
        return coreLenses() + savedCustom.filterNot { it.id in coreIds }
    }

    fun saveCustomLens(storage: SecureStorage, lens: CustomLensManifest): List<CustomLensManifest> {
        val currentCustom = decodeCustomLenses(storage.getArCustomLensesJson())
            .filterNot { it.id == lens.id }
        val updated = (currentCustom + lens.copy(builtIn = false)).takeLast(24)
        storage.setArCustomLensesJson(encodeCustomLenses(updated))
        return loadInstalledLenses(storage)
    }

    fun removeCustomLens(storage: SecureStorage, lensId: String): List<CustomLensManifest> {
        val updated = decodeCustomLenses(storage.getArCustomLensesJson())
            .filterNot { it.id == lensId }
        storage.setArCustomLensesJson(encodeCustomLenses(updated))
        return loadInstalledLenses(storage)
    }

    fun loadCaughtPokedex(storage: SecureStorage): List<PokedexEntry> =
        decodePokedex(storage.getArPokedexJson())

    fun saveCaughtPokedexEntry(storage: SecureStorage, entry: PokedexEntry): List<PokedexEntry> {
        val stamped = entry.copy(caughtAtMs = if (entry.caughtAtMs > 0L) entry.caughtAtMs else System.currentTimeMillis())
        val current = decodePokedex(storage.getArPokedexJson())
            .filterNot { it.id == stamped.id }
        val updated = (listOf(stamped) + current).take(151)
        storage.setArPokedexJson(encodePokedex(updated))
        return updated
    }

    fun decodeCustomLenses(raw: String?): List<CustomLensManifest> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<CustomLensManifest>>(raw) }.getOrDefault(emptyList())
    }

    fun encodeCustomLenses(list: List<CustomLensManifest>): String = json.encodeToString(list)

    fun exportLensManifestJson(lens: CustomLensManifest): String = json.encodeToString(lens)

    fun importLensManifestJson(raw: String): Result<CustomLensManifest> = runCatching {
        val parsed = json.decodeFromString<CustomLensManifest>(raw.trim())
        require(parsed.name.isNotBlank()) { "Lens manifest must include a name." }
        require(parsed.systemPrompt.isNotBlank()) { "Lens manifest must include a systemPrompt." }
        val safeId = parsed.id.ifBlank {
            "custom_${parsed.name.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')}"
        }
        parsed.copy(id = safeId, builtIn = false)
    }

    fun decodePokedex(raw: String?): List<PokedexEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<PokedexEntry>>(raw) }.getOrDefault(emptyList())
    }

    fun encodePokedex(list: List<PokedexEntry>): String = json.encodeToString(list)
}
