package dev.osianj.gazette.fetch

import org.jsoup.Jsoup
import org.jsoup.nodes.Element

/** Turns the HTML that feeds stuff into titles and descriptions into clean plain text. */
object HtmlText {

    /** Lower case, with anything that isn't a letter or digit collapsed to single spaces: for comparing titles. */
    fun normalise(s: String): String = s.lowercase().replace(NON_WORD, " ").trim()

    private val NON_WORD = Regex("[^\\p{L}\\p{N}]+")

    const val SUMMARY_MAX_CHARS = 600

    /** Boilerplate WordPress and friends append to every description. */
    private val boilerplate = listOf(
        Regex("""The post .{1,200}? appeared first on .{1,120}?\.?\s*$""", RegexOption.IGNORE_CASE),
        Regex("""(Continue|Keep) reading\s*(→|…|\.\.\.)?.*$""", RegexOption.IGNORE_CASE),
        Regex("""Read (the )?(full|more)( (story|article))?\s*(→|»|…)?\s*$""", RegexOption.IGNORE_CASE),
        Regex("""\[(…|\.\.\.|&#8230;)]\s*$"""),
    )

    fun toPlainText(html: String?): String {
        if (html.isNullOrBlank()) return ""
        // Fast path: no markup or entities to decode.
        val text = if ('<' !in html && '&' !in html) html else Jsoup.parse(html).text()
        return text.replace(' ', ' ').replace(Regex("\\s+"), " ").trim()
    }

    fun summary(html: String?, maxChars: Int = SUMMARY_MAX_CHARS): String {
        var text = toPlainText(html)
        boilerplate.forEach { text = text.replace(it, "").trim() }
        return truncate(text, maxChars)
    }

    /** Cuts at a sentence end if one falls in the last third, else at a word, adding an ellipsis. */
    fun truncate(text: String, maxChars: Int): String {
        if (text.length <= maxChars) return text
        val window = text.substring(0, maxChars)
        val sentenceEnd = Regex("""[.!?]["'”’)]?\s""").findAll(window).lastOrNull()?.range?.first
        if (sentenceEnd != null && sentenceEnd >= maxChars * 2 / 3) {
            return window.substring(0, sentenceEnd + 1).trimEnd()
        }
        val wordEnd = window.lastIndexOf(' ').takeIf { it > maxChars / 2 } ?: maxChars
        return window.substring(0, wordEnd).trimEnd(',', ';', ':', ' ', '-', '—') + "…"
    }

    /**
     * First real image in an HTML fragment, skipping tracking pixels, emoji and feed-service
     * badges. Relative sources are resolved against [baseUrl].
     */
    fun firstImage(html: String?, baseUrl: String?): String? {
        if (html.isNullOrBlank() || "<img" !in html.lowercase()) return null
        val doc = Jsoup.parseBodyFragment(html)
        return doc.select("img").asSequence()
            .filterNot(::isJunkImage)
            .mapNotNull { img ->
                val src = img.attr("src").ifBlank { img.attr("data-src") }
                    .ifBlank { img.attr("srcset").substringBefore(' ') }
                UrlNormalizer.resolve(baseUrl, src)
            }
            .firstOrNull()
    }

    private fun isJunkImage(img: Element): Boolean {
        val w = img.attr("width").toIntOrNull()
        val h = img.attr("height").toIntOrNull()
        if ((w != null && w < 80) || (h != null && h < 80)) return true
        return isJunkUrl(img.attr("src"))
    }

    /** Tracking pixels, feed-service badges, emoji and avatars. */
    fun isJunkUrl(url: String): Boolean {
        val u = url.lowercase()
        return junkMarkers.any { it in u } || (u.endsWith(".gif") && "pixel" in u)
    }

    private val junkMarkers = listOf(
        "feeds.feedburner.com", "feedsportal", "pixel.", "/pixel", "/emoji/", "gravatar.com",
        "stats.wordpress.com", "doubleclick.net", "/tracking/", "share-button", "/badges/",
    )
}
