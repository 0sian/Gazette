package dev.osianj.gazette.edition

import androidx.room.withTransaction
import dev.osianj.gazette.data.FeedRepository
import dev.osianj.gazette.data.db.ArticleEntity
import dev.osianj.gazette.data.db.EditionArticleEntity
import dev.osianj.gazette.data.db.EditionEntity
import dev.osianj.gazette.data.db.GazetteDatabase
import dev.osianj.gazette.engine.EditionCodec
import dev.osianj.gazette.engine.EditionLayout
import dev.osianj.gazette.engine.EngineArticle
import dev.osianj.gazette.engine.EngineInput
import dev.osianj.gazette.engine.ImageInfo
import dev.osianj.gazette.engine.LayoutConfig
import dev.osianj.gazette.engine.LayoutEngine
import dev.osianj.gazette.engine.RankedFeed
import dev.osianj.gazette.engine.SectionSpec
import dev.osianj.gazette.fetch.ImageFetcher
import dev.osianj.gazette.fetch.SavedImage
import dev.osianj.gazette.reader.ReaderExtractor
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.security.MessageDigest
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

sealed interface GenerateResult {
    data class Printed(val editionId: Long, val stories: Int) : GenerateResult
    /** Today's paper is already out; like a real one, it isn't reprinted. */
    data class AlreadyPrinted(val editionId: Long) : GenerateResult
    /** Nothing published since the last edition that hasn't been printed already. */
    data object NothingNew : GenerateResult
    data object NoFeeds : GenerateResult
}

/**
 * Puts an edition together: fetch feeds, lay out, download pictures, and store a snapshot
 * (layout plus a frozen copy of each story) so the paper and the archive work offline.
 *
 * Each day is printed once: asking again on a day that already has an edition changes nothing.
 */
