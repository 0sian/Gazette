package dev.osianj.gazette.fetch

import com.prof18.rssparser.RssParser
import com.prof18.rssparser.RssParserBuilder
import com.prof18.rssparser.model.RssItem
import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import java.time.Instant

data class ParsedFeed(
    val title: String,
    val siteUrl: String?,
    val articles: List<ParsedArticle>,
)

data class ParsedArticle(
    val guid: String,
    val url: String,
    val title: String,
    val summary: String,
    val contentHtml: String?,
    val imageUrl: String?,
    val author: String?,
    val publishedAt: Instant?,
    /** See [FeedParser.subjectLink]. */
    val subjectUrl: String? = null,
)

class FeedParseException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Wraps RSS-Parser (RSS 2.0, RSS 1.0/RDF and Atom) and cleans its output for the paper. */
class FeedParser(private val rssParser: RssParser = RssParserBuilder().build()) {

    suspend fun parse(xml: String, feedUrl: String): ParsedFeed {
        if (looksLikeHtml(xml)) throw FeedParseException("This is a web page, not a feed")
        val channel = try {
            rssParser.parse(xml)
        } catch (e: Exception) {
            throw FeedParseException("Couldn't read this feed: ${e.message ?: e.javaClass.simpleName}", e)
        }
        if (channel.title.isNullOrBlank() && channel.items.isEmpty()) {
            throw FeedParseException("No feed found at this address")
        }
        val siteUrl = UrlNormalizer.resolve(feedUrl, channel.link)
        val rssAuthors = rssAuthorElements(xml)
        val articles = channel.items.mapNotNull { item ->
            val fallbackAuthor = rssAuthors[item.guid?.trim()] ?: rssAuthors[item.link?.trim()]
            toArticle(item, siteUrl ?: feedUrl, fallbackAuthor)
        }
        val title = HtmlText.toPlainText(channel.title).ifBlank { siteUrl?.let(::hostOf) ?: hostOf(feedUrl) }
        return ParsedFeed(title = title, siteUrl = siteUrl, articles = articles)
    }

    /**
     * RSS-Parser only reads `dc:creator`, not RSS 2.0's own `<author>`; recover those here,
     * keyed by guid and by link. Skipped entirely for feeds that don't use the element.
     */
    private fun rssAuthorElements(xml: String): Map<String, String> {
        if (!xml.contains("<author>", ignoreCase = true) || !xml.contains("<item", ignoreCase = true)) return emptyMap()
        val doc = Jsoup.parse(xml, "", Parser.xmlParser())
        val authors = mutableMapOf<String, String>()
        for (item in doc.getElementsByTag("item")) {
            val author = item.children().firstOrNull { it.tagName().equals("author", ignoreCase = true) }
                ?.text()?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            for (key in listOf("guid", "link")) {
                item.children().firstOrNull { it.tagName().equals(key, ignoreCase = true) }
                    ?.text()?.trim()?.takeIf { it.isNotEmpty() }
                    ?.let { authors.putIfAbsent(it, author) }
            }
        }
        return authors
    }

