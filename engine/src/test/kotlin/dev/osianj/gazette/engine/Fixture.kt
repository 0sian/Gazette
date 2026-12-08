package dev.osianj.gazette.engine

/** Builds engine inputs tersely. Titles are "Item N" so stories never dedupe by accident. */
class Fixture(val now: Long = 1_796_800_000_000L) {
    private var nextId = 1L
    val articles = mutableListOf<EngineArticle>()

    fun article(
        feed: Long,
        hoursAgo: Double = 1.0,
        title: String? = null,
        url: String? = null,
        image: ImageInfo? = ImageInfo("https://img.example/${nextId}.jpg"),
        summary: String = LONG_SUMMARY,
    ): EngineArticle {
        val id = nextId++
        return EngineArticle(
            id = id,
            feedId = feed,
            title = title ?: "Item $id",
            summary = summary,
            canonicalUrl = url ?: "example.com/$feed/$id",
            publishedAt = now - (hoursAgo * LayoutConfig.HOUR).toLong(),
            image = image,
        ).also { articles += it }
    }

    /** [count] stories for [feed], newest first, an hour apart starting [startHoursAgo]. */
    fun stories(feed: Long, count: Int, startHoursAgo: Double = 1.0, image: Boolean = true): List<EngineArticle> =
        (0 until count).map { i ->
            article(feed, hoursAgo = startHoursAgo + i, image = if (image) ImageInfo("https://img.example/$feed-$i.jpg") else null)
        }

    fun input(
        vararg sections: SectionSpec,
        windowHours: Long = 24,
        printedIds: Set<Long> = emptySet(),
        printedUrls: Set<String> = emptySet(),
    ) = EngineInput(
        sections = sections.toList(),
        articles = articles.toList(),
        now = now,
        windowStart = now - windowHours * LayoutConfig.HOUR,
        printedArticleIds = printedIds,
        printedCanonicalUrls = printedUrls,
    )

    companion object {
        const val LONG_SUMMARY =
            "A summary long enough to stand on its own in a secondary slot, with a second clause for good measure."

        fun section(
            name: String,
            vararg feedIds: Long,
            pageId: Long = name.hashCode().toLong(),
            breaking: Boolean = false,
            caps: Map<Long, Int> = emptyMap(),
        ) = SectionSpec(
            pageId = pageId,
            name = name,
            feeds = feedIds.mapIndexed { i, id -> RankedFeed(feedId = id, rank = i + 1, cap = caps[id]) },
            breakingEnabled = breaking,
        )
    }
}

fun EditionLayout.countByFeed(): Map<Long, Int> = slots.groupingBy { it.feedId }.eachCount()
