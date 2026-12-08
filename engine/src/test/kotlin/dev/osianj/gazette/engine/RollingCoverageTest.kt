package dev.osianj.gazette.engine

import dev.osianj.gazette.engine.Fixture.Companion.section
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RollingCoverageTest {
    private val engine = LayoutEngine()

    @Test fun recognisesLiveAndDailyPages() {
        listOf(
            "Wales breaking news plus weather and traffic updates (Tuesday, December 8)",
            "Man Utd squad arrive early at Old Trafford after tweak to pre-match plans LIVE!",
            "LIVE: Budget statement",
            "Election results live updates",
            "Champions League final – as it happened",
            "Storm Darragh: latest updates",
            "Trains cancelled and lines closed after lorry crashes into bridge in Cardiff - live",
        ).forEach { assertTrue(it, RollingCoverage.matches(it)) }
        listOf(
            "Live music venue to close after 40 years",
            "Liverpool sign new striker",
            "How we live now: the four-day week",
            "Where to see the Christmas lights live",
            "Harbour bridge reopens after two years of repairs",
        ).forEach { assertFalse(it, RollingCoverage.matches(it)) }
    }

    @Test fun liveBlogDoesNotLeadWhenTheFeedHasOtherStories() {
        val f = Fixture()
        f.article(feed = 1, hoursAgo = 0.2, title = "Wales news plus weather and traffic updates (Tuesday, December 8)")
        val story = f.article(feed = 1, hoursAgo = 2.0, title = "Trains cancelled after lorry hits bridge")
        f.stories(2, 3)
        val slots = engine.layout(f.input(section("News", 1, 2))).slots
        assertEquals(Slot(Template.LEAD_IMAGE, story.id, 1), slots.first())
    }

    @Test fun anotherFeedLeadsWhenRankOneOnlyHasALiveBlog() {
        val f = Fixture()
        val live = f.article(feed = 1, hoursAgo = 0.2, title = "LIVE: Budget statement")
        val other = f.stories(2, 3).first()
        val slots = engine.layout(f.input(section("News", 1, 2))).slots
        assertEquals(other.id, slots.first().articleId)
        assertTrue(slots.first().template.isLead)
        // The live blog is still printed, just not as the lead.
        assertTrue(slots.drop(1).any { it.articleId == live.id })
    }

    @Test fun aLiveBlogStillLeadsAnOtherwiseEmptyPage() {
        val f = Fixture()
        val live = f.article(feed = 1, title = "LIVE: Budget statement")
        assertEquals(live.id, engine.layout(f.input(section("News", 1))).slots.first().articleId)
    }
}
