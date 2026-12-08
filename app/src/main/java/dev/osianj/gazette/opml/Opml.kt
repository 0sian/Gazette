package dev.osianj.gazette.opml

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import java.io.InputStream

/** A feed entry from an OPML file. [category] becomes the Gazette page it lands on. */
data class OpmlFeed(
    val url: String,
    val title: String?,
    val siteUrl: String?,
    val category: String?,
)

class OpmlException(message: String, cause: Throwable? = null) : Exception(message, cause)

object OpmlParser {

    /**
     * Reads feeds in document order. Category comes from the nearest enclosing folder outline,
     * or failing that the feed's own `category` attribute (first entry, leading "/" dropped).
     */
    fun parse(input: InputStream): List<OpmlFeed> {
        val parser = Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            setInput(input, null)
        }
        val feeds = mutableListOf<OpmlFeed>()
        // Stack of folder names for open <outline> elements (null for feed outlines).
        val folders = ArrayDeque<String?>()
        var sawOpml = false
        try {
            while (true) {
                when (parser.next()) {
                    XmlPullParser.START_TAG -> when (parser.name.lowercase()) {
                        "opml" -> sawOpml = true
                        "outline" -> {
                            val xmlUrl = parser.attr("xmlUrl")
                            val label = parser.attr("title") ?: parser.attr("text")
                            if (xmlUrl != null) {
                                val folder = folders.lastOrNull { it != null }
                                feeds += OpmlFeed(
                                    url = xmlUrl,
                                    title = label,
                                    siteUrl = parser.attr("htmlUrl"),
                                    category = folder ?: categoryAttribute(parser.attr("category")),
                                )
                                folders.addLast(null)
                            } else {
                                folders.addLast(label)
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> if (parser.name.equals("outline", ignoreCase = true)) {
                        folders.removeLastOrNull()
                    }
                    XmlPullParser.END_DOCUMENT -> break
                }
            }
        } catch (e: XmlPullParserException) {
            throw OpmlException("This file isn't valid OPML: ${e.message}", e)
        }
        if (!sawOpml) throw OpmlException("This file isn't an OPML subscription list")
        return feeds.distinctBy { it.url }
    }

    private fun XmlPullParser.attr(name: String): String? {
        for (i in 0 until attributeCount) {
            if (getAttributeName(i).equals(name, ignoreCase = true)) {
                return getAttributeValue(i)?.trim()?.takeIf { it.isNotEmpty() }
            }
        }
        return null
    }

    private fun categoryAttribute(raw: String?): String? =
        raw?.split(',')?.firstOrNull()
            ?.trim()?.trim('/')
            ?.substringAfterLast('/')
            ?.takeIf { it.isNotEmpty() }
}

object OpmlWriter {

    data class Section(val name: String, val feeds: List<OpmlFeed>)

    fun write(sections: List<Section>, title: String = "Gazette subscriptions"): String = buildString {
        appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
        appendLine("""<opml version="2.0">""")
        appendLine("""  <head><title>${escape(title)}</title></head>""")
        appendLine("""  <body>""")
        for (section in sections) {
            val name = escape(section.name)
            appendLine("""    <outline text="$name" title="$name">""")
            for (feed in section.feeds) {
                val label = escape(feed.title ?: feed.url)
                append("""      <outline type="rss" text="$label" title="$label" xmlUrl="${escape(feed.url)}"""")
                feed.siteUrl?.let { append(""" htmlUrl="${escape(it)}"""") }
                appendLine("/>")
            }
            appendLine("""    </outline>""")
        }
        appendLine("""  </body>""")
        appendLine("""</opml>""")
    }

    private fun escape(s: String): String = buildString(s.length) {
        for (c in s) when (c) {
            '&' -> append("&amp;")
            '<' -> append("&lt;")
            '>' -> append("&gt;")
            '"' -> append("&quot;")
            '\'' -> append("&apos;")
            else -> if (c < ' ' && c != '\t' && c != '\n' && c != '\r') Unit else append(c)
        }
    }
}
