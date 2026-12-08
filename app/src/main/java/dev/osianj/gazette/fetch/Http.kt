package dev.osianj.gazette.fetch

import okhttp3.Call
import okhttp3.Request

/** A downloaded body and its Content-Type. */
class Download(val bytes: ByteArray, val contentType: String?) {
    fun text(): String = FeedFetcher.decode(bytes, contentType)
}

/**
 * A size-limited GET with Gazette's User-Agent; null on any failure.
 * With [truncate], a body over [maxBytes] is cut off (fine for HTML, whose head comes first);
 * without it, an oversized body is refused.
 */
internal fun Call.Factory.download(url: String, accept: String, maxBytes: Long, truncate: Boolean = false): Download? =
    runCatching {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", FeedFetcher.USER_AGENT)
            // Lets CORS proxies (e.g. a self-hosted cors-anywhere) serve Gazette as they would a browser.
            .header("X-Requested-With", "Gazette")
            .header("Accept", accept)
            .build()
        newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@use null
            val body = response.body ?: return@use null
            if (!truncate && body.contentLength() > maxBytes) return@use null
            val source = body.source()
            val tooBig = source.request(maxBytes + 1)
            if (tooBig && !truncate) return@use null
            Download(source.buffer.readByteArray(minOf(source.buffer.size, maxBytes)), response.header("Content-Type"))
        }
    }.getOrNull()

internal const val ACCEPT_HTML = "text/html,application/xhtml+xml;q=0.9,*/*;q=0.5"
