package dev.osianj.gazette.reader

import dev.osianj.gazette.fetch.ACCEPT_HTML
import dev.osianj.gazette.fetch.download
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.dankito.readability4j.extended.Readability4JExtended
import okhttp3.Call
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element

/** A clean copy of a story, ready for the reader. */
data class ExtractedStory(val html: String, val byline: String?, val textLength: Int)

/**
 * Fetches a story's page and pulls out the article text.
 *
 * Two candidates are compared: Readability's pick, and the page's own article element with its
 * furniture removed. Readability is more precise but sometimes keeps only one of many sibling
 * text blocks (BBC and Ars Technica pages lose two thirds of their text that way), so the
 * article element wins when Readability's copy is clearly shorter.
 */
class ReaderExtractor(private val client: Call.Factory) {

    suspend fun extract(url: String): ExtractedStory? = withContext(Dispatchers.IO) {
        if (!url.startsWith("http")) return@withContext null
        val page = client.download(url, ACCEPT_HTML, MAX_PAGE_BYTES, truncate = true) ?: return@withContext null
        if (page.contentType?.contains("html", ignoreCase = true) == false) return@withContext null
        extractFrom(url, page.text())
    }

    /**
     * Null when there's nothing worth reading: too little text usually means a paywall, a
     * cookie wall, a video page or a link post, and the original is the better place to go.
     */
    fun extractFrom(url: String, html: String): ExtractedStory? {
        val doc = Jsoup.parse(html, url)
        val metaByline = doc.selectFirst("meta[name=author]")?.attr("content")?.trim()?.takeIf(String::isNotEmpty)
        stripFurniture(doc)
        val scope = articleScope(doc)?.also(::removeHeadlineBlock)

        val readability = runCatching { Readability4JExtended(url, doc.outerHtml()).parse() }.getOrNull()
        val fromReadability = readability?.content?.let { ReaderContent.clean(it, url) }
        val fromScope = scope?.let {
            removeLinkLists(it)
            ReaderContent.clean(it.html(), url)
        }
        val rLength = fromReadability?.let(ReaderContent::textLength) ?: 0
        val sLength = fromScope?.let(ReaderContent::textLength) ?: 0
        val chosen = when {
            fromReadability != null && rLength >= sLength * PREFER_READABILITY -> fromReadability
            fromScope != null -> fromScope
            else -> fromReadability
        } ?: return null

        return finish(chosen) { polished -> (readability?.byline ?: metaByline)?.let(::cleanByline) ?: ReaderContent.findByline(polished) }
    }

    /** Removes navigation, promos and other page furniture, but never the article itself. */
    private fun stripFurniture(doc: Document) {
        doc.select("script, style, noscript, template, svg, iframe, form, button, nav, footer, aside, dialog").remove()
        doc.select("[role=navigation], [role=banner], [role=contentinfo], [role=complementary], [role=dialog], [role=menu], [hidden], [aria-hidden=true], [style*=display:none], [style*=display: none]").remove()
        val total = paragraphText(doc.body()).coerceAtLeast(1)
        doc.body().select("*").filter { el ->
            val marker = (el.id() + " " + el.className()).lowercase()
            FURNITURE.containsMatchIn(marker) && el.selectFirst("article") == null && paragraphText(el) < total / 2
        }.forEach { it.remove() }
    }

    /** The page's own article container: schema.org body, the wordiest article, or main. */
    private fun articleScope(doc: Document): Element? {
        doc.selectFirst("[itemprop=articleBody]")?.let { return it }
        doc.select("article").maxByOrNull(::paragraphText)?.takeIf { paragraphText(it) > 0 }?.let { return it }
        return doc.selectFirst("main, [role=main]")
    }

    /**
     * The page's headline and whatever short material sits above it (kicker, breadcrumb,
     * section label): the reader prints its own headline.
     */
    private fun removeHeadlineBlock(scope: Element) {
        val h1 = scope.selectFirst("h1") ?: return
        val before = generateSequence(h1) { it.parent()?.takeIf { p -> p !== scope.parent() } }
            .takeWhile { it !== scope }
            .flatMap { node -> generateSequence(node.previousElementSibling()) { it.previousElementSibling() } }
            .toList()
        if (before.sumOf { it.text().length } < MAX_ABOVE_HEADLINE) before.forEach { it.remove() }
        h1.remove()
    }

    /** Lists of links ("related", tags, share buttons) left inside the article. */
    private fun removeLinkLists(scope: Element) {
        scope.select("div, section, ul, ol, table, header").reversed().forEach { el ->
            if (el.parent() == null) return@forEach
            val text = el.text().length
            if (text == 0) return@forEach
            val linked = el.select("a").sumOf { it.text().length }
            if (linked > text * 0.5 && el.select("p").none { it.text().length > 120 }) el.remove()
        }
    }

    private fun paragraphText(el: Element): Int = el.select("p").sumOf { it.text().length }

    companion object {
        const val MAX_PAGE_BYTES = 3L * 1024 * 1024
        const val MIN_TEXT_CHARS = 500
        private const val PREFER_READABILITY = 0.8
        private const val MAX_ABOVE_HEADLINE = 300

        /**
         * The full text a feed ships with a story, cleaned the same way as a page. Null when it's
         * only a teaser: the same length bar as a page applies.
         */
        fun feedCopy(url: String, html: String): String? =
            finish(ReaderContent.clean(html, url), ReaderContent::findByline)?.html

        /** Drops the headline (the reader prints its own) and rejects anything too short to read. */
        private fun finish(cleanHtml: String, byline: (String) -> String?): ExtractedStory? {
            val polished = Jsoup.parseBodyFragment(cleanHtml).body().apply { select("h1").remove() }.html()
            val found = byline(polished)
            // Measured on what the reader will actually show, furniture lines excluded.
            val length = ReaderContent.blocks(polished, byline = found).sumOf { it.plainText().length }
            if (length < MIN_TEXT_CHARS) return null
            return ExtractedStory(polished, found, length)
        }

        private fun cleanByline(raw: String): String? =
            ReaderContent.tidyByline(raw.trim().replace(Regex("^(?:By|BY|by)\\s*"), ""))?.takeIf { it.length < 120 }

        private val FURNITURE = Regex(
            "comment|newsletter|related|promo|share|social|subscribe|signup|sign-up|cookie|consent|popup|modal|" +
                "skip-link|sidebar|breadcrumb|recirc|most-popular|outbrain|taboola|advert|sponsor|text-settings|dropdown|toolbar|tooltip",
        )
    }
}
