package com.yoreader.app.fetch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.jsoup.Jsoup
import org.junit.Test

class ReadableHtmlTest {

    @Test
    fun marksTheElementOfEachParagraphReadAloud() {
        val r = Html.readable(
            "<h2>Título</h2><p>Uno <b>dos</b></p><figure><img src=x><figcaption>pie</figcaption></figure>" +
                "<div>Tres<br>cuatro</div><ul><li>cinco</li></ul>",
            firstIndex = 1,
        )
        assertEquals(listOf("Título", "Uno dos", "Tres", "cuatro", "cinco"), r.paragraphs)
        val doc = Jsoup.parseBodyFragment(r.html)
        assertEquals("1", doc.selectFirst("h2")!!.attr(Html.PARAGRAPH_ATTR))
        assertEquals("2", doc.selectFirst("p")!!.attr(Html.PARAGRAPH_ATTR))
        // Both lines of the div belong to it; the skipped figure stays on screen, unmarked.
        assertEquals("3 4", doc.selectFirst("div")!!.attr(Html.PARAGRAPH_ATTR))
        // ...with each one's length, so following can find where "cuatro" starts.
        assertEquals("4 6", doc.selectFirst("div")!!.attr(Html.PARAGRAPH_LENGTHS_ATTR))
        assertEquals("7", doc.selectFirst("p")!!.attr(Html.PARAGRAPH_LENGTHS_ATTR))
        assertEquals("5", doc.selectFirst("li")!!.attr(Html.PARAGRAPH_ATTR))
        assertTrue(doc.selectFirst("figure img") != null)
        assertFalse(doc.selectFirst("figure")!!.hasAttr(Html.PARAGRAPH_ATTR))
    }

    @Test
    fun removesTheArticlesOwnScripts() {
        val r = Html.readable(
            "<p onclick=\"steal()\">Hola <a href=\"javascript:steal()\">x</a> <a href=\"https://a.es/\">y</a></p>" +
                "<script>steal()</script><iframe src=\"https://video.example/embed\"></iframe>"
        )
        val doc = Jsoup.parseBodyFragment(r.html)
        assertTrue(doc.select("script").isEmpty())
        assertFalse(doc.selectFirst("p")!!.hasAttr("onclick"))
        assertFalse(doc.select("a")[0].hasAttr("href"))
        assertEquals("https://a.es/", doc.select("a")[1].attr("href"))
        assertTrue(doc.selectFirst("iframe")!!.hasAttr("sandbox"))
    }

    @Test
    fun wrapsLooseTextSoEachParagraphCanBeFollowed() {
        // Slashdot's feed: the summary is bare text with blank lines between paragraphs,
        // then a link and a <p> footer.
        val r = Html.readable(
            "\"Uno,\" writes CNN. \n\n\"Dos <i>y</i> tres.\" \n \nCuatro <a href=\"https://a.es/\">enlace</a>." +
                "<p>Read more at Slashdot.</p>",
            firstIndex = 1,
        )
        assertEquals(
            listOf("\"Uno,\" writes CNN.", "\"Dos y tres.\"", "Cuatro enlace.", "Read more at Slashdot."),
            r.paragraphs,
        )
        val ps = Jsoup.parseBodyFragment(r.html).select("p")
        assertEquals(listOf("1", "2", "3", "4"), ps.map { it.attr(Html.PARAGRAPH_ATTR) })
        assertEquals("https://a.es/", ps[2].selectFirst("a")!!.attr("href"))
    }

    @Test
    fun wrapsLooseTextInContainersThatHoldBlocks() {
        // La Voz de Galicia: a heading inside a <p> leaves the date after it loose in
        // the article's container, which must not become that paragraph's element.
        val r = Html.readable(
            "<div class=page><div><div><span>Pie de foto</span></div>" +
                "<p><h3>Subtítulo</h3><span><strong>20 dic 2026</strong> . Actualizado</span></p>" +
                "<p>Uno.</p><p>Dos.</p></div></div>",
            firstIndex = 1,
        )
        assertEquals(listOf("Pie de foto", "Subtítulo", "20 dic 2026 . Actualizado", "Uno.", "Dos."), r.paragraphs)
        val doc = Jsoup.parseBodyFragment(r.html)
        val holders = doc.select("[${Html.PARAGRAPH_ATTR}]")
        assertEquals(listOf("1", "2", "3", "4", "5"), holders.map { it.attr(Html.PARAGRAPH_ATTR) })
        assertTrue(holders.none { it.select("p, h3").size > 1 })
        assertEquals("p", holders[2].tagName())
    }

    @Test
    fun leavesTextInsideBlocksAlone() {
        val r = Html.readable("<div>Uno\n\nsigue</div>")
        assertEquals(listOf("Uno sigue"), r.paragraphs)
        assertTrue(Jsoup.parseBodyFragment(r.html).select("p").isEmpty())
    }

    @Test
    fun underscoreBlanksAreNotRead() {
        val html = "<p>Yo ____ a la escuela.</p><p>__________</p><p>snake_case stays</p>"
        val r = Html.readable(html)
        assertEquals(listOf("Yo a la escuela.", "snake_case stays"), r.paragraphs)
        // The page still shows them.
        assertTrue(r.html.contains("____"))
    }
}
