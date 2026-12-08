package dev.osianj.gazette.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.osianj.gazette.TestResources
import dev.osianj.gazette.data.db.GazetteDatabase
import dev.osianj.gazette.fetch.FeedFetcher
import dev.osianj.gazette.fetch.FeedParser
import dev.osianj.gazette.opml.OpmlParser
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Duration
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
class FeedRepositoryTest {

    private lateinit var db: GazetteDatabase
    private lateinit var server: MockWebServer
    private lateinit var repo: FeedRepository
    private var now = Instant.parse("2026-12-08T08:00:00Z")

    /** path → response factory; anything unmapped is a 404. */
    private val routes = mutableMapOf<String, (RecordedRequest) -> MockResponse>()

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), GazetteDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        server = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse =
                    routes[request.path]?.invoke(request) ?: MockResponse().setResponseCode(404)
            }
            start()
        }
        repo = FeedRepository(db, FeedFetcher(FeedFetcher.defaultClient()), FeedParser(), clock = { now })
    }

    @After fun tearDown() {
        db.close()
        server.shutdown()
    }

    private fun url(path: String) = server.url(path).toString()
    private fun xml(body: String) = MockResponse().setBody(body).setHeader("Content-Type", "application/xml")
    private fun page(name: String) = runBlocking { repo.createPage(name)!! }
    private suspend fun articlesOf(feedId: Long) = db.articleDao().getPublishedSince(0).filter { it.feedId == feedId }

    @Test fun addFeedDirectly() = runBlocking {
        routes["/rss"] = { xml(TestResources.text("feeds/rss2.xml")) }
        val tech = page("Tech")
        val added = repo.addFeed(url("/rss"), tech) as AddFeedResult.Added
        assertEquals("The Example & Co. Tech Desk", added.feed.title)
        assertEquals(1, added.feed.rank)
        assertEquals(3, added.articleCount)

        val stored = articlesOf(added.feed.id).associateBy { it.guid }
        val undated = stored.getValue("https://www.example.com/undated")
        assertTrue(undated.publishedEstimated)
        assertEquals(now.toEpochMilli(), undated.publishedAt)
        assertEquals("example.com/2026/12/08/chip", stored.getValue("example-1001").canonicalUrl)

        assertTrue(repo.addFeed(url("/rss"), tech) is AddFeedResult.AlreadySubscribed)
    }

    @Test fun addFeedDiscoversFromWebPage() = runBlocking {
        routes["/blog"] = { MockResponse().setBody(TestResources.text("feeds/page.html")).setHeader("Content-Type", "text/html") }
        routes["/feed.xml"] = { xml(TestResources.text("feeds/atom.xml")) }
        val added = repo.addFeed(url("/blog"), page("Finance")) as AddFeedResult.Added
        assertEquals(url("/feed.xml"), added.feed.url)
        assertEquals("Atom Finance Weekly", added.feed.title)
    }

    @Test fun addFeedReportsMissingFeed() = runBlocking {
        routes["/nofeed"] = { MockResponse().setBody("<!DOCTYPE html><html><body>hi</body></html>") }
        val result = repo.addFeed(url("/nofeed"), page("Tech"))
        assertTrue(result.toString(), result is AddFeedResult.Failed)
        assertTrue(db.feedDao().getAll().isEmpty())
    }

    @Test fun addFeedRejectsNonsense() = runBlocking {
        assertTrue(repo.addFeed("not a url", page("Tech")) is AddFeedResult.Failed)
    }

    @Test fun refreshInsertsOnlyNewStoriesAndUsesValidators() = runBlocking {
        var body = TestResources.text("feeds/rss2.xml")
        var serveNotModified = false
        routes["/rss"] = { req ->
            if (serveNotModified && req.getHeader("If-None-Match") == "\"v1\"") {
                MockResponse().setResponseCode(304)
            } else {
                xml(body).setHeader("ETag", "\"v1\"")
            }
        }
        val feed = (repo.addFeed(url("/rss"), page("Tech")) as AddFeedResult.Added).feed

        // Same content again: nothing new.
        now = now.plus(Duration.ofHours(1))
        assertEquals(RefreshSummary(updated = 1, unchanged = 0, failed = 0, newArticles = 0), repo.refreshAll())

        // A new story appears, one future-dated (clamped to now).
        body = body.replaceFirst(
            "<item>",
            """<item><title>Brand new</title><link>https://www.example.com/new</link><pubDate>Fri, 01 Jan 2027 00:00:00 GMT</pubDate></item><item>""",
        )
        assertEquals(1, repo.refreshAll().newArticles)
        val fresh = articlesOf(feed.id).first { it.title == "Brand new" }
        assertEquals(now.toEpochMilli(), fresh.publishedAt)

        // Server now honours the ETag.
        serveNotModified = true
        assertEquals(1, repo.refreshAll().unchanged)
        assertEquals("\"v1\"", db.feedDao().get(feed.id)!!.etag)
    }

    @Test fun refreshFailureIsRecordedAndClearedOnRecovery() = runBlocking {
        var healthy = true
        routes["/rss"] = { if (healthy) xml(TestResources.text("feeds/rss2.xml")) else MockResponse().setResponseCode(500) }
        val feed = (repo.addFeed(url("/rss"), page("Tech")) as AddFeedResult.Added).feed
        healthy = false
        assertEquals(1, repo.refreshAll().failed)
        assertEquals("HTTP 500", db.feedDao().get(feed.id)!!.lastError)
        healthy = true
        repo.refreshAll()
        assertNull(db.feedDao().get(feed.id)!!.lastError)
    }

    @Test fun refreshFillsTitleForImportedFeeds() = runBlocking {
        routes["/atom"] = { xml(TestResources.text("feeds/atom.xml")) }
        val opml = """<opml version="2.0"><body><outline type="rss" xmlUrl="${url("/atom")}"/></body></opml>"""
        repo.importOpml(opml.byteInputStream())
        assertEquals("", db.feedDao().getAll().single().title)
        repo.refreshAll()
        val feed = db.feedDao().getAll().single()
        assertEquals("Atom Finance Weekly", feed.title)
        assertEquals("https://finance.example.org/", feed.siteUrl)
    }

    @Test fun refreshFillsInSubjectLinksForStoriesAlreadyStored() = runBlocking {
        val item = """<rss version="2.0"><channel><title>Deals</title><link>${url("/")}</link>
            <item><title>Harbour Hero and 2 more</title><link>${url("/n/1")}</link><guid>n1</guid>
            <description><![CDATA[<a href="${url("/game/harbour-hero/")}">Harbour Hero</a> £1.99]]></description></item>
            </channel></rss>"""
        routes["/deals"] = { xml(item) }
        assertTrue(repo.addFeed(url("/deals"), page("Deals")) is AddFeedResult.Added)
        // As if stored by a version that didn't know about subject links.
        db.openHelper.writableDatabase.execSQL("UPDATE articles SET subjectUrl = NULL")
        repo.refreshAll()
        assertEquals(url("/game/harbour-hero/"), db.articleDao().getPublishedSince(0).single().subjectUrl)
    }

    @Test fun opmlImportCreatesPagesInOrderAndSkipsDuplicates() = runBlocking {
        val first = repo.importOpml(TestResources.stream("opml/nested.opml"))
        assertEquals(ImportSummary(added = 6, skipped = 0, pagesCreated = 5), first)
        val pages = db.pageDao().getAll()
        assertEquals(listOf("Tech", "Mobile", "Finance", "News", "Space"), pages.map { it.name })
        val tech = db.feedDao().getForPage(pages[0].id)
        assertEquals(listOf("Ars Technica", "The Verge"), tech.map { it.title })
        assertEquals(listOf(1, 2), tech.map { it.rank })

        val second = repo.importOpml(TestResources.stream("opml/nested.opml"))
        assertEquals(ImportSummary(added = 0, skipped = 6, pagesCreated = 0), second)
    }

    @Test fun opmlExportRoundTrips() = runBlocking {
        repo.importOpml(TestResources.stream("opml/nested.opml"))
        val exported = OpmlParser.parse(repo.exportOpml().byteInputStream())
        assertEquals(6, exported.size)
        assertEquals(listOf("Tech", "Tech", "Mobile", "Finance", "News", "Space"), exported.map { it.category })
    }

    @Test fun reorderMoveAndDeleteKeepRanksContiguous() = runBlocking {
        repo.importOpml(TestResources.stream("opml/nested.opml"))
        val pages = db.pageDao().getAll().associateBy { it.name }
        val techId = pages.getValue("Tech").id
        val (ars, verge) = db.feedDao().getForPage(techId)

        repo.reorderFeeds(techId, listOf(verge.id, ars.id))
        assertEquals(listOf(verge.id, ars.id), db.feedDao().getForPage(techId).map { it.id })

        val mobileId = pages.getValue("Mobile").id
        repo.moveFeed(verge.id, mobileId)
        assertEquals(listOf(1), db.feedDao().getForPage(techId).map { it.rank })
        assertEquals(listOf(1, 2), db.feedDao().getForPage(mobileId).map { it.rank })
        assertEquals(verge.id, db.feedDao().getForPage(mobileId).last().id)

        repo.deletePage(mobileId, moveFeedsTo = techId)
        assertEquals(3, db.feedDao().getForPage(techId).size)
        assertEquals(listOf(1, 2, 3), db.feedDao().getForPage(techId).map { it.rank })
        assertEquals((1..4).toList(), db.pageDao().getAll().map { it.position })

        repo.deletePage(pages.getValue("Finance").id)
        assertTrue(db.feedDao().getAll().none { it.title == "FT & Markets" })
    }

    @Test fun pageNamesAreUniqueIgnoringCase() = runBlocking {
        val tech = page("Tech")
        assertNull(repo.createPage("tech"))
        val finance = page("Finance")
        assertFalse(repo.renamePage(finance, "TECH"))
        assertTrue(repo.renamePage(tech, "Technology"))
        repo.reorderPages(listOf(finance, tech))
        assertEquals(listOf("Finance", "Technology"), db.pageDao().getAll().map { it.name })
    }

    @Test fun articleCapAndBreakingToggle() = runBlocking {
        routes["/rss"] = { xml(TestResources.text("feeds/rss2.xml")) }
        val tech = page("Tech")
        val feed = (repo.addFeed(url("/rss"), tech) as AddFeedResult.Added).feed
        repo.setArticleCap(feed.id, 2)
        assertEquals(2, db.feedDao().get(feed.id)!!.articleCap)
        repo.setArticleCap(feed.id, null)
        assertNull(db.feedDao().get(feed.id)!!.articleCap)
        repo.setBreakingEnabled(tech, true)
        assertTrue(db.pageDao().get(tech)!!.breakingEnabled)
    }

    @Test fun pruneDropsOldArticles() = runBlocking {
        routes["/rss"] = { xml(TestResources.text("feeds/rss2.xml")) }
        val feed = (repo.addFeed(url("/rss"), page("Tech")) as AddFeedResult.Added).feed
        now = now.plus(Duration.ofDays(15))
        assertEquals(3, repo.pruneArticles())
        assertEquals(0, articlesOf(feed.id).size)
        assertNotNull(db.feedDao().get(feed.id))
    }

    @Test fun inputNormalisation() {
        assertEquals("https://example.com/feed", FeedRepository.normaliseInput(" example.com/feed "))
        assertEquals("http://example.com/", FeedRepository.normaliseInput("http://example.com"))
        assertNull(FeedRepository.normaliseInput("hello world"))
        assertNull(FeedRepository.normaliseInput("ftp://example.com"))
        assertNull(FeedRepository.normaliseInput("justaword"))
    }
}
