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
    fun titleWithTheSiteStillMatchesTheHeading() {
        // elpais.com: the page title adds " | Noticias de Madrid" to the headline.
        val title = "Vox pide a Ayuso que aplique la prioridad nacional y ella advierte: “Ahora que van a gobernar nos van a demostrar si es tan fácil” | Noticias de Madrid"
        val body = "<h1>Vox pide a Ayuso que aplique la prioridad nacional y ella advierte: “Ahora que van a gobernar nos van a demostrar si es tan fácil”</h1><h2>Vox le insistirá</h2><p>Texto</p>"
        assertEquals("<h2>Vox le insistirá</h2><p>Texto</p>", ArticleHtml.withoutRepeatedTitle(body, title))
        assertEquals(title.substringBefore(" | "), ArticleHtml.titleWithoutSite(body, title))
        // Several parts: cut as far as needed. No matching heading: the title stays.
        assertEquals("Uno - dos", ArticleHtml.titleWithoutSite("<h1>Uno - dos</h1>", "Uno - dos | Sección | Diario"))
        assertEquals("Otro | Diario", ArticleHtml.titleWithoutSite("<h1>Distinto</h1><p>x</p>", "Otro | Diario"))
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

    @Test
    fun headlineLinksToTheOriginalPage() {
        val a = com.yoreader.app.data.Article(
            feedId = 1, guid = "g", title = "Un titular", link = "https://example.es/a?x=1&y=\"2\"",
            contentHtml = "<p>Texto</p>",
        )
        val html = ArticleHtml.build(a, "Feed", cleaned = false)
        assert(html.contains("<a class=\"yr-title\" href=\"https://example.es/a?x=1&amp;y=&quot;2&quot;\">Un titular</a>"))
        // No link: a plain headline.
        val plain = ArticleHtml.build(a.copy(link = ""), "Feed", cleaned = false)
        assert(!plain.contains("yr-title\""))
    }
}
