package dev.osianj.gazette.fetch

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class FeedFetcherTest {

    private lateinit var server: MockWebServer
    private val fetcher = FeedFetcher(FeedFetcher.defaultClient())

    @Before fun setUp() {
        server = MockWebServer().apply { start() }
    }

    @After fun tearDown() = server.shutdown()

    @Test fun successReturnsBodyAndValidators() = runTest {
        server.enqueue(
            MockResponse().setBody("<rss/>")
                .setHeader("Content-Type", "application/rss+xml; charset=utf-8")
                .setHeader("ETag", "\"abc\"")
                .setHeader("Last-Modified", "Tue, 08 Dec 2026 06:00:00 GMT"),
        )
        val result = fetcher.fetch(server.url("/feed").toString()) as FetchResult.Success
        assertEquals("<rss/>", result.body)
        assertEquals("\"abc\"", result.etag)
        assertEquals("Tue, 08 Dec 2026 06:00:00 GMT", result.lastModified)
        val request = server.takeRequest()
        assertTrue(request.getHeader("User-Agent")!!.startsWith("Gazette/"))
        assertNull(request.getHeader("If-None-Match"))
    }

    @Test fun sendsConditionalHeadersAndHandles304() = runTest {
        server.enqueue(MockResponse().setResponseCode(304))
        val result = fetcher.fetch(server.url("/feed").toString(), etag = "\"abc\"", lastModified = "Mon, 07 Dec 2026 00:00:00 GMT")
        assertEquals(FetchResult.NotModified, result)
        val request = server.takeRequest()
        assertEquals("\"abc\"", request.getHeader("If-None-Match"))
        assertEquals("Mon, 07 Dec 2026 00:00:00 GMT", request.getHeader("If-Modified-Since"))
    }

    @Test fun httpErrorIsFailure() = runTest {
        server.enqueue(MockResponse().setResponseCode(503))
        val result = fetcher.fetch(server.url("/feed").toString()) as FetchResult.Failure
        assertEquals(503, result.httpCode)
    }

    @Test fun connectionFailureIsFailure() = runTest {
        val url = server.url("/feed").toString()
        server.shutdown()
        assertTrue(fetcher.fetch(url) is FetchResult.Failure)
    }

    @Test fun invalidUrlIsFailure() = runTest {
        assertTrue(fetcher.fetch("not a url") is FetchResult.Failure)
    }

    @Test fun oversizedBodyRejected() = runTest {
        val big = Buffer().write(ByteArray((FeedFetcher.MAX_BYTES + 10).toInt()) { 'a'.code.toByte() })
        server.enqueue(MockResponse().setBody(big))
        val result = fetcher.fetch(server.url("/feed").toString()) as FetchResult.Failure
        assertTrue(result.message.contains("5 MB"))
    }

    @Test fun charsetFromXmlPrologWhenHeaderSilent() {
        val xml = "<?xml version=\"1.0\" encoding=\"ISO-8859-1\"?><rss><title>Café</title></rss>"
        val bytes = xml.toByteArray(Charsets.ISO_8859_1)
        assertTrue(FeedFetcher.decode(bytes, "text/xml").contains("Café"))
    }

    @Test fun headerCharsetWins() {
        val bytes = "<rss>Café</rss>".toByteArray(Charsets.ISO_8859_1)
        assertTrue(FeedFetcher.decode(bytes, "text/xml; charset=iso-8859-1").contains("Café"))
    }

    @Test fun utf8BomStripped() {
        val bytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "<rss/>".toByteArray()
        assertEquals("<rss/>", FeedFetcher.decode(bytes, null))
    }
}
