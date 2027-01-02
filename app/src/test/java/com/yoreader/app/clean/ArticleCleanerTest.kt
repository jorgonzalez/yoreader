package com.yoreader.app.clean

import com.yoreader.app.fetch.Html
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArticleCleanerTest {

    private val body = List(6) { i ->
        "<p>Párrafo número ${i + 1} del artículo. El Gobierno anunció hoy nuevas medidas para " +
            "reforzar la seguridad en la frontera, según explicaron fuentes oficiales a la prensa.</p>"
    }.joinToString("\n")

    private val page = """
        <!DOCTYPE html>
        <html lang="es"><head><meta charset="utf-8"><title>Noticia</title>
        <script>var tracking = "no leer esto";</script></head>
        <body>
          <nav><a href="/">Portada</a> <a href="/deportes">Deportes</a> <a href="/opinion">Opinión</a></nav>
          <div class="cookie-banner">Aceptar cookies</div>
          <main><article>
            <h1>Titular de la noticia</h1>
            <figure><img src="/img/foto.jpg"><figcaption>Pie de foto</figcaption></figure>
            $body
          </article></main>
          <aside class="related"><h3>Te puede interesar</h3><ul><li><a href="/x">Otra noticia</a></li></ul></aside>
          <footer>© Periódico. Aviso legal.</footer>
        </body></html>
    """.trimIndent()

    @Test
    fun keepsTheArticleAndDropsClutter() {
        val result = ArticleCleaner.extract(page.toByteArray(), "https://example.es/noticia")
        assertTrue(result is CleanResult.Success)
        result as CleanResult.Success
        assertTrue("Párrafo número 1" in result.text)
        assertTrue("Párrafo número 6" in result.text)
        for (clutter in listOf("Portada", "Aceptar cookies", "Te puede interesar", "Aviso legal", "no leer esto")) {
            assertFalse("should drop '$clutter'", clutter in result.text)
        }
        // Paragraphs are kept apart for reading aloud.
        assertTrue(result.text.split("\n\n").size >= 6)
        // Relative image links are made absolute so the reader can load them.
        assertTrue("https://example.es/img/foto.jpg" in result.html)
    }

    @Test
    fun dropsTheNextStoryLoadedBelowTheArticle() {
        // As Univision's page is once loaded: the next story ("Más para leer") sits inside
        // the article, longer than it, with its own address in data-permalink.
        val own = (1..4).joinToString("") { "<p>El Senado votó hoy, párrafo $it, sobre los archivos con bastante detalle y contexto.</p>" }
        val next = (1..12).joinToString("") { "<p>Los vehículos chinos, párrafo $it, quedarán prohibidos durante al menos quince años.</p>" }
        val loaded = """
            <html><head><title>El Senado anula el veto</title>
            <link rel="canonical" href="https://www.univision.com/noticias/politica/el-senado-anula-el-veto/"></head>
            <body><article class="progress-root"><header><h1>El Senado anula el veto</h1></header>
            <div>$own</div>
            <section aria-label="Artículos recomendados">
              <article class="progress-item" data-permalink="https://www.univision.com/noticias/politica/vehiculos-chinos">
                <span>Más para leer</span><h2>El Congreso prohíbe los vehículos chinos</h2><div>$next</div>
              </article>
            </section></article></body></html>
        """.trimIndent()
        val result = ArticleCleaner.extract(loaded, "https://www.univision.com/noticias/politica/el-senado-anula-el-veto")
        assertTrue(result is CleanResult.Success)
        result as CleanResult.Success
        assertTrue("El Senado votó hoy, párrafo 4" in result.text)
        assertFalse("vehículos chinos" in result.text)
    }

    @Test
    fun dropsTheSitesTeasersForItsOtherStories() {
        // As on Xataka: a card linking to another story of the site, and a closing
        // "En Xataka | …" line. The credit line and links within sentences stay.
        val body = (1..6).joinToString("") { "<p>Mistral presenta sus modelos, párrafo $it, con frases suficientes para que cuente.</p>" }
        val page = """
            <html><head><title>Mistral</title></head><body><article><h1>Mistral</h1>$body
            <p>Como <a href="https://www.xataka.com/ia/otra">contamos en Xataka</a>, sigue la carrera.</p>
            <div class="desvio"><div><a href="https://www.xataka.com/ia/widgets"><img src="https://i.blogs.es/w.jpg" alt="Widgets"></a></div>
              <div><a href="https://www.xataka.com/ia/widgets">En Xataka</a><a href="https://www.xataka.com/ia/widgets">He creado widgets con Claude</a></div></div>
            <p>Imágenes | <a href="https://mistral.ai">Mistral AI</a></p>
            <p>En Xataka | <a href="https://www.xataka.com/ia/agentes">Así son los agentes de IA</a></p>
            </article></body></html>
        """.trimIndent()
        val result = ArticleCleaner.extract(page, "https://www.xataka.com/ia/mistral")
        assertTrue(result is CleanResult.Success)
        result as CleanResult.Success
        assertTrue("párrafo 6" in result.text)
        assertTrue("contamos en Xataka" in result.text)
        assertTrue("Imágenes | Mistral AI" in result.text)
        assertFalse("widgets" in result.html)
        assertFalse("agentes de IA" in result.text)
    }

    @Test
    fun dropsTheAuthorBios() {
        // As on La Vanguardia: a bio box per author under the text.
        val body = (1..6).joinToString("") { "<p>El impuesto a la banca, párrafo $it, con frases suficientes para que cuente.</p>" }
        val page = """
            <html><head><title>Impuesto</title></head><body><article><h1>Impuesto</h1>$body
            <div class="content_component signature">
            <div class="signature_author"><div class="author_details"><p class="author_name">Fernando H. Valls</p>
            <a class="author_link" href="https://www.lavanguardia.com/autores/fernando-h-valls.html">Ver más artículos</a></div>
            <p class="author_bio">Redactor de la sección de Economía de La Vanguardia en la redacción de Madrid.</p></div>
            </div>
            </article></body></html>
        """.trimIndent()
        val result = ArticleCleaner.extract(page, "https://www.lavanguardia.com/economia/20261218/1/impuesto.html")
        assertTrue(result is CleanResult.Success)
        result as CleanResult.Success
        assertTrue("párrafo 6" in result.text)
        assertFalse("Redactor de la sección" in result.text)
        assertFalse("Ver más artículos" in result.text)
    }

    @Test
    fun dropsTheEmptyRelatedBoxAndTheClosingAppPromo() {
        // As on AS: a "Noticias relacionadas" box whose headlines load later, and a last
        // paragraph promoting the app. A tracked link in the middle of the text stays.
        val body = (1..6).joinToString("") { "<p>Los árbitros cobran más, párrafo $it, con frases suficientes para que cuente.</p>" }
        val page = """
            <html><head><title>Árbitros</title></head><body><article><h1>Árbitros</h1>$body
            <section class="a_rel"><header><h2 class="a_rel_t">Noticias relacionadas</h2></header>
            <div class="a_rel_b"><div class="s"></div><div class="s"></div></div></section>
            <p>Lo cuenta <a href="https://example.com/informe?utm_source=web">un informe</a> de la Liga.</p>
            <p>Los de la NBA ganan hasta medio millón de euros, y los de la NHL unos 450.000.</p>
            <p><b>¡Lleva el deporte contigo! </b>Descarga la App de AS para recibir alertas al instante.
            <a href="https://trackingcodes.prisamedia.com/as.html?utm_campaign=cierre_articulo&amp;utm_source=web">Descárgala aquí.</a>
            <i>¿Además buscas licenciar contenido? Haz clic </i>
            <a href="https://profesional.elpais.com/soluciones-sindicacion?utm_source=crosslinking">aquí</a></p>
            </article></body></html>
        """.trimIndent()
        val result = ArticleCleaner.extract(page, "https://as.com/futbol/primera/los-arbitros-mejor-pagados-f202612-n/")
        assertTrue(result is CleanResult.Success)
        result as CleanResult.Success
        assertTrue("párrafo 6" in result.text)
        assertTrue("un informe" in result.text)
        assertTrue("medio millón" in result.text)
        assertFalse("Noticias relacionadas" in result.text)
        assertFalse("Lleva el deporte" in result.text)
        assertFalse("licenciar" in result.text)
    }

    @Test
    fun dropsTheLabelledListOfTheSitesOtherStories() {
        // As on Microsiervos: "Relacionados:" and a list of links to other stories.
        // A list of sources elsewhere, or with text around the links, stays.
        val body = (1..6).joinToString("") { "<p>El cohete Miura 5 avanza, párrafo $it, con frases suficientes para que cuente.</p>" }
        val page = """
            <html><head><title>Miura</title></head><body><article><h1>Miura</h1>$body
            <p>Fuentes:</p>
            <ul><li><a href="https://pldspace.com/noticia">Nota de PLD Space</a></li></ul>
            <p>Lo que contamos:</p>
            <ul><li>Antes, <a href="https://www.microsiervos.com/archivo/espacio/antes.html">la prueba</a> de 2025</li></ul>
            <p>Relacionados:</p>
            <ul>
            <li><a href="https://www.microsiervos.com/archivo/espacio/miura-lento.html">El Miura 5 avanza lento</a></li>
            <li><a href="https://www.microsiervos.com/archivo/espacio/otra.html">Otra historia del espacio</a></li>
            </ul>
            </article></body></html>
        """.trimIndent()
        val result = ArticleCleaner.extract(page, "http://www.microsiervos.com/archivo/espacio/miura.html")
        assertTrue(result is CleanResult.Success)
        result as CleanResult.Success
        assertTrue("párrafo 6" in result.text)
        assertTrue("Nota de PLD Space" in result.text)
        assertTrue("la prueba" in result.text)
        assertFalse("Relacionados" in result.text)
        assertFalse("avanza lento" in result.text)
        assertFalse("Otra historia" in result.text)
    }

    @Test
    fun keepsAnArticleThatNamesThisPage() {
        val body = (1..6).joinToString("") { "<p>Texto del artículo, párrafo $it, con frases suficientes para que cuente.</p>" }
        val page = """
            <html><head><title>Noticia</title><meta property="og:url" content="https://example.es/noticia"></head>
            <body><article data-url="https://www.example.es/noticia/"><h2>Noticia</h2>$body</article></body></html>
        """.trimIndent()
        val result = ArticleCleaner.extract(page, "https://example.es/noticia?utm_source=x")
        assertTrue(result is CleanResult.Success)
        assertTrue("párrafo 6" in (result as CleanResult.Success).text)
    }

    @Test
    fun cleansAPageAlreadyLoadedAsText() {
        // As read from the in-app browser: already text, so a charset in the page
        // (here a wrong one) must not change it.
        val loaded = page.replace("<head>", "<head><meta charset=\"iso-8859-1\">")
        val result = ArticleCleaner.extract(loaded, "https://example.es/noticia")
        assertTrue(result is CleanResult.Success)
        result as CleanResult.Success
        assertTrue("Párrafo número 1" in result.text)
        assertFalse("Aceptar cookies" in result.text)
    }

    // Shaped like Cloudflare's check page (2025), which has enough text to pass for an article.
    private val browserCheck = """
        <!DOCTYPE html><html lang="en-US"><head><title>Just a moment...</title></head><body>
          <div class="main-wrapper" role="main"><div class="main-content">
            <h1 class="zone-name-title h1">slashdot.org</h1>
            <p class="h2">Performing security verification</p>
            <p>This website uses a security service to protect against malicious bots. This page is
            displayed while the website verifies you are not a bot. Verification usually takes a few
            seconds, after which the page you asked for is shown. If it doesn't, make sure that
            JavaScript and cookies are turned on in your browser, then reload the page.</p>
            <noscript><span id="challenge-error-text">Enable JavaScript and cookies to continue</span></noscript>
          </div></div>
          <div class="footer">Ray ID: 8f3a0c1d2e4b5a69 · Performance &amp; Security by Cloudflare · Privacy</div>
          <script>(function(){window._cf_chl_opt = {cvId: '3', cZone: 'slashdot.org'};}());</script>
        </body></html>
    """.trimIndent()

    @Test
    fun browserCheckPagesAreBlockedNotArticles() {
        val result = ArticleCleaner.extract(browserCheck.toByteArray(), "https://slashdot.org/story/1")
        assertTrue(result is CleanResult.Failure)
        assertTrue((result as CleanResult.Failure).blocked)
    }

    @Test
    fun browserCheckIsFoundByItsWordsToo() {
        // Without the markup markers (e.g. as a WebView shows it after scripts ran).
        val bare = browserCheck.replace(Regex("<noscript>.*</noscript>|<script>.*</script>"), "")
        val result = ArticleCleaner.extract(bare.toByteArray(), "https://slashdot.org/story/1")
        assertTrue(result is CleanResult.Failure)
    }

    @Test
    fun articlesThatMentionBrowserChecksAreKept() {
        val page = """
            <html><body><article>
              <p>Many sites now show a "Performing security verification" page before the article.</p>
              $body
            </article>
            <script src="/cdn-cgi/challenge-platform/scripts/jsd/main.js"></script></body></html>
        """.trimIndent()
        assertTrue(ArticleCleaner.extract(page.toByteArray(), "https://example.es/noticia") is CleanResult.Success)
    }

    @Test
    fun keepsAnArticleWhoseClassMentionsShare() {
        // metropolitano.gal (WordPress, JNews theme): the body is in "entry-content no-share",
        // and embedded posts (blockquotes) make Readability pick it as part of a bigger block.
        val quote = "<blockquote><p>Una cita de una red social, con bastante texto, comas, y más palabras.</p></blockquote>"
        val page = """
            <html><head><title>Noticia</title></head><body><div class="wrap">
              <div class="entry-content  no-share"><div class="content-inner">
                $body $quote $body $quote
              </div></div>
            </div></body></html>
        """.trimIndent()
        val result = ArticleCleaner.extract(page.toByteArray(), "https://example.es/noticia")
        assertTrue(result is CleanResult.Success)
        result as CleanResult.Success
        assertTrue("Párrafo número 1" in result.text)
        assertTrue("Párrafo número 6" in result.text)
    }

    @Test
    fun keepsAnArticleInsideAPageWideForm() {
        // diariodeburgos.es (ASP.NET): the whole page is one <form>; a cookie notice is outside
        // it, and was all that clean up found. (On a page this small Readability may keep the
        // notice too, as part of <body>; on the real page it doesn't.)
        val page = """
            <html><head><title>Noticia</title></head><body>
              <div id="AvisoCmpRechazado"><h2>Has decidido rechazar las cookies</h2>
                <div class="texto"><p>Cuando acepta las cookies no solo acepta publicidad personalizada,
                también respalda un servicio gratuito de información veraz y contribuye a que el
                diario siga ofreciéndole con rigor la actualidad de su ciudad y su provincia.</p>
                <p>Siempre tendrá la opción de volver a rechazarlas a través del apartado Privacidad
                que encontrará en la esquina inferior derecha.</p></div></div>
              <form action="/buscar"><input name="q"><button>Buscar</button></form>
              <form method="post" action="/noticia/1"><main><div id="divContenidos"><div id="div3Columnas">
                <article><div class="3Col"><div id="articulo">
                  <div class="CuerpoNoticiaFicha"><span id="lblTextoNoticia">$body</span></div>
                </div></div></article>
              </div></div></main></form>
            </body></html>
        """.trimIndent()
        val result = ArticleCleaner.extract(page.toByteArray(), "https://example.es/noticia")
        assertTrue(result is CleanResult.Success)
        result as CleanResult.Success
        assertTrue("Párrafo número 1" in result.text)
        assertTrue("Párrafo número 6" in result.text)
        assertFalse("Buscar" in result.text)
    }

    @Test
    fun teaserPagesAreRejected() {
        val result = ArticleCleaner.extract(
            "<html><body><p>Suscríbete para seguir leyendo.</p></body></html>".toByteArray(),
            "https://example.es/x",
        )
        assertTrue(result is CleanResult.Failure)
    }

    @Test
    fun paragraphsFromHtml() {
        assertEquals(
            listOf("Título", "Uno & dos", "Tres", "cuatro"),
            Html.toParagraphs(
                "<h2>Título</h2><p>Uno &amp; dos</p><script>x()</script>" +
                    "<figure><figcaption>pie</figcaption></figure><p>Tres<br>cuatro</p>"
            ),
        )
    }

    @Test
    fun paragraphsSkipHtmlInAttributesAndHiddenText() {
        // As on cnnespanol.cnn.com: a video player with HTML inside its attributes.
        assertEquals(
            listOf("Visible", "Also visible"),
            Html.toParagraphs(
                "<div data-description=\"<p>Secret description</p>\" data-x='a > b'>" +
                    "<p>Visible</p></div><p hidden>Hidden</p>" +
                    "<span aria-hidden=\"true\">icon</span><div style=\"display: none\">no</div>" +
                    "<p>Also visible</p>"
            ),
        )
    }

    @Test
    fun dropsCookieConsentDialogs() {
        // elperiodicodelaenergia.com in the in-app browser: Cookiebot adds its dialog with
        // a list of 1,000+ ad vendors, much longer than the article.
        val vendors = List(200) { i ->
            "<div class=\"CookieCard\"><p>Proveedor $i, S.L. Propósito (Consentimiento): almacenar " +
                "la información en un dispositivo y/o acceder a ella, crear perfiles para publicidad.</p></div>"
        }.joinToString("\n")
        val consented = page.replace(
            "<footer>",
            "<div id=\"CybotCookiebotDialog\"><h2>Esta web utiliza cookies</h2>$vendors</div><footer>",
        )
        val result = ArticleCleaner.extract(consented, "https://example.es/noticia")
        assertTrue(result is CleanResult.Success)
        result as CleanResult.Success
        assertTrue(result.text.contains("Párrafo número 6"))
        assertFalse(result.text.contains("Proveedor"))
    }

    @Test
    fun dropsASitesOwnConsentWall() {
        // adslzone.net: its own "pay or accept cookies" wall, #gaz-gdpr-modal, was picked
        // as the article.
        val wall = List(8) { i ->
            "<p>Lamentablemente, no podemos ofrecer nuestro servicio financiado por publicidad $i, " +
                "sin su consentimiento para anuncios personalizados, o suscríbase desde 1,67 euros al mes.</p>"
        }.joinToString("\n")
        val walled = page.replace("<main>", "<div id=\"gaz-gdpr-modal\" class=\"gaz-gdpr-modal\">$wall</div><main>")
        val result = ArticleCleaner.extract(walled, "https://example.es/noticia")
        assertTrue(result is CleanResult.Success)
        result as CleanResult.Success
        assertTrue(result.text.contains("Párrafo número 6"))
        assertFalse(result.text.contains("Lamentablemente"))
    }

    @Test
    fun keepsAnArticleInsideAnElementNamedConsent() {
        val named = page.replace("<main>", "<main class=\"consent-given\">")
        val result = ArticleCleaner.extract(named, "https://example.es/noticia")
        assertTrue(result is CleanResult.Success)
        assertTrue((result as CleanResult.Success).text.contains("Párrafo número 6"))
    }

    @Test
    fun dropsNamedAdBoxesButKeepsTheArticle() {
        // animalshealth.es: the banner sits in div.publi right above the article.
        val withAd = page
            .replace("<h1>", "<div class=\"publi\"><a href=\"https://ads.example/x\"><img src=\"/publicidad/letifend.png\"></a></div><h1>")
            .replace("<figure>", "<div id=\"ad-slot_2\">Publicidad</div><figure>")
        val result = ArticleCleaner.extract(withAd.toByteArray(), "https://example.es/noticia") as CleanResult.Success
        assertFalse("letifend" in result.html)
        assertFalse("Publicidad" in result.text)
        assertTrue("Párrafo número 6" in result.text)

        // A long element with such a name is content, not an ad box.
        val named = page.replace("<article>", "<article class=\"ad-free\">")
        val kept = ArticleCleaner.extract(named.toByteArray(), "https://example.es/noticia") as CleanResult.Success
        assertTrue("Párrafo número 1" in kept.text)
    }

    @Test
    fun dropsAudioPlayersButKeepsTheArticle() {
        // cadenaser.com: each audio player left its timer and a hidden "copied" message.
        val player = "<div id=\"player-1795173887905\" class=\"c-player-audio \"><button class=\"bt-play\"></button>" +
            "<div class=\"c-copiado\"><p>El código iframe se ha copiado en el portapapeles</p></div>" +
            "<div class=\"d-audio\"><p class=\"tit\">Antonio Morano &quot;una resonancia magnética a tiempo me hubiera salvado la vida&quot;</p>" +
            "<div class=\"c-times\"><span class=\"t-progreso\">00:00:00</span><span class=\"t-total-audio\">00:34</span></div></div>" +
            "<div class=\"c-opciones c-comun\"><button>Copiar</button><a href=\"/a.mp3\">Descargar</a><button>Compartir</button><button>Cerrar</button></div>" +
            "<div class=\"c-opciones c-share\"><button>Facebook</button><button>Twitter</button><button>Linkedin</button><button>WhatsApp</button>" +
            "<button>Copiar enlace</button><button>Copiar código iframe para insertar el audio</button><button>Cerrar</button></div></div>"
        val withPlayer = page.replace("<figure>", "$player<figure>")
        val result = ArticleCleaner.extract(withPlayer.toByteArray(), "https://example.es/noticia") as CleanResult.Success
        assertFalse("iframe" in result.text)
        assertFalse("00:34" in result.text)
        assertTrue("Párrafo número 6" in result.text)
    }

    @Test
    fun dropsLoginWindowsButKeepsTheArticle() {
        // xataka.com: the login / sign-up window and its hidden errors ended up in the article.
        val modal = "<div class=\"a-modal-wrapper js-a-modal-wrapper js-overlay\" id=\"js-loggedin\">" +
            "<section class=\"o-usernav-section login-modal js-user-login\" id=\"nav-login\"><div class=\"a-modal\">" +
            "<header class=\"a-modal__header\"><button>Cerrar</button><div class=\"a-modal__title\">Entra en Xataka</div></header>" +
            "<div class=\"a-modal__content\"><p class=\"wsl_error hide\">Error: tu correo electrónico o tu contraseña no son correctos</p>" +
            "<p class=\"wsl_error hide\">Algo ha fallado. Recarga la página e inténtalo de nuevo.</p>" +
            "<form><label>Correo electrónico</label><input type=\"email\"><label>Contraseña</label><input type=\"password\">" +
            "<button>Iniciar sesión</button></form></div></div></section>" +
            "<section class=\"o-usernav-section register-modal\" id=\"nav-register\"><div class=\"a-modal\">" +
            "<p class=\"wsl_error hide\">Error: ya existe una cuenta con esa misma dirección de correo</p>" +
            "<p class=\"wsl_error hide\">Error: el correo electrónico no tiene el formato válido</p></div></section></div>"
        val withModal = page.replace("</article>", "$modal</article>")
        val result = ArticleCleaner.extract(withModal.toByteArray(), "https://example.es/noticia") as CleanResult.Success
        assertFalse("contraseña" in result.text)
        assertFalse("Error:" in result.text)
        assertTrue("Párrafo número 6" in result.text)
    }

    @Test
    fun dropsComplianzCookieBanners() {
        // menoslectivas.org (saved page without scripts and styles): a short page, and
        // Readability took its Complianz cookie banner for the article.
        val html = javaClass.getResource("/clean/menoslectivas.html")!!.readBytes()
        val result = ArticleCleaner.extract(html, "https://menoslectivas.org/caja-de-resistencia-menos-lectivas/") as CleanResult.Success
        assertFalse("almacenamiento" in result.text)
        assertTrue("Gastos de logística" in result.text)
    }

    @Test
    fun dropsRelatedLinkBoxesInsideTheArticle() {
        // cadenaser.com: a "Más información" box with related headlines between paragraphs.
        val related = "<section class=\"c-sum la\"><p>Más información</p><ul>" +
            "<li><a href=\"/a\"><div><span>Una lancha de 1.800 caballos en A Guarda, la pista que delató al narco</span></div></a></li>" +
            "<li><a href=\"/b\"><div><span>La jueza decreta el ingreso en prisión provisional sin fianza</span></div></a></li></ul></section>"
        val withRelated = page.replace("</figure>", "</figure>$related")
        val result = ArticleCleaner.extract(withRelated.toByteArray(), "https://example.es/noticia") as CleanResult.Success
        assertFalse("Más información" in result.text)
        assertFalse("Una lancha" in result.text)
        assertTrue("Párrafo número 1" in result.text)
        assertTrue("Párrafo número 6" in result.text)
    }

    @Test
    fun keepsArticleTextThatStartsLikeARelatedBox() {
        // A paragraph block with few links is text, even if it opens with "Más información".
        val text = "<div><p>Más información sobre el caso llegará mañana, según fuentes de la investigación " +
            "consultadas por <a href=\"/ser\">la SER</a>.</p></div>"
        val withText = page.replace("</figure>", "</figure>$text")
        val result = ArticleCleaner.extract(withText.toByteArray(), "https://example.es/noticia") as CleanResult.Success
        assertTrue("Más información sobre el caso" in result.text)
    }

    @Test
    fun dropsPromoBoxesWithCampaignLinks() {
        // cadenaser.com: an app ad inside the article text.
        val promo = "<section class=\"p-a-fa\"><div class=\"p-a-fa-c\"><img src=\"/app.png\" alt=\"App\">" +
            "<div class=\"p-a-fa-c-t\"><p>Descubre la nueva app de Cadena SER <span>Te ofrecemos una mejor experiencia de audio y video</span></p>" +
            "<a href=\"https://trackingcodes.example.com/ser.html?utm_campaign=app-include-articulo&utm_source=web\">Descargar</a></div></div></section>"
        val withPromo = page.replace("</figure>", "</figure>$promo")
        val result = ArticleCleaner.extract(withPromo.toByteArray(), "https://example.es/noticia") as CleanResult.Success
        assertFalse("Descubre la nueva app" in result.text)
        assertFalse("Descargar" in result.text)
        assertTrue("Párrafo número 6" in result.text)
    }

    @Test
    fun dropsHeadlineSidebarsButKeepsTextAsides() {
        // cadenaser.com: "Noticias Radio Galicia" (aside.lml), a list of other headlines.
        val sidebar = "<aside class=\"lml\"><p><span>Noticias Radio Galicia</span></p><ul>" +
            "<li><a href=\"/a\">Finaliza el reto del Fiat 500 en Coruña tras 52 horas con tres finalistas</a><p>14/12/2026</p></li>" +
            "<li><a href=\"/b\">La presidenta de la Diputación de Lugo se pronuncia sobre la situación de Sargadelos</a><p>14/12/2026</p></li></ul></aside>"
        val quote = "<aside class=\"quote\"><p>Cita destacada: el operativo en tierra era clave para la red, según los investigadores.</p></aside>"
        val withAsides = page.replace("</figure>", "</figure>$quote").replace("</article>", "$sidebar</article>")
        val result = ArticleCleaner.extract(withAsides.toByteArray(), "https://example.es/noticia") as CleanResult.Success
        assertFalse("Noticias Radio Galicia" in result.text)
        assertFalse("Fiat 500" in result.text)
        assertTrue("Cita destacada" in result.text)
        assertTrue("Párrafo número 6" in result.text)
    }

    private val notFree = "<script type=\"application/ld+json\">{\"@type\":\"NewsArticle\",\"isAccessibleForFree\":false}</script>"
    private val freePart = "<div class=\"summary\"><p>La Comisión Europea amenaza con dejar fuera de juego los planes del club. " +
        "La Dirección General de Competencia analiza la posible concesión de ayudas públicas por la recalificación.</p></div>"

    private fun subscriberPage(visible: String, hidden: String) = """
        <!DOCTYPE html><html lang="es"><head><meta charset="utf-8"><title>Noticia</title>$notFree</head>
        <body><main><article><h1>Titular de la noticia</h1>$visible$hidden</article></main></body></html>
    """.trimIndent()

    @Test
    fun subscriberOnlyArticlesShowTheFreePartWithoutANote() {
        // elconfidencial.com: the whole text is sent inside a hidden element for subscribers.
        val page = subscriberPage(freePart, "<div id=\"news-body-cc\" hidden>$body<p>Texto solo para suscriptores.</p></div>")
        val result = ArticleCleaner.extract(page.toByteArray(), "https://example.es/noticia") as CleanResult.Success
        assertTrue("La Comisión Europea" in result.text)
        assertTrue(result.text.endsWith("por la recalificación."))
        // The held-back text isn't kept, not even hidden.
        assertFalse("suscriptores" in result.html)
        assertFalse("Párrafo número 1" in result.html)
    }

    @Test
    fun subscribersGetTheWholeArticle() {
        // Cleaned from a logged-in browser page: nothing hidden, the full text shows.
        val page = subscriberPage(freePart + body + body, "")
        val result = ArticleCleaner.extract(page.toByteArray(), "https://example.es/noticia") as CleanResult.Success
        assertTrue("Párrafo número 6" in result.text)
    }

    private val paidPart = "<script type=\"application/ld+json\">{\"@type\":\"NewsArticle\",\"isAccessibleForFree\":false," +
        "\"hasPart\":{\"@type\":\"WebPageElement\",\"isAccessibleForFree\":false,\"cssSelector\":\".a_b_wall\"}}</script>"
    private val wall = "<div class=\"a_b_wall _dn\"><p>lo.html\" target=\"_self\" rel=\"\" data-link-track-dtm=\"\"&gt; " +
        "la inteligencia artificial.</p><p class=\"g-pstyle0\">Principales variables</p>$body</div>"
    private val offer = "<div class=\"a_s\" id=\"ctn_freemium_article\"><h3>6,99€: 1 año de EL PAÍS</h3>" +
        "<div>Aprovecha esta oferta especial</div><a href=\"/suscripciones/\">Seguir leyendo</a></div>"

    private fun paidPage(inside: String) = """
        <!DOCTYPE html><html lang="es"><head><meta charset="utf-8"><title>Noticia</title>$paidPart</head>
        <body><main><article><h1>Titular de la noticia</h1>$freePart$inside</article></main></body></html>
    """.trimIndent()

    @Test
    fun aPaidPartThePageSendsIsKeptAndRepaired() {
        // elpais.com: the rest of the article is hidden with a class and starts in the middle of a link.
        val start = "<p>La Comisión Europea amenaza con dejar fuera de juego los planes del club, movidos por:</p>"
        val page = paidPage(start + offer + "<div id=\"ad\"></div>" + wall +
            "<div style=\"display:none\">${"Un aviso oculto que no es del artículo. ".repeat(10)}</div>")
        val result = ArticleCleaner.extract(page.toByteArray(), "https://example.es/noticia") as CleanResult.Success
        assertFalse(result.partial)
        assertTrue("movidos por: la inteligencia artificial." in result.text)
        assertTrue("Párrafo número 6" in result.text)
        assertFalse("target=" in result.html)
        assertFalse("Principales variables" in result.html)
        assertFalse("oferta" in result.html)
        assertFalse("aviso oculto" in result.html)
    }

    @Test
    fun aPaidPartThatStartsANewParagraphIsNotJoined() {
        val page = paidPage("<p>Primera parte del artículo, que termina aquí.</p>$offer<div class=\"a_b_wall _dn\">$body</div>")
        val result = ArticleCleaner.extract(page.toByteArray(), "https://example.es/noticia") as CleanResult.Success
        assertTrue("termina aquí.\n\nPárrafo número 1" in result.text)
    }

    @Test
    fun theDotsThePageAddsToTheFreePartAreDropped() {
        fun text(end: String, next: String) = (ArticleCleaner.extract(
            paidPage("<p>Primera parte del artículo, $end</p>$offer<div class=\"a_b_wall _dn\"><p>$next</p>$body</div>").toByteArray(),
            "https://example.es/noticia"
        ) as CleanResult.Success).text
        assertTrue("que termina aquí.\n\nSé que" in text("que termina aquí....", "Sé que suena un poco místico."))
        assertTrue("que sigue en la otra mitad" in text("que sigue...", "en la otra mitad."))
        // The author's own.
        assertTrue("y entonces...\n\nSé que" in text("y entonces...", "Sé que suena un poco místico."))
    }

    @Test
    fun anOfferWithoutThePaidPartMeansTheArticleIsPartial() {
        val result = ArticleCleaner.extract(paidPage(offer).toByteArray(), "https://example.es/noticia") as CleanResult.Success
        assertTrue(result.partial)
        assertTrue(result.text.endsWith("por la recalificación."))
        assertFalse("oferta" in result.html)
    }

    @Test
    fun subscribersKeepThePaidPartTheSchemaNames() {
        // A logged-in page has no offer: the part named as paid is the subscriber's text.
        val result = ArticleCleaner.extract(paidPage("<div class=\"a_b_wall\">$body</div>").toByteArray(), "https://example.es/noticia") as CleanResult.Success
        assertTrue("Párrafo número 6" in result.text)
    }

    private fun abcPage(spanAttributes: String, divAttributes: String) =
        paidPage("<p>¿Ven ese puntito <span class=\"paywall\" $spanAttributes>brillante en la foto?</span></p>" +
            "<div class=\"paywall\" $divAttributes>$body</div>").replace(".a_b_wall", ".paywall")

    @Test
    fun anArticleThePageOpensIsKeptWhole() {
        // abc.es as downloaded: closed, so only the free part, marked as such.
        val closed = ArticleCleaner.extract(abcPage("data-85f", "data-85f hidden").toByteArray(), "https://example.es/noticia") as CleanResult.Success
        assertTrue(closed.partial)
        assertFalse("brillante" in closed.html)
        assertFalse("Párrafo número 6" in closed.html)
        // The same page after its scripts opened it: its "paywall" parts aren't an offer.
        val opened = ArticleCleaner.extract(abcPage("", ""), "https://example.es/noticia") as CleanResult.Success
        assertFalse(opened.partial)
        assertTrue("¿Ven ese puntito brillante en la foto?" in opened.text)
        assertTrue("Párrafo número 6" in opened.text)
    }

    @Test
    fun subscriberOnlyArticlesWithNothingFreeSaySo() {
        val page = subscriberPage("", "<div hidden>$body</div>")
        val result = ArticleCleaner.extract(page.toByteArray(), "https://example.es/noticia")
        assertEquals(CleanResult.Failure("This article is for subscribers only"), result)
    }

    private val standfirst = "La Comisión Europea está examinando la posible concesión de ayudas públicas al club"

    private fun withStandfirst(shown: String) = page
        .replace("<title>Noticia</title>", "<title>Noticia</title><meta property=\"og:description\" content=\"$standfirst\">")
        .replace("<main>", "<header><h1>Titular</h1>$shown</header><main>")

    @Test
    fun putsBackTheSubtitleReadabilityLeavesOut() {
        // elconfidencial.com: h2.landscapePhotoRight__subTitle in the header, = the meta description.
        val html = withStandfirst("<h2 class=\"landscapePhotoRight__subTitle\">$standfirst</h2>")
        val result = ArticleCleaner.extract(html.toByteArray(), "https://example.es/noticia") as CleanResult.Success
        assertTrue(result.text.startsWith(standfirst + "\n\n"))
        assertTrue("<strong>$standfirst</strong>" in result.html)
        assertTrue("Párrafo número 6" in result.text)
    }

    @Test
    fun noSubtitleFromADescriptionThePageDoesNotShow() {
        val result = ArticleCleaner.extract(withStandfirst("").toByteArray(), "https://example.es/noticia") as CleanResult.Success
        assertFalse(standfirst in result.text)
        val hidden = withStandfirst("<h2 hidden>$standfirst</h2>")
        assertFalse(standfirst in (ArticleCleaner.extract(hidden.toByteArray(), "https://example.es/noticia") as CleanResult.Success).text)
    }

    @Test
    fun noSecondCopyOfASubtitleTheArticleKeeps() {
        val html = withStandfirst("").replace("<h1>Titular de la noticia</h1>", "<h1>Titular de la noticia</h1><p>$standfirst.</p>")
        val result = ArticleCleaner.extract(html.toByteArray(), "https://example.es/noticia") as CleanResult.Success
        assertEquals(1, Regex(Regex.escape(standfirst)).findAll(result.text).count())
    }

    @Test
    fun keepsAPodcastEpisodesTitleAndSummary() {
        // Like cadenaser.com/audio/…: the player, a one-line summary, and other episodes.
        val others = List(8) { i ->
            "<div class=\"epi\"><h2><a href=\"/audio/$i/\">Episodio anterior $i</a></h2>" +
                "<p>Resumen largo del episodio anterior número $i, con historias de la historia de España " +
                "que la presentadora repasa con humor y detalle durante veinte minutos.</p></div>"
        }.joinToString("\n")
        val page = """
            <html lang="es"><head><title>Canalejas | Cadena SER</title>
            <script type="application/ld+json">{"@context":"https://schema.org","@type":"BreadcrumbList","itemListElement":[]}</script>
            <script type="application/ld+json">[{"@context":"https://schema.org","@type":"AudioObject",
              "name":"Canalejas, el presidente que puso un candado a la religión",
              "description":"La presentadora repasa la figura de José Canalejas y la Ley del Candado de 1910.",
              "duration":"P00DT00H20M18S","encodingFormat":"audio/mp3","contentUrl":"https://media.example/canalejas.mp3"}]</script>
            </head><body><main class="epi-pod"><div class="cnt-data-art">
              <h1>Canalejas, el presidente que puso un candado a la religión</h1>
              <p>La presentadora repasa la figura de José Canalejas y la Ley del Candado de 1910.</p>
              <h3>Episodios anteriores</h3>$others
            </div></main></body></html>
        """.trimIndent()
        val result = ArticleCleaner.extract(page, "https://cadenaser.com/audio/1797956541673/") as CleanResult.Success
        assertEquals("Canalejas, el presidente que puso un candado a la religión", result.title)
        assertEquals("La presentadora repasa la figura de José Canalejas y la Ley del Candado de 1910.", result.text)
        assertTrue(result.html.contains("<a href=\"https://media.example/canalejas.mp3\">Listen to the episode (20 min)</a>"))
        assertFalse(result.html.contains("Episodio anterior"))
    }

    @Test
    fun anArticleWithAnAudioIsStillAnArticle() {
        val withAudio = page.replace(
            "</head>",
            "<script type=\"application/ld+json\">{\"@graph\":[{\"@type\":\"NewsArticle\",\"headline\":\"Titular\"}," +
                "{\"@type\":\"AudioObject\",\"name\":\"Audio\",\"description\":\"Escucha la noticia\"}]}</script></head>",
        )
        val result = ArticleCleaner.extract(withAudio, "https://example.es/noticia") as CleanResult.Success
        assertTrue(result.text.contains("Párrafo número 6"))
    }

    @Test
    fun titleIsTheWholeHeadlineWhenReadabilityCutItAtAColon() {
        // arquitecturaydiseno.es: "El Frontón Recoletos de Madrid: la obra de…" lost its first part.
        val headline = "El Frontón Recoletos de Madrid: la obra de Secundino Zuazo y Eduardo Torroja"
        val html = "<div><h1>$headline</h1><p>Texto.</p></div>"
        assertEquals(headline, ArticleCleaner.fullHeadline(html, "la obra de Secundino Zuazo y Eduardo Torroja"))
        // A title that is the headline, or unrelated to it, stays.
        assertEquals(headline, ArticleCleaner.fullHeadline(html, headline))
        assertEquals("Otra cosa", ArticleCleaner.fullHeadline(html, "Otra cosa"))
        assertEquals("Título", ArticleCleaner.fullHeadline("<p>Sin encabezado</p>", "Título"))
    }

    @Test
    fun dropsInvibesAdsInsideTheArticle() {
        // arquitecturaydiseno.es: Invibes fills a box in the text with its data-deletion form.
        val ad = """
            <div id="divVideoStepAdTop" class="divVideoStep"><div class="ivAd">
              <p>PUBLICIDAD</p><p>Ocultar este anuncio<span>Sobre tu data</span></p>
              <p>Podemos tener datos asociados con su identificador de hash y / o transmitir una o más cookies,
              pequeños archivos de texto que contienen caracteres alfanuméricos que identifican de forma única
              al navegador web. Esto se utiliza para rastrear sus patrones de uso en nuestros sitios web.</p>
              <p>Ingrese su dirección de correo electrónico o número de teléfono para eliminar todos sus datos.</p>
              <p>Invibes Advertising no guarda ninguno de los datos personales que envíe aquí.</p>
            </div></div>
        """.trimIndent()
        val withAd = page.replace("Párrafo número 3", "$ad<p>Párrafo número 3")
        val result = ArticleCleaner.extract(withAd.toByteArray(), "https://example.es/noticia") as CleanResult.Success
        assertFalse(result.text.contains("Invibes"))
        assertFalse(result.text.contains("Sobre tu data"))
        assertTrue(result.text.contains("Párrafo número 6"))
    }
}
