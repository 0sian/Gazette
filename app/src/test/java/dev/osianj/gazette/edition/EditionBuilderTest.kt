package dev.osianj.gazette.edition

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.osianj.gazette.data.AddFeedResult
import dev.osianj.gazette.data.FeedRepository
import dev.osianj.gazette.data.db.GazetteDatabase
import dev.osianj.gazette.engine.EditionCodec
import dev.osianj.gazette.engine.LayoutConfig
import dev.osianj.gazette.engine.Template
import dev.osianj.gazette.fetch.FeedFetcher
import dev.osianj.gazette.fetch.FeedParser
import dev.osianj.gazette.fetch.ImageFetcher
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EditionBuilderTest {

    @get:Rule val files = TemporaryFolder()

    private lateinit var db: GazetteDatabase
    private lateinit var server: MockWebServer
    private lateinit var repo: FeedRepository
    private lateinit var builder: EditionBuilder
    private val day1: Instant = Instant.parse("2026-12-08T05:30:00Z")
    private var now = day1
    private val config = LayoutConfig()

    private data class Item(val slug: String, val title: String, val publishedAt: Instant, val image: String? = null, val description: String? = null, val content: String? = null)

    private val items = mutableListOf<Item>()
    private val routes = mutableMapOf<String, (RecordedRequest) -> MockResponse>()
    private val requested = mutableListOf<String>()

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), GazetteDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        server = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    synchronized(requested) { requested += request.path!! }
                    return routes[request.path]?.invoke(request) ?: MockResponse().setResponseCode(404)
                }
            }
            start()
        }
        val client = FeedFetcher.defaultClient()
        repo = FeedRepository(db, FeedFetcher(client), FeedParser(), clock = { now })
        builder = EditionBuilder(db, repo, ImageFetcher(client), files.root, zone = { ZoneOffset.UTC })

        routes["/feed"] = { MockResponse().setBody(feedXml()).setHeader("Content-Type", "application/rss+xml") }
        routes["/img/small.png"] = { png(200, 120) }
        routes["/img/large.png"] = { png(1200, 700) }
        routes["/img/wide.png"] = { png(800, 450) }
        routes["/img/huge.png"] = { png(2800, 1600) }
        routes["/a/bridge"] = { html("""<meta property="og:image" content="/img/large.png">""") }
        routes["/a/library"] = { html("""<meta name="twitter:image" content="${url("/img/wide.png")}">""") }

        items += Item("bridge", "Harbour bridge reopens after lengthy repairs", day1 - hours(2), image = "/img/small.png")
        items += Item("library", "Library extends weekend opening hours", day1 - hours(3))
        items += Item("lanes", "Council approves new cycle lanes downtown", day1 - hours(4))
        items += Item("orchestra", "Orchestra announces winter concert season", day1 - hours(5))
        items += Item("ancient", "Museum restores medieval tapestry", day1 - hours(30))
    }

    @After fun tearDown() {
        db.close()
        server.shutdown()
    }

    @Test fun printsASnapshotWithLocalPictures() = runBlocking {
        subscribe()
        val result = builder.generate(now, config) as GenerateResult.Printed
        assertEquals(4, result.stories)

        val edition = db.editionDao().get(result.editionId)!!
        assertEquals("2026-12-08", edition.date)
        assertEquals(1, edition.number)
        assertEquals((day1 - hours(24)).toEpochMilli(), edition.windowStart)
        val layout = EditionCodec.decode(edition.layoutJson!!)
        val articles = db.editionDao().getArticles(edition.id).associateBy { it.title }

        // The feed's thumbnail is too small for the lead, so the story page's og:image is used.
        val lead = layout.slots.first { it.template.isLead }
        val bridge = articles.getValue("Harbour bridge reopens after lengthy repairs")
        assertEquals(bridge.articleId, lead.articleId)
        assertEquals(Template.LEAD_IMAGE, lead.template)
        assertEquals(1200, bridge.imageWidth)
        assertEquals(1200, decodedWidth(File(files.root, bridge.imagePath!!)))
        assertTrue("/a/bridge" in requested)

        // No picture anywhere: printed as text, and nothing saved.
        assertNull(articles.getValue("Council approves new cycle lanes downtown").imagePath)
        assertFalse(articles.containsKey("Museum restores medieval tapestry"))

        // Every picture the paper shows is on disk; nothing points at the network.
        layout.slots.filter { it.template.hasImage }.forEach { slot ->
            val stored = articles.values.first { it.articleId == slot.articleId }
            assertTrue(File(files.root, stored.imagePath!!).exists())
        }
        val dir = File(files.root, EditionBuilder.editionDir(edition.generatedAt))
        assertEquals(articles.values.mapNotNull { it.imagePath }.size, dir.listFiles()!!.size)
    }

    @Test fun nextDayPrintsOnlyNewStories() = runBlocking {
        subscribe()
        builder.generate(now, config)

        now = day1 + hours(24)
        assertEquals(GenerateResult.NothingNew, builder.generate(now, config))

        items += Item("ferry", "Ferry timetable changes for the holidays", now - hours(1), image = "/img/huge.png")
        val second = builder.generate(now, config) as GenerateResult.Printed
        val edition = db.editionDao().get(second.editionId)!!
        assertEquals(2, edition.number)
        assertEquals(day1.toEpochMilli(), edition.windowStart)
        val printed = db.editionDao().getArticles(edition.id)
        assertEquals(listOf("Ferry timetable changes for the holidays"), printed.map { it.title })
        // Downscaled on the way in.
        assertEquals(ImageFetcher.MAX_WIDTH, printed.single().imageWidth)
    }

    @Test fun eachDayIsPrintedOnce() = runBlocking {
        subscribe()
        val first = builder.generate(now, config) as GenerateResult.Printed
        val printed = db.editionDao().getArticles(first.editionId).map { it.title }.toSet()

        // Later the same day, with news breaking: the paper is already out and stays as it was.
        now += hours(6)
        items += Item("market", "Christmas market opens in the square", now - hours(1))
        requested.clear()
        assertEquals(GenerateResult.AlreadyPrinted(first.editionId), builder.generate(now, config))
        assertTrue("no fetching for a paper that's out", requested.isEmpty())
        assertEquals(printed, db.editionDao().getArticles(first.editionId).map { it.title }.toSet())

        // The new story waits for tomorrow's paper.
        now = day1 + hours(24)
        val next = builder.generate(now, config) as GenerateResult.Printed
        assertTrue(db.editionDao().getArticles(next.editionId).any { it.title == "Christmas market opens in the square" })
    }

    @Test fun keepsSevenDaysOfEditions() = runBlocking {
        subscribe()
        repeat(9) { day ->
            now = day1 + hours(24L * day)
            items += Item("day$day", "Daily bulletin number ${"abcdefghij"[day]} unique${day}words here", now - hours(1))
            builder.generate(now, config)
        }
        val dates = db.editionDao().getOlderThan("9999-01-01").map { it.date }.sorted()
        assertEquals((2..8).map { "2026-12-%02d".format(8 + it) }, dates)
        val dirs = File(files.root, EditionBuilder.EDITIONS_DIR).listFiles()!!.map { it.name }.toSet()
        val expected = db.editionDao().allGeneratedAt().map { it.toString() }.toSet()
        assertTrue(dirs.all { it in expected })
    }

    @Test fun aShareImageUsedByEveryStoryIsDropped() = runBlocking {
        // Like a site whose pages all share one banner as og:image.
        items.clear()
        listOf("alpha", "beta", "gamma").forEachIndexed { i, slug ->
            routes["/a/$slug"] = { html("""<meta property="og:image" content="/img/large.png">""") }
            items += Item(slug, "Story $slug about something entirely different number $i", day1 - hours(1L + i))
        }
        items += Item("own", "A story with its own wide picture of the harbour", day1 - hours(5), image = "/img/wide.png")
        subscribe(expectImage = false)
        val result = builder.generate(now, config) as GenerateResult.Printed
        val articles = db.editionDao().getArticles(result.editionId)
        val pictured = articles.filter { it.imagePath != null }.map { it.title }
        assertEquals(listOf("A story with its own wide picture of the harbour"), pictured)
        val dir = File(files.root, EditionBuilder.editionDir(now.toEpochMilli()))
        assertEquals(1, dir.listFiles()!!.size)
    }

    @Test fun dealAlertsUseEachGamesOwnPicture() = runBlocking {
        // Like IsThereAnyDeal: every notification page shares one banner, but each item's
        // description opens with a link to the game's own page, which has its own art.
        items.clear()
        listOf("harbour-hero", "lighthouse-keeper", "tidal-racer").forEachIndexed { i, slug ->
            val name = slug.split('-').joinToString(" ") { it.replaceFirstChar(Char::uppercase) }
            routes["/a/n/$slug"] = { html("""<meta property="og:image" content="/img/large.png">""") }
            routes["/game/$slug/"] = { html("""<meta property="og:image" content="/img/game-$slug.png">""") }
            routes["/img/game-$slug.png"] = { png(800, 450, shade = 40 + i * 50) }
            items += Item(
                "n/$slug", if (i == 0) "$name and 2 more" else name, day1 - hours(1L + i),
                description = """<div><a href="${url("/game/$slug/")}">$name</a><div>Historical low: £1.99</div></div>""",
            )
        }
        subscribe(expectImage = false)
        val result = builder.generate(now, config) as GenerateResult.Printed
        val articles = db.editionDao().getArticles(result.editionId)
        val pictured = articles.filter { it.imagePath != null }
        assertTrue("the lead has a picture", pictured.isNotEmpty())
        // Each is the game's own 800px art, never the notification pages' shared 1200px banner.
        pictured.forEach { assertEquals(800, decodedWidth(File(files.root, it.imagePath!!))) }
        assertEquals(pictured.size, pictured.map { File(files.root, it.imagePath!!).readBytes().contentHashCode() }.toSet().size)
    }

    @Test fun aFeedsFullTextIsKeptForTheReader() = runBlocking {
        val full = "<p>${"The library will now open on Saturdays and Sundays from nine until five. ".repeat(10)}</p>"
        items[1] = items[1].copy(content = full)
        items[2] = items[2].copy(content = "<p>Just a teaser.</p>")
        subscribe()
        val printed = builder.generate(now, config) as GenerateResult.Printed
        val articles = db.editionDao().getArticles(printed.editionId).associateBy { it.title }
        assertTrue(articles.getValue("Library extends weekend opening hours").feedHtml!!.contains("open on Saturdays"))
        assertNull("a teaser isn't worth keeping", articles.getValue("Council approves new cycle lanes downtown").feedHtml)
    }

    @Test fun noFeedsMeansNoEdition() = runBlocking {
        assertEquals(GenerateResult.NoFeeds, builder.generate(now, config))
    }

    @Test fun freshnessWindowIsOneToTwoDays() {
        val t = Instant.parse("2026-12-10T05:30:00Z")
        assertEquals((t - hours(24)).toEpochMilli(), EditionBuilder.windowStart(null, t))
        assertEquals((t - hours(30)).toEpochMilli(), EditionBuilder.windowStart((t - hours(30)).toEpochMilli(), t))
        assertEquals((t - hours(48)).toEpochMilli(), EditionBuilder.windowStart((t - hours(200)).toEpochMilli(), t))
        assertEquals((t - hours(24)).toEpochMilli(), EditionBuilder.windowStart((t - hours(3)).toEpochMilli(), t))
    }

    @Test fun shareImageSkipsTrackersAndResolvesRelativeUrls() {
        routes["/a/tracked"] = {
            html("""<meta property="og:image" content="https://pixel.example/track.gif?1x1"><meta name="twitter:image" content="pics/real.jpg">""")
        }
        val fetcher = ImageFetcher(FeedFetcher.defaultClient())
        assertEquals(url("/a/pics/real.jpg"), fetcher.shareImageUrl(url("/a/tracked")))
        assertNull(fetcher.shareImageUrl(url("/missing")))
    }

    // region helpers

    private fun subscribe(expectImage: Boolean = true) = runBlocking {
        val page = repo.createPage("News")!!
        assertTrue(repo.addFeed(url("/feed"), page) is AddFeedResult.Added)
        if (expectImage) {
            val stored = db.articleDao().getPublishedSince(0).associateBy { it.title }
            assertNotNull("feed image parsed", stored.getValue("Harbour bridge reopens after lengthy repairs").imageUrl)
        }
    }

    private fun feedXml(): String {
        val rfc = DateTimeFormatter.RFC_1123_DATE_TIME
        val entries = items.joinToString("\n") { item ->
            val image = item.image?.let { """<enclosure url="${url(it)}" type="image/png" length="1000"/>""" } ?: ""
            """
            <item>
              <title>${item.title}</title>
              <link>${url("/a/${item.slug}")}</link>
              <guid>${item.slug}</guid>
              <description><![CDATA[${item.description ?: "${item.title}. More details about this story follow in the full report from our correspondent."}]]></description>
              <pubDate>${ZonedDateTime.ofInstant(item.publishedAt, ZoneOffset.UTC).format(rfc)}</pubDate>
              $image
              ${item.content?.let { "<content:encoded><![CDATA[$it]]></content:encoded>" } ?: ""}
            </item>
            """.trimIndent()
        }
        return """<?xml version="1.0" encoding="UTF-8"?>
            <rss version="2.0" xmlns:content="http://purl.org/rss/1.0/modules/content/"><channel><title>Town Crier</title><link>${url("/")}</link><description>Local news</description>
            $entries
            </channel></rss>"""
    }

    private fun url(path: String) = server.url(path).toString()

    private fun html(head: String) = MockResponse()
        .setBody("<!doctype html><html><head><title>Story</title>$head</head><body><p>Story text.</p></body></html>")
        .setHeader("Content-Type", "text/html; charset=utf-8")

    private fun png(width: Int, height: Int, shade: Int = 90): MockResponse {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(shade, 120, 150)) }
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        return MockResponse().setBody(Buffer().write(out.toByteArray())).setHeader("Content-Type", "image/png")
    }

    private fun decodedWidth(file: File) = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        .also { BitmapFactory.decodeFile(file.path, it) }.outWidth

    private fun hours(n: Long) = Duration.ofHours(n)

    // endregion
}
