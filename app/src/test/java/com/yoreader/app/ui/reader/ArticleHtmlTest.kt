package com.yoreader.app.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Test

class ArticleHtmlTest {

    @Test
    fun removesHeadingThatRepeatsTheTitle() {
        val body = "<a href=\"/t\">Tribunales</a><h1 class=\"x\">El PSOE lleva a Hacienda los 242.000 euros de &quot;Okdiario&quot;</h1><p>Texto</p>"
        assertEquals(
            "<a href=\"/t\">Tribunales</a><p>Texto</p>",
            ArticleHtml.withoutRepeatedTitle(body, "El PSOE lleva a Hacienda los 242.000 euros de \"Okdiario\""),
        )
    }

    @Test
    fun removesHeadingThatRepeatsTheTitleWithOtherQuotes() {
        // animalshealth.es: the page title drops the headline's quotes; an ad comes first.
        val body = "<p><a href=\"/ad\"><img src=\"/banner.png\"></a></p>" +
            "<h1>Ganaderos critican la decisión de Castilla y León: “No es el camino”</h1><p>Texto</p>"
        assertEquals(
            "<p><a href=\"/ad\"><img src=\"/banner.png\"></a></p><p>Texto</p>",
            ArticleHtml.withoutRepeatedTitle(body, "Ganaderos critican la decisión de Castilla y León: No es el camino"),
        )
    }

    @Test
    fun keepsOtherHeadings() {
        val body = "<h2>Una sección</h2><p>Texto</p>"
        assertEquals(body, ArticleHtml.withoutRepeatedTitle(body, "Otro título"))
    }

    @Test
    fun zoomValueIsAFactor() {
        assertEquals("1", ArticleHtml.zoomValue(100))
        assertEquals("1.3", ArticleHtml.zoomValue(130))
        assertEquals("0.8", ArticleHtml.zoomValue(80))
    }

    @Test
    fun builtPagesCarryTheZoomToken() {
        assert(ArticleHtml.sample().contains("--yr-zoom: ${ArticleHtml.ZOOM_TOKEN}"))
    }

    @Test
    fun tapsOnParagraphsComeBackAsTheirNumber() {
        assertEquals(3, ArticleHtml.tappedParagraph("${ArticleHtml.TAP_SCHEME}:3"))
        assertEquals(0, ArticleHtml.tappedParagraph("${ArticleHtml.TAP_SCHEME}:0"))
        assertEquals(null, ArticleHtml.tappedParagraph("https://example.com/3"))
        assertEquals(null, ArticleHtml.tappedParagraph("${ArticleHtml.TAP_SCHEME}:x"))
        // Every built page listens for those taps.
        assert(ArticleHtml.sample().contains("'${ArticleHtml.TAP_SCHEME}:' + n"))
    }
}
