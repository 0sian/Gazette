package dev.osianj.gazette.fetch

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.core.graphics.scale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Call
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
    /**
     * Tries, in order, the feed's own picture, the share image of the page the item is about
     * ([subjectUrl], see FeedParser.subjectLink) and the article page's share image, and keeps
     * the first that's at least [minWidth] wide, or else the widest it found.
     */
    suspend fun fetch(
        feedImageUrl: String?,
        articleUrl: String,
        minWidth: Int,
        target: File,
        subjectUrl: String? = null,
    ): SavedImage? = withContext(Dispatchers.IO) {
        val found = mutableListOf<Decoded>()
        val seen = mutableSetOf<String>()
        val sources = sequence {
            yield(feedImageUrl)
            if (subjectUrl != null) yield(shareImageUrl(subjectUrl))
            yield(shareImageUrl(articleUrl))
        }
        for (url in sources) {
            if (url == null || !seen.add(url)) continue
            val image = download(url) ?: continue
            found += image
            if (image.width >= minWidth) break
        }
        val best = found.firstOrNull { it.width >= minWidth } ?: found.maxByOrNull { it.width } ?: return@withContext null
        found.filter { it !== best }.forEach { it.bitmap.recycle() }
        save(best, target)
    }

    /** The page's share image, if it declares one. Only the head is needed, so the read is small. */
    internal fun shareImageUrl(pageUrl: String): String? {
        if (!pageUrl.startsWith("http")) return null
        val html = client.download(pageUrl, ACCEPT_HTML, MAX_PAGE_BYTES, truncate = true)?.text() ?: return null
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
        val bytes = client.download(url, "image/webp,image/jpeg,image/png,image/*;q=0.8", MAX_IMAGE_BYTES)?.bytes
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
            val scaled = bitmap.scale(MAX_WIDTH, (bitmap.height.toLong() * MAX_WIDTH / bitmap.width).toInt().coerceAtLeast(1))
            if (scaled !== bitmap) bitmap.recycle()
            bitmap = scaled
        }
        target.parentFile?.mkdirs()
        target.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
        SavedImage(target, bitmap.width, bitmap.height).also { bitmap.recycle() }
    }.getOrNull()

    companion object {
        const val MAX_WIDTH = 1400
        const val JPEG_QUALITY = 84
        const val MAX_IMAGE_BYTES = 8L * 1024 * 1024
        const val MAX_PAGE_BYTES = 512L * 1024
    }
}
