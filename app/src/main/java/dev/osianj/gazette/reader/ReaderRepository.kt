package dev.osianj.gazette.reader

import dev.osianj.gazette.data.db.EditionArticleEntity
import dev.osianj.gazette.data.db.GazetteDatabase
import dev.osianj.gazette.data.db.ReaderStatus
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File

sealed interface ReaderState {
    data object Loading : ReaderState
    data object Missing : ReaderState
    data class Ready(val story: ReaderStory, val blocks: List<ReaderBlock>) : ReaderState
    /** No clean copy and no full text from the feed (paywall, video, offline): show the summary and offer the original. */
    data class Unavailable(val story: ReaderStory) : ReaderState
}

/** What the reader prints above the text. */
data class ReaderStory(
    val title: String,
    val feedTitle: String,
    val summary: String,
    val url: String,
    val byline: String?,
    val publishedAt: Long,
    /** A stored picture file (or, in previews, a bitmap). */
    val image: Any?,
    val imageWidth: Int?,
    val imageHeight: Int?,
)

/**
 * Clean copies of an edition's stories. They're fetched ahead of time on unmetered networks so
 * the reader works offline, and otherwise on demand when a story is opened.
 */
class ReaderRepository(
    private val db: GazetteDatabase,
    private val extractor: ReaderExtractor,
    private val filesDir: File,
    private val isUnmetered: () -> Boolean,
) {
    private val dao = db.editionDao()

    suspend fun open(editionId: Long, articleId: Long, allowNetwork: Boolean = true): ReaderState {
        var article = dao.getArticle(editionId, articleId) ?: return ReaderState.Missing
        if (article.readerStatus != ReaderStatus.EXTRACTED && allowNetwork) {
            extractInto(article)
            article = dao.getArticle(editionId, articleId) ?: return ReaderState.Missing
        }
        val story = article.toStory()
        // The page's clean copy, or else the full text the feed came with.
        val html = article.readerHtml?.takeIf { article.readerStatus == ReaderStatus.EXTRACTED } ?: article.feedHtml
        return if (html != null) {
            ReaderState.Ready(story, ReaderContent.blocks(html, article.title, article.author))
        } else {
            ReaderState.Unavailable(story)
        }
    }

    /** Fetches every story in an edition that has no clean copy yet. Only on unmetered networks. */
    suspend fun prefetch(editionId: Long): Int {
        if (!isUnmetered()) return 0
        val pending = dao.getArticles(editionId).filter { it.readerStatus == ReaderStatus.PENDING }
        val gate = Semaphore(PARALLEL)
        return coroutineScope {
            pending.map { async { gate.withPermit { extractInto(it) } } }.awaitAll().count { it }
        }
    }

    private suspend fun extractInto(article: EditionArticleEntity): Boolean {
        val story = runCatching { extractor.extract(article.url) }.getOrNull()
        dao.setReader(
            article.editionId,
            article.articleId,
            story?.html,
            if (story != null) ReaderStatus.EXTRACTED else ReaderStatus.FAILED,
            story?.byline,
        )
        return story != null
    }

    private fun EditionArticleEntity.toStory() = ReaderStory(
        title = title,
        feedTitle = feedTitle,
        summary = summary,
        url = url,
        byline = author,
        publishedAt = publishedAt,
        image = imagePath?.let { File(filesDir, it) }?.takeIf(File::exists),
        imageWidth = imageWidth,
        imageHeight = imageHeight,
    )

    private companion object {
        const val PARALLEL = 3
    }
}
