package dev.osianj.gazette.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderContentTest {
    private val base = "https://news.example/story"

    private fun blocks(html: String, headline: String? = null, byline: String? = null) =
        ReaderContent.blocks(ReaderContent.clean(html, base), headline, byline)

    @Test fun cleanKeepsStructureAndDropsPicturesAndScripts() {
        val clean = ReaderContent.clean(
            """<p onclick="x()">Hi <img src="a.jpg"><script>evil()</script><a href="/more" style="color:red">more</a></p>
               <figure><img src="b.jpg"><figcaption>Caption</figcaption></figure><iframe src="v"></iframe>""",
            base,
        )
        assertFalse("img" in clean || "script" in clean || "onclick" in clean || "Caption" in clean || "iframe" in clean)
        assertTrue("""href="https://news.example/more"""" in clean)
    }

    @Test fun inlineStylesAndLinksBecomeSpans() {
        val p = blocks("""<p>Rates  <b>rose</b> by <em>half</em> a point, says <a href="/boe">the bank</a>.</p>""").single() as ReaderBlock.Paragraph
        assertEquals("Rates rose by half a point, says the bank.", p.text.text)
        fun spanOf(word: String) = p.text.spans.single { p.text.text.substring(it.start, it.end) == word }
        assertEquals(SpanStyle.BOLD, spanOf("rose").style)
        assertEquals(SpanStyle.ITALIC, spanOf("half").style)
        assertEquals("https://news.example/boe", spanOf("the bank").url)
    }

    @Test fun blockKinds() {
        val out = blocks(
            """<div><p>Intro paragraph that is long enough to stand alone as text.</p>
               <h3>A subheading</h3>
               <blockquote><p>First line.</p><p>Second line.</p></blockquote>
               <ol><li>One</li><li>Two</li></ol><ul><li>Dot</li></ul>
               <pre>val x = 1
val y = 2</pre>Loose trailing text in the div.</div>""",
        )
        assertEquals(
            listOf("Paragraph", "Heading", "Quote", "ListItem", "ListItem", "ListItem", "Code", "Paragraph"),
            out.map { it::class.simpleName },
        )
        assertEquals("First line.\n\nSecond line.", (out[2] as ReaderBlock.Quote).text.text)
        assertEquals(listOf("1.", "2.", "•"), out.filterIsInstance<ReaderBlock.ListItem>().map { it.marker })
        assertEquals("val x = 1\nval y = 2", (out[6] as ReaderBlock.Code).text)
    }

    @Test fun pageFurnitureIsDropped() {
        val out = blocks(
            """<p>Harbour bridge reopens</p>
               <p>ByJane DoeRaj PatelTransport correspondent</p>
               <p>Updated 13 minutes ago</p>
               <p>Ryan Whitwam – Dec 8, 2026 12:14 pm |</p>
               <p>Advertisement</p>
               <p>Credit: Getty Images</p>
               <p>Please use Chrome browser for a more accessible video player</p>
               <p>This video can not be played</p>
               <p><a href="/x">Ferry timetable changes for the holidays</a></p>
               <p>The bridge reopened on Monday, two years after it closed.</p>
               <p>The bridge reopened on Monday, two years after it closed.</p>
               <p>Jane Doe writes about transport and has covered the harbour since 2019.</p>""",
            headline = "Harbour bridge reopens",
            byline = "Jane Doe",
        )
        assertEquals(listOf("The bridge reopened on Monday, two years after it closed."), out.map { it.plainText() })
    }

    @Test fun sentencesThatMentionTimesAreKept() {
        val out = blocks(
            "<p>The meeting starts at 10:30 am on Tuesday.</p><p>Sales rose 4% on 8 Dec 2026, the firm said.</p>" +
                "<p>The club posted a video of the goal, which has been watched two million times since Saturday evening.</p>",
        )
        assertEquals(3, out.size)
    }

    @Test fun bylines() {
        assertEquals("Jane Doe and Raj Patel", ReaderContent.findByline(ReaderContent.clean("<p>ByJane DoeRaj PatelTransport correspondent</p><p>Text.</p>", base)))
        assertEquals("Hannah Barnes", ReaderContent.findByline("<p>ByHannah Barnes</p>"))
        assertEquals("Ana Lima", ReaderContent.tidyByline("Ana Lima"))
        assertNull(ReaderContent.findByline("<p>Byzantine politics returned this week, as everyone expected.</p>"))
    }
}
