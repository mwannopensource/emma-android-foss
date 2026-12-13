package com.wannlabs.emma.ar

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.abs

/**
 * Pure, unit-testable prompt builders, JSON/fallback parsers, and local energy estimators
 * for the Olvie AR Mini-App Platform (Power Scouter, MonsterDex AR, OCR/Translate, and Custom Lenses).
 */
object ArVisionParsers {

    fun buildScouterPrompt(voiceQuery: String = ""): String = buildString {
        appendLine("You are Olvie running the Power Scouter AR lens on smart glasses.")
        appendLine("Inspect the attached camera image and scan the main person, pet, or object in the center.")
        if (voiceQuery.isNotBlank()) appendLine("User asked: $voiceQuery")
        appendLine("Return ONLY valid JSON with these exact keys (no markdown fences):")
        appendLine("""{"targetName":"short label","powerLevel":9001,"battleClass":"e.g. Hyper Aura Fighter / Elite Warrior / Coffee Sage","auraColor":"Golden / Crimson / Emerald / Electric Blue","threatLevel":"LOW | MODERATE | HIGH | EXTREME | OVERLOAD","scouterQuip":"fun 1-sentence anime scouter readout","distanceMeters":2.1,"callouts":[{"label":"tag","subtitle":"note","x":0.5,"y":0.45,"badge":"PWR"}]}""")
        appendLine("Have fun with power levels! Give impressive, energetic, or hilarious targets numbers over 9000 when deserved, or humble numbers (like 5 for a pen) for comedic contrast.")
    }

    fun buildPokedexPrompt(voiceQuery: String = ""): String = buildString {
        appendLine("You are Olvie running the MonsterDex AR field scanner on smart glasses.")
        appendLine("Turn the main real-world creature, pet, person, trading card, or object in the attached image into a fun, witty MonsterDex field entry.")
        if (voiceQuery.isNotBlank()) appendLine("User asked: $voiceQuery")
        appendLine("Return ONLY valid JSON with these exact keys (no markdown fences):")
        appendLine("""{"dexNumber":151,"name":"Creature or Item Name","species":"Short Species Title","types":["Electric","Steel"],"hp":78,"atk":85,"def":70,"spd":92,"ability":"Signature Ability","weakness":"Primary Weakness","heightCm":45,"weightKg":3.2,"rarity":"Common | Uncommon | Rare | Epic | Legendary","entryText":"2 crisp classic monster-encyclopedia sentences."}""")
    }

    fun buildOcrPrompt(targetLanguage: String, voiceQuery: String = ""): String = buildString {
        appendLine("You are Olvie running Live AR OCR & Translation on smart glasses.")
        appendLine("Read all prominent text, signs, labels, menus, or screens in the attached image and translate into $targetLanguage.")
        if (voiceQuery.isNotBlank()) appendLine("User focus: $voiceQuery")
        appendLine("Return ONLY valid JSON (no markdown fences):")
        appendLine("""{"detectedLanguage":"source language","targetLanguage":"$targetLanguage","summary":"concise 1-2 sentence glanceable summary","callouts":[{"label":"translated text","subtitle":"original text","x":0.5,"y":0.45,"badge":"TXT"}]}""")
        appendLine("Place each callout's x,y coordinates in [0.1..0.9] matching where the text appears in the frame. Return at most 5 callouts.")
    }

    fun buildCustomLensPrompt(lens: CustomLensManifest, voiceQuery: String = ""): String = buildString {
        appendLine("You are Olvie running the custom AR Lens '${lens.name}' on smart glasses.")
        appendLine("Lens instructions: ${lens.systemPrompt}")
        appendLine("Voice persona: ${lens.voicePersona}")
        if (voiceQuery.isNotBlank()) appendLine("User voice request: $voiceQuery")
        appendLine("Return ONLY valid JSON (no markdown fences):")
        appendLine("""{"title":"short target title","primaryMetricLabel":"${lens.metricLabel}","primaryMetricValue":"short punchy value","subtitle":"1-2 concise glanceable sentences","badges":["tag1","tag2","tag3"],"spokenLine":"short fun 1-sentence readout to speak aloud","callouts":[{"label":"callout","subtitle":"detail","x":0.5,"y":0.45,"badge":"AR"}]}""")
    }

