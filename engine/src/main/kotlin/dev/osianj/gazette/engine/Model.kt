package dev.osianj.gazette.engine

import kotlinx.serialization.Serializable

// ---------------------------------------------------------------------------------------------
// Input
// ---------------------------------------------------------------------------------------------

/** Image attached to a story. Dimensions are null when not (yet) known. */
data class ImageInfo(val url: String, val width: Int? = null, val height: Int? = null)

/** A story as the engine sees it. Times are epoch milliseconds. */
data class EngineArticle(
    val id: Long,
    val feedId: Long,
    val title: String,
    val summary: String,
    /** Scheme-less, tracking-free URL; equal values mean the same story. */
    val canonicalUrl: String,
    val publishedAt: Long,
    val image: ImageInfo? = null,
)

/** A feed in a section. Lower [rank] is more important; rank 1 owns the lead. */
data class RankedFeed(
    val feedId: Long,
    val rank: Int,
    /** Most stories this feed may place in one edition; null uses [LayoutConfig.defaultFeedCap]. */
    val cap: Int? = null,
)

/** A page of the user's paper (Tech, Finance…), in edition order. */
data class SectionSpec(
    val pageId: Long,
    val name: String,
    val feeds: List<RankedFeed>,
    val breakingEnabled: Boolean = false,
)

data class EngineInput(
    val sections: List<SectionSpec>,
    val articles: List<EngineArticle>,
    /** Edition time; also the reference point for "breaking". */
    val now: Long,
    /** Stories published before this are not fresh enough for this edition. */
    val windowStart: Long,
    /** Article ids already printed in an earlier edition. */
    val printedArticleIds: Set<Long> = emptySet(),
    /** Canonical URLs already printed, so another feed's copy of an old story stays out too. */
    val printedCanonicalUrls: Set<String> = emptySet(),
)

/**
 * Tuning knobs. Space is measured in abstract units; the app derives [pageUnits] from the screen
 * size and font scale so every page fits one screen.
 *
 * An image template and its text-only twin cost the same, so a template can change after
 * images are downloaded without reflowing the page.
 */
data class LayoutConfig(
    val pageUnits: Int = 16,
    val mastheadUnits: Int = 3,
    val leadUnits: Int = 7,
    val secondaryUnits: Int = 2,
    val briefUnits: Int = 1,
    /** Weight of rank r is decay^(r−1). Must be in (0, 1). */
    val decay: Double = 0.85,
    val secondaryMin: Int = 1,
    val secondaryMax: Int = 2,
    val briefMin: Int = 3,
    val briefMax: Int = 4,
    /** Ranks up to this get secondary slots; ranks below get briefs. */
    val lastSecondaryRank: Int = 3,
    val defaultFeedCap: Int = 4,
    val breakingWindowMillis: Long = 4 * HOUR,
    val breakingMinFeeds: Int = 2,
    val dedupeThreshold: Double = 0.6,
    val dedupeMinSharedTokens: Int = 3,
    val dedupeMaxApartMillis: Long = 36 * HOUR,
    val minLeadImageWidth: Int = 600,
    val minSecondaryImageWidth: Int = 300,
    /** A secondary story without an image needs at least this much summary, else it's a brief. */
    val minSecondaryTextChars: Int = 60,
) {
    init {
        require(decay > 0.0 && decay < 1.0) { "decay must be in (0, 1)" }
        require(pageUnits - mastheadUnits >= leadUnits + secondaryUnits) { "page too small for a lead" }
        require(secondaryMin in 0..secondaryMax && briefMin in 0..briefMax)
    }

    fun weight(rank: Int): Double = Math.pow(decay, (rank - 1).toDouble())

    companion object {
        const val HOUR = 60L * 60 * 1000
    }
}

// ---------------------------------------------------------------------------------------------
// Output (serialised into each edition snapshot)
// ---------------------------------------------------------------------------------------------

@Serializable
enum class Template {
    LEAD_IMAGE, LEAD_TEXT, SECONDARY_IMAGE, SECONDARY_TEXT, BRIEF;

    val isLead get() = this == LEAD_IMAGE || this == LEAD_TEXT
    val isSecondary get() = this == SECONDARY_IMAGE || this == SECONDARY_TEXT
    val hasImage get() = this == LEAD_IMAGE || this == SECONDARY_IMAGE
}

@Serializable
data class Slot(
    val template: Template,
    val articleId: Long,
    val feedId: Long,
    /** Promoted to the lead because several of the section's feeds are carrying it. */
    val breaking: Boolean = false,
    /** Other feeds that ran the same story (deduped away). */
    val alsoInFeeds: List<Long> = emptyList(),
)

@Serializable
enum class PageKind { FRONT, SECTION, CONTINUATION, END }

@Serializable
data class LaidOutPage(
    val kind: PageKind,
    val sectionName: String? = null,
    val pageId: Long? = null,
    val slots: List<Slot> = emptyList(),
    val capacity: Int = 0,
    val unitsUsed: Int = 0,
)

/**
 * A finished edition. The unit sizes it was laid out with travel with it, so the UI can turn
 * units into screen space: a page's height is [pageUnits] full-width units, of which the
 * masthead takes [mastheadUnits] on the front page.
 */
@Serializable
data class EditionLayout(
    val pages: List<LaidOutPage>,
    val pageUnits: Int = 16,
    val mastheadUnits: Int = 3,
    val leadUnits: Int = 7,
    val secondaryUnits: Int = 2,
    val briefUnits: Int = 1,
) {
    val storyPages get() = pages.filter { it.kind != PageKind.END }
    val slots get() = pages.flatMap { it.slots }
    val isEmpty get() = slots.isEmpty()
}
