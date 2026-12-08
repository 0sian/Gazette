package dev.osianj.gazette.fetch

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Request
import okhttp3.Response
import org.jsoup.Jsoup
import java.io.File

/** A picture saved for an edition, with its stored size. */
data class SavedImage(val file: File, val width: Int, val height: Int)

/**
 * Downloads story pictures for an edition and saves them downscaled, so editions work offline.
 *
 * Feed images are often thumbnails, so when one is missing or too small the story's own page
 * is asked for its share image (og:image / twitter:image), which is usually full width.
 */
class ImageFetcher(private val client: Call.Factory) {

    /**
     * Saves the best available picture for a story to [target] (JPEG), or returns null.
     * [minWidth] is the smallest width worth printing in the story's slot.
     */
    suspend fun fetch(feedImageUrl: String?, articleUrl: String, minWidth: Int, target: File): SavedImage? =
        withContext(Dispatchers.IO) {
            val fromFeed = feedImageUrl?.let { download(it) }
            if (fromFeed != null && fromFeed.width >= minWidth) return@withContext save(fromFeed, target)
            val share = shareImageUrl(articleUrl)?.takeIf { it != feedImageUrl }?.let { download(it) }
            val best = listOfNotNull(fromFeed, share).maxByOrNull { it.width } ?: return@withContext null
            fromFeed?.takeIf { it !== best }?.bitmap?.recycle()
            share?.takeIf { it !== best }?.bitmap?.recycle()
            save(best, target)
        }

    /** The page's share image, if it declares one. Only the head is needed, so the read is small. */
    internal fun shareImageUrl(pageUrl: String): String? {
        if (!pageUrl.startsWith("http")) return null
        val html = get(pageUrl, accept = "text/html,application/xhtml+xml;q=0.9,*/*;q=0.5", maxBytes = MAX_PAGE_BYTES, truncate = true)
            ?.let { (bytes, type) -> FeedFetcher.decode(bytes, type) } ?: return null
        val doc = Jsoup.parse(html, pageUrl)
        val candidates = listOf(
            "meta[property=og:image:secure_url]",
            "meta[property=og:image]",
            "meta[name=og:image]",
            "meta[name=twitter:image]",
            "meta[name=twitter:image:src]",
            "meta[property=twitter:image]",
        ).mapNotNull { doc.selectFirst(it)?.absUrl("content")?.takeIf(String::isNotBlank) }
        val link = doc.selectFirst("link[rel=image_src]")?.absUrl("href")?.takeIf(String::isNotBlank)
        return (candidates + listOfNotNull(link)).firstOrNull { !HtmlText.isJunkUrl(it) }
    }

    private class Decoded(val bitmap: Bitmap) {
        val width get() = bitmap.width
    }

    private fun download(url: String): Decoded? {
        if (!url.startsWith("http") || HtmlText.isJunkUrl(url)) return null
        val bytes = get(url, accept = "image/webp,image/jpeg,image/png,image/*;q=0.8", maxBytes = MAX_IMAGE_BYTES)?.first
            ?: return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= MAX_WIDTH) sample *= 2
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null
        return Decoded(bitmap)
    }

    private fun save(image: Decoded, target: File): SavedImage? = runCatching {
        var bitmap = image.bitmap
        if (bitmap.width > MAX_WIDTH) {
            val scaled = Bitmap.createScaledBitmap(bitmap, MAX_WIDTH, (bitmap.height.toLong() * MAX_WIDTH / bitmap.width).toInt().coerceAtLeast(1), true)
            if (scaled !== bitmap) bitmap.recycle()
            bitmap = scaled
        }
        target.parentFile?.mkdirs()
        target.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
        SavedImage(target, bitmap.width, bitmap.height).also { bitmap.recycle() }
    }.getOrNull()

    private fun get(url: String, accept: String, maxBytes: Long, truncate: Boolean = false): Pair<ByteArray, String?>? = runCatching {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", FeedFetcher.USER_AGENT)
            .header("Accept", accept)
            .build()
        client.newCall(request).execute().use { response -> read(response, maxBytes, truncate) }
    }.getOrNull()

    private fun read(response: Response, maxBytes: Long, truncate: Boolean): Pair<ByteArray, String?>? {
        if (!response.isSuccessful) return null
        val body = response.body ?: return null
        if (!truncate && body.contentLength() > maxBytes) return null
        val source = body.source()
        // True when there is more than the limit. Pages are cut off rather than refused, since
        // the head (and its meta tags) comes first; oversized pictures are skipped.
        val tooBig = source.request(maxBytes + 1)
        if (tooBig && !truncate) return null
        val bytes = source.buffer.readByteArray(minOf(source.buffer.size, maxBytes))
        return bytes to response.header("Content-Type")
    }

    companion object {
        const val MAX_WIDTH = 1400
        const val JPEG_QUALITY = 84
        const val MAX_IMAGE_BYTES = 8L * 1024 * 1024
        const val MAX_PAGE_BYTES = 512L * 1024
    }
}
