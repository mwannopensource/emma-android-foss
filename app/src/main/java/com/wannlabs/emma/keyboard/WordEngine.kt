package com.wannlabs.emma.keyboard

import android.content.Context
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.min

data class WordPrediction(
    val suggestions: List<String>,
    val activePrefix: String,
    val autoCommitCandidate: String? = null
)

/**
 * High-speed on-device dictionary, QWERTY-proximity autocorrector, glide-typing matcher,
 * personal n-gram learner, and Android System SpellChecker engine.
 *
 * Designed to execute live typing predictions and fuzzy corrections in < 1.5ms on-device.
 */
class WordEngine {

    private data class DictEntry(
        val lower: String,
        val display: String,
        val rank: Int,
        val mask: Int
    )

    @Volatile
    private var loaded: Boolean = false

    private val enRank = HashMap<String, Int>(32000)
    private val enDisplay = HashMap<String, String>(32000)
    private var enAlpha: List<DictEntry> = emptyList()
    private var enByLen: Array<ArrayList<DictEntry>> = Array(26) { ArrayList() }

    private val frRank = HashMap<String, Int>(10000)
    private val frDisplay = HashMap<String, String>(10000)
    private var frAlpha: List<DictEntry> = emptyList()
    private var frByLen: Array<ArrayList<DictEntry>> = Array(26) { ArrayList() }

    // Personal learned vocabulary & n-grams (in-memory + persisted via prefs/snapshot)
    private val userWords = HashMap<String, Int>()
    private val userDisplay = HashMap<String, String>()
    private val userBigrams = HashMap<String, MutableMap<String, Int>>()
    private val userTrigrams = HashMap<String, MutableMap<String, Int>>()
    private val rejectedAutoCorrects = HashSet<String>()

