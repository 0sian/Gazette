package dev.osianj.gazette.opml

import dev.osianj.gazette.TestResources
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class OpmlTest {

    @Test fun parsesNestedFoldersAndCategories() {
        val feeds = OpmlParser.parse(TestResources.stream("opml/nested.opml"))
        assertEquals(6, feeds.size) // duplicate Ars dropped
        assertEquals(
            listOf("Tech", "Tech", "Mobile", "Finance", null, "Space"),
            feeds.map { it.category },
        )
        assertEquals("Ars Technica", feeds[0].title)
        assertEquals("https://arstechnica.com", feeds[0].siteUrl)
        assertEquals("FT & Markets", feeds[3].title)
        assertEquals("https://www.ft.com/markets?format=rss", feeds[3].url)
    }

    @Test(expected = OpmlException::class)
    fun rejectsNonOpml() {
        OpmlParser.parse("<rss><channel/></rss>".byteInputStream())
    }

    @Test(expected = OpmlException::class)
    fun rejectsBrokenXml() {
        OpmlParser.parse("<opml><body><outline".byteInputStream())
    }

    @Test fun writerRoundTrips() {
        val sections = listOf(
            OpmlWriter.Section(
                "Tech & Science",
                listOf(
                    OpmlFeed("https://a.example.com/rss?x=1&y=2", "A \"quoted\" <feed>", "https://a.example.com", "Tech & Science"),
                    OpmlFeed("https://b.example.com/atom", null, null, "Tech & Science"),
                ),
            ),
            OpmlWriter.Section("Finance", listOf(OpmlFeed("https://c.example.com/feed", "C", null, "Finance"))),
        )
        val parsed = OpmlParser.parse(OpmlWriter.write(sections).byteInputStream())
        assertEquals(sections.flatMap { it.feeds }.map { it.copy(title = it.title ?: it.url) }, parsed)
    }
}
