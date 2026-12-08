package dev.osianj.gazette.reader

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import org.jsoup.safety.Safelist

/** Inline styling within a block of reader text. [end] is exclusive. */
data class Span(val start: Int, val end: Int, val style: SpanStyle, val url: String? = null)

enum class SpanStyle { BOLD, ITALIC, CODE, LINK }

/** A run of text with inline styles. */
data class RichText(val text: String, val spans: List<Span> = emptyList())

/** The reader's building blocks: plain structure only, styled by the paper theme. */
sealed interface ReaderBlock {
    data class Paragraph(val text: RichText) : ReaderBlock
    data class Heading(val text: String) : ReaderBlock
    data class Quote(val text: RichText) : ReaderBlock
    data class ListItem(val marker: String, val text: RichText) : ReaderBlock
    data class Code(val text: String) : ReaderBlock
}

/** The block's text without styling. */
fun ReaderBlock.plainText() = when (this) {
    is ReaderBlock.Paragraph -> text.text
    is ReaderBlock.Heading -> text
    is ReaderBlock.Quote -> text.text
    is ReaderBlock.ListItem -> text.text
    is ReaderBlock.Code -> text
}

/** Cleans extracted article HTML and turns it into [ReaderBlock]s. Pure, so it's unit-tested. */
object ReaderContent {

    private val safelist: Safelist = Safelist.none()
        .addTags("p", "br", "h1", "h2", "h3", "h4", "h5", "h6", "blockquote", "ul", "ol", "li",
            "em", "i", "strong", "b", "code", "pre", "a", "div", "section", "article", "span")
        .addAttributes("a", "href")
        .addProtocols("a", "href", "http", "https", "mailto")
        .preserveRelativeLinks(false)

    /**
     * Keeps text structure and links; drops scripts, styles, pictures, embeds and forms.
     * Pictures are dropped because the reader works offline; the story's main picture is
     * already stored with the edition.
     */
    fun clean(html: String, baseUrl: String): String {
        val dirty = Jsoup.parseBodyFragment(html, baseUrl)
        dirty.select("figure, figcaption, picture, img, svg, video, audio, iframe, script, style, noscript, form, button, aside, nav").remove()
        return Jsoup.clean(dirty.body().html(), baseUrl, safelist)
    }

    /** Characters of readable text in some cleaned HTML. */
    fun textLength(cleanHtml: String): Int = Jsoup.parseBodyFragment(cleanHtml).text().length

    /**
     * The story as reader blocks, minus page furniture that survived extraction: the page's own
     * headline, byline and dateline lines, author bios, lone links and "Advertisement"-style
     * labels, and repeated paragraphs.
     */
    fun blocks(cleanHtml: String, headline: String? = null, byline: String? = null): List<ReaderBlock> {
        val raw = rawBlocks(cleanHtml)
        val out = mutableListOf<ReaderBlock>()
        raw.forEachIndexed { i, block ->
            val text = block.plainText()
            val drop = (i == 0 && headline != null && normalise(text) == normalise(headline)) ||
                isFurniture(block, byline) ||
                out.any { it.plainText() == text }
            if (!drop) out += block
        }
        return out
    }

    /** A "By Jane Smith" line near the top of the story, if there is one. */
    fun findByline(cleanHtml: String): String? = rawBlocks(cleanHtml).take(8).firstNotNullOfOrNull { block ->
        BYLINE_LINE.matchEntire(block.plainText())?.groupValues?.get(1)?.let(::tidyByline)
    }

    /**
     * Pages that lay names out as separate elements lose the gaps between them
     * ("Jamie WhiteheadSima KotechaSenior UK correspondent"): keep the names, drop job titles.
     */
    internal fun tidyByline(raw: String): String? {
        val parts = raw.trim().split(Regex("(?<=\\p{Ll})(?=\\p{Lu})"))
        if (parts.size == 1) return raw.trim().takeIf { it.isNotEmpty() }
        val names = parts.map(String::trim).takeWhile { part ->
            part.split(' ').let { words -> words.size in 2..4 && words.all { it.firstOrNull()?.isUpperCase() == true } }
        }
        return when {
            names.isEmpty() -> parts.first().trim()
            names.size == 1 -> names[0]
            else -> names.dropLast(1).joinToString(", ") + " and " + names.last()
        }
    }

    private fun isFurniture(block: ReaderBlock, byline: String?): Boolean {
        if (block is ReaderBlock.Code || block is ReaderBlock.Quote) return false
        val text = block.plainText()
        val rich = (block as? ReaderBlock.Paragraph)?.text ?: (block as? ReaderBlock.ListItem)?.text
        val linked = rich?.spans?.filter { it.style == SpanStyle.LINK }?.sumOf { it.end - it.start } ?: 0
        val short = text.length < SHORT_LINE
        return JUNK_LINE.matches(text) ||
            BYLINE_LINE.matches(text) ||
            (short && !text.endsWith('.') && (DATELINE.containsMatchIn(text) || TIMESTAMP.containsMatchIn(text))) ||
            (block !is ReaderBlock.Heading && text.length < 80 && linked >= text.length - 1) ||
            // An author bio ("Jay Peters is a senior reporter…", "Sheena Vasani writes about…").
            (byline != null && text.length < BIO_MAX && byline.split(" and ", ", ").any { text.startsWith(it.trim()) })
    }

