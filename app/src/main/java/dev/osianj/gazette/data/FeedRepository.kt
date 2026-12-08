package dev.osianj.gazette.data

import androidx.room.withTransaction
import dev.osianj.gazette.data.db.ArticleEntity
import dev.osianj.gazette.data.db.FeedEntity
import dev.osianj.gazette.data.db.GazetteDatabase
import dev.osianj.gazette.data.db.PageEntity
import dev.osianj.gazette.fetch.FeedFetcher
import dev.osianj.gazette.fetch.FeedParseException
import dev.osianj.gazette.fetch.FeedParser
import dev.osianj.gazette.fetch.FetchResult
import dev.osianj.gazette.fetch.ParsedFeed
import dev.osianj.gazette.fetch.UrlNormalizer
import dev.osianj.gazette.opml.OpmlFeed
import dev.osianj.gazette.opml.OpmlParser
import dev.osianj.gazette.opml.OpmlWriter
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.InputStream
import java.time.Duration
import java.time.Instant

sealed interface AddFeedResult {
    data class Added(val feed: FeedEntity, val articleCount: Int) : AddFeedResult
    data class AlreadySubscribed(val feed: FeedEntity) : AddFeedResult
    data class Failed(val message: String) : AddFeedResult
}

data class RefreshSummary(
    val updated: Int,
    val unchanged: Int,
    val failed: Int,
    val newArticles: Int,
)

data class ImportSummary(val added: Int, val skipped: Int, val pagesCreated: Int)