    fun buildVisionPrompt(voiceQuery: String): String = buildString {
        appendLine("You are Olvie running on Android XR smart glasses (Live Vision mode).")
        appendLine("Answer in 2 to 4 crisp, glanceable sentences suitable for a heads-up display and spoken audio.")
        appendLine("User says: ${voiceQuery.ifBlank { "What am I looking at right now? Give me the key detail." }}")
    }

    fun buildLensGeneratorPrompt(userIdea: String): String = buildString {
        appendLine("You are the Olvie AR Mini-App Platform SDK generator.")
        appendLine("Create a runnable declarative CustomLensManifest JSON for this user idea: \"$userIdea\"")
        appendLine("Avoid third-party trademarks in the lens name; invent original fun names.")
        appendLine("Return ONLY valid JSON (no markdown fences):")
        appendLine("""{"id":"snake_case_id","name":"Short Lens Name","tagline":"Short 6-word tagline","iconGlyph":"single emoji","category":"GAME | ASSISTANT | UTILITY | CUSTOM","accentHex":"#38BDF8","reticleStyle":"SCOUTER_LOCK | POKEDEX_FRAME | CROSSHAIR_MINIMAL | OCR_GRID | CUSTOM_RING","systemPrompt":"Clear 2-sentence vision instructions for Olvie","metricLabel":"SHORT METRIC","voicePersona":"short voice style"}""")
    }

    fun parseScouterReading(rawText: String, fallbackEnergy: Long = 4200L): ScouterReading {
        val obj = extractJsonObject(rawText)
        if (obj != null) {
            val power = obj.optLong("powerLevel", fallbackEnergy).coerceIn(1L, 999_999_999L)
            val over9000 = power > 9000L
            return ScouterReading(
                targetName = obj.optString("targetName").ifBlank { "Unidentified Fighter" },
                powerLevel = power,
                battleClass = obj.optString("battleClass").ifBlank { classifyPowerTier(power) },
                auraColor = obj.optString("auraColor").ifBlank { if (over9000) "Hyper Gold" else "Emerald Ki" },
                threatLevel = obj.optString("threatLevel").ifBlank { if (over9000) "OVERLOAD" else "MODERATE" },
                isOver9000 = over9000,
                scouterQuip = obj.optString("scouterQuip").ifBlank {
                    if (over9000) "It's over 9,000! Scouter optics destabilizing!" else "Steady battle aura detected."
                },
                distanceMeters = obj.optDouble("distanceMeters", 2.2).toFloat().coerceIn(0.3f, 99.9f),
                callouts = parseCallouts(obj.optJSONArray("callouts"), "#FF4D5A"),
                isAiVerified = true
            )
        }
        val numericMatch = Regex("""(\d[\d,]{1,8})""").find(rawText)?.groupValues?.get(1)?.replace(",", "")?.toLongOrNull()
        val power = (numericMatch ?: fallbackEnergy).coerceIn(1L, 999_999_999L)
        return ScouterReading(
            targetName = "Locked Target",
            powerLevel = power,
            battleClass = classifyPowerTier(power),
            auraColor = if (power > 9000L) "Golden" else "Emerald",
            threatLevel = if (power > 9000L) "OVERLOAD" else "MODERATE",
            isOver9000 = power > 9000L,
            scouterQuip = rawText.trim().take(160).ifBlank { "Scouter reading locked." },
            isAiVerified = true
        )
    }

