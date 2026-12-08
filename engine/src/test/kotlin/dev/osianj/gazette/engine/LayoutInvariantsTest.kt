package dev.osianj.gazette.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Randomised editions (seeded, so failures reproduce) checked against the engine's guarantees. */
class LayoutInvariantsTest {

    @Test fun invariantsHoldForRandomEditions() {
        repeat(300) { seed -> check(seed) }
    }

    private fun check(seed: Int) {
        val rnd = Random(seed)
        val config = LayoutConfig(pageUnits = rnd.nextInt(14, 32), decay = rnd.nextDouble(0.5, 0.95))
        val f = Fixture()
        var feedId = 1L
        val sections = (1..rnd.nextInt(1, 5)).map { s ->
            val ids = (1..rnd.nextInt(1, 9)).map { feedId++ }
            ids.forEach { id ->
                repeat(rnd.nextInt(0, 14)) {
                    val shared = rnd.nextInt(10) == 0 // some stories syndicated across feeds
                    f.article(
                        feed = id,
                        hoursAgo = rnd.nextDouble(0.1, 40.0),
                        title = if (shared) "Shared wire story number ${rnd.nextInt(3)} about the economy" else null,
                        url = if (shared) "wire.example/${rnd.nextInt(3)}" else null,
                        image = if (rnd.nextBoolean()) ImageInfo("https://i/$id", width = rnd.nextInt(100, 2000), height = rnd.nextInt(100, 1500)) else null,
                        summary = if (rnd.nextBoolean()) Fixture.LONG_SUMMARY else "",
                    )
                }
            }
            Fixture.section(
                "S$s", *ids.toLongArray(), pageId = s.toLong(),
                breaking = rnd.nextBoolean(),
                caps = ids.filter { rnd.nextInt(4) == 0 }.associateWith { rnd.nextInt(1, 6) },
            )
        }
        val input = f.input(*sections.toTypedArray())
        val engine = LayoutEngine(config)
        val layout = engine.layout(input)
        val msg = "seed $seed"

        val byId = input.articles.associateBy { it.id }
        val fresh = input.articles.filter { it.publishedAt >= input.windowStart }
        if (fresh.isEmpty()) {
            assertTrue(msg, layout.isEmpty)
            return
        }
        assertEquals(msg, PageKind.END, layout.pages.last().kind)
        assertEquals(msg, PageKind.FRONT, layout.pages.first().kind)
        assertEquals(msg, 1, layout.pages.count { it.kind == PageKind.FRONT })

        // Capacity: never overfull, and unitsUsed is honest.
        layout.storyPages.forEach { page ->
            val used = page.slots.sumOf { engine.cost(it.template) }
            assertEquals(msg, used, page.unitsUsed)
            assertTrue("$msg overfull", used <= page.capacity)
        }

        // Every story at most once; only fresh stories; slot's feed is the article's feed.
        val ids = layout.slots.map { it.articleId }
        assertEquals(msg, ids.size, ids.toSet().size)
        layout.slots.forEach { slot ->
            val article = byId.getValue(slot.articleId)
            assertTrue(msg, article.publishedAt >= input.windowStart)
            assertEquals(msg, article.feedId, slot.feedId)
        }

        // Caps respected.
        val caps = sections.flatMap { it.feeds }.associate { it.feedId to (it.cap ?: config.defaultFeedCap) }
        layout.countByFeed().forEach { (feed, count) -> assertTrue("$msg cap feed $feed", count <= caps.getValue(feed)) }

        // Each section: one lead on its first page; continuation pages follow it; at most one breaking.
        val pagesBySection = layout.storyPages.groupBy { it.pageId }
        pagesBySection.forEach { (_, pages) ->
            assertTrue(msg, pages.first().kind != PageKind.CONTINUATION)
            assertTrue(msg, pages.drop(1).all { it.kind == PageKind.CONTINUATION })
            assertTrue(msg, pages.first().slots.first().template.isLead)
            assertEquals(msg, 1, pages.sumOf { p -> p.slots.count { it.template.isLead } })
            assertTrue(msg, pages.sumOf { p -> p.slots.count { it.breaking } } <= 1)
        }
        // Sections stay contiguous and in input order.
        val sectionOrder = layout.storyPages.map { it.pageId }
        assertEquals(msg, sectionOrder.distinct(), sectionOrder.zipWithNext().filter { it.first != it.second }.map { it.second }.let { listOf(sectionOrder.first()) + it })
        assertEquals(msg, sections.map { it.pageId }.filter { it in sectionOrder }, sectionOrder.distinct())

        // Rank order: a feed's first (non-lead) appearance is never on an earlier page than a higher-ranked feed's.
        pagesBySection.forEach { (pageId, pages) ->
            val section = sections.first { it.pageId == pageId }
            val firstPage = HashMap<Long, Int>()
            pages.forEachIndexed { i, p -> p.slots.filterNot { it.template.isLead }.forEach { firstPage.putIfAbsent(it.feedId, i) } }
            val ordered = section.feeds.sortedBy { it.rank }.mapNotNull { firstPage[it.feedId] }
            assertEquals(msg, ordered.sorted(), ordered)
        }
    }
}