    private fun rawBlocks(cleanHtml: String): List<ReaderBlock> {
        val out = mutableListOf<ReaderBlock>()
        val pending = Inline()
        fun flushLoose() {
            pending.build()?.let { out += ReaderBlock.Paragraph(it) }
        }

        fun walk(parent: Element) {
            for (node in parent.childNodes()) {
                when {
                    node is TextNode -> pending.text(node.text())
                    node !is Element -> Unit
                    node.tagName() == "p" -> {
                        flushLoose()
                        Inline().apply { children(node) }.build()?.let { out += ReaderBlock.Paragraph(it) }
                    }
                    node.tagName().matches(Regex("h[1-6]")) -> {
                        flushLoose()
                        node.text().trim().takeIf { it.isNotEmpty() }?.let { out += ReaderBlock.Heading(it) }
                    }
                    node.tagName() == "blockquote" -> {
                        flushLoose()
                        val quote = Inline()
                        node.children().ifEmpty { listOf(node) }.forEachIndexed { i, child ->
                            if (i > 0) quote.breakLine(paragraph = true)
                            quote.children(child)
                        }
                        quote.build()?.let { out += ReaderBlock.Quote(it) }
                    }
                    node.tagName() == "ul" || node.tagName() == "ol" -> {
                        flushLoose()
                        val ordered = node.tagName() == "ol"
                        node.children().filter { it.tagName() == "li" }.forEachIndexed { i, li ->
                            Inline().apply { children(li) }.build()
                                ?.let { out += ReaderBlock.ListItem(if (ordered) "${i + 1}." else "•", it) }
                        }
                    }
                    node.tagName() == "pre" -> {
                        flushLoose()
                        node.wholeText().trimEnd().takeIf { it.isNotBlank() }?.let { out += ReaderBlock.Code(it) }
                    }
                    node.tagName() in setOf("div", "section", "article") -> {
                        flushLoose()
                        walk(node)
                        flushLoose()
                    }
                    else -> pending.node(node)
                }
            }
        }
        walk(Jsoup.parseBodyFragment(cleanHtml).body())
        flushLoose()
        return out
    }


    private const val SHORT_LINE = 100
    private const val BIO_MAX = 400

    /** "By Jane Smith", "ByJane Smith and Raj Patel" (BBC runs the two together), "By J. Smith, Science editor". */
    private val BYLINE_LINE = Regex("""(?:By|BY)\s*(\p{Lu}[^.!?:]{1,90})""")
    private val DATELINE = Regex(
        """(?i)\b(jan|feb|mar|apr|may|jun|jul|aug|sep|sept|oct|nov|dec)[a-z]*\.?\s+\d{1,2},?\s+\d{4}|\b\d{1,2}\s+(jan|feb|mar|apr|may|jun|jul|aug|sep|sept|oct|nov|dec)[a-z]*\s+\d{4}""",
    )
    private val TIMESTAMP = Regex("""(?i)\b\d{1,2}[:.]\d{2}\s*(am|pm)?\b|\b(updated|published|posted)\b.*\b(ago|today|yesterday)\b|\b\d+\s+(minutes?|hours?|days?)\s+ago\b""")
    private val JUNK_LINE = Regex(
        """(?i)(advertisement|skip to (main )?content|comments?|loading comments.*|share( this)?( article| story| page)?|""" +
            """related( articles| stories| topics)?|more on this story|read more|listen to this article.*|""" +
            """sign up.*newsletter.*|follow us.*|(image|photo|photograph|picture|illustration|credit|source)( source)?:.{0,80}|""" +
            """getty images|story text|copyright.*|©.*|""" +
            // Video-player notices: "Please use Chrome browser for a more accessible video player".
            """(please )?use .{0,30}browser for .{0,40}|.{0,60}video (player|is unavailable|can ?not be played).{0,40})""",
    )

    private fun normalise(s: String) = s.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

    /** Builds one [RichText], collapsing whitespace the way a browser would. */
    private class Inline {
        private val sb = StringBuilder()
        private val spans = mutableListOf<Span>()

        fun text(raw: String) {
            val collapsed = raw.replace(Regex("\\s+"), " ")
            if (collapsed.isEmpty()) return
            val startsWithSpace = collapsed.first() == ' '
            if (startsWithSpace && (sb.isEmpty() || sb.last() == ' ' || sb.last() == '\n')) {
                sb.append(collapsed.drop(1))
            } else {
                sb.append(collapsed)
            }
        }

        fun breakLine(paragraph: Boolean = false) {
            while (sb.isNotEmpty() && sb.last() == ' ') sb.setLength(sb.length - 1)
            if (sb.isNotEmpty()) sb.append(if (paragraph) "\n\n" else "\n")
        }

        fun children(element: Element) = element.childNodes().forEach(::node)

        fun node(node: Node) {
            when (node) {
                is TextNode -> text(node.text())
                is Element -> {
                    val style = when (node.tagName()) {
                        "b", "strong" -> SpanStyle.BOLD
                        "i", "em" -> SpanStyle.ITALIC
                        "code" -> SpanStyle.CODE
                        "a" -> SpanStyle.LINK.takeIf { node.absUrl("href").isNotBlank() }
                        "br" -> {
                            breakLine()
                            return
                        }
                        else -> null
                    }
                    val start = sb.length
                    children(node)
                    if (style != null && sb.length > start) {
                        spans += Span(start, sb.length, style, if (style == SpanStyle.LINK) node.absUrl("href") else null)
                    }
                }
            }
        }

        fun build(): RichText? {
            // Trim, then keep spans inside the trimmed text.
            val leading = sb.length - sb.trimStart().length
            val text = sb.toString().trim()
            val result = if (text.isEmpty()) {
                null
            } else {
                RichText(
                    text,
                    spans.mapNotNull { s ->
                        val start = (s.start - leading).coerceIn(0, text.length)
                        val end = (s.end - leading).coerceIn(0, text.length)
                        if (end > start) s.copy(start = start, end = end) else null
                    },
                )
            }
            sb.setLength(0)
            spans.clear()
            return result
        }
    }
}
