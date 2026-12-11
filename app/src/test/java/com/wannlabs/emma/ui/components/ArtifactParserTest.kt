package com.wannlabs.emma.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtifactParserTest {

    @Test
    fun parse_extractsRunnableHtmlCodeBlock() {
        val md = """
            Here is your calculator app:
            ```html
            <!DOCTYPE html>
            <html><body><h1>Calc</h1></body></html>
            ```
        """.trimIndent()

        val blocks = ArtifactParser.parse(md)
        val codeBlocks = blocks.filterIsInstance<MessageBlock.Code>()
        assertEquals(1, codeBlocks.size)
        assertEquals("html", codeBlocks[0].language)
        assertTrue(codeBlocks[0].runnable)
        assertTrue(codeBlocks[0].code.contains("<h1>Calc</h1>"))

        val firstRunnable = ArtifactParser.extractFirstRunnableCode(md)
        assertNotNull(firstRunnable)
    }

    @Test
    fun parse_marksPythonAsNonRunnableAndJsAsRunnable() {
        val md = """
            ```python
            print("hi")
            ```
            ```javascript
            console.log(2 + 2);
            ```
        """.trimIndent()

        val codeBlocks = ArtifactParser.parse(md).filterIsInstance<MessageBlock.Code>()
        assertEquals(2, codeBlocks.size)
        assertFalse(codeBlocks[0].runnable)
        assertTrue(codeBlocks[1].runnable)
    }

    @Test
    fun parse_extractsWannlabsAppCardsForDocsSlidesSheetsImageAndDrive() {
        val md = """
            I created your files:
            - [Open Proposal](https://docs.wannlabs.com/?file=1234)
            - [Open Deck](https://ppt.wannlabs.com/?file=5678)
            - [Open Budget](https://sheets.wannlabs.com/?file=9012)
            - [Edit Picture](https://imagewin.wannlabs.com/?file=3456)
            - [Drive Folder](https://drive.wannlabs.com/)
        """.trimIndent()

        val cards = ArtifactParser.extractAppCards(md)
        assertEquals(5, cards.size)
        assertEquals("docs", cards[0].app.key)
        assertEquals("ppt", cards[1].app.key)
        assertEquals("sheets", cards[2].app.key)
        assertEquals("imagewin", cards[3].app.key)
        assertEquals("drive", cards[4].app.key)
    }

    @Test
    fun parse_extractsMarkdownImages() {
        val md = "Here is your picture:\n![Calgary Skyline](https://build.wannlabs.com/api/me/attachments/raw?ref=abc.png)"
        val images = ArtifactParser.parse(md).filterIsInstance<MessageBlock.Image>()
        assertEquals(1, images.size)
        assertEquals("Calgary Skyline", images[0].alt)
        assertTrue(images[0].url.contains("abc.png"))
    }

    @Test
    fun buildRunnableHtml_wrapsJsAndSvgWithConsoleBridge() {
        val jsHtml = ArtifactParser.buildRunnableHtml("javascript", "console.log('hello');")
        assertTrue(jsHtml.contains("EmmaConsole"))
        assertTrue(jsHtml.contains("console.log('hello');"))

        val svgHtml = ArtifactParser.buildRunnableHtml("svg", "<svg><circle r='10'/></svg>")
        assertTrue(svgHtml.contains("<svg><circle r='10'/></svg>"))
        assertTrue(svgHtml.contains("EmmaConsole"))
    }

    @Test
    fun catalog_coversAllMajorWannlabsApps() {
        val keys = WannlabsAppsCatalog.ALL_APPS.map { it.key }.toSet()
        listOf("docs", "ppt", "sheets", "imagewin", "light", "vector", "pdf", "drive", "build", "fig", "design", "film", "effects", "sound", "cad", "forms", "mail", "calendar")
            .forEach { expected ->
                assertTrue("Missing Wannlabs app key: $expected", expected in keys)
            }
    }
}
