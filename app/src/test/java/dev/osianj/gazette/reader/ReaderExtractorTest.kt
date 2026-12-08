package dev.osianj.gazette.reader

import dev.osianj.gazette.TestResources
import dev.osianj.gazette.fetch.FeedFetcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderExtractorTest {
    private val extractor = ReaderExtractor(FeedFetcher.defaultClient())

    @Test fun keepsEverySiblingTextBlockAndDropsFurniture() {
        val story = checkNotNull(extractor.extractFrom("https://towncrier.example/news/bridge", TestResources.text("reader/sibling-blocks.html")))
        val blocks = ReaderContent.blocks(story.html, "Harbour bridge reopens after two years of repairs", story.byline)
        val text = blocks.map { it.plainText() }

        assertEquals("Jane Doe and Raj Patel", story.byline)
        assertTrue(text.first().startsWith("The harbour bridge reopened to traffic on Monday morning"))
        assertTrue(text.last().startsWith("The council will keep monitoring the structure"))
        assertEquals(6, blocks.count { it is ReaderBlock.Paragraph })
        assertTrue(blocks.any { it is ReaderBlock.Heading && it.text == "Traffic returns" })
        assertTrue(blocks.any { it is ReaderBlock.Quote })

        val all = text.joinToString("\n")
        listOf("Local news", "Skip to content", "Home", "Updated 13 minutes", "Advertisement", "Related topics",
            "Ferry timetable", "Something popular", "Copyright", "Image source").forEach {
            assertFalse("'$it' should be gone", it in all)
        }
        // Links inside the story survive, made absolute.
        assertTrue("https://towncrier.example/cycling/bridge-lane" in story.html)
    }

    @Test fun teaserPagesAreNotWorthReading() {
        assertNull(extractor.extractFrom("https://markets.example/rates", TestResources.text("reader/paywall.html")))
    }
}