    fun ensureLoaded(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            val enLines = runCatching {
                context.assets.open("emma_dict_en.txt").bufferedReader().useLines { it.toList() }
            }.getOrDefault(FALLBACK_WORDS)
            val frLines = runCatching {
                context.assets.open("emma_dict_fr.txt").bufferedReader().useLines { it.toList() }
            }.getOrDefault(emptyList())
            loadDictionaries(enLines, frLines)
        }
    }

    @Synchronized
    fun loadDictionaries(enLines: List<String>, frLines: List<String> = emptyList()) {
        enRank.clear()
        enDisplay.clear()
        val enList = ArrayList<DictEntry>(enLines.size)
        val enBuckets = Array(26) { ArrayList<DictEntry>() }

        enLines.forEachIndexed { idx, raw ->
            val w = raw.trim()
            if (w.isEmpty()) return@forEachIndexed
            val lw = w.lowercase()
            if (enRank.containsKey(lw)) return@forEachIndexed
            enRank[lw] = idx
            enDisplay[lw] = w
            val entry = DictEntry(lw, w, idx, charMask(lw))
            enList.add(entry)
            if (lw.length in 1..25) {
                enBuckets[lw.length].add(entry)
            }
        }
        enList.sortBy { it.lower }
        enAlpha = enList
        enByLen = enBuckets

        frRank.clear()
        frDisplay.clear()
        val frList = ArrayList<DictEntry>(frLines.size)
        val frBuckets = Array(26) { ArrayList<DictEntry>() }

        frLines.forEachIndexed { idx, raw ->
            val w = raw.trim()
            if (w.isEmpty()) return@forEachIndexed
            val lw = w.lowercase()
            if (frRank.containsKey(lw)) return@forEachIndexed
            frRank[lw] = idx
            frDisplay[lw] = w
            val entry = DictEntry(lw, w, idx, charMask(lw))
            frList.add(entry)
            if (lw.length in 1..25) {
                frBuckets[lw.length].add(entry)
            }
        }
        frList.sortBy { it.lower }
        frAlpha = frList
        frByLen = frBuckets
        loaded = true
    }

    @Synchronized
    fun learnSentence(raw: String): Boolean {
        val text = raw.trim()
        if (text.length < 3 || looksSensitive(text)) return false
        val tokens = tokenize(text)
        if (tokens.isEmpty()) return false

        val lowers = ArrayList<String>(tokens.size)
        for ((idx, tok) in tokens.withIndex()) {
            if (tok.length > 26 || tok.any { it.isDigit() }) continue
            val lw = tok.lowercase()
            if (lw.length < 2 && lw != "i" && lw != "a" && lw != "à") continue
            if (COMMON_CORRECTIONS.containsKey(lw)) continue
            userWords[lw] = (userWords[lw] ?: 0) + 1
            if (tok.first().isUpperCase() && idx > 0) {
                userDisplay[lw] = tok
            } else if (!userDisplay.containsKey(lw)) {
                userDisplay[lw] = if (lw == "i") "I" else tok.lowercase()
            }
            lowers.add(lw)
        }
        for (i in 0 until lowers.size - 1) {
            val inner = userBigrams.getOrPut(lowers[i]) { HashMap() }
            inner[lowers[i + 1]] = (inner[lowers[i + 1]] ?: 0) + 1
        }
        for (i in 0 until lowers.size - 2) {
            val key = "${lowers[i]} ${lowers[i + 1]}"
            val inner = userTrigrams.getOrPut(key) { HashMap() }
            inner[lowers[i + 2]] = (inner[lowers[i + 2]] ?: 0) + 1
        }
        return true
    }

    @Synchronized
    fun recordAcceptedWord(word: String) {
        val clean = word.trim()
        if (clean.length in 2..26 && !clean.contains(" ") && !clean.any { it.isDigit() }) {
            val lw = clean.lowercase()
            userWords[lw] = (userWords[lw] ?: 0) + 2
            if (!userDisplay.containsKey(lw)) userDisplay[lw] = clean
        }
    }

    @Synchronized
    fun recordRejectedAutoCorrect(originalTyped: String) {
        val lw = originalTyped.trim().lowercase()
        if (lw.length >= 2) {
            rejectedAutoCorrects.add(lw)
            userWords[lw] = (userWords[lw] ?: 0) + 1
            userDisplay.putIfAbsent(lw, originalTyped.trim())
        }
    }

    @Synchronized
    fun isValidWord(rawWord: String, preferFrench: Boolean = false): Boolean {
        val w = rawWord.trim().replace('’', '\'')
        if (w.isEmpty()) return true
        if (w.any { it.isDigit() }) return true
        if (w.length == 1) return w.equals("a", true) || w.equals("i", true) || w.equals("à", true) || w.equals("y", true)
        // Acronyms like API, SMS, CEO, URL
        if (w.length in 2..5 && w.all { it.isUpperCase() }) return true

        val lw = w.lowercase()
        if (COMMON_CORRECTIONS.containsKey(lw)) return false
        if (userWords.containsKey(lw)) return true
        if (enRank.containsKey(lw)) return true
        if (preferFrench && frRank.containsKey(lw)) return true
        if (frRank.containsKey(lw) && (frRank[lw] ?: Int.MAX_VALUE) < 2500) return true

        // Possessives: "emma's", "google's"
        if (lw.endsWith("'s") && lw.length > 3) {
            val stem = lw.dropLast(2)
            if (enRank.containsKey(stem) || userWords.containsKey(stem)) return true
        }
        // Hyphenated compounds
        if (lw.contains('-')) {
            val parts = lw.split('-').filter { it.isNotEmpty() }
            if (parts.size >= 2 && parts.all { isValidWord(it, preferFrench) }) return true
        }
        return false
    }

    /**
     * Suggestions for Android's System SpellCheckerService (red-underlined words across all apps).
     */
    @Synchronized
    fun suggestForSpellChecker(
        rawWord: String,
        limit: Int = 5,
        preferFrench: Boolean = false
    ): List<String> {
        val clean = rawWord.trim().replace('’', '\'')
        if (clean.length < 2) return emptyList()
        val lw = clean.lowercase()
        val scored = LinkedHashMap<String, Double>()

        // 1. Direct common correction / contraction
        COMMON_CORRECTIONS[lw]?.let { fix ->
            scored[matchPrefixCasing(clean, fix)] = 1500.0
        }

        // 2. Collapse triple+ repeated letters ("Spelll" -> "Spell", "hellooo" -> "hello")
        for (collapsed in collapseRepeatedLetters(lw)) {
            lookupDisplay(collapsed, preferFrench)?.let { disp ->
                val rank = lookupRank(collapsed, preferFrench)
                scored[matchPrefixCasing(clean, disp)] = maxOf(
                    scored[matchPrefixCasing(clean, disp)] ?: 0.0,
                    920.0 - ln(rank + 2.0) * 8.0
                )
            }
        }

        // 3. QWERTY-proximity weighted fuzzy candidates
        collectFuzzyCandidates(
            rawPrefix = clean,
            lowerPrefix = lw,
            prevWord = null,
            preferFrench = preferFrench,
            scored = scored,
            maxDist = if (lw.length >= 5) 2.15f else 1.55f
        )

        // 4. Space-split check ("thankyou" -> "thank you", "alot" -> "a lot")
        if (lw.length >= 4) {
            findSpaceSplit(lw, preferFrench)?.let { split ->
                val cased = matchPrefixCasing(clean, split)
                scored[cased] = maxOf(scored[cased] ?: 0.0, 115.0)
            }
        }

        return scored.entries
            .sortedByDescending { it.value }
            .map { it.key }
            .filter { !it.equals(clean, ignoreCase = false) }
            .distinctBy { it.lowercase() }
            .take(limit.coerceIn(1, 8))
    }

    /**
     * Real-time keyboard prediction + autocorrect candidate (< 1.5ms).
     */
    @Synchronized
    fun predict(
        textBeforeCursor: String,
        autoCorrectEnabled: Boolean,
        preferFrench: Boolean = false
    ): WordPrediction {
        if (textBeforeCursor.isBlank()) {
            return WordPrediction(suggestions = topStarters(preferFrench), activePrefix = "")
        }

        val lastChar = textBeforeCursor.last()
        val endsBoundary = lastChar.isWhitespace() || lastChar in ".!?,;:()[]{}\""
        val allWords = tokenize(textBeforeCursor).map { it.lowercase() }

        if (endsBoundary) {
            val prev1 = allWords.lastOrNull()
            val prev2 = if (allWords.size >= 2) allWords[allWords.size - 2] else null
            return WordPrediction(
                suggestions = predictNextWords(prev2, prev1, preferFrench),
                activePrefix = ""
            )
        }

        val rawPrefix = extractActiveWord(textBeforeCursor)
        if (rawPrefix.isEmpty()) {
            return WordPrediction(suggestions = topStarters(preferFrench), activePrefix = "")
        }

        val lw = rawPrefix.lowercase()
        val prevWord = if (allWords.size >= 2) allWords[allWords.size - 2] else null
        val scored = LinkedHashMap<String, Double>()
        var autoCandidate: String? = null
        var bestFuzzyDist = 99f
        var bestFuzzyWord: String? = null

        val rejected = rejectedAutoCorrects.contains(lw)

        // 1. Direct typo / contraction fix ("dont" -> "don't", "im" -> "I'm", "teh" -> "the")
        val directFix = COMMON_CORRECTIONS[lw]
        if (directFix != null && directFix != rawPrefix) {
            val cased = matchPrefixCasing(rawPrefix, directFix)
            scored[cased] = 1500.0
            if (autoCorrectEnabled && !rejected) {
                autoCandidate = cased
            }
        }

        // 2. Repeated-letter collapse ("Spelll" -> "Spell")
        if (autoCandidate == null) {
            for (collapsed in collapseRepeatedLetters(lw)) {
                val disp = lookupDisplay(collapsed, preferFrench)
                if (disp != null) {
                    val cased = matchPrefixCasing(rawPrefix, disp)
                    val rank = lookupRank(collapsed, preferFrench)
                    scored[cased] = maxOf(scored[cased] ?: 0.0, 950.0 - ln(rank + 2.0) * 8.0)
                    if (autoCorrectEnabled && !rejected && autoCandidate == null) {
                        autoCandidate = cased
                    }
                }
            }
        }

        val alreadyValid = isValidWord(rawPrefix, preferFrench)

        // 3. Personal vocabulary prefix completions
        val contextNext = if (prevWord != null) userBigrams[prevWord] else null
        for ((word, freq) in userWords) {
            if (word.startsWith(lw) && word != lw) {
                val ctxBoost = (contextNext?.get(word) ?: 0) * 28.0
                val disp = matchPrefixCasing(rawPrefix, userDisplay[word] ?: word)
                scored[disp] = maxOf(scored[disp] ?: 0.0, 165.0 + min(freq, 25) * 8.0 + ctxBoost)
            }
        }

        // 4. O(log N) prefix completions from dictionary
        collectPrefixMatches(enAlpha, rawPrefix, lw, scored, baseBonus = if (preferFrench) 115.0 else 155.0)
        if (preferFrench && frAlpha.isNotEmpty()) {
            collectPrefixMatches(frAlpha, rawPrefix, lw, scored, baseBonus = 162.0)
        }

        // 5. QWERTY-proximity fuzzy correction when word is NOT valid (e.g., "icns", "sucj", "shokd")
        if (!alreadyValid && lw.length >= 3) {
            val fuzzyScored = LinkedHashMap<String, Pair<Double, Float>>()
            collectFuzzyWithDist(
                rawPrefix = rawPrefix,
                lowerPrefix = lw,
                prevWord = prevWord,
                preferFrench = preferFrench,
                out = fuzzyScored,
                maxDist = if (lw.length >= 5) 2.05f else 1.45f
            )
            val bestFuzzy = fuzzyScored.entries.maxByOrNull { it.value.first }
            if (bestFuzzy != null) {
                bestFuzzyWord = bestFuzzy.key
                bestFuzzyDist = bestFuzzy.value.second
            }
            for ((cand, pair) in fuzzyScored) {
                scored[cand] = maxOf(scored[cand] ?: 0.0, pair.first)
            }
            if (autoCorrectEnabled && !rejected && autoCandidate == null && bestFuzzyWord != null) {
                val threshold = if (lw.length >= 5) 1.35f else 1.05f
                if (bestFuzzyDist <= threshold) {
                    autoCandidate = bestFuzzyWord
                }
            }
        }

        // 6. Space-split check ("thankyou" -> "thank you")
        if (!alreadyValid && lw.length >= 5) {
            findSpaceSplit(lw, preferFrench)?.let { split ->
                val cased = matchPrefixCasing(rawPrefix, split)
                scored[cased] = maxOf(scored[cased] ?: 0.0, 125.0)
            }
        }

        val ranked = scored.entries
            .sortedByDescending { it.value }
            .map { it.key }
            .distinctBy { it.lowercase() }
            .take(3)

        // Ensure autoCandidate is always visible as one of the chips (slot 0)
        val finalSuggestions = if (autoCandidate != null) {
            (listOf(autoCandidate) + ranked.filterNot { it.equals(autoCandidate, ignoreCase = true) }).take(3)
        } else {
            ranked
        }

        return WordPrediction(
            suggestions = finalSuggestions,
            activePrefix = rawPrefix,
            autoCommitCandidate = autoCandidate
        )
    }

    /**
     * Glide / swipe typing matcher: given a sequence of letter keys passed through,
     * returns the top 3 matching words from the frequency dictionary + user vocabulary.
     */
    @Synchronized
    fun matchGlide(
        rawPath: List<Char>,
        preferFrench: Boolean = false,
        prevWord: String? = null
    ): List<String> {
        if (rawPath.size < 2) return emptyList()
        val path = ArrayList<Char>(rawPath.size)
        for (c in rawPath) {
            val lc = c.lowercaseChar()
            if (lc in 'a'..'z' && (path.isEmpty() || path.last() != lc)) {
                path.add(lc)
            }
        }
        if (path.size < 2) return emptyList()

        val start = path.first()
        val end = path.last()
        val pathMask = charMask(String(path.toCharArray()))
        val contextNext = if (prevWord != null) userBigrams[prevWord.lowercase()] else null
        val scored = LinkedHashMap<String, Double>()

        val buckets = if (preferFrench && frAlpha.isNotEmpty()) frByLen else enByLen
        val maxLen = (path.size + 2).coerceAtMost(20)
        val minLen = 2.coerceAtLeast(path.size / 3)

        for (len in minLen..maxLen) {
            val bucket = buckets[len]
            val scanLimit = min(bucket.size, 1800)
            for (i in 0 until scanLimit) {
                val entry = bucket[i]
                val w = entry.lower
                if (w.contains('\'')) continue
                val startDist = qwertyDist(start, w.first())
                if (startDist > 1.15f) continue
                val endDist = qwertyDist(end, w.last())
                if (endDist > 1.15f) continue

                val missCount = Integer.bitCount(entry.mask and pathMask.inv())
                if (missCount > 1) continue

                val alignPenalty = glideSubsequencePenalty(w, path)
                if (alignPenalty < 0f) continue

                val ctxBoost = (contextNext?.get(w) ?: 0) * 20.0
                val userBoost = min(userWords[w] ?: 0, 15) * 4.0
                val score = 200.0 - (startDist + endDist) * 28.0 - alignPenalty * 24.0 - ln(entry.rank + 2.0) * 6.0 + ctxBoost + userBoost
                scored[entry.display] = maxOf(scored[entry.display] ?: -999.0, score)
            }
        }

        return scored.entries
            .sortedByDescending { it.value }
            .map { it.key }
            .take(3)
    }

    private fun glideSubsequencePenalty(word: String, path: List<Char>): Float {
        var pi = 0
        var penalty = 0f
        var skipped = 0
        for (wi in word.indices) {
            val target = word[wi]
            if (wi > 0 && target == word[wi - 1]) continue // double letter like "ll" in "hello"
            var foundIdx = -1
            for (j in pi until path.size) {
                if (path[j] == target) {
                    foundIdx = j
                    break
                }
            }
            if (foundIdx >= 0) {
                penalty += (foundIdx - pi) * 0.12f
                pi = foundIdx + 1
            } else {
                // Allow 1 letter matched by an immediate QWERTY neighbor along path
                var nearIdx = -1
                for (j in pi until path.size) {
                    if (qwertyDist(path[j], target) <= 1.15f) {
                        nearIdx = j
                        break
                    }
                }
                if (nearIdx >= 0 && skipped == 0) {
                    skipped++
                    penalty += 0.85f
                    pi = nearIdx + 1
                } else {
                    return -1f
                }
            }
        }
        return penalty
    }

    private fun collectPrefixMatches(
        alpha: List<DictEntry>,
        rawPrefix: String,
        lowerPrefix: String,
        scored: MutableMap<String, Double>,
        baseBonus: Double
    ) {
        if (alpha.isEmpty()) return
        var lo = 0
        var hi = alpha.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (alpha[mid].lower < lowerPrefix) lo = mid + 1 else hi = mid
        }
        var checked = 0
        var i = lo
        while (i < alpha.size && checked < 60) {
            val entry = alpha[i]
            if (!entry.lower.startsWith(lowerPrefix)) break
            if (entry.lower != lowerPrefix) {
                val disp = matchPrefixCasing(rawPrefix, entry.display)
                val score = baseBonus - ln(entry.rank + 2.0) * 11.0 - (entry.lower.length - lowerPrefix.length) * 0.8
                scored[disp] = maxOf(scored[disp] ?: -999.0, score)
            }
            checked++
            i++
        }
    }

    private fun collectFuzzyCandidates(
        rawPrefix: String,
        lowerPrefix: String,
        prevWord: String?,
        preferFrench: Boolean,
        scored: MutableMap<String, Double>,
        maxDist: Float
    ) {
        val out = LinkedHashMap<String, Pair<Double, Float>>()
        collectFuzzyWithDist(rawPrefix, lowerPrefix, prevWord, preferFrench, out, maxDist)
        for ((k, v) in out) {
            scored[k] = maxOf(scored[k] ?: -999.0, v.first)
        }
    }

    private fun collectFuzzyWithDist(
        rawPrefix: String,
        lowerPrefix: String,
        prevWord: String?,
        preferFrench: Boolean,
        out: MutableMap<String, Pair<Double, Float>>,
        maxDist: Float
    ) {
        val typedLen = lowerPrefix.length
        val typedMask = charMask(lowerPrefix)
        val firstCh = lowerPrefix[0]
        val secondCh = if (typedLen > 1) lowerPrefix[1] else firstCh
        val contextNext = if (prevWord != null) userBigrams[prevWord] else null

        // Check user-learned words first
        for ((w, freq) in userWords) {
            if (w == lowerPrefix || abs(w.length - typedLen) > 2) continue
            val d = qwertyWeightedDistance(lowerPrefix, w, maxDist)
            if (d <= maxDist) {
                val disp = matchPrefixCasing(rawPrefix, userDisplay[w] ?: w)
                val ctxBoost = (contextNext?.get(w) ?: 0) * 24.0
                val score = 225.0 - d * 95.0 + min(freq, 20) * 3.5 + ctxBoost
                val prev = out[disp]
                if (prev == null || score > prev.first) out[disp] = score to d
            }
        }

        fun scanBuckets(buckets: Array<ArrayList<DictEntry>>, langBoost: Double) {
            val minL = (typedLen - 1).coerceAtLeast(2)
            val maxL = (typedLen + 2).coerceAtMost(24)
            for (len in minL..maxL) {
                val list = buckets[len]
                val cap = min(list.size, 2600)
                for (i in 0 until cap) {
                    val entry = list[i]
                    val w = entry.lower
                    if (w == lowerPrefix) continue
                    // Fast first-letter proximity prefilter (allows transposition or 1st-char typo)
                    val c0 = w[0]
                    if (c0 != firstCh && c0 != secondCh && qwertyDist(firstCh, c0) > 1.25f) {
                        if (w.length < 2 || w[1] != firstCh) continue
                    }
                    // 2-CPU-instruction character-set bitmask prefilter
                    if (Integer.bitCount(typedMask xor entry.mask) > 4) continue

                    val d = qwertyWeightedDistance(lowerPrefix, w, maxDist)
                    if (d <= maxDist) {
                        val disp = matchPrefixCasing(rawPrefix, entry.display)
                        val ctxBoost = (contextNext?.get(w) ?: 0) * 24.0
                        val score = 220.0 + langBoost - d * 95.0 - ln(entry.rank + 2.0) * 6.5 + ctxBoost
                        val prev = out[disp]
                        if (prev == null || score > prev.first) out[disp] = score to d
                    }
                }
            }
        }

        scanBuckets(enByLen, if (preferFrench) -6.0 else 0.0)
        if (preferFrench && frAlpha.isNotEmpty()) {
            scanBuckets(frByLen, 6.0)
        }
    }

    private fun findSpaceSplit(lw: String, preferFrench: Boolean): String? {
        var best: String? = null
        var bestScore = Double.NEGATIVE_INFINITY
        for (i in 1 until lw.length) {
            val left = lw.substring(0, i)
            val right = lw.substring(i)
            val lr = lookupRank(left, preferFrench)
            val rr = lookupRank(right, preferFrench)
            if (lr < 1800 && rr < 1800) {
                val score = -ln(lr + 2.0) - ln(rr + 2.0)
                if (score > bestScore) {
                    bestScore = score
                    val ld = lookupDisplay(left, preferFrench) ?: left
                    val rd = lookupDisplay(right, preferFrench) ?: right
                    best = "$ld $rd"
                }
            }
        }
        return best
    }

    private fun predictNextWords(prev2: String?, prev1: String?, preferFrench: Boolean): List<String> {
        val scores = LinkedHashMap<String, Double>()
        if (prev2 != null && prev1 != null) {
            userTrigrams["$prev2 $prev1"]?.forEach { (next, count) ->
                val disp = userDisplay[next] ?: lookupDisplay(next, preferFrench) ?: next
                scores[disp] = (scores[disp] ?: 0.0) + 240.0 + count * 40.0
            }
        }
        if (prev1 != null) {
            userBigrams[prev1]?.forEach { (next, count) ->
                val disp = userDisplay[next] ?: lookupDisplay(next, preferFrench) ?: next
                scores[disp] = (scores[disp] ?: 0.0) + 120.0 + count * 22.0
            }
            STARTER_BIGRAMS[prev1]?.forEachIndexed { idx, next ->
                scores[next] = maxOf(scores[next] ?: 0.0, 65.0 - idx * 10.0)
            }
        }
        if (scores.size < 3) {
            topStarters(preferFrench).forEachIndexed { idx, word ->
                if (!scores.containsKey(word)) scores[word] = 20.0 - idx * 3.0
            }
        }
        return scores.entries.sortedByDescending { it.value }.map { it.key }.distinct().take(3)
    }

    private fun topStarters(preferFrench: Boolean): List<String> {
        val personal = userWords.entries
            .sortedByDescending { it.value }
            .map { userDisplay[it.key] ?: it.key }
            .filter { it.length >= 2 }
            .take(3)
        val defaults = if (preferFrench) listOf("Bonjour", "Merci", "Ça") else listOf("I'm", "Thanks", "Sounds")
        return (personal + defaults).distinct().take(3)
    }

    private fun lookupDisplay(lower: String, preferFrench: Boolean): String? {
        userDisplay[lower]?.let { return it }
        if (preferFrench) frDisplay[lower]?.let { return it }
        enDisplay[lower]?.let { return it }
        return frDisplay[lower]
    }

    private fun lookupRank(lower: String, preferFrench: Boolean): Int {
        if (preferFrench) frRank[lower]?.let { return it }
        enRank[lower]?.let { return it }
        return frRank[lower] ?: 999_999
    }

    companion object {
        private val TOKEN_RE = Regex("[\\p{L}][\\p{L}'’\\-]*")
        private val SENSITIVE_RE = Regex("(\\b\\d{4,}\\b|@|https?://|sk-|ghp_|Bearer\\s)", RegexOption.IGNORE_CASE)

        // Normalized QWERTY physical key coordinates (column, row)
        private val KEY_POS: Map<Char, Pair<Float, Float>> = mapOf(
            'q' to (0.0f to 0f), 'w' to (1.0f to 0f), 'e' to (2.0f to 0f), 'r' to (3.0f to 0f), 't' to (4.0f to 0f),
            'y' to (5.0f to 0f), 'u' to (6.0f to 0f), 'i' to (7.0f to 0f), 'o' to (8.0f to 0f), 'p' to (9.0f to 0f),
            'a' to (0.5f to 1f), 's' to (1.5f to 1f), 'd' to (2.5f to 1f), 'f' to (3.5f to 1f), 'g' to (4.5f to 1f),
            'h' to (5.5f to 1f), 'j' to (6.5f to 1f), 'k' to (7.5f to 1f), 'l' to (8.5f to 1f),
            'z' to (1.5f to 2f), 'x' to (2.5f to 2f), 'c' to (3.5f to 2f), 'v' to (4.5f to 2f), 'b' to (5.5f to 2f),
            'n' to (6.5f to 2f), 'm' to (7.5f to 2f)
        )

        val COMMON_CORRECTIONS: Map<String, String> = mapOf(
            "teh" to "the", "hte" to "the", "adn" to "and", "nad" to "and",
            "taht" to "that", "thsi" to "this", "tihs" to "this", "wiht" to "with",
            "waht" to "what", "woudl" to "would", "coudl" to "could", "shoudl" to "should",
            "shokd" to "should", "becuase" to "because", "beacuse" to "because",
            "recieve" to "receive", "seperate" to "separate", "definately" to "definitely",
            "tommorow" to "tomorrow", "tomorow" to "tomorrow", "freind" to "friend",
            "realy" to "really", "wierd" to "weird", "thier" to "their", "untill" to "until",
            "jsut" to "just", "abotu" to "about", "keybaord" to "keyboard",
            "im" to "I'm", "ive" to "I've", "id" to "I'd", "ill" to "I'll",
            "dont" to "don't", "cant" to "can't", "wont" to "won't",
            "didnt" to "didn't", "doesnt" to "doesn't", "isnt" to "isn't",
            "arent" to "aren't", "wasnt" to "wasn't", "werent" to "weren't",
            "havent" to "haven't", "hasnt" to "hasn't", "couldnt" to "couldn't",
            "wouldnt" to "wouldn't", "shouldnt" to "shouldn't",
            "youre" to "you're", "youve" to "you've", "youll" to "you'll",
            "theyre" to "they're", "thats" to "that's", "whats" to "what's",
            "heres" to "here's", "theres" to "there's", "lets" to "let's",
            "hes" to "he's", "shes" to "she's", "weve" to "we've",
            "i" to "I", "alot" to "a lot",
            "ca" to "ça", "etre" to "être", "tres" to "très", "bientot" to "bientôt"
        )

        val STARTER_BIGRAMS: Map<String, List<String>> = mapOf(
            "i" to listOf("am", "will", "think"),
            "i'm" to listOf("on", "at", "good"),
            "how" to listOf("are", "is", "about"),
            "are" to listOf("you", "we", "they"),
            "see" to listOf("you", "if", "what"),
            "thank" to listOf("you", "god", "goodness"),
            "thanks" to listOf("so", "for", "a"),
            "sounds" to listOf("good", "great", "like"),
            "on" to listOf("my", "the", "it"),
            "my" to listOf("way", "phone", "side"),
            "let" to listOf("me", "us", "you"),
            "let's" to listOf("do", "meet", "go"),
            "can" to listOf("you", "we", "I"),
            "could" to listOf("you", "we", "be"),
            "would" to listOf("you", "love", "like"),
            "should" to listOf("also", "be", "have"),
            "also" to listOf("be", "have", "the"),
            "do" to listOf("you", "not", "it"),
            "don't" to listOf("worry", "know", "forget"),
            "good" to listOf("morning", "night", "idea"),
            "have" to listOf("a", "to", "you"),
            "want" to listOf("to", "some", "me"),
            "going" to listOf("to", "home", "out"),
            "need" to listOf("to", "some", "help"),
            "no" to listOf("problem", "worries", "way"),
            "for" to listOf("sure", "the", "you"),
            "be" to listOf("there", "right", "Olvie"),
            "spell" to listOf("checker", "check", "it"),
            "je" to listOf("suis", "vais", "peux"),
            "merci" to listOf("beaucoup", "pour", "bien"),
            "ça" to listOf("va", "marche", "dépend")
        )

        private val FALLBACK_WORDS = listOf(
            "the", "be", "to", "of", "and", "a", "in", "that", "have", "I",
            "should", "also", "icons", "suck", "sucks", "spell", "checker", "keyboard",
            "Olvie", "Wannlabs", "Superstore", "Calgary", "thanks", "hello", "good"
        )

        fun tokenize(text: String): List<String> =
            TOKEN_RE.findAll(text).map { it.value.replace('’', '\'') }.toList()

        fun extractActiveWord(textBeforeCursor: String): String {
            var i = textBeforeCursor.length - 1
            while (i >= 0) {
                val c = textBeforeCursor[i]
                if (c.isLetter() || c == '\'' || c == '’' || c == '-') i-- else break
            }
            return textBeforeCursor.substring(i + 1).replace('’', '\'')
        }

        fun looksSensitive(text: String): Boolean = SENSITIVE_RE.containsMatchIn(text)

        fun matchPrefixCasing(typed: String, suggestion: String): String {
            if (typed.isEmpty() || suggestion.isEmpty()) return suggestion
            if (typed.length >= 2 && typed.all { !it.isLetter() || it.isUpperCase() }) {
                return suggestion.uppercase()
            }
            if (typed.first().isUpperCase() && suggestion.first().isLowerCase()) {
                return suggestion.replaceFirstChar { it.uppercase() }
            }
            return suggestion
        }

        fun qwertyDist(a: Char, b: Char): Float {
            if (a == b) return 0f
            val pa = KEY_POS[a] ?: return 2.5f
            val pb = KEY_POS[b] ?: return 2.5f
            return hypot(pa.first - pb.first, pa.second - pb.second)
        }

        /**
         * QWERTY-proximity weighted Damerau-Levenshtein distance.
         * Adjacent key mistypes (e.g. j<->k in "sucj"->"suck", k<->l in "shokd"->"should")
         * cost only 0.38 instead of 1.0, dramatically outperforming raw Levenshtein.
         */
        fun qwertyWeightedDistance(typed: String, candidate: String, maxCost: Float): Float {
            val m = typed.length
            val n = candidate.length
            if (abs(m - n) > 2) return maxCost + 1f

            val dp = Array(m + 1) { FloatArray(n + 1) }
            for (i in 0..m) dp[i][0] = i * 0.80f
            for (j in 0..n) dp[0][j] = j * 0.72f

            for (i in 1..m) {
                var rowMin = maxCost + 1f
                val tc = typed[i - 1]
                for (j in 1..n) {
                    val cc = candidate[j - 1]
                    val subCost = when {
                        tc == cc -> 0f
                        else -> {
                            val kd = qwertyDist(tc, cc)
                            when {
                                kd <= 1.15f -> 0.38f // immediate neighbor (j<->k, k<->l, e<->r, s<->d)
                                kd <= 1.60f -> 0.72f // diagonal neighbor
                                else -> 1.15f
                            }
                        }
                    }
                    // Deleting an extra typed char (double tap typo) is cheaper if repeated
                    val delCost = if (i > 1 && tc == typed[i - 2]) 0.35f else 0.80f
                    // Inserting a skipped char (missing vowel/letter like "icns"->"icons", "shokd"->"should")
                    val insCost = if (cc in "aeiouy") 0.68f else 0.75f

                    var best = min(
                        min(dp[i - 1][j] + delCost, dp[i][j - 1] + insCost),
                        dp[i - 1][j - 1] + subCost
                    )
                    // Adjacent transposition ("teh" -> "the", "form" -> "from")
                    if (i > 1 && j > 1 && tc == candidate[j - 2] && typed[i - 2] == cc) {
                        best = min(best, dp[i - 2][j - 2] + 0.55f)
                    }
                    dp[i][j] = best
                    if (best < rowMin) rowMin = best
                }
                if (rowMin > maxCost) return maxCost + 1f
            }
            return dp[m][n]
        }

        private fun collapseRepeatedLetters(lower: String): List<String> {
            var hasTriple = false
            for (i in 0 until lower.length - 2) {
                if (lower[i] == lower[i + 1] && lower[i] == lower[i + 2]) {
                    hasTriple = true
                    break
                }
            }
            if (!hasTriple) return emptyList()
            val toDouble = StringBuilder()
            val toSingle = StringBuilder()
            var i = 0
            while (i < lower.length) {
                var j = i + 1
                while (j < lower.length && lower[j] == lower[i]) j++
                val run = j - i
                if (run >= 3) {
                    toDouble.append(lower[i]).append(lower[i])
                    toSingle.append(lower[i])
                } else {
                    for (k in 0 until run) {
                        toDouble.append(lower[i])
                        toSingle.append(lower[i])
                    }
                }
                i = j
            }
            return listOf(toDouble.toString(), toSingle.toString()).distinct()
        }

        private fun charMask(word: String): Int {
            var mask = 0
            for (c in word) {
                val idx = c - 'a'
                if (idx in 0..25) mask = mask or (1 shl idx)
            }
            return mask
        }
    }
}