    private fun toArticle(item: RssItem, base: String, fallbackAuthor: String?): ParsedArticle? {
        val url = UrlNormalizer.resolve(base, item.link)
        val title = HtmlText.toPlainText(item.title)
        if (title.isEmpty() && url == null) return null
        val description = item.description
        val content = item.content
        // Some feeds put the full article in <description> and nothing in content:encoded,
        // others the reverse; summarise whichever exists, preferring the shorter description.
        val summarySource = when {
            !description.isNullOrBlank() && HtmlText.toPlainText(description).length >= 40 -> description
            !content.isNullOrBlank() -> content
            else -> description
        }
        val summary = HtmlText.summary(summarySource)
        val guid = item.guid?.trim()?.takeIf { it.isNotEmpty() }
            ?: url
            ?: "title:${title.lowercase().hashCode()}"
        // RSS-Parser's image is either explicit (media:content, enclosure, itunes) or just the
        // first <img> in the body, junk included. Trust it only when it's explicit.
        val inlineImage = HtmlText.firstImage(content, base) ?: HtmlText.firstImage(description, base)
        val libraryImage = item.image?.trim()?.takeIf { it.isNotEmpty() }
        val explicitImage = libraryImage
            ?.takeUnless { content.orEmpty().contains(it) || description.orEmpty().contains(it) }
            ?.let { UrlNormalizer.resolve(base, it) }
            ?.takeUnless(HtmlText::isJunkUrl)
        val image = explicitImage ?: inlineImage
        return ParsedArticle(
            guid = guid,
            url = url ?: base,
            title = title.ifEmpty { HtmlText.truncate(summary, 90) },
            summary = if (summary.equals(title, ignoreCase = true)) "" else summary,
            contentHtml = content?.takeIf { it.isNotBlank() },
            imageUrl = image,
            author = cleanAuthor(item.author) ?: cleanAuthor(fallbackAuthor),
            publishedAt = FeedDates.parse(item.pubDate),
            subjectUrl = subjectLink(description, title, base, url) ?: subjectLink(content, title, base, url),
        )
    }

    companion object {
        fun looksLikeHtml(body: String): Boolean {
            val head = body.trimStart('﻿', ' ', '\n', '\r', '\t').take(512).lowercase()
            return head.startsWith("<!doctype html") || head.startsWith("<html") ||
                ("<html" in head && "<rss" !in head && "<feed" !in head && "<rdf" !in head)
        }

        /** Feed URLs a web page advertises via `<link rel="alternate">`, in page order. */
        fun discoverFeedLinks(html: String, pageUrl: String): List<String> =
            Jsoup.parse(html, pageUrl)
                .select("link[rel~=(?i)alternate][type~=(?i)(rss|atom)\\+xml], link[rel~=(?i)alternate][type~=(?i)application/(rss|atom)]")
                .mapNotNull { UrlNormalizer.resolve(pageUrl, it.attr("href")) }
                .distinct()

        /** Conventional feed paths to try when a page advertises nothing. */
        fun guessFeedUrls(pageUrl: String): List<String> =
            listOf("/feed", "/rss", "/feed.xml", "/rss.xml", "/atom.xml", "/index.xml")
                .mapNotNull { UrlNormalizer.resolve(pageUrl, it) }

        /**
         * The page an item is really about, when that isn't the item's own link. Deal alerts,
         * link blogs and digests open their description with a link named after the item
         * ("POSTAL 2" in an item titled "POSTAL 2 and 3 more"), while the item itself links to
         * a notification or comments page. That page's picture is the one to print.
         */
        internal fun subjectLink(html: String?, title: String, base: String, itemUrl: String?): String? {
            if (html.isNullOrBlank() || title.isBlank()) return null
            val first = Jsoup.parseBodyFragment(html, base).selectFirst("a[href]") ?: return null
            val text = normaliseTitle(first.text())
            if (text.length < 3 || !normaliseTitle(title).startsWith(text)) return null
            val href = UrlNormalizer.resolve(base, first.attr("href")) ?: return null
            if (!href.startsWith("http")) return null
            if (itemUrl != null && UrlNormalizer.canonical(href) == UrlNormalizer.canonical(itemUrl)) return null
            return href
        }

        private fun normaliseTitle(s: String) = s.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

        /** RSS authors are often "someone@example.com (Jane Doe)"; keep the name. */
        internal fun cleanAuthor(raw: String?): String? {
            val text = HtmlText.toPlainText(raw).takeIf { it.isNotEmpty() } ?: return null
            Regex("""^\S+@\S+\s*\((.+)\)$""").find(text)?.let { return it.groupValues[1].trim() }
            if (Regex("""^\S+@\S+$""").matches(text)) return null
            return text
        }

        private fun hostOf(url: String): String =
            UrlNormalizer.canonical(url).substringBefore('/')
    }
}
