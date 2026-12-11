package com.wannlabs.emma.search

import com.wannlabs.emma.core.EmmaSearchMode
import com.wannlabs.emma.core.RecentSearchItem
import com.wannlabs.emma.core.WebSearchEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EmmaSearchEngineTest {

    @Test
    fun evaluatesSafeArithmeticExpressions() {
        assertEquals(14.0, EmmaSearchEngine.evaluateSimpleMath("2 + 3 * 4")!!, 1e-6)
        assertEquals(20.0, EmmaSearchEngine.evaluateSimpleMath("(2 + 3) * 4")!!, 1e-6)
        assertEquals(2.5, EmmaSearchEngine.evaluateSimpleMath("5 / 2")!!, 1e-6)
        assertNull(EmmaSearchEngine.evaluateSimpleMath("10 / 0"))
        assertNull(EmmaSearchEngine.evaluateSimpleMath("alert(1)"))
    }

    @Test
    fun classifiesMathUrlsPhonesAndGeneralQueries() {
        val math = EmmaSearchEngine.classifyQuery("45 * 12")
        assertTrue(math is QuickQueryIntent.MathResult)
        assertEquals("540", (math as QuickQueryIntent.MathResult).formattedResult)

        val url = EmmaSearchEngine.classifyQuery("wannlabs.com")
        assertTrue(url is QuickQueryIntent.DirectUrl)
        assertEquals("https://wannlabs.com", (url as QuickQueryIntent.DirectUrl).url)

        val phone = EmmaSearchEngine.classifyQuery("+1 403 555 1234")
        assertTrue(phone is QuickQueryIntent.PhoneNumber)

        val general = EmmaSearchEngine.classifyQuery("best coffee shops in Calgary")
        assertEquals(QuickQueryIntent.GeneralQuery, general)
    }

    @Test
    fun buildsSearchUrlsAcrossEnginesAndDirectDomains() {
        assertEquals(
            "https://duckduckgo.com/?q=kotlin+compose",
            EmmaSearchEngine.buildWebSearchUrl("kotlin compose", WebSearchEngine.DUCKDUCKGO)
        )
        assertEquals(
            "https://search.brave.com/search?q=weather+calgary",
            EmmaSearchEngine.buildWebSearchUrl("weather calgary", WebSearchEngine.BRAVE)
        )
        assertEquals(
            "https://docs.wannlabs.com",
            EmmaSearchEngine.buildWebSearchUrl("docs.wannlabs.com", WebSearchEngine.DUCKDUCKGO)
        )
    }

    @Test
    fun filtersWannlabsAppsAndDeduplicatesRecentSearches() {
        val matches = EmmaSearchEngine.filterWannlabsApps("sheets")
        assertTrue(matches.any { it.key == "sheets" })

        val existing = listOf(
            RecentSearchItem("calgary weather", EmmaSearchMode.EMMA_AI, 100L),
            RecentSearchItem("kotlin", EmmaSearchMode.PRIVATE_WEB, 50L)
        )
        val updated = EmmaSearchEngine.recordRecentSearch(existing, "Calgary Weather", EmmaSearchMode.PRIVATE_WEB, 200L)
        assertEquals(2, updated.size)
        assertEquals("Calgary Weather", updated.first().query)
        assertEquals(EmmaSearchMode.PRIVATE_WEB, updated.first().mode)
    }
}