    fun parsePokedexEntry(rawText: String): PokedexEntry {
        val obj = extractJsonObject(rawText)
        if (obj != null) {
            val typesArr = obj.optJSONArray("types")
            val types = buildList {
                if (typesArr != null) {
                    for (i in 0 until typesArr.length()) {
                        val t = typesArr.optString(i).trim()
                        if (t.isNotBlank()) add(t)
                    }
                }
            }.ifEmpty { listOf("Normal") }.take(2)
            return PokedexEntry(
                id = UUID.randomUUID().toString(),
                dexNumber = obj.optInt("dexNumber", 151).coerceIn(1, 9999),
                name = obj.optString("name").ifBlank { "Mystery Mon" },
                species = obj.optString("species").ifBlank { "Wild Specimen" },
                types = types,
                hp = obj.optInt("hp", 70).coerceIn(10, 255),
                atk = obj.optInt("atk", 75).coerceIn(10, 255),
                def = obj.optInt("def", 65).coerceIn(10, 255),
                spd = obj.optInt("spd", 80).coerceIn(10, 255),
                ability = obj.optString("ability").ifBlank { "Keen Eye" },
                weakness = obj.optString("weakness").ifBlank { "Dark" },
                heightCm = obj.optInt("heightCm", 60).coerceIn(5, 9999),
                weightKg = obj.optDouble("weightKg", 4.5).toFloat().coerceIn(0.1f, 9999f),
                entryText = obj.optString("entryText").ifBlank { rawText.trim().take(220) },
                rarity = obj.optString("rarity").ifBlank { "Rare" }
            )
        }
        return PokedexEntry(
            id = UUID.randomUUID().toString(),
            dexNumber = 152,
            name = "Field Specimen",
            species = "Discovered Entity",
            types = listOf("Psychic"),
            hp = 72,
            atk = 78,
            def = 68,
            spd = 84,
            ability = "AR Resonance",
            weakness = "Low Battery",
            heightCm = 50,
            weightKg = 2.0f,
            entryText = rawText.trim().take(220).ifBlank { "A mysterious real-world specimen spotted through Olvie AR." },
            rarity = "Rare"
        )
    }

    fun parseOcrOverlay(rawText: String, targetLanguage: String): OcrOverlayResult {
        val obj = extractJsonObject(rawText)
        if (obj != null) {
            return OcrOverlayResult(
                detectedLanguage = obj.optString("detectedLanguage").ifBlank { "Auto" },
                targetLanguage = obj.optString("targetLanguage").ifBlank { targetLanguage },
                summary = obj.optString("summary").ifBlank { "Text detected in frame." },
                callouts = parseCallouts(obj.optJSONArray("callouts"), "#2DD4BF")
            )
        }
        return OcrOverlayResult(
            detectedLanguage = "Auto",
            targetLanguage = targetLanguage,
            summary = rawText.trim().take(220).ifBlank { "Point at signs, menus, or screens to translate." },
            callouts = emptyList()
        )
    }

    fun parseCustomLensResult(rawText: String, lens: CustomLensManifest): CustomLensResult {
        val obj = extractJsonObject(rawText)
        if (obj != null) {
            val badgesArr = obj.optJSONArray("badges")
            val badges = buildList {
                if (badgesArr != null) {
                    for (i in 0 until badgesArr.length()) {
                        val b = badgesArr.optString(i).trim()
                        if (b.isNotBlank()) add(b)
                    }
                }
            }.take(4)
            return CustomLensResult(
                title = obj.optString("title").ifBlank { lens.name },
                primaryMetricLabel = obj.optString("primaryMetricLabel").ifBlank { lens.metricLabel },
                primaryMetricValue = obj.optString("primaryMetricValue").ifBlank { "LOCKED" },
                subtitle = obj.optString("subtitle").ifBlank { rawText.trim().take(180) },
                badges = badges,
                spokenLine = obj.optString("spokenLine").ifBlank { obj.optString("subtitle") },
                callouts = parseCallouts(obj.optJSONArray("callouts"), lens.accentHex)
            )
        }
        return CustomLensResult(
            title = lens.name,
            primaryMetricLabel = lens.metricLabel,
            primaryMetricValue = "ACTIVE",
            subtitle = rawText.trim().take(200),
            spokenLine = rawText.trim().take(140)
        )
    }

