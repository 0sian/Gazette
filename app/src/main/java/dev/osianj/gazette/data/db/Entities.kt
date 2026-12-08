package dev.osianj.gazette.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A section of the paper ("Tech", "Finance"…). [position] orders sections in the edition.
 * Timestamps throughout are epoch milliseconds (UTC).
 */
@Entity(tableName = "pages")
data class PageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val position: Int,
    /** Allow a multi-source story under a few hours old to take the lead slot. */
    val breakingEnabled: Boolean = false,
)

/**
 * A subscribed feed. [rank] is its 1-based position within its page: rank 1 gets the lead slot.
 */
@Entity(
    tableName = "feeds",
    foreignKeys = [
        ForeignKey(
            entity = PageEntity::class,
            parentColumns = ["id"],
            childColumns = ["pageId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("pageId"), Index(value = ["url"], unique = true)],
)
data class FeedEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val url: String,
    val title: String,
    val siteUrl: String? = null,
    val pageId: Long,
    val rank: Int,
    /** Maximum stories this feed may place in one edition; null uses the app default. */
    val articleCap: Int? = null,
    val enabled: Boolean = true,
    val etag: String? = null,
    val lastModified: String? = null,
    val lastFetchedAt: Long? = null,
    val lastError: String? = null,
    val addedAt: Long,
)

/**
 * A story as last seen in a feed. Rows are pruned after a couple of weeks; editions keep
 * their own copies in [EditionArticleEntity], so pruning never breaks the archive.
 */
@Entity(
    tableName = "articles",
    foreignKeys = [
        ForeignKey(
            entity = FeedEntity::class,
            parentColumns = ["id"],
            childColumns = ["feedId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["feedId", "guid"], unique = true),
        Index("canonicalUrl"),
        Index("publishedAt"),
    ],
)
data class ArticleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val feedId: Long,
    val guid: String,
    val url: String,
    /** Scheme-less, tracking-free form of [url] used to dedupe across feeds. */
    val canonicalUrl: String,
    val title: String,
    /** Plain-text summary, already trimmed to a sensible length. */
    val summary: String,
    /** Full HTML body if the feed ships one; copied into an edition as the reader's fallback. */
    val contentHtml: String? = null,
    val imageUrl: String? = null,
    val author: String? = null,
    val publishedAt: Long,
    /** True when the feed gave no usable date and [publishedAt] is when we first saw it. */
    val publishedEstimated: Boolean = false,
    val fetchedAt: Long,
    /** The page the item is about, when the feed links elsewhere (see FeedParser.subjectLink). */
    val subjectUrl: String? = null,
)

/** One day's paper. [layoutJson] is the engine's serialised page/slot model. */
@Entity(tableName = "editions", indices = [Index(value = ["date"], unique = true)])
data class EditionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** ISO local date, e.g. 2026-12-08. */
    val date: String,
    val generatedAt: Long,
    val windowStart: Long,
    val windowEnd: Long,
    val layoutJson: String? = null,
    /** Running edition number printed in the masthead. */
    val number: Int = 1,
    val storyCount: Int = 0,
)

enum class ReaderStatus { PENDING, EXTRACTED, FAILED, SKIPPED }

/** A frozen copy of an article as it appeared in an edition, with its local image. */
@Entity(
    tableName = "edition_articles",
    primaryKeys = ["editionId", "articleId"],
    foreignKeys = [
        ForeignKey(
            entity = EditionEntity::class,
            parentColumns = ["id"],
            childColumns = ["editionId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("articleId")],
)
data class EditionArticleEntity(
    val editionId: Long,
    /** Id of the source [ArticleEntity]; kept even after that row is pruned. */
    val articleId: Long,
    val feedId: Long,
    val feedTitle: String,
    val title: String,
    val summary: String,
    val url: String,
    /** So another feed's copy of an already-printed story stays out of later editions. */
    val canonicalUrl: String,
    val author: String? = null,
    val publishedAt: Long,
    val imagePath: String? = null,
    val imageWidth: Int? = null,
    val imageHeight: Int? = null,
    val readerHtml: String? = null,
    val readerStatus: ReaderStatus = ReaderStatus.PENDING,
    /**
     * The full text the feed shipped with the story, already cleaned, for when the page itself
     * can't be read (paywall, blocked, offline). Null when the feed only gave a teaser.
     */
    val feedHtml: String? = null,
)
