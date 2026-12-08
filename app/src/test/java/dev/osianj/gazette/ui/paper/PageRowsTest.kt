package dev.osianj.gazette.ui.paper

import dev.osianj.gazette.engine.EditionLayout
import dev.osianj.gazette.engine.LaidOutPage
import dev.osianj.gazette.engine.PageKind
import dev.osianj.gazette.engine.Slot
import dev.osianj.gazette.engine.Template
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PageRowsTest {

    private val layout = EditionLayout(pages = emptyList())
    private var id = 0L

    private fun slots(vararg templates: Template) = templates.map { Slot(it, ++id, 1) }

    private fun arrange(vararg templates: Template, singleColumn: Boolean = false) =
        PageRows.arrange(LaidOutPage(PageKind.SECTION, slots = slots(*templates), capacity = 16), layout, singleColumn)

    private fun cost(t: Template) = when {
        t.isLead -> 7
        t.isSecondary -> 2
        else -> 1
    }

    @Test fun pairsSecondariesAndBriefs() {
        val rows = arrange(Template.LEAD_IMAGE, Template.SECONDARY_IMAGE, Template.SECONDARY_TEXT, Template.BRIEF, Template.BRIEF)
        assertEquals(listOf(PageRow.Lead::class, PageRow.SecondaryPair::class, PageRow.BriefPair::class), rows.map { it::class })
    }

    @Test fun loneSecondarySitsBesideTwoBriefs() {
        val rows = arrange(Template.SECONDARY_IMAGE, Template.BRIEF, Template.BRIEF, Template.BRIEF)
        assertEquals(listOf(PageRow.SecondaryBesideBriefs::class, PageRow.WideBrief::class), rows.map { it::class })
    }

    @Test fun loneSecondaryWithOneBriefGoesWide() {
        val rows = arrange(Template.SECONDARY_IMAGE, Template.BRIEF)
        assertEquals(listOf(PageRow.WideSecondary::class, PageRow.WideBrief::class), rows.map { it::class })
    }

    @Test fun largeTextGivesEveryStoryTheFullWidth() {
        val rows = arrange(Template.LEAD_IMAGE, Template.SECONDARY_IMAGE, Template.SECONDARY_TEXT, Template.BRIEF, Template.BRIEF, singleColumn = true)
        assertEquals(
            listOf(PageRow.Lead::class, PageRow.WideSecondary::class, PageRow.WideSecondary::class, PageRow.WideBrief::class, PageRow.WideBrief::class),
            rows.map { it::class },
        )
        assertEquals(7 + 2 + 2 + 1 + 1, rows.sumOf { it.units })
    }

    @Test fun rowUnitsAlwaysEqualSlotUnits() {
        val all = listOf(Template.SECONDARY_IMAGE, Template.SECONDARY_TEXT, Template.BRIEF)
        val rnd = kotlin.random.Random(3)
        repeat(500) {
            val templates = listOf(Template.LEAD_IMAGE) + List(rnd.nextInt(0, 12)) { all.random(rnd) }
            val ordered = templates.sortedBy { if (it.isLead) 0 else if (it.isSecondary) 1 else 2 }
            for (single in listOf(false, true)) {
                val rows = arrange(*ordered.toTypedArray(), singleColumn = single)
                assertEquals(ordered.sumOf(::cost), rows.sumOf { it.units })
                assertEquals(ordered.size, rows.sumOf { it.slots.size })
                assertTrue(rows.flatMap { it.slots }.map { it.articleId }.toSet().size == ordered.size)
            }
        }
    }
}
