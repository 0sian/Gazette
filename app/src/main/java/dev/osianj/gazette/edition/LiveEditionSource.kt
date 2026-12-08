package dev.osianj.gazette.edition

import dev.osianj.gazette.data.db.GazetteDatabase
import dev.osianj.gazette.engine.EngineArticle
import dev.osianj.gazette.engine.EngineInput
import dev.osianj.gazette.engine.ImageInfo
import dev.osianj.gazette.engine.LayoutConfig
import dev.osianj.gazette.engine.LayoutEngine
import dev.osianj.gazette.engine.RankedFeed
import dev.osianj.gazette.engine.SectionSpec
import dev.osianj.gazette.ui.paper.ArticleUi
import dev.osianj.gazette.ui.paper.EditionUi
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/**
 * Lays out an edition straight from the stored articles, without snapshotting it.
 * Used until background generation (which stores editions with their images) is in place.
 */
class LiveEditionSource(private val db: GazetteDatabase) {

    suspend fun build(now: Instant, config: LayoutConfig, window: Duration = Duration.ofHours(24)): EditionUi? {
        val pages = db.pageDao().getAll()
        val feeds = db.feedDao().getEnabled()
        if (feeds.isEmpty()) return null
        val feedTitles = feeds.associate { it.id to it.title.ifBlank { it.url } }
        val sections = pages.map { page ->
            SectionSpec(
                pageId = page.id,
                name = page.name,
                feeds = feeds.filter { it.pageId == page.id }.map { RankedFeed(it.id, it.rank, it.articleCap) },
                breakingEnabled = page.breakingEnabled,
            )
        }
        val windowStart = now.minus(window).toEpochMilli()
        val stored = db.articleDao().getPublishedSince(windowStart).filter { it.feedId in feedTitles }
        val layout = LayoutEngine(config).layout(
            EngineInput(
                sections = sections,
                articles = stored.map {
                    EngineArticle(it.id, it.feedId, it.title, it.summary, it.canonicalUrl, it.publishedAt, it.imageUrl?.let(::ImageInfo))
                },
                now = now.toEpochMilli(),
                windowStart = windowStart,
                printedArticleIds = db.editionDao().printedArticleIds().toSet(),
            ),
        )
        val byId = stored.associateBy { it.id }
        val articles = layout.slots.mapNotNull { byId[it.articleId] }.associate {
            it.id to ArticleUi(
                id = it.id,
                feedId = it.feedId,
                feedTitle = feedTitles.getValue(it.feedId),
                title = it.title,
                summary = it.summary,
                url = it.url,
                author = it.author,
                publishedAt = it.publishedAt,
                image = it.imageUrl,
            )
        }
        return EditionUi(
            date = now.atZone(ZoneId.systemDefault()).toLocalDate(),
            layout = layout,
            articles = articles,
            generatedAt = now.toEpochMilli(),
            number = 1,
            feedCount = layout.slots.map { it.feedId }.distinct().size,
        )
    }
}
