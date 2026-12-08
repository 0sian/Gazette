package dev.osianj.gazette.fetch

import dev.osianj.gazette.TestResources
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
class FeedParserTest {

    private val parser = FeedParser()

    @Test fun rss2() = runTest {
        val feed = parser.parse(TestResources.text("feeds/rss2.xml"), "https://www.example.com/feed")
        assertEquals("The Example & Co. Tech Desk", feed.title)
        assertEquals("https://www.example.com/", feed.siteUrl)
        assertEquals(3, feed.articles.size)

        val chip = feed.articles[0]
        assertEquals("example-1001", chip.guid)
        assertEquals("Chipmaker unveils faster laptop processor", chip.title)
        assertEquals("The new part is 30% faster than last year's model and uses less power.", chip.summary)
        assertEquals("https://cdn.example.com/chip.jpg", chip.imageUrl)
        assertEquals(Instant.parse("2026-12-08T06:30:00Z"), chip.publishedAt)
        assertEquals("Jane Doe", chip.author)

        val inquiry = feed.articles[1]
        assertEquals("https://www.example.com/2026/12/08/inquiry", inquiry.url)
        assertEquals("John Smith", inquiry.author)
        // The description is too short to stand as a summary, so content:encoded is used.
        assertTrue(inquiry.summary, inquiry.summary.startsWith("The competition watchdog said"))
        // Tracking pixel skipped, relative figure image resolved.
        assertEquals("https://www.example.com/images/inquiry.png", inquiry.imageUrl)
        assertEquals(Instant.parse("2026-12-08T06:15:00Z"), inquiry.publishedAt)

        val undated = feed.articles[2]
        assertEquals("https://www.example.com/undated", undated.guid)
        assertNull(undated.publishedAt)
        assertNull(undated.imageUrl)
    }

    @Test fun atom() = runTest {
        val feed = parser.parse(TestResources.text("feeds/atom.xml"), "https://finance.example.org/atom.xml")
        assertEquals("Atom Finance Weekly", feed.title)
        assertEquals(2, feed.articles.size)
        val rates = feed.articles[0]
        assertEquals("Rates held for third month", rates.title)
        assertEquals("https://finance.example.org/rates-held", rates.url)
        assertEquals("The central bank kept rates on hold, citing sticky services inflation.", rates.summary)
        assertEquals("A. Economist", rates.author)
        assertEquals(Instant.parse("2026-12-08T06:00:00Z"), rates.publishedAt)
        val rally = feed.articles[1]
        assertEquals("Markets rally on jobs data", rally.title)
        assertTrue(rally.summary, rally.summary.startsWith("Shares rose across Europe"))
    }

    @Test(expected = FeedParseException::class)
    fun htmlRejected() = runTest {
        parser.parse(TestResources.text("feeds/page.html"), "https://example.com/")
    }

    @Test(expected = FeedParseException::class)
    fun garbageRejected() = runTest {
        parser.parse("this is not xml at all", "https://example.com/")
    }

    @Test fun discoversAdvertisedFeed() {
        val links = FeedParser.discoverFeedLinks(TestResources.text("feeds/page.html"), "https://blog.example.com/post/1")
        assertEquals(listOf("https://blog.example.com/feed.xml"), links)
    }

    @Test fun htmlDetection() {
        assertTrue(FeedParser.looksLikeHtml("\n<!DOCTYPE html><html></html>"))
        assertFalse(FeedParser.looksLikeHtml("<?xml version=\"1.0\"?><rss></rss>"))
        assertFalse(FeedParser.looksLikeHtml("<?xml version=\"1.0\"?><feed xmlns=\"http://www.w3.org/2005/Atom\"></feed>"))
    }

    @Test fun authorCleaning() {
        assertEquals("Jane", FeedParser.cleanAuthor("jane@example.com (Jane)"))
        assertNull(FeedParser.cleanAuthor("jane@example.com"))
        assertEquals("Jane Doe", FeedParser.cleanAuthor(" Jane Doe "))
    }

    @Test fun subjectLink() {
        val base = "https://deals.example/feed"
        val item = "https://deals.example/notifications/123/"
        val game = """<div><a href="https://deals.example/game/postal-2/info/">POSTAL 2</a> Historical low: £0.52</div>"""
        assertEquals("https://deals.example/game/postal-2/info/", FeedParser.subjectLink(game, "POSTAL 2", base, item))
        assertEquals("https://deals.example/game/postal-2/info/", FeedParser.subjectLink(game, "POSTAL 2 and 3 more", base, item))
        // Relative links resolve against the feed.
        assertEquals("https://deals.example/game/x/", FeedParser.subjectLink("""<a href="/game/x/">Harbour Hero</a>""", "Harbour Hero", base, item))
        // A link back to the item itself, or a first link about something else, isn't a subject.
        assertNull(FeedParser.subjectLink("""<a href="$item">POSTAL 2</a>""", "POSTAL 2", base, item))
        assertNull(FeedParser.subjectLink("""<p>Via <a href="https://other.example/">Other Site</a></p>""", "Harbour bridge reopens", base, item))
        assertNull(FeedParser.subjectLink(null, "POSTAL 2", base, item))
    }
}
