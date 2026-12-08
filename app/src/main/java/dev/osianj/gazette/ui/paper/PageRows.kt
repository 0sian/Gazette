package dev.osianj.gazette.ui.paper

import dev.osianj.gazette.engine.EditionLayout
import dev.osianj.gazette.engine.LaidOutPage
import dev.osianj.gazette.engine.Slot
import dev.osianj.gazette.engine.Template

/**
 * A horizontal band of a page. [units] is its height in full-width units, so a page's rows
 * add up to the units the engine spent on it.
 *
 * Geometry: a secondary is half the width, so two side by side make a row of 2×secondary
 * units; likewise two briefs make 2×brief. A lone secondary beside two stacked briefs has the
 * same area as a pair of secondaries.
 */
sealed interface PageRow {
    val units: Int
    val slots: List<Slot>

    data class Lead(val slot: Slot, override val units: Int) : PageRow {
        override val slots get() = listOf(slot)
    }

    data class SecondaryPair(val left: Slot, val right: Slot, override val units: Int) : PageRow {
        override val slots get() = listOf(left, right)
    }

    data class SecondaryBesideBriefs(val secondary: Slot, val briefs: List<Slot>, override val units: Int) : PageRow {
        override val slots get() = listOf(secondary) + briefs
    }

    /** A lone secondary across the full width: image on one side, text on the other. */
    data class WideSecondary(val slot: Slot, override val units: Int) : PageRow {
        override val slots get() = listOf(slot)
    }

    data class BriefPair(val left: Slot, val right: Slot, override val units: Int) : PageRow {
        override val slots get() = listOf(left, right)
    }

    data class WideBrief(val slot: Slot, override val units: Int) : PageRow {
        override val slots get() = listOf(slot)
    }
}

object PageRows {

    /** Arranges a page's slots (already ordered lead, secondaries, briefs) into rows. */
    fun arrange(page: LaidOutPage, layout: EditionLayout): List<PageRow> {
        val leads = page.slots.filter { it.template.isLead }
        val secondaries = ArrayDeque(page.slots.filter { it.template.isSecondary })
        val briefs = ArrayDeque(page.slots.filter { it.template == Template.BRIEF })
        val rows = mutableListOf<PageRow>()

        leads.forEach { rows += PageRow.Lead(it, layout.leadUnits) }

        while (secondaries.size >= 2) {
            rows += PageRow.SecondaryPair(secondaries.removeFirst(), secondaries.removeFirst(), layout.secondaryUnits * 2)
        }
        secondaries.removeFirstOrNull()?.let { lone ->
            rows += if (briefs.size >= 2 && layout.secondaryUnits == layout.briefUnits * 2) {
                PageRow.SecondaryBesideBriefs(lone, listOf(briefs.removeFirst(), briefs.removeFirst()), layout.secondaryUnits * 2)
            } else {
                PageRow.WideSecondary(lone, layout.secondaryUnits)
            }
        }

        while (briefs.size >= 2) {
            rows += PageRow.BriefPair(briefs.removeFirst(), briefs.removeFirst(), layout.briefUnits * 2)
        }
        briefs.removeFirstOrNull()?.let { rows += PageRow.WideBrief(it, layout.briefUnits) }
        return rows
    }
}
