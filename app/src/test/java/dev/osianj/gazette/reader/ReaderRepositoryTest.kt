package dev.osianj.gazette.reader

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.osianj.gazette.TestResources
import dev.osianj.gazette.data.db.EditionArticleEntity
import dev.osianj.gazette.data.db.EditionEntity
import dev.osianj.gazette.data.db.GazetteDatabase
import dev.osianj.gazette.data.db.ReaderStatus
import dev.osianj.gazette.fetch.FeedFetcher
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ReaderRepositoryTest {
    @get:Rule val files = TemporaryFolder()

    private lateinit var db: GazetteDatabase
    private lateinit var server: MockWebServer
    private var unmetered = true
    private lateinit var reader: ReaderRepository
    private var editionId = 0L
    private val hits = mutableListOf<String>()

    @Before fun setUp() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), GazetteDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        server = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    synchronized(hits) { hits += request.path!! }
                    return when (request.path) {
                        "/bridge" -> MockResponse().setBody(TestResources.text("reader/sibling-blocks.html")).setHeader("Content-Type", "text/html")
                        "/rates" -> MockResponse().setBody(TestResources.text("reader/paywall.html")).setHeader("Content-Type", "text/html")
                        else -> MockResponse().setResponseCode(404)
                    }
                }
            }
            start()
        }
        reader = ReaderRepository(db, ReaderExtractor(FeedFetcher.defaultClient()), files.root) { unmetered }
        editionId = db.editionDao().upsert(EditionEntity(date = "2026-12-08", generatedAt = 1, windowStart = 0, windowEnd = 1))
        db.editionDao().insertArticles(
            listOf(
                story(1, "/bridge", "Harbour bridge reopens after two years of repairs"),
                story(2, "/rates", "Markets brace for rate decision"),
                story(3, "/gone", "A story whose page has vanished"),
                story(4, "/gone", "A paywalled story the feed printed in full").copy(feedHtml = FEED_COPY),
                story(5, "/bridge", "A story the feed printed in full").copy(feedHtml = FEED_COPY),
            ),
        )
    }

    @After fun tearDown() {
        db.close()
        server.shutdown()
    }

    private fun story(id: Long, path: String, title: String) = EditionArticleEntity(
        editionId = editionId, articleId = id, feedId = 1, feedTitle = "Town Crier", title = title,
        summary = "Summary of $title.", url = server.url(path).toString(), canonicalUrl = path, publishedAt = 0,
    )

    private companion object {
        val FEED_COPY = "<p>The feed's own copy of the story.</p>" + "<p>${"More of the story, as the feed sent it. ".repeat(20)}</p>"
    }

    @Test fun opensACleanCopyAndKeepsIt() = runBlocking {
        val ready = reader.open(editionId, 1) as ReaderState.Ready
        assertEquals("Jane Doe and Raj Patel", ready.story.byline)
        assertTrue(ready.blocks.first().plainText().startsWith("The harbour bridge reopened"))
        assertEquals(ReaderStatus.EXTRACTED, db.editionDao().getArticle(editionId, 1)!!.readerStatus)

        // Second time it's read from the database, not the network.
        hits.clear()
        assertTrue(reader.open(editionId, 1, allowNetwork = false) is ReaderState.Ready)
        assertTrue(hits.isEmpty())
    }

    @Test fun paywallsAndDeadPagesFallBackToTheSummary() = runBlocking {
        val teaser = reader.open(editionId, 2) as ReaderState.Unavailable
        assertEquals("Summary of Markets brace for rate decision.", teaser.story.summary)
        assertTrue(reader.open(editionId, 3) is ReaderState.Unavailable)
        assertEquals(ReaderStatus.FAILED, db.editionDao().getArticle(editionId, 3)!!.readerStatus)
        assertTrue(reader.open(editionId, 99) is ReaderState.Missing)
    }

    @Test fun theFeedsFullTextStandsInWhenThePageCantBeRead() = runBlocking {
        val ready = reader.open(editionId, 4) as ReaderState.Ready
        assertEquals("The feed's own copy of the story.", ready.blocks.first().plainText())
        // Offline it's there too.
        assertTrue(reader.open(editionId, 4, allowNetwork = false) is ReaderState.Ready)
    }

    @Test fun aReadablePageIsPreferredToTheFeedsCopy() = runBlocking {
        val ready = reader.open(editionId, 5) as ReaderState.Ready
        assertTrue(ready.blocks.first().plainText().startsWith("The harbour bridge reopened"))
    }

    @Test fun prefetchOnlyOnUnmeteredNetworks() = runBlocking {
        unmetered = false
        assertEquals(0, reader.prefetch(editionId))
        assertTrue(hits.isEmpty())

        unmetered = true
        assertEquals(2, reader.prefetch(editionId))
        val statuses = db.editionDao().getArticles(editionId).associate { it.articleId to it.readerStatus }
        assertEquals(
            mapOf(1L to ReaderStatus.EXTRACTED, 2L to ReaderStatus.FAILED, 3L to ReaderStatus.FAILED, 4L to ReaderStatus.FAILED, 5L to ReaderStatus.EXTRACTED),
            statuses,
        )
        // Failed stories aren't retried by the next prefetch (opening one retries it on demand).
        hits.clear()
        reader.prefetch(editionId)
        assertTrue(hits.isEmpty())
    }
}