class EditionBuilder(
    private val db: GazetteDatabase,
    private val feeds: FeedRepository,
    private val images: ImageFetcher,
    private val filesDir: File,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) {
    private val editionDao = db.editionDao()
    /** The overnight job and the app (first run, or a missed night) must not build the same day's paper at once. */
    private val lock = Mutex()

    suspend fun generate(
        now: Instant,
        config: LayoutConfig,
        fetchFeeds: Boolean = true,
        progress: (String) -> Unit = {},
    ): GenerateResult = lock.withLock {
        val date = now.atZone(zone()).toLocalDate()
        editionDao.getByDate(date.toString())?.let { return GenerateResult.AlreadyPrinted(it.id) }
        val enabled = db.feedDao().getEnabled()
        if (enabled.isEmpty()) return GenerateResult.NoFeeds
        if (fetchFeeds) {
            progress("Fetching the news…")
            feeds.refreshAll()
        }

        val windowStart = windowStart(editionDao.latestBefore(date.toString())?.windowEnd, now)

        val feedTitles = enabled.associate { it.id to it.title.ifBlank { it.url } }
        val pages = db.pageDao().getAll()
        val sections = pages.map { page ->
            SectionSpec(
                pageId = page.id,
                name = page.name,
                feeds = enabled.filter { it.pageId == page.id }.map { RankedFeed(it.id, it.rank, it.articleCap) },
                breakingEnabled = page.breakingEnabled,
            )
        }
        val stored = db.articleDao().getPublishedSince(windowStart).filter { it.feedId in feedTitles }
        val byId = stored.associateBy { it.id }
        val printedIds = editionDao.printedArticleIds(date.toString()).toSet()
        val printedUrls = editionDao.printedCanonicalUrls(date.toString()).toSet()
        fun layout(image: (ArticleEntity) -> ImageInfo?) = LayoutEngine(config).layout(
            EngineInput(
                sections = sections,
                articles = stored.map { EngineArticle(it.id, it.feedId, it.title, it.summary, it.canonicalUrl, it.publishedAt, image(it)) },
                now = now.toEpochMilli(),
                windowStart = windowStart,
                printedArticleIds = printedIds,
                printedCanonicalUrls = printedUrls,
            ),
        )

        progress("Setting the pages…")
        val draft = layout { a -> a.imageUrl?.let(::ImageInfo) }
        if (draft.isEmpty) {
            prune(date)
            return GenerateResult.NothingNew
        }

        // Pictures for the stories that can show one; the real sizes then pick each template.
        progress("Fetching pictures…")
        val dir = File(filesDir, editionDir(now.toEpochMilli()))
        val saved = try {
            fetchImages(draft, byId, config, dir)
        } catch (e: Throwable) {
            dir.deleteRecursively()
            throw e
        }
        val final = layout { a ->
            saved[a.id]?.let { ImageInfo(relativePath(it.file), it.width, it.height) }
        }

        // The feed's own full text, where it ships one, so the reader has something when the page won't load.
        val feedCopies = final.slots.associate { slot ->
            val a = byId.getValue(slot.articleId)
            a.id to a.contentHtml?.let { html -> runCatching { ReaderExtractor.feedCopy(a.url, html) }.getOrNull() }
        }

        val number = editionDao.maxNumber() + 1
        val editionId = try {
            db.withTransaction {
                val id = editionDao.upsert(
                    EditionEntity(
                        date = date.toString(),
                        generatedAt = now.toEpochMilli(),
                        windowStart = windowStart,
                        windowEnd = now.toEpochMilli(),
                        layoutJson = EditionCodec.encode(final),
                        number = number,
                        storyCount = final.slots.size,
                    ),
                )
                editionDao.insertArticles(
                    final.slots.map { slot ->
                        val a = byId.getValue(slot.articleId)
                        val image = saved[a.id]
                        EditionArticleEntity(
                            editionId = id,
                            articleId = a.id,
                            feedId = a.feedId,
                            feedTitle = feedTitles.getValue(a.feedId),
                            title = a.title,
                            summary = a.summary,
                            url = a.url,
                            canonicalUrl = a.canonicalUrl,
                            author = a.author,
                            publishedAt = a.publishedAt,
                            imagePath = image?.let { relativePath(it.file) },
                            imageWidth = image?.width,
                            imageHeight = image?.height,
                            feedHtml = feedCopies[a.id],
                        )
                    },
                )
                id
            }
        } catch (e: Throwable) {
            dir.deleteRecursively()
            throw e
        }
        // Pictures the final layout didn't use (an image that turned out unsuitable).
        val used = final.slots.filter { it.template.hasImage }.mapTo(HashSet()) { it.articleId }
        saved.filterKeys { it !in used }.values.forEach { it.file.delete() }
        prune(date)
        GenerateResult.Printed(editionId, final.slots.size)
    }

    private suspend fun fetchImages(
        layout: EditionLayout,
        byId: Map<Long, ArticleEntity>,
        config: LayoutConfig,
        dir: File,
    ): Map<Long, SavedImage> = coroutineScope {
        val gate = Semaphore(PARALLEL_IMAGE_FETCHES)
        layout.slots
            .filter { it.template.isLead || it.template.isSecondary }
            .map { slot ->
                async {
                    gate.withPermit {
                        val a = byId.getValue(slot.articleId)
                        val minWidth = if (slot.template.isLead) config.minLeadImageWidth else config.minSecondaryImageWidth
                        images.fetch(a.imageUrl, a.url, minWidth, File(dir, "${a.id}.jpg"), subjectUrl = a.subjectUrl)?.let { a.id to it }
                    }
                }
            }
            .awaitAll()
            .filterNotNull()
            .toMap()
            .let(::dropSharedPictures)
    }

    /**
     * The same picture on several stories is a site's generic share image (a logo, a banner,
     * or one page's art on every notification), not a photo of any of them: print them as text.
     */
    private fun dropSharedPictures(saved: Map<Long, SavedImage>): Map<Long, SavedImage> {
        val byContent = saved.entries.groupBy { (_, image) -> digest(image.file) }
        val shared = byContent.values.filter { it.size > 1 }.flatten().map { it.key }.toSet()
        shared.forEach { saved.getValue(it).file.delete() }
        return saved - shared
    }

    private fun digest(file: File): String =
        MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }

    /** Drops editions older than the archive keeps, their pictures, and stray picture folders. */
    suspend fun prune(today: LocalDate) {
        val cutoff = today.minusDays(ARCHIVE_DAYS - 1L).toString()
        editionDao.getOlderThan(cutoff).forEach { old ->
            editionDao.delete(old.id)
            File(filesDir, editionDir(old.generatedAt)).deleteRecursively()
        }
        val kept = editionDao.allGeneratedAt().mapTo(HashSet()) { it.toString() }
        File(filesDir, EDITIONS_DIR).listFiles()?.filter { it.name !in kept }?.forEach { it.deleteRecursively() }
        feeds.pruneArticles()
    }

    private fun relativePath(file: File) = file.relativeTo(filesDir).path

    companion object {
        const val EDITIONS_DIR = "editions"
        const val ARCHIVE_DAYS = 7
        private const val PARALLEL_IMAGE_FETCHES = 4
        val MIN_WINDOW: Duration = Duration.ofHours(24)
        val MAX_WINDOW: Duration = Duration.ofHours(48)

        fun editionDir(generatedAt: Long) = "$EDITIONS_DIR/$generatedAt"

        /**
         * Stories count as fresh from the previous edition onwards, but the window is always
         * between one and two days long: a day's paper is never thin because yesterday's came
         * late, and a week away doesn't bring back a week of news.
         */
        fun windowStart(previousEnd: Long?, now: Instant): Long {
            val earliest = now.minus(MAX_WINDOW).toEpochMilli()
            val latest = now.minus(MIN_WINDOW).toEpochMilli()
            return (previousEnd ?: latest).coerceIn(earliest, latest)
        }
    }
}
