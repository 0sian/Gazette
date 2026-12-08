package dev.osianj.gazette.engine

import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Turns ranked feeds and their articles into an edition: pages of slots, each slot a story
 * in a template. Pure and deterministic: the same input always gives the same paper.
 *
 * Per section:
 * 1. **Lead.** Rank 1's newest story; or, with breaking enabled, a story under a few hours old
 *    carried by 2+ of the section's feeds (the displaced lead becomes the top secondary).
 *    If rank 1 has nothing fresh, the best remaining story leads as text. Rolling coverage
 *    (live blogs; see [RollingCoverage]) sorts after a feed's other stories and only leads
 *    when nothing else on the page can.
 * 2. **Budgets.** Rank r gets `leadUnits · decay^(r−1)` units, converted to a story count in
 *    its tier (secondary for ranks 2–[LayoutConfig.lastSecondaryRank], briefs below) and
 *    clamped to the tier's range. Whatever a feed can't use (too few stories, or its cap)
 *    cascades to the next rank.
 * 3. **Packing.** Feed blocks go onto the page in rank order. A block that doesn't fit starts
 *    a continuation page: it is never squeezed.
 * 4. **Fill.** Spare space on a page goes to that page's feeds, weighted by rank.
 */
class LayoutEngine(private val config: LayoutConfig = LayoutConfig()) {

    fun layout(input: EngineInput): EditionLayout {
        val positions = HashMap<Long, FeedPosition>()
        input.sections.forEachIndexed { s, section ->
            section.feeds.sortedBy { it.rank }.forEachIndexed { r, feed ->
                // A feed listed in two sections belongs to the first.
                positions.putIfAbsent(feed.feedId, FeedPosition(s, r))
            }
        }
        val eligible = input.articles.filter { a ->
            a.feedId in positions &&
                a.publishedAt >= input.windowStart &&
                a.id !in input.printedArticleIds &&
                a.canonicalUrl !in input.printedCanonicalUrls
        }
        val clusters = Deduper(config).cluster(eligible) { positions.getValue(it.feedId).priority }
        val byFeed = clusters.groupBy { it.lead.feedId }
            .mapValues { (_, list) ->
                // Newest first, but rolling coverage after a feed's ordinary stories.
                list.sortedWith(
                    compareBy<StoryCluster> { RollingCoverage.matches(it.lead.title) }
                        .thenByDescending { it.lead.publishedAt }
                        .thenBy { it.lead.id },
                )
            }

        val pages = mutableListOf<LaidOutPage>()
        input.sections.forEachIndexed { s, section ->
            val owned = section.copy(feeds = section.feeds.filter { positions[it.feedId]?.section == s })
            if (owned.feeds.isNotEmpty()) {
                pages += SectionBuilder(owned, byFeed, front = pages.isEmpty(), now = input.now).build()
            }
        }
        val all = if (pages.isEmpty()) emptyList() else pages + LaidOutPage(kind = PageKind.END)
        return EditionLayout(
            pages = all,
            pageUnits = config.pageUnits,
            mastheadUnits = config.mastheadUnits,
            leadUnits = config.leadUnits,
            secondaryUnits = config.secondaryUnits,
            briefUnits = config.briefUnits,
        )
    }

    private data class FeedPosition(val section: Int, val rankIndex: Int) {
        val priority get() = section * 100_000 + rankIndex
    }

    /** One feed's consecutive slots on a page. [rank] 0 is the section's lead block. */
    private class Block(val rank: Int, val feedId: Long, val slots: MutableList<Slot>)

