package dev.osianj.gazette.fetch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UrlNormalizerTest {

    @Test fun schemeWwwAndTrailingSlashIgnored() {
        assertEquals(
            UrlNormalizer.canonical("https://www.Example.com/story/"),
            UrlNormalizer.canonical("http://example.com/story"),
        )
    }

    @Test fun trackingParamsAndFragmentStripped() {
        assertEquals(
            "example.com/a/b?id=7",
            UrlNormalizer.canonical("https://example.com/a/b?utm_source=rss&id=7&fbclid=xyz#comments"),
        )
    }

    @Test fun meaningfulParamsKeptAndSorted() {
        assertEquals(
            UrlNormalizer.canonical("https://example.com/?p=2&cat=1"),
            UrlNormalizer.canonical("https://example.com/?cat=1&p=2"),
        )
    }

    @Test fun differentPathsDiffer() {
        assert(UrlNormalizer.canonical("https://example.com/a") != UrlNormalizer.canonical("https://example.com/b"))
    }

    @Test fun resolveRelativeAndProtocolRelative() {
        assertEquals("https://example.com/img/a.png", UrlNormalizer.resolve("https://example.com/news/", "/img/a.png"))
        assertEquals("https://example.com/news/a.png", UrlNormalizer.resolve("https://example.com/news/", "a.png"))
        assertEquals("https://cdn.example.com/a.png", UrlNormalizer.resolve(null, "//cdn.example.com/a.png"))
    }

    @Test fun resolveRejectsNonHttp() {
        assertNull(UrlNormalizer.resolve("https://example.com/", "javascript:alert(1)"))
        assertNull(UrlNormalizer.resolve("https://example.com/", "data:image/png;base64,AAAA"))
        assertNull(UrlNormalizer.resolve("https://example.com/", "  "))
    }
}
