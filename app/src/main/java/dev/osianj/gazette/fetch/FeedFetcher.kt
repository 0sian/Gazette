package dev.osianj.gazette.fetch

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.nio.charset.Charset
import java.util.Locale
import java.util.concurrent.TimeUnit

sealed interface FetchResult {
    data class Success(
        val body: String,
        val finalUrl: String,
        val contentType: String?,
        val etag: String?,
        val lastModified: String?,
    ) : FetchResult

    data object NotModified : FetchResult

    data class Failure(val message: String, val httpCode: Int? = null) : FetchResult
}

/**
 * Fetches feed documents politely: conditional GET, a size cap, an honest User-Agent, and
 * charset detection that honours the XML prolog when the server doesn't say.
 */
class FeedFetcher(private val client: OkHttpClient) {

    suspend fun fetch(url: String, etag: String? = null, lastModified: String? = null): FetchResult {
        val request = try {
            Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                // Lets CORS proxies (e.g. a self-hosted cors-anywhere) serve Gazette as they would a browser.
                .header("X-Requested-With", "Gazette")
                .header("Accept", ACCEPT)
                .apply {
                    etag?.let { header("If-None-Match", it) }
                    lastModified?.let { header("If-Modified-Since", it) }
                }
                .build()
        } catch (e: IllegalArgumentException) {
            return FetchResult.Failure("Not a valid web address")
        }
        return runInterruptible(Dispatchers.IO) {
            try {
                client.newCall(request).execute().use(::handle)
            } catch (e: IOException) {
                FetchResult.Failure(e.message ?: e.javaClass.simpleName)
            }
        }
    }

    private fun handle(response: Response): FetchResult {
        if (response.code == 304) return FetchResult.NotModified
        if (!response.isSuccessful) {
            return FetchResult.Failure("HTTP ${response.code}", response.code)
        }
        val body = response.body ?: return FetchResult.Failure("Empty response")
        val source = body.source()
        // Read at most MAX_BYTES + 1 so oversized documents are detected without buffering them.
        source.request(MAX_BYTES + 1)
        if (source.buffer.size > MAX_BYTES) return FetchResult.Failure("Feed is larger than 5 MB")
        val bytes = source.buffer.readByteArray()
        val contentType = response.header("Content-Type")
        return FetchResult.Success(
            body = decode(bytes, contentType),
            finalUrl = response.request.url.toString(),
            contentType = contentType,
            etag = response.header("ETag"),
            lastModified = response.header("Last-Modified"),
        )
    }

    companion object {
        const val USER_AGENT = "Gazette/0.1 (Android; RSS reader)"
        private const val ACCEPT =
            "application/rss+xml, application/atom+xml, application/xml;q=0.9, text/xml;q=0.8, text/html;q=0.5, */*;q=0.3"
        const val MAX_BYTES = 5L * 1024 * 1024

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .callTimeout(45, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()

        /** Header charset, then BOM, then XML/HTML declaration, then UTF-8. */
        internal fun decode(bytes: ByteArray, contentType: String?): String {
            val headerCharset = contentType
                ?.let { Regex("charset=\"?([\\w.:-]+)", RegexOption.IGNORE_CASE).find(it)?.groupValues?.get(1) }
                ?.let(::charsetOrNull)
            if (headerCharset != null) return String(bytes, headerCharset).removePrefix("\uFEFF")
            if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
                return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
            }
            if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) return String(bytes, Charsets.UTF_16)
            if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) return String(bytes, Charsets.UTF_16)
            val head = String(bytes, 0, minOf(bytes.size, 1024), Charsets.ISO_8859_1)
            val declared = Regex("""encoding=["']([\w.:-]+)["']""", RegexOption.IGNORE_CASE).find(head)?.groupValues?.get(1)
                ?: Regex("""<meta[^>]+charset=["']?([\w.:-]+)""", RegexOption.IGNORE_CASE).find(head)?.groupValues?.get(1)
            val charset = declared?.let(::charsetOrNull) ?: Charsets.UTF_8
            return String(bytes, charset)
        }

        private fun charsetOrNull(name: String): Charset? =
            try {
                Charset.forName(name.lowercase(Locale.ROOT))
            } catch (e: Exception) {
                null
            }
    }
}