    fun parseGeneratedLensManifest(rawText: String, fallbackIdea: String): CustomLensManifest {
        val obj = extractJsonObject(rawText)
        val rawName = obj?.optString("name").orEmpty().ifBlank { fallbackIdea.trim().take(22).ifBlank { "Custom AR Lens" } }
        val rawId = obj?.optString("id").orEmpty()
            .ifBlank { rawName.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_') }
            .ifBlank { "lens_${System.currentTimeMillis() % 10000}" }
        val category = runCatching {
            ArLensCategory.valueOf(obj?.optString("category", "CUSTOM")?.uppercase().orEmpty())
        }.getOrDefault(ArLensCategory.CUSTOM)
        val reticle = runCatching {
            ArReticleStyle.valueOf(obj?.optString("reticleStyle", "CUSTOM_RING")?.uppercase().orEmpty())
        }.getOrDefault(ArReticleStyle.CUSTOM_RING)
        return CustomLensManifest(
            id = "custom_$rawId".take(36),
            name = rawName.take(28),
            tagline = obj?.optString("tagline").orEmpty().ifBlank { "Olvie-built AR lens" }.take(56),
            iconGlyph = obj?.optString("iconGlyph").orEmpty().ifBlank { "🔮" }.take(4),
            category = category,
            accentHex = obj?.optString("accentHex").orEmpty().ifBlank { "#38BDF8" },
            reticleStyle = reticle,
            systemPrompt = obj?.optString("systemPrompt").orEmpty().ifBlank {
                "Inspect the scene for: $fallbackIdea. Return punchy AR callouts and metrics."
            },
            metricLabel = obj?.optString("metricLabel").orEmpty().ifBlank { "RATING" }.take(16),
            voicePersona = obj?.optString("voicePersona").orEmpty().ifBlank { "energetic AR HUD" },
            builtIn = false
        )
    }

    /**
     * Real-time local Scouter power estimator from sampled camera luma contrast & motion delta
     * so the Power Scouter HUD feels immediately alive before/without cloud latency.
     */
    fun estimateLocalPowerLevel(meanLuma: Float, contrastStd: Float, motionDelta: Float): Long {
        val lumaEnergy = meanLuma.coerceIn(0f, 255f) * 14f
        val detailEnergy = contrastStd.coerceIn(0f, 128f) * 48f
        val motionSpike = motionDelta.coerceIn(0f, 100f) * 85f
        return (420f + lumaEnergy + detailEnergy + motionSpike).toLong().coerceIn(5L, 18_500L)
    }

    fun classifyPowerTier(power: Long): String = when {
        power >= 50_000L -> "Mythic Ki Tier"
        power > 9_000L -> "Hyper Aura Surge"
        power >= 4_000L -> "Elite Warrior"
        power >= 1_200L -> "Aura Fighter"
        power >= 300L -> "Martial Artist"
        else -> "Civilian Aura"
    }

    /**
     * Offline / unauthenticated local Scouter lock-on fallback so the user can test immediately.
     */
    fun buildOfflineScouterReading(liveEnergy: Long): ScouterReading {
        val power = liveEnergy.coerceAtLeast(150L)
        val over = power > 9000L
        return ScouterReading(
            targetName = if (over) "High-Ki Signature" else "Local Visual Lock",
            powerLevel = power,
            battleClass = classifyPowerTier(power),
            auraColor = if (over) "Hyper Gold" else "Emerald Ki",
            threatLevel = if (over) "OVERLOAD" else "MODERATE",
            isOver9000 = over,
            scouterQuip = if (over) {
                "Power spike over 9,000! Sign in to Olvie for full AI fighter analysis."
            } else {
                "Local optical ki lock active. Sign in to Olvie for full Vision AI scans."
            },
            callouts = listOf(
                ArSpatialCallout(
                    id = "local_core",
                    label = if (over) "KI SURGE!" else "KI CORE",
                    subtitle = "PWR $power",
                    xNorm = 0.5f,
                    yNorm = 0.44f,
                    accentHex = if (over) "#FACC15" else "#39FF88",
                    badge = "LOCAL"
                )
            ),
            isAiVerified = false
        )
    }

    internal fun extractJsonObject(raw: String): JSONObject? {
        val cleaned = raw.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        runCatching { return JSONObject(cleaned) }
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        if (start >= 0 && end > start) {
            return runCatching { JSONObject(cleaned.substring(start, end + 1)) }.getOrNull()
        }
        return null
    }

    private fun parseCallouts(arr: JSONArray?, defaultAccent: String): List<ArSpatialCallout> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until minOf(arr.length(), 6)) {
                val item = arr.optJSONObject(i) ?: continue
                val label = item.optString("label").trim()
                if (label.isBlank()) continue
                val x = item.optDouble("x", 0.5).toFloat().coerceIn(0.12f, 0.88f)
                val y = item.optDouble("y", 0.45).toFloat().coerceIn(0.18f, 0.78f)
                add(
                    ArSpatialCallout(
                        id = "pin_${i}_${abs(label.hashCode())}",
                        label = label.take(44),
                        subtitle = item.optString("subtitle").trim().take(60),
                        xNorm = x,
                        yNorm = y,
                        accentHex = item.optString("accentHex").ifBlank { defaultAccent },
                        badge = item.optString("badge").trim().take(8)
                    )
                )
            }
        }
    }
}
