package com.wannlabs.emma.ar

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

class ArPlatformTest {

    @Test
    fun parseScouterReading_detectsOver9000AndClampsSpatialCallouts() {
        val raw = """
            ```json
            {
              "targetName": "Mamadou (Caffeinated)",
              "powerLevel": 9420,
              "battleClass": "Hyper Aura Builder",
              "auraColor": "Golden Ember",
              "threatLevel": "OVERLOAD",
              "scouterQuip": "Power surging past 9,000! Espresso ki detected!",
              "distanceMeters": 1.8,
              "callouts": [
                {"label": "AURA CORE", "subtitle": "Max focus", "x": 1.4, "y": -0.2, "badge": "KI"}
              ]
            }
            ```
        """.trimIndent()

        val reading = ArVisionParsers.parseScouterReading(raw)
        assertEquals("Mamadou (Caffeinated)", reading.targetName)
        assertEquals(9420L, reading.powerLevel)
        assertTrue(reading.isOver9000)
        assertEquals("Hyper Aura Builder", reading.battleClass)
        assertEquals(1, reading.callouts.size)
        assertEquals(0.88f, reading.callouts[0].xNorm, 0.001f)
        assertEquals(0.18f, reading.callouts[0].yNorm, 0.001f)
    }

    @Test
    fun parseScouterReading_fallsBackCleanlyOnPlainText() {
        val reading = ArVisionParsers.parseScouterReading("Whoa, this desk lamp has a power level of 350!")
        assertEquals(350L, reading.powerLevel)
        assertFalse(reading.isOver9000)
        assertEquals("Martial Artist", reading.battleClass)
    }

    @Test
    fun estimateLocalPowerLevel_scalesWithContrastAndMotion() {
        val calm = ArVisionParsers.estimateLocalPowerLevel(meanLuma = 40f, contrastStd = 10f, motionDelta = 0f)
        val intense = ArVisionParsers.estimateLocalPowerLevel(meanLuma = 200f, contrastStd = 95f, motionDelta = 75f)
        assertTrue(intense > calm)
        assertTrue(intense > 9000L)
        val offline = ArVisionParsers.buildOfflineScouterReading(intense)
        assertTrue(offline.isOver9000)
        assertFalse(offline.isAiVerified)
    }

    @Test
    fun parsePokedexEntry_clampsStatsAndParsesTypes() {
        val raw = """
            {
              "dexNumber": 25,
              "name": "Voltbrew",
              "species": "Espresso Critter",
              "types": ["Electric", "Fire", "ExtraIgnored"],
              "hp": 400,
              "atk": 95,
              "def": 2,
              "spd": 120,
              "ability": "Caffeine Rush",
              "weakness": "Water",
              "heightCm": 30,
              "weightKg": 1.4,
              "rarity": "Legendary",
              "entryText": "Crackles with static whenever a deadline nears."
            }
        """.trimIndent()

        val entry = ArVisionParsers.parsePokedexEntry(raw)
        assertEquals(25, entry.dexNumber)
        assertEquals("Voltbrew", entry.name)
        assertEquals(listOf("Electric", "Fire"), entry.types)
        assertEquals(255, entry.hp)
        assertEquals(10, entry.def)
        assertEquals("Legendary", entry.rarity)
    }

    @Test
    fun parseOcrOverlay_extractsLanguageAndPins() {
        val raw = """
            {
              "detectedLanguage": "Japanese",
              "targetLanguage": "English",
              "summary": "Ramen shop open until midnight.",
              "callouts": [
                {"label": "Ramen Shop", "subtitle": "ラーメン", "x": 0.45, "y": 0.32, "badge": "SIGN"}
              ]
            }
        """.trimIndent()

        val res = ArVisionParsers.parseOcrOverlay(raw, "English")
        assertEquals("Japanese", res.detectedLanguage)
        assertEquals("English", res.targetLanguage)
        assertEquals(1, res.callouts.size)
        assertEquals("Ramen Shop", res.callouts[0].label)
    }

