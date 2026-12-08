package dev.osianj.gazette.fetch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HtmlTextTest {

    @Test fun decodesEntitiesAndCollapsesWhitespace() {
        assertEquals("Fish & chips – “today”", HtmlText.toPlainText("<p>Fish &amp; chips&nbsp;&ndash;\n  &ldquo;today&rdquo;</p>"))
    }

    @Test fun stripsWordPressBoilerplate() {
        val html = "<p>Real summary here.</p><p>The post Some Title appeared first on Some Blog.</p>"
        assertEquals("Real summary here.", HtmlText.summary(html))
        assertEquals("Lead text.", HtmlText.summary("Lead text. Continue reading →"))
        assertEquals("Lead text.", HtmlText.summary("Lead text. [&#8230;]"))
    }

    @Test fun truncatesAtSentenceWhenNearEnd() {
        val text = "First sentence is here. Second sentence is a good deal longer and keeps going on."
        assertEquals("First sentence is here.", HtmlText.truncate(text, 34))
    }

    @Test fun truncatesAtWordWithEllipsis() {
        val text = "One two three four five six seven eight nine ten"
        val cut = HtmlText.truncate(text, 20)
        assertTrue(cut, cut.endsWith("…") && cut.length <= 21 && !cut.contains("fiv…"))
    }

    @Test fun shortTextUntouched() {
        assertEquals("Short.", HtmlText.truncate("Short.", 100))
    }

    @Test fun firstImageSkipsPixelsAndResolves() {
        val html = """<img src="https://stats.wordpress.com/b.gif" width="1" height="1"><img data-src="/a/photo.jpg">"""
        assertEquals("https://example.com/a/photo.jpg", HtmlText.firstImage(html, "https://example.com/post"))
    }

    @Test fun firstImageNoneFound() {
        assertNull(HtmlText.firstImage("<p>No pictures</p>", "https://example.com"))
        assertNull(HtmlText.firstImage(null, null))
    }
}
