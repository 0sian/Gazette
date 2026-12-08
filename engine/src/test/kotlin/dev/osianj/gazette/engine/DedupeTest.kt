package dev.osianj.gazette.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DedupeTest {

    private val deduper = Deduper(LayoutConfig())
    private val now = 1_796_800_000_000L

    private fun a(id: Long, feed: Long, title: String, url: String = "u.example/$id", hoursAgo: Double = 1.0) =
        EngineArticle(id, feed, title, "", url, now - (hoursAgo * LayoutConfig.HOUR).toLong())

    private fun same(t1: String, t2: String, hoursApart: Double = 1.0): Boolean =
        deduper.cluster(listOf(a(1, 1, t1), a(2, 2, t2, hoursAgo = 1.0 + hoursApart))) { it.feedId.toInt() }.size == 1

    @Test fun rewordedHeadlinesMerge() {
        assertTrue(same("Apple unveils iPhone 20 with satellite texting", "Apple unveils new iPhone 20 with satellite texting feature"))
        assertTrue(same("UK inflation falls to 2.1% in November", "UK inflation falls to 2.1% in November, ONS says"))
        assertTrue(same("Magnitude 7.1 earthquake strikes off the coast of Japan", "Earthquake of magnitude 7.1 strikes off Japan's coast"))
    }

    @Test fun differentStoriesStayApart() {
        assertFalse(same("Apple unveils iPhone 20", "Google opens new office in London"))
        assertFalse(same("Apple shares rise after earnings", "Microsoft shares rise after earnings beat"))
        assertFalse(same("Bank of England holds rates", "Bank of England governor to step down next year"))
        // Too few significant words in common to be sure.
        assertFalse(same("Rates held", "Rates cut"))
    }

    @Test fun sameHeadlineDaysApartIsNotTheSameStory() {
        assertFalse(same("Weekly podcast: the week in tech", "Weekly podcast: the week in tech", hoursApart = 7 * 24.0))
    }

    @Test fun identicalCanonicalUrlMergesRegardlessOfTitle() {
        val clusters = deduper.cluster(
            listOf(a(1, 1, "Title one", url = "x.example/s"), a(2, 2, "Totally different words", url = "x.example/s")),
        ) { it.feedId.toInt() }
        assertEquals(1, clusters.size)
    }

    @Test fun bestPriorityCopyLeadsThenNewest() {
        val older = a(1, 5, "Shared headline about markets today", url = "x.example/1", hoursAgo = 3.0)
        val newer = a(2, 5, "Shared headline about markets today", url = "x.example/2", hoursAgo = 1.0)
        val other = a(3, 9, "Shared headline about markets today", url = "x.example/3", hoursAgo = 0.5)
        val cluster = deduper.cluster(listOf(other, older, newer)) { it.feedId.toInt() }.single()
        assertEquals(2L, cluster.lead.id)
        assertEquals(listOf(9L), cluster.otherFeeds)
    }

    @Test fun transitiveMatchesFormOneCluster() {
        val clusters = deduper.cluster(
            listOf(
                a(1, 1, "Storm Darragh brings 90mph winds to western Britain"),
                a(2, 2, "Storm Darragh brings 90mph winds to Britain", hoursAgo = 2.0),
                a(3, 3, "Storm Darragh 90mph winds hit Britain", hoursAgo = 3.0),
            ),
        ) { it.feedId.toInt() }
        assertEquals(1, clusters.size)
        assertEquals(setOf(1L, 2L, 3L), clusters.single().feedIds)
    }

    @Test fun tokensIgnoreCaseAccentsPunctuationAndPlurals() {
        assertEquals(TitleTokens.of("Café owners' strikes spread"), TitleTokens.of("CAFE OWNER STRIKE SPREADS!"))
        assertEquals(setOf("bank", "england", "rate"), TitleTokens.of("The Bank of England's rates"))
    }
}
