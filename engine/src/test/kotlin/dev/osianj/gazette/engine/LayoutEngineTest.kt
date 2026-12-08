package dev.osianj.gazette.engine

import dev.osianj.gazette.engine.Fixture.Companion.section
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutEngineTest {

    private val engine = LayoutEngine()

    // region Lead

    @Test fun rank1NewestStoryLeadsWithImage() {
        val f = Fixture()
        val newest = f.article(feed = 1, hoursAgo = 1.0)
        f.article(feed = 1, hoursAgo = 3.0)
        f.stories(2, 3)
        val page = engine.layout(f.input(section("Tech", 1, 2))).pages.first()
        assertEquals(PageKind.FRONT, page.kind)
        assertEquals(Slot(Template.LEAD_IMAGE, newest.id, 1), page.slots.first())
    }

    @Test fun leadWithoutImageIsTextLed() {
        val f = Fixture()
        f.article(feed = 1, image = null)
        assertEquals(Template.LEAD_TEXT, engine.layout(f.input(section("Tech", 1))).slots.first().template)
    }

    @Test fun knownSmallImageIsTextLedButUnknownSizeGetsTheBenefitOfTheDoubt() {
        val f = Fixture()
        f.article(feed = 1, image = ImageInfo("https://img/small.jpg", width = 240, height = 160))
        f.article(feed = 2, image = ImageInfo("https://img/unknown.jpg"))
        f.article(feed = 3, image = ImageInfo("https://img/strip.jpg", width = 2000, height = 200))
        val layout = engine.layout(f.input(section("A", 1), section("B", 2), section("C", 3)))
        assertEquals(
            listOf(Template.LEAD_TEXT, Template.LEAD_IMAGE, Template.LEAD_TEXT),
            layout.slots.filter { it.template.isLead }.map { it.template },
        )
    }

    @Test fun emptyRank1PromotesNextBestStoryAsTextLead() {
        val f = Fixture()
        val r2Top = f.stories(2, 3).first()
        f.stories(3, 3)
        val layout = engine.layout(f.input(section("Tech", 1, 2, 3)))
        val lead = layout.slots.first()
        assertEquals(Template.LEAD_TEXT, lead.template)
        assertEquals(r2Top.id, lead.articleId)
        assertEquals(1, layout.slots.count { it.articleId == r2Top.id })
    }

    // endregion

    // region Budgets and cascade

    /** Page sized to fit the budgets exactly, so the fill pass adds nothing. */
    private fun tightEngine(units: Int) = LayoutEngine(LayoutConfig(pageUnits = units + 3))

    @Test fun budgetsDecayByRank() {
        val f = Fixture()
        (1L..7L).forEach { f.stories(it, 10) }
        // lead 7 + 2·2 + 2·2 + 4 + 4 + 3 + 3 = 29
        val layout = tightEngine(29).layout(f.input(section("Tech", 1, 2, 3, 4, 5, 6, 7)))
        assertEquals(1, layout.storyPages.size)
        assertEquals(mapOf(1L to 1, 2L to 2, 3L to 2, 4L to 4, 5L to 4, 6L to 3, 7L to 3), layout.countByFeed())
        val templates = layout.slots.groupBy({ it.feedId }, { it.template })
        assertEquals(listOf(Template.LEAD_IMAGE), templates[1])
        assertTrue(templates.getValue(2).all { it == Template.SECONDARY_IMAGE })
        assertTrue(templates.getValue(5).all { it == Template.BRIEF })
    }

    @Test fun emptyRankCascadesItsSpaceDown() {
        val f = Fixture()
        f.stories(1, 5)
        f.stories(3, 10)
        // rank 2 silent: its 4 units go to rank 3, which takes 4 secondaries (its cap).
        val layout = tightEngine(7 + 8).layout(f.input(section("Tech", 1, 2, 3)))
        assertEquals(mapOf(1L to 1, 3L to 4), layout.countByFeed())
    }

    @Test fun cascadeFlowsThroughSeveralRanksIntoBriefs() {
        val f = Fixture()
        f.stories(1, 1)
        f.stories(2, 1) // uses 2 of its 4 units
        f.stories(4, 12) // rank 3 (feed 3) is silent
        // rank 4: own 4 briefs + 2 carried from rank 2 + 4 from rank 3 = 10 briefs.
        // Page: lead 7 + one secondary 2 + 10 briefs = 19, so the fill pass adds nothing.
        val layout = tightEngine(19).layout(f.input(section("Tech", 1, 2, 3, 4, caps = mapOf(4L to 12))))
        assertEquals(mapOf(1L to 1, 2L to 1, 4L to 10), layout.countByFeed())
    }

    @Test fun capLimitsCascadeAndFill() {
        val f = Fixture()
        f.stories(1, 1)
        f.stories(2, 20)
        val layout = LayoutEngine(LayoutConfig(pageUnits = 60))
            .layout(f.input(section("Tech", 1, 2, caps = mapOf(2L to 3))))
        assertEquals(3, layout.countByFeed()[2L])
    }

    @Test fun defaultCapAppliesWhenFeedHasNone() {
        val f = Fixture()
        f.stories(1, 30)
        val layout = LayoutEngine(LayoutConfig(pageUnits = 60)).layout(f.input(section("Tech", 1)))
        assertEquals(LayoutConfig().defaultFeedCap, layout.countByFeed()[1L])
    }

    @Test fun quietDaySpareSpaceGoesToHigherRanksFirst() {
        val f = Fixture()
        f.stories(1, 10)
        f.stories(2, 10)
        // Front page: 13 units. Lead 7 + rank 2's two secondaries 4 = 11, spare 2.
        val layout = engine.layout(f.input(section("Tech", 1, 2)))
        assertEquals(mapOf(1L to 2, 2L to 2), layout.countByFeed())
        val page = layout.pages.first()
        assertEquals(13, page.unitsUsed)
        assertEquals(1L, page.slots[1].feedId) // rank 1's extra secondary comes first
    }

    @Test fun secondaryWithoutImageOrSummaryBecomesBrief() {
        val f = Fixture()
        f.stories(1, 1)
        val bare = f.article(feed = 2, image = null, summary = "Too short.")
        val texty = f.article(feed = 2, hoursAgo = 2.0, image = null)
        val slots = engine.layout(f.input(section("Tech", 1, 2))).slots.associateBy { it.articleId }
        assertEquals(Template.BRIEF, slots.getValue(bare.id).template)
        assertEquals(Template.SECONDARY_TEXT, slots.getValue(texty.id).template)
    }

    // endregion

    // region Pages and overflow

    @Test fun overflowStartsContinuationPageInsteadOfSqueezing() {
        val f = Fixture()
        (1L..4L).forEach { f.stories(it, 10) }
        val layout = engine.layout(f.input(section("Tech", 1, 2, 3, 4)))
        val pages = layout.storyPages
        assertEquals(listOf(PageKind.FRONT, PageKind.CONTINUATION), pages.map { it.kind })
        assertEquals(listOf("Tech", "Tech"), pages.map { it.sectionName })
        // Rank 3's two secondaries didn't fit beside the lead and rank 2, so both moved on.
        val r3 = layout.slots.filter { it.feedId == 3L }
        assertTrue(r3.size >= 2)
        assertTrue(pages[1].slots.containsAll(r3))
        assertTrue(pages.all { it.unitsUsed <= it.capacity })
        assertEquals(13, pages[0].capacity)
        assertEquals(16, pages[1].capacity)
    }

    @Test fun mastheadOnlyOnFirstPageOfEdition() {
        val f = Fixture()
        f.stories(1, 3)
        f.stories(2, 3)
        val pages = engine.layout(f.input(section("Tech", 1), section("Money", 2))).storyPages
        assertEquals(listOf(PageKind.FRONT, PageKind.SECTION), pages.map { it.kind })
        assertEquals(listOf(13, 16), pages.map { it.capacity })
    }

    @Test fun emptySectionsAreSkippedAndFrontMovesOn() {
        val f = Fixture()
        f.stories(2, 2)
        val layout = engine.layout(f.input(section("Quiet", 1), section("Money", 2)))
        assertEquals(listOf(PageKind.FRONT, PageKind.END), layout.pages.map { it.kind })
        assertEquals("Money", layout.pages.first().sectionName)
    }

    @Test fun noStoriesMeansEmptyEdition() {
        val layout = engine.layout(Fixture().input(section("Tech", 1, 2)))
        assertTrue(layout.isEmpty)
        assertTrue(layout.pages.isEmpty())
    }

    @Test fun editionEndsWithEndPage() {
        val f = Fixture()
        f.stories(1, 1)
        assertEquals(PageKind.END, engine.layout(f.input(section("Tech", 1))).pages.last().kind)
    }

    @Test fun slotsAreOrderedLeadSecondariesBriefs() {
        val f = Fixture()
        (1L..6L).forEach { f.stories(it, 6) }
        engine.layout(f.input(section("Tech", 1, 2, 3, 4, 5, 6))).storyPages.forEach { page ->
            val groups = page.slots.map {
                when {
                    it.template.isLead -> 0
                    it.template.isSecondary -> 1
                    else -> 2
                }
            }
            assertEquals(groups.sorted(), groups)
        }
    }

    // endregion

    // region Freshness and dedupe

    @Test fun staleAndAlreadyPrintedStoriesAreLeftOut() {
        val f = Fixture()
        val fresh = f.article(feed = 1, hoursAgo = 2.0)
        f.article(feed = 1, hoursAgo = 30.0)
        val printed = f.article(feed = 1, hoursAgo = 1.0)
        val printedElsewhere = f.article(feed = 1, hoursAgo = 1.5, url = "example.com/old-story")
        val layout = engine.layout(
            f.input(section("Tech", 1), windowHours = 24, printedIds = setOf(printed.id), printedUrls = setOf("example.com/old-story")),
        )
        assertEquals(listOf(fresh.id), layout.slots.map { it.articleId })
        assertFalse(layout.slots.any { it.articleId == printedElsewhere.id })
    }

    @Test fun sameUrlInTwoFeedsPrintsOnceUnderHigherRank() {
        val f = Fixture()
        val a = f.article(feed = 1, url = "news.example/story")
        val b = f.article(feed = 2, url = "news.example/story")
        f.stories(2, 2, startHoursAgo = 2.0)
        val slots = engine.layout(f.input(section("Tech", 1, 2))).slots
        assertTrue(slots.any { it.articleId == a.id && it.alsoInFeeds == listOf(2L) })
        assertFalse(slots.any { it.articleId == b.id })
    }

    @Test fun duplicateAcrossSectionsStaysInEarlierSection() {
        val f = Fixture()
        f.stories(1, 2)
        val techCopy = f.article(feed = 2, title = "Chipmaker Nvidia reports record quarterly revenue on AI demand", url = "a.example/1")
        val moneyCopy = f.article(feed = 3, title = "Nvidia reports record quarterly revenue on AI chip demand", url = "b.example/2")
        val moneyOther = f.article(feed = 3, hoursAgo = 3.0)
        val layout = engine.layout(f.input(section("Tech", 1, 2), section("Money", 3)))
        val ids = layout.slots.map { it.articleId }
        assertTrue(techCopy.id in ids)
        assertFalse(moneyCopy.id in ids)
        assertEquals(moneyOther.id, layout.pages.first { it.sectionName == "Money" }.slots.first().articleId)
    }

    // endregion

    // region Breaking

    private fun breakingFixture(hoursAgo: Double = 1.0): Triple<Fixture, EngineArticle, EngineArticle> {
        val f = Fixture()
        val rank1Top = f.article(feed = 1, hoursAgo = 0.5)
        f.article(feed = 1, hoursAgo = 6.0)
        val wire = f.article(feed = 2, hoursAgo = hoursAgo, title = "Earthquake of magnitude 7.1 strikes off coast of Japan", url = "x.example/quake")
        f.article(feed = 3, hoursAgo = hoursAgo + 0.5, title = "Magnitude 7.1 earthquake strikes off the coast of Japan", url = "y.example/quake")
        f.stories(2, 2, startHoursAgo = 2.0)
        f.stories(3, 2, startHoursAgo = 2.0)
        return Triple(f, rank1Top, wire)
    }

    @Test fun breakingStoryTakesLeadAndDisplacesRank1ToTopSecondary() {
        val (f, rank1Top, wire) = breakingFixture()
        val page = engine.layout(f.input(section("World", 1, 2, 3, breaking = true))).pages.first()
        assertEquals(Slot(Template.LEAD_IMAGE, wire.id, 2, breaking = true, alsoInFeeds = listOf(3)), page.slots[0])
        assertEquals(rank1Top.id, page.slots[1].articleId)
        assertTrue(page.slots[1].template.isSecondary)
    }

    @Test fun breakingIsOffByDefault() {
        val (f, rank1Top, _) = breakingFixture()
        val page = engine.layout(f.input(section("World", 1, 2, 3))).pages.first()
        assertEquals(rank1Top.id, page.slots[0].articleId)
        assertFalse(page.slots.any { it.breaking })
    }

    @Test fun oldMultiSourceStoryIsNotBreaking() {
        val (f, rank1Top, _) = breakingFixture(hoursAgo = 5.0)
        val page = engine.layout(f.input(section("World", 1, 2, 3, breaking = true))).pages.first()
        assertEquals(rank1Top.id, page.slots[0].articleId)
    }

    @Test fun singleSourceStoryIsNotBreaking() {
        val f = Fixture()
        val rank1Top = f.article(feed = 1, hoursAgo = 2.0)
        f.article(feed = 2, hoursAgo = 0.2)
        val page = engine.layout(f.input(section("World", 1, 2, breaking = true))).pages.first()
        assertEquals(rank1Top.id, page.slots[0].articleId)
    }

    @Test fun atMostOneBreakingPromotionPerSection() {
        val (f, _, _) = breakingFixture()
        f.article(feed = 2, hoursAgo = 0.5, title = "Central bank announces surprise emergency interest rate cut", url = "x.example/rates")
        f.article(feed = 3, hoursAgo = 0.6, title = "Surprise emergency interest rate cut announced by central bank", url = "y.example/rates")
        val layout = engine.layout(f.input(section("World", 1, 2, 3, breaking = true)))
        assertEquals(1, layout.slots.count { it.breaking })
    }

    @Test fun breakingCarriedByRank1JustMarksTheLead() {
        val f = Fixture()
        val own = f.article(feed = 1, hoursAgo = 1.0, title = "Earthquake of magnitude 7.1 strikes off coast of Japan", url = "x.example/quake")
        f.article(feed = 2, hoursAgo = 1.2, title = "Magnitude 7.1 earthquake strikes off the coast of Japan", url = "y.example/quake")
        f.stories(2, 2, startHoursAgo = 2.0)
        val page = engine.layout(f.input(section("World", 1, 2, breaking = true))).pages.first()
        assertEquals(Slot(Template.LEAD_IMAGE, own.id, 1, breaking = true, alsoInFeeds = listOf(2)), page.slots[0])
        assertEquals(1, page.slots.count { it.feedId == 1L && it.template.isLead })
    }

    // endregion

    @Test fun layoutIgnoresArticleInputOrder() {
        val f = Fixture()
        (1L..5L).forEach { f.stories(it, 5) }
        val input = f.input(section("Tech", 1, 2, 3), section("Money", 4, 5, breaking = true))
        val shuffled = input.copy(articles = input.articles.shuffled(kotlin.random.Random(7)))
        assertEquals(engine.layout(input), engine.layout(shuffled))
    }

    @Test fun codecRoundTrips() {
        val f = Fixture()
        (1L..5L).forEach { f.stories(it, 5) }
        val layout = engine.layout(f.input(section("Tech", 1, 2, 3), section("Money", 4, 5)))
        assertEquals(layout, EditionCodec.decode(EditionCodec.encode(layout)))
    }
}