    @Test
    fun parseCustomLensAndManifestGenerator_roundTripsCleanly() {
        val generated = ArVisionParsers.parseGeneratedLensManifest(
            rawText = """
                {
                  "id": "orbital_mech_hud",
                  "name": "Mech Armor Scanner",
                  "tagline": "Orbital armor & energy diagnostics",
                  "iconGlyph": "🛰️",
                  "category": "GAME",
                  "accentHex": "#39FF88",
                  "reticleStyle": "SCOUTER_LOCK",
                  "systemPrompt": "Scan targets like an orbital tactical mech visor.",
                  "metricLabel": "ARMOR",
                  "voicePersona": "calm tactical visor AI"
                }
            """.trimIndent(),
            fallbackIdea = "Mech armor scanner"
        )
        assertEquals("Mech Armor Scanner", generated.name)
        assertEquals(ArReticleStyle.SCOUTER_LOCK, generated.reticleStyle)
        assertFalse(generated.builtIn)

        val exported = ArLensRegistry.exportLensManifestJson(generated)
        val imported = ArLensRegistry.importLensManifestJson(exported).getOrThrow()
        assertEquals(generated.name, imported.name)
        assertEquals(generated.systemPrompt, imported.systemPrompt)

        val badImport = ArLensRegistry.importLensManifestJson("""{"name": "", "systemPrompt": ""}""")
        assertTrue(badImport.isFailure)
    }

    @Test
    fun registryProvidesCoreAndStarterCatalogAndDexSerializationWithoutTrademarks() {
        val core = ArLensRegistry.coreLenses()
        assertEquals(4, core.size)
        assertTrue(core.any { it.id == ArLensRegistry.LENS_SCOUTER })
        assertTrue(core.any { it.id == ArLensRegistry.LENS_POKEDEX })
        assertTrue(core.any { it.name.contains("Olvie") })

        val starters = ArLensRegistry.catalogStarterLenses()
        assertTrue(starters.size >= 4)
        val allText = (core + starters).joinToString(" ") { "${it.name} ${it.tagline} ${it.systemPrompt}" }
        listOf("J.A.R.V.I.S", "Tony Stark", "Iron Man", "V.A.T.S", "Vault-Tec", "Pokémon", "Dragon Ball", "Saiyan").forEach { forbidden ->
            assertFalse("Unexpected trademark '$forbidden' in AR catalog", allText.contains(forbidden, ignoreCase = true))
        }

        val sampleDex = listOf(
            PokedexEntry(
                id = "dex-1",
                dexNumber = 777,
                name = "Laptopon",
                species = "Code Dragon",
                types = listOf("Steel", "Electric"),
                hp = 90,
                atk = 110,
                def = 80,
                spd = 95,
                ability = "Turbo Compile",
                weakness = "Coffee Spill",
                heightCm = 32,
                weightKg = 1.6f,
                entryText = "Hums quietly while compiling Android XR apps."
            )
        )
        val roundTripped = ArLensRegistry.decodePokedex(ArLensRegistry.encodePokedex(sampleDex))
        assertEquals(1, roundTripped.size)
        assertEquals("Laptopon", roundTripped.first().name)
    }

    @Test
    fun helpersNormalizeHeadPoseAnglesOpticsAndColors() {
        val wrapped = ArHardwareBridge.normalizeAngleDelta((3.5 * PI).toFloat())
        assertTrue(wrapped in -PI.toFloat()..PI.toFloat())

        assertEquals(ArDisplayOptics.WAVEGUIDE_GREEN, ArDisplayOptics.FULL_COLOR_OLED.next())
        assertEquals(Color(0xFF39FF88), parseHexColorOrDefault("#39FF88"))
        assertEquals(Color(0xFFFFA54C), parseHexColorOrDefault("not-a-color"))
    }
}