    private inner class SectionBuilder(
        private val section: SectionSpec,
        byFeed: Map<Long, List<StoryCluster>>,
        private val front: Boolean,
        private val now: Long,
    ) {
        private val feeds = section.feeds.sortedBy { it.rank }
        private val rankOf = feeds.withIndex().associate { (i, f) -> f.feedId to i + 1 }
        private val queues = feeds.associate { it.feedId to ArrayDeque(byFeed[it.feedId].orEmpty()) }
        private val used = HashMap<Long, Int>()
        private val clusterById = byFeed.values.flatten().associateBy { it.lead.id }

        private fun capOf(feed: RankedFeed) = (feed.cap ?: config.defaultFeedCap).coerceAtLeast(1)
        private fun remainingCap(feedId: Long): Int {
            val feed = feeds.first { it.feedId == feedId }
            return capOf(feed) - (used[feedId] ?: 0)
        }

        private fun take(cluster: StoryCluster): StoryCluster {
            queues.getValue(cluster.lead.feedId).remove(cluster)
            used.merge(cluster.lead.feedId, 1, Int::plus)
            return cluster
        }

        private fun giveBack(slot: Slot) {
            val cluster = clusterById.getValue(slot.articleId)
            queues.getValue(slot.feedId).addFirst(cluster)
            used.merge(slot.feedId, -1, Int::plus)
        }

        fun build(): List<LaidOutPage> {
            if (queues.values.all { it.isEmpty() }) return emptyList()
            val blocks = mutableListOf(leadBlock())
            blocks += rankBlocks()
            return pack(blocks).map(::finish)
        }

        // region Lead

        private fun leadBlock(): Block {
            val rank1 = feeds.first()
            val rank1Top = queues.getValue(rank1.feedId).firstOrNull()
            val breaking = if (section.breakingEnabled) findBreaking() else null

            // A live blog only leads if no feed on the page has anything else.
            val ordinaryTop = feeds.asSequence()
                .mapNotNull { queues.getValue(it.feedId).firstOrNull() }
                .firstOrNull { !RollingCoverage.matches(it.lead.title) }
            val (lead, forcedText) = when {
                breaking != null -> breaking to false
                rank1Top != null && (!RollingCoverage.matches(rank1Top.lead.title) || ordinaryTop == null) -> rank1Top to false
                else -> (ordinaryTop ?: feeds.asSequence().mapNotNull { queues.getValue(it.feedId).firstOrNull() }.first()) to true
            }
            take(lead)
            val template = if (!forcedText && imageFits(lead.lead, config.minLeadImageWidth)) Template.LEAD_IMAGE else Template.LEAD_TEXT
            val slots = mutableListOf(slotOf(lead, template, breaking = breaking != null))

            if (breaking != null && rank1Top != null && rank1Top !== breaking) {
                take(rank1Top)
                val demoted = secondaryTemplate(rank1Top.lead).takeIf { it != Template.BRIEF } ?: Template.SECONDARY_TEXT
                slots += slotOf(rank1Top, demoted)
            }
            return Block(rank = 0, feedId = rank1.feedId, slots = slots)
        }

        /**
         * The freshest story that at least [LayoutConfig.breakingMinFeeds] of this section's feeds
         * are carrying, first published within the breaking window.
         */
        private fun findBreaking(): StoryCluster? {
            val sectionFeeds = feeds.mapTo(HashSet()) { it.feedId }
            return queues.values.asSequence().flatten()
                .filter { c -> c.feedIds.count { it in sectionFeeds } >= config.breakingMinFeeds }
                .filter { c ->
                    val firstSeen = c.members.minOf { it.publishedAt }
                    now - firstSeen in 0..config.breakingWindowMillis
                }
                .sortedWith(
                    compareByDescending<StoryCluster> { c -> c.feedIds.count { it in sectionFeeds } }
                        .thenByDescending { it.lead.publishedAt }
                        .thenBy { it.lead.id },
                )
                .firstOrNull()
        }

        // endregion

        // region Budgets

        private fun rankBlocks(): List<Block> {
            val blocks = mutableListOf<Block>()
            var carry = 0.0
            for ((index, feed) in feeds.withIndex()) {
                val rank = index + 1
                if (rank == 1) continue // rank 1's space is the lead
                val secondaryTier = rank <= config.lastSecondaryRank
                val tierCost = if (secondaryTier) config.secondaryUnits else config.briefUnits
                val (tierMin, tierMax) =
                    if (secondaryTier) config.secondaryMin to config.secondaryMax else config.briefMin to config.briefMax
                val target = (config.leadUnits * config.weight(rank) / tierCost).roundToInt().coerceIn(tierMin, tierMax)
                val budget = target * tierCost + carry

                val queue = queues.getValue(feed.feedId)
                val count = minOf(floor(budget / tierCost + 1e-9).toInt(), queue.size, remainingCap(feed.feedId).coerceAtLeast(0))
                val slots = MutableList(count) {
                    val story = take(queue.first())
                    slotOf(story, if (secondaryTier) secondaryTemplate(story.lead) else Template.BRIEF)
                }
                carry = budget - slots.sumOf { cost(it.template) }
                if (slots.isNotEmpty()) blocks += Block(rank, feed.feedId, slots)
            }
            return blocks
        }

        // endregion

        // region Packing

        private inner class PageDraft(val kind: PageKind, val capacity: Int) {
            val blocks = mutableListOf<Block>()
            val used get() = blocks.sumOf { b -> b.slots.sumOf { cost(it.template) } }
            val remaining get() = capacity - used
        }

        private fun pack(blocks: List<Block>): List<PageDraft> {
            val pages = mutableListOf<PageDraft>()
            var page = PageDraft(
                kind = if (front) PageKind.FRONT else PageKind.SECTION,
                capacity = config.pageUnits - if (front) config.mastheadUnits else 0,
            )
            for (block in blocks) {
                val blockCost = block.slots.sumOf { cost(it.template) }
                if (blockCost > page.remaining && page.blocks.isNotEmpty()) {
                    pages += page
                    page = PageDraft(PageKind.CONTINUATION, config.pageUnits)
                }
                // Only a block bigger than a whole page is ever trimmed.
                while (block.slots.sumOf { cost(it.template) } > page.remaining && block.slots.size > 1) {
                    giveBack(block.slots.removeAt(block.slots.lastIndex))
                }
                page.blocks += block
            }
            pages += page
            pages.forEach(::fill)
            return pages
        }

        /** Hands spare space to the page's own feeds, D'Hondt-style by rank weight. */
        private fun fill(page: PageDraft) {
            val extras = HashMap<Long, Int>()
            while (page.remaining > 0) {
                val candidates = page.blocks
                    .distinctBy { it.feedId }
                    .filter { queues.getValue(it.feedId).isNotEmpty() && remainingCap(it.feedId) > 0 }
                if (candidates.isEmpty()) return
                // Highest weight / (extras + 1) wins; ties go to the better (lower) rank.
                val pick = candidates.maxWith(
                    compareBy<Block> { config.weight(rankOf.getValue(it.feedId)) / ((extras[it.feedId] ?: 0) + 1) }
                        .thenByDescending { rankOf.getValue(it.feedId) },
                )
                val story = queues.getValue(pick.feedId).first()
                val rank = rankOf.getValue(pick.feedId)
                val asSecondary = secondaryTemplate(story.lead)
                val template = when {
                    rank <= config.lastSecondaryRank && asSecondary != Template.BRIEF &&
                        page.remaining >= config.secondaryUnits -> asSecondary
                    page.remaining >= config.briefUnits -> Template.BRIEF
                    else -> return
                }
                take(story)
                extras.merge(pick.feedId, 1, Int::plus)
                // Extra stories join the feed's last block on this page.
                page.blocks.last { it.feedId == pick.feedId }.slots += slotOf(story, template)
            }
        }

        private fun finish(page: PageDraft): LaidOutPage {
            val all = page.blocks.flatMap { it.slots }
            val ordered = all.filter { it.template.isLead } +
                all.filter { it.template.isSecondary } +
                all.filter { it.template == Template.BRIEF }
            return LaidOutPage(
                kind = page.kind,
                sectionName = section.name,
                pageId = section.pageId,
                slots = ordered,
                capacity = page.capacity,
                unitsUsed = page.used,
            )
        }

        // endregion
    }

    // region Templates

    private fun slotOf(cluster: StoryCluster, template: Template, breaking: Boolean = false) = Slot(
        template = template,
        articleId = cluster.lead.id,
        feedId = cluster.lead.feedId,
        breaking = breaking,
        alsoInFeeds = cluster.otherFeeds,
    )

    private fun secondaryTemplate(article: EngineArticle): Template = when {
        imageFits(article, config.minSecondaryImageWidth) -> Template.SECONDARY_IMAGE
        article.summary.length >= config.minSecondaryTextChars -> Template.SECONDARY_TEXT
        else -> Template.BRIEF
    }

    /** Unknown dimensions are given the benefit of the doubt; extreme shapes are not. */
    private fun imageFits(article: EngineArticle, minWidth: Int): Boolean {
        val image = article.image ?: return false
        if (image.url.isBlank()) return false
        val w = image.width ?: return true
        if (w < minWidth) return false
        val h = image.height ?: return true
        val ratio = w.toDouble() / h
        return ratio in 0.6..3.2
    }

    fun cost(template: Template): Int = when {
        template.isLead -> config.leadUnits
        template.isSecondary -> config.secondaryUnits
        else -> config.briefUnits
    }

    // endregion
}