/** Pages, feeds and their articles: everything the user subscribes to, and keeping it fresh. */
class FeedRepository(
    private val db: GazetteDatabase,
    private val fetcher: FeedFetcher,
    private val parser: FeedParser,
    private val clock: () -> Instant = Instant::now,
) {
    private val pageDao = db.pageDao()
    private val feedDao = db.feedDao()
    private val articleDao = db.articleDao()

    fun observePages(): Flow<List<PageEntity>> = pageDao.observeAll()
    fun observeFeeds(): Flow<List<FeedEntity>> = feedDao.observeAll()

    // region Pages

    /** Creates a page at the end of the paper; returns null if the name is already taken. */
    suspend fun createPage(name: String): Long? = db.withTransaction {
        val clean = name.trim()
        require(clean.isNotEmpty()) { "Page name can't be empty" }
        if (pageDao.findByName(clean) != null) return@withTransaction null
        pageDao.insert(PageEntity(name = clean, position = pageDao.maxPosition() + 1))
    }

    suspend fun renamePage(pageId: Long, name: String): Boolean = db.withTransaction {
        val clean = name.trim()
        require(clean.isNotEmpty()) { "Page name can't be empty" }
        val page = pageDao.get(pageId) ?: return@withTransaction false
        val clash = pageDao.findByName(clean)
        if (clash != null && clash.id != pageId) return@withTransaction false
        pageDao.update(page.copy(name = clean))
        true
    }

    suspend fun setBreakingEnabled(pageId: Long, enabled: Boolean) {
        pageDao.get(pageId)?.let { pageDao.update(it.copy(breakingEnabled = enabled)) }
    }

    /** [orderedIds] is the full new page order. */
    suspend fun reorderPages(orderedIds: List<Long>) = db.withTransaction {
        val pages = pageDao.getAll().associateBy { it.id }
        pageDao.updateAll(orderedIds.mapIndexedNotNull { i, id -> pages[id]?.copy(position = i + 1) })
    }

    /** Deletes a page; its feeds move to [moveFeedsTo] if given, otherwise they're deleted too. */
    suspend fun deletePage(pageId: Long, moveFeedsTo: Long? = null) = db.withTransaction {
        val page = pageDao.get(pageId) ?: return@withTransaction
        if (moveFeedsTo != null && moveFeedsTo != pageId) {
            var rank = feedDao.maxRank(moveFeedsTo)
            feedDao.updateAll(feedDao.getForPage(pageId).map { it.copy(pageId = moveFeedsTo, rank = ++rank) })
        }
        pageDao.delete(page)
        renumberPages()
    }

    private suspend fun renumberPages() {
        pageDao.updateAll(pageDao.getAll().mapIndexed { i, p -> p.copy(position = i + 1) })
    }

    // endregion

    // region Feeds

    /**
     * Subscribes to [input], which may be a feed URL or a web page that advertises one.
     * The feed is fetched once so it gets a title and today's articles straight away.
     */
    suspend fun addFeed(input: String, pageId: Long): AddFeedResult {
        val url = normaliseInput(input) ?: return AddFeedResult.Failed("That doesn't look like a web address")
        feedDao.findByUrl(url)?.let { return AddFeedResult.AlreadySubscribed(it) }
        val resolved = when (val r = resolveFeed(url)) {
            is Resolution.Found -> r
            is Resolution.NotFound -> return AddFeedResult.Failed(r.message)
        }
        if (resolved.feedUrl != url) {
            feedDao.findByUrl(resolved.feedUrl)?.let { return AddFeedResult.AlreadySubscribed(it) }
        }
        val now = clock()
        return db.withTransaction {
            val feed = FeedEntity(
                url = resolved.feedUrl,
                title = resolved.parsed.title,
                siteUrl = resolved.parsed.siteUrl,
                pageId = pageId,
                rank = feedDao.maxRank(pageId) + 1,
                etag = resolved.etag,
                lastModified = resolved.lastModified,
                lastFetchedAt = now.toEpochMilli(),
                addedAt = now.toEpochMilli(),
            )
            val id = feedDao.insert(feed)
            val inserted = storeArticles(id, resolved.parsed, now)
            AddFeedResult.Added(feed.copy(id = id), inserted)
        }
    }

    suspend fun removeFeed(feedId: Long) = db.withTransaction {
        val feed = feedDao.get(feedId) ?: return@withTransaction
        feedDao.delete(feed)
        renumberFeeds(feed.pageId)
    }

    suspend fun renameFeed(feedId: Long, title: String) {
        val clean = title.trim().takeIf { it.isNotEmpty() } ?: return
        feedDao.get(feedId)?.let { feedDao.update(it.copy(title = clean)) }
    }

    /** [orderedIds] is the page's full new ranking, rank 1 first. */
    suspend fun reorderFeeds(pageId: Long, orderedIds: List<Long>) = db.withTransaction {
        val feeds = feedDao.getForPage(pageId).associateBy { it.id }
        val ordered = orderedIds.mapNotNull { feeds[it] }
        // Any feed missing from the list keeps its relative order at the end.
        val rest = feeds.values.filter { it.id !in orderedIds.toSet() }.sortedBy { it.rank }
        feedDao.updateAll((ordered + rest).mapIndexed { i, f -> f.copy(rank = i + 1) })
    }

    /** Moves a feed to the bottom of another page's ranking. */
    suspend fun moveFeed(feedId: Long, toPageId: Long) = db.withTransaction {
        val feed = feedDao.get(feedId) ?: return@withTransaction
        if (feed.pageId == toPageId) return@withTransaction
        feedDao.update(feed.copy(pageId = toPageId, rank = feedDao.maxRank(toPageId) + 1))
        renumberFeeds(feed.pageId)
    }

    /** Sets the per-edition story cap; null restores the default. */
    suspend fun setArticleCap(feedId: Long, cap: Int?) {
        require(cap == null || cap >= 1) { "Cap must be at least 1" }
        feedDao.get(feedId)?.let { feedDao.update(it.copy(articleCap = cap)) }
    }

    suspend fun setFeedEnabled(feedId: Long, enabled: Boolean) {
        feedDao.get(feedId)?.let { feedDao.update(it.copy(enabled = enabled)) }
    }

    private suspend fun renumberFeeds(pageId: Long) {
        feedDao.updateAll(feedDao.getForPage(pageId).mapIndexed { i, f -> f.copy(rank = i + 1) })
    }

    // endregion

    // region Refresh

    suspend fun refreshAll(): RefreshSummary = coroutineScope {
        val gate = Semaphore(MAX_PARALLEL_FETCHES)
        val results = feedDao.getEnabled()
            .map { feed -> async { gate.withPermit { refreshFeed(feed) } } }
            .awaitAll()
        RefreshSummary(
            updated = results.count { it is FeedRefresh.Updated },
            unchanged = results.count { it == FeedRefresh.Unchanged },
            failed = results.count { it is FeedRefresh.Failed },
            newArticles = results.sumOf { (it as? FeedRefresh.Updated)?.newArticles ?: 0 },
        )
    }

    private sealed interface FeedRefresh {
        data class Updated(val newArticles: Int) : FeedRefresh
        data object Unchanged : FeedRefresh
        data class Failed(val message: String) : FeedRefresh
    }

    private suspend fun refreshFeed(feed: FeedEntity): FeedRefresh {
        val now = clock()
        return when (val result = fetcher.fetch(feed.url, feed.etag, feed.lastModified)) {
            is FetchResult.NotModified -> {
                feedDao.markFetched(feed.id, feed.etag, feed.lastModified, now.toEpochMilli())
                FeedRefresh.Unchanged
            }
            is FetchResult.Failure -> {
                feedDao.markFailed(feed.id, result.message, now.toEpochMilli())
                FeedRefresh.Failed(result.message)
            }
            is FetchResult.Success -> try {
                val parsed = parser.parse(result.body, feed.url)
                db.withTransaction {
                    val inserted = storeArticles(feed.id, parsed, now)
                    feedDao.markFetched(feed.id, result.etag, result.lastModified, now.toEpochMilli())
                    if (feed.title.isBlank() || feed.siteUrl == null) {
                        feedDao.get(feed.id)?.let { current ->
                            feedDao.update(
                                current.copy(
                                    title = current.title.ifBlank { parsed.title },
                                    siteUrl = current.siteUrl ?: parsed.siteUrl,
                                ),
                            )
                        }
                    }
                    FeedRefresh.Updated(inserted)
                }
            } catch (e: FeedParseException) {
                feedDao.markFailed(feed.id, e.message ?: "Couldn't read feed", now.toEpochMilli())
                FeedRefresh.Failed(e.message ?: "")
            }
        }
    }

    /** Inserts new stories (existing guids are left untouched); returns how many were new. */
    private suspend fun storeArticles(feedId: Long, parsed: ParsedFeed, now: Instant): Int {
        val latestAllowed = now.plus(FUTURE_TOLERANCE)
        val entities = parsed.articles
            .sortedByDescending { it.publishedAt ?: now }
            .take(MAX_ARTICLES_PER_FETCH)
            .map { a ->
                val published = a.publishedAt?.takeIf { it <= latestAllowed } ?: now
                ArticleEntity(
                    feedId = feedId,
                    guid = a.guid,
                    url = a.url,
                    canonicalUrl = UrlNormalizer.canonical(a.url),
                    title = a.title,
                    summary = a.summary,
                    contentHtml = a.contentHtml,
                    imageUrl = a.imageUrl,
                    subjectUrl = a.subjectUrl,
                    author = a.author,
                    publishedAt = published.toEpochMilli(),
                    publishedEstimated = a.publishedAt == null,
                    fetchedAt = now.toEpochMilli(),
                )
            }
        val inserted = articleDao.insertAll(entities)
        entities.forEachIndexed { i, e ->
            if (inserted[i] == -1L && e.subjectUrl != null) articleDao.fillSubjectUrl(feedId, e.guid, e.subjectUrl)
        }
        return inserted.count { it != -1L }
    }

    /** Drops stories first seen more than [ARTICLE_RETENTION] ago; editions keep their own copies. */
    suspend fun pruneArticles(): Int =
        articleDao.deleteFetchedBefore(clock().minus(ARTICLE_RETENTION).toEpochMilli())

    // endregion

    // region Discovery

    private sealed interface Resolution {
        data class Found(
            val feedUrl: String,
            val parsed: ParsedFeed,
            val etag: String?,
            val lastModified: String?,
        ) : Resolution

        data class NotFound(val message: String) : Resolution
    }

    private suspend fun resolveFeed(url: String): Resolution {
        val first = when (val r = fetcher.fetch(url)) {
            is FetchResult.Success -> r
            is FetchResult.Failure -> return Resolution.NotFound("Couldn't reach that address (${r.message})")
            FetchResult.NotModified -> return Resolution.NotFound("Unexpected response from server")
        }
        if (!FeedParser.looksLikeHtml(first.body)) {
            return try {
                Resolution.Found(url, parser.parse(first.body, url), first.etag, first.lastModified)
            } catch (e: FeedParseException) {
                Resolution.NotFound(e.message ?: "No feed found at this address")
            }
        }
        // A web page: follow what it advertises, then fall back to conventional paths.
        val pageUrl = first.finalUrl
        val candidates = FeedParser.discoverFeedLinks(first.body, pageUrl)
            .ifEmpty { FeedParser.guessFeedUrls(pageUrl) }
            .take(MAX_DISCOVERY_ATTEMPTS)
        for (candidate in candidates) {
            val r = fetcher.fetch(candidate) as? FetchResult.Success ?: continue
            if (FeedParser.looksLikeHtml(r.body)) continue
            try {
                return Resolution.Found(candidate, parser.parse(r.body, candidate), r.etag, r.lastModified)
            } catch (_: FeedParseException) {
            }
        }
        return Resolution.NotFound("That page doesn't offer an RSS or Atom feed")
    }

    // endregion

    // region OPML

    suspend fun importOpml(input: InputStream): ImportSummary {
        val entries = OpmlParser.parse(input)
        val now = clock().toEpochMilli()
        return db.withTransaction {
            var added = 0
            var skipped = 0
            var pagesCreated = 0
            for (entry in entries) {
                val url = normaliseInput(entry.url)
                if (url == null || feedDao.findByUrl(url) != null) {
                    skipped++
                    continue
                }
                val pageName = entry.category?.trim()?.takeIf { it.isNotEmpty() } ?: DEFAULT_PAGE_NAME
                val pageId = pageDao.findByName(pageName)?.id
                    ?: pageDao.insert(PageEntity(name = pageName, position = pageDao.maxPosition() + 1))
                        .also { pagesCreated++ }
                feedDao.insert(
                    FeedEntity(
                        url = url,
                        title = entry.title.orEmpty(),
                        siteUrl = entry.siteUrl,
                        pageId = pageId,
                        rank = feedDao.maxRank(pageId) + 1,
                        addedAt = now,
                    ),
                )
                added++
            }
            ImportSummary(added, skipped, pagesCreated)
        }
    }

    suspend fun exportOpml(): String {
        val feedsByPage = feedDao.getAll().groupBy { it.pageId }
        val sections = pageDao.getAll().map { page ->
            OpmlWriter.Section(
                name = page.name,
                feeds = feedsByPage[page.id].orEmpty().sortedBy { it.rank }.map {
                    OpmlFeed(url = it.url, title = it.title.ifBlank { null }, siteUrl = it.siteUrl, category = page.name)
                },
            )
        }
        return OpmlWriter.write(sections)
    }

    // endregion

    companion object {
        const val DEFAULT_PAGE_NAME = "News"
        const val MAX_PARALLEL_FETCHES = 4
        const val MAX_ARTICLES_PER_FETCH = 50
        private const val MAX_DISCOVERY_ATTEMPTS = 6
        private val FUTURE_TOLERANCE: Duration = Duration.ofHours(1)
        val ARTICLE_RETENTION: Duration = Duration.ofDays(14)

        /** Trims, adds https:// when no scheme was typed, and rejects non-http(s) input. */
        fun normaliseInput(input: String): String? {
            val trimmed = input.trim()
            if (trimmed.isEmpty() || ' ' in trimmed) return null
            val withScheme = if ("://" in trimmed) trimmed else "https://$trimmed"
            val url = withScheme.toHttpUrlOrNull() ?: return null
            if (!url.host.contains('.') && url.host != "localhost" && !url.host[0].isDigit()) return null
            return url.toString()
        }
    }
}
