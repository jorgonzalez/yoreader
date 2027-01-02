package com.yoreader.app.clean

import com.yoreader.app.fetch.Html
import com.yoreader.app.fetch.await
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.dankito.readability4j.extended.Readability4JExtended
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.Entities
import org.jsoup.nodes.TextNode
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InterruptedIOException
import java.net.UnknownHostException

sealed interface CleanResult {
    /**
     * [html] keeps images and links for display; [text] is paragraphs separated by blank
     * lines; [title] is the page's headline when Readability found one. [partial]: a
     * subscriber-only page that kept part of its text closed, so this is only the free part.
     */
    data class Success(val html: String, val text: String, val title: String? = null, val partial: Boolean = false) : CleanResult
    /** [blocked]: the site refused our download but may let a browser in. */
    data class Failure(val message: String, val blocked: Boolean = false) : CleanResult
}

/**
 * "Clean up": downloads an article's web page and keeps only the article itself
 * (no menus, ads, cookie banners or related links), using Readability4J.
 */
class ArticleCleaner(private val client: OkHttpClient) {

    suspend fun clean(url: String): CleanResult {
        if (url.isBlank()) return CleanResult.Failure("This article has no web address")
        val request = try {
            Request.Builder()
                .url(url)
                // Some news sites serve stripped or blocked pages to unknown clients.
                .header("User-Agent", BROWSER_USER_AGENT)
                .header("Accept", "text/html,application/xhtml+xml;q=0.9,*/*;q=0.5")
                .build()
        } catch (e: IllegalArgumentException) {
            return CleanResult.Failure("Invalid web address")
        }

        // All of it off the main thread, closing included: closing an HTTP/2 response
        // can write to the network (e.g. a stream reset), which Android forbids there.
        val (finalUrl, bytes) = try {
            withContext(Dispatchers.IO) {
                client.newCall(request).await().use { r ->
                    // Cloudflare's "Verifying your connection" page: only real browsers get past it.
                    if (r.header("cf-mitigated") == "challenge") {
                        return@withContext Failed(BROWSERS_ONLY, blocked = true)
                    }
                    if (!r.isSuccessful) {
                        return@withContext Failed("The page couldn't be loaded (HTTP ${r.code})", blocked = r.code == 403)
                    }
                    val source = r.body?.source() ?: return@withContext Failed("The page is too large")
                    if (source.request(MAX_BYTES + 1)) return@withContext Failed("The page is too large")
                    Loaded(r.request.url.toString(), source.readByteArray())
                }
            }.let { if (it is Failed) return CleanResult.Failure(it.message, it.blocked) else it as Loaded }
        } catch (e: UnknownHostException) {
            return CleanResult.Failure("Server not found (offline?)")
        } catch (e: InterruptedIOException) {
            return CleanResult.Failure("Timed out")
        } catch (e: IOException) {
            return CleanResult.Failure("Network error")
        }

        return withContext(Dispatchers.Default) { extract(bytes, finalUrl) }
    }

    /**
     * Cleans a page that's already loaded (e.g. in the app's browser view), without
     * downloading it again: works for sites that only let browsers in.
     */
    suspend fun cleanLoaded(html: String, url: String): CleanResult =
        withContext(Dispatchers.Default) { extract(html, url) }

    private sealed interface Download
    private data class Loaded(val url: String, val bytes: ByteArray) : Download
    private data class Failed(val message: String, val blocked: Boolean = false) : Download

    companion object {
        private const val MAX_BYTES = 8L * 1024 * 1024
        /** Less than this much text means we probably got a teaser, paywall or error page. */
        private const val MIN_TEXT_CHARS = 250
        private const val BROWSER_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36"

        private const val BROWSERS_ONLY = "This site only lets browsers in; use Open original page"

        /** A browser check page's heading, in case its markup changes. */
        private val BROWSER_CHECK_TEXT = Regex(
            "^(Performing security verification|Verifying you are human|Checking your browser)",
            RegexOption.IGNORE_CASE,
        )
        /** Longer elements are article text that may just quote those words. */
        private const val BROWSER_CHECK_MAX_CHARS = 100

        /**
         * Cloudflare's "Performing security verification" page, which a site can send with
         * HTTP 200 and no `cf-mitigated` header, or which the browser fallback sees before
         * the check passes. It has enough text to pass for an article, so look for its
         * markers: the challenge script settings or elements, or a short element (heading)
         * that starts with its wording.
         * (A mention of "challenge-platform" alone isn't one: normal pages load that script.)
         */
        fun isBrowserCheck(document: Document): Boolean {
            if (document.select("#challenge-form, #challenge-error-text, #challenge-running, #challenge-stage").isNotEmpty()) return true
            if (document.select("script").any { "_cf_chl_opt" in it.data() }) return true
            return document.select("h1, h2, h3, p, span, div").any { e ->
                val text = e.text().trim()
                text.length <= BROWSER_CHECK_MAX_CHARS && BROWSER_CHECK_TEXT.containsMatchIn(text)
            }
        }

        /** Extraction only, no network: [bytes] is the page, [url] its address. */
        fun extract(bytes: ByteArray, url: String): CleanResult = extract(url) {
            // null charset: jsoup uses the BOM / <meta charset>, defaulting to UTF-8.
            Jsoup.parse(ByteArrayInputStream(bytes), null, url)
        }

        /** Same, for a page that's already text (no charset to detect). */
        fun extract(html: String, url: String): CleanResult = extract(url) { Jsoup.parse(html, url) }

        /** Matches class names and ids that Readability4J treats as share buttons. */
        private val SHARE = Regex("share", RegexOption.IGNORE_CASE)
        /** Elements with at least this much text are content, not share buttons or forms. */
        private const val SHARE_KEEP_CHARS = 500

        /**
         * Readability4J drops every element whose class or id contains "share", whatever its
         * size, so an article body marked e.g. "entry-content no-share" (WordPress themes)
         * disappeared. Newer Readability only drops short ones; do the same by removing the
         * word from elements with a lot of text.
         */
        private fun keepLongShareElements(document: Document) {
            for (e in document.select("[class*=share], [id*=share]")) {
                if (e.text().length < SHARE_KEEP_CHARS) continue
                val names = e.classNames()
                if (names.any { SHARE.containsMatchIn(it) }) e.classNames(names.filterNot { SHARE.containsMatchIn(it) }.toMutableSet())
                if (SHARE.containsMatchIn(e.id())) e.removeAttr("id")
            }
        }

        /**
         * Readability4J skips everything inside a `<form>`. ASP.NET sites (e.g.
         * diariodeburgos.es) wrap the whole page in one, so only text outside it was left,
         * such as a cookie notice. Unwrap forms with a lot of text; small ones (search,
         * login, newsletter) stay and are still dropped.
         */
        private fun unwrapPageForms(document: Document) {
            for (form in document.select("form")) {
                if (form.text().length >= SHARE_KEEP_CHARS) form.unwrap()
            }
        }

        /**
         * Root elements of common cookie-consent managers. Their scripts add the dialog to
         * the page, so it's in pages cleaned from the in-app browser; a full vendor list
         * (Cookiebot on elperiodicodelaenergia.com: 1,000+ ad companies) can be longer
         * than the article and win.
         */
        private const val CONSENT_DIALOGS =
            "#CybotCookiebotDialog, #CookiebotWidget, " + // Cookiebot
                "#onetrust-consent-sdk, #didomi-host, #usercentrics-root, " +
                ".qc-cmp2-container, .fc-consent-root, #iubenda-cs-banner, " + // Quantcast, Google Funding Choices
                "[id^=sp_message_container], #cmpbox, #cmpbox2, " + // Sourcepoint, consentmanager.net
                "#cmplz-cookiebanner-container, .cmplz-cookiebanner, #cmplz-manage-consent" // Complianz (WordPress)

        /**
         * Sites' own consent walls ("pay or accept cookies", e.g. adslzone.net's
         * #gaz-gdpr-modal): any element whose id or class mentions gdpr or consent, or is
         * a cookie banner or notice.
         * One holding an <article> is kept, so a page never loses its article this way.
         */
        private const val CONSENT_NAMED = "[id*=gdpr], [class*=gdpr], [id*=consent], [class*=consent], " +
            "[id*=cookiebanner], [class*=cookiebanner], [id*=cookie-banner], [class*=cookie-banner], " +
            "[id*=cookie-notice], [class*=cookie-notice]"

        private fun removeConsentDialogs(document: Document) {
            document.select(CONSENT_DIALOGS).remove()
            for (e in document.select(CONSENT_NAMED)) {
                if (e.parent() != null && e.selectFirst("article") == null) e.remove()
            }
        }

        /**
         * A class or id that names an ad box: "publi", "publicidad", "anuncio" (Spanish
         * sites: animalshealth.es puts its banner in div.publi), "ad", "ads", "advert",
         * "sponsor", alone or as a part ("ad-slot", "publi_top", "ads2"). Not "banner":
         * sites use it for the article's main photo too.
         * Readability only knows some English ones, and keeps a banner sitting at the
         * top of the article.
         */
        private val AD_NAME = Regex(
            "(?i)(?:^|[-_])(?:publi|publicidad|anuncios?|ads?|adv|advert|advertisement|sponsor(?:ed)?)(?:$|[-_\\d])",
        )
        /** Ad boxes have little text; anything longer is kept, so an article is never lost. */
        private const val AD_MAX_CHARS = 200

        /**
         * Ad networks' boxes with a lot of text, removed whatever their length: Invibes
         * fills a "divVideoStep" box in the article (arquitecturaydiseno.es) with
         * "PUBLICIDAD", "Ocultar este anuncio" and paragraphs about deleting your data.
         */
        private const val AD_VENDOR_BOXES =
            "[id^=divVideoStep], [class^=divVideoStep], [class*=' divVideoStep'], [id*=invibes], [class*=invibes]"
        /** More text than this is never an ad, even in a box named like one. */
        private const val AD_VENDOR_MAX_CHARS = 3_000

        /**
         * A class or id that names a login or sign-up window ("a-modal-wrapper",
         * "login-modal", "register-modal", "signup"). Xataka has one with its forms and
         * hidden error messages ("Error: tu correo electrónico o tu contraseña no son
         * correctos"…); in the page as the browser has it, they ended up in the article.
         */
        private val MODAL_NAME = Regex("(?i)(?:^|[-_])(?:modal|login|signin|signup|register)(?:$|[-_\\d])")
        /** Such windows hold whole forms (Xataka's: about 1,400 characters), never an article. */
        private const val MODAL_MAX_CHARS = 2_000

        private fun removeModals(document: Document) {
            for (e in document.select("[class], [id]")) {
                if (e.tagName() == "body" || e.parent() == null) continue
                val named = e.classNames().any { MODAL_NAME.containsMatchIn(it) } || MODAL_NAME.containsMatchIn(e.id())
                if (named && e.text().length < MODAL_MAX_CHARS && e.selectFirst("article") == null) e.remove()
            }
        }

        /**
         * A class or id that names an audio or video player ("c-player-audio",
         * "video-player", "reproductor"). On cadenaser.com each player left its timer
         * ("00:00:0000:15"), its title and a hidden "El código iframe se ha copiado en
         * el portapapeles" message in the text.
         */
        private val PLAYER_NAME = Regex("(?i)(?:^|[-_])(?:player|reproductor)(?:$|[-_\\d])")
        /** Players carry a title, times and buttons: a bit more text than an ad, never an article. */
        private const val PLAYER_MAX_CHARS = 500

        private fun removeAdBoxes(document: Document) {
            for (e in document.select(AD_VENDOR_BOXES)) {
                if (e.parent() != null && e.selectFirst("article") == null && e.text().length < AD_VENDOR_MAX_CHARS) e.remove()
            }
            for (e in document.select("[class], [id]")) {
                if (e.tagName() == "body") continue
                val max = when {
                    named(e, AD_NAME) -> AD_MAX_CHARS
                    named(e, PLAYER_NAME) -> PLAYER_MAX_CHARS
                    else -> continue
                }
                if (e.text().length < max) e.remove()
            }
        }

        /**
         * The heading of a "related articles" box inside the article ("Más información",
         * "Te puede interesar", "Lee también"…). Cadena SER puts one (section.c-sum) between
         * paragraphs, and Readability kept it as part of the text.
         */
        private val RELATED_HEADING = Regex(
            "^(?:más información|te puede interesar|también te puede interesar|lee también|lea también|" +
                "leer más|ver también|noticias relacionadas|relacionad[oa]s?|related|read more|see also)\\b",
            RegexOption.IGNORE_CASE,
        )
        /** Related boxes are a heading and a few headlines; anything longer is kept. */
        private const val RELATED_MAX_CHARS = 800
        /** A box with no more text than its heading ("Noticias relacionadas") is an empty one. */
        private const val RELATED_HEADING_ONLY_CHARS = 40
        /** Share of a related box's text that is links (the headlines). */
        private const val RELATED_LINK_SHARE = 0.6

        /**
         * A sidebar (`<aside>`) of headlines needs no known heading: Cadena SER's
         * "Noticias Radio Galicia" (aside.lml) ended up under the article when cleaned from
         * the page as the browser has it. Asides that are mostly text (pull quotes, fact
         * boxes) stay.
         */
        private const val ASIDE_MAX_CHARS = 2_000

        private fun removeRelatedBoxes(document: Document) {
            for (e in document.select("section, aside, div, ul, ol")) {
                if (e.parent() == null) continue
                val text = e.text()
                val isAside = e.tagName() == "aside"
                val max = if (isAside) ASIDE_MAX_CHARS else RELATED_MAX_CHARS
                if (text.isEmpty() || text.length >= max) continue
                if (!isAside && !RELATED_HEADING.containsMatchIn(text)) continue
                if (e.selectFirst("article") != null) continue
                val links = e.select("a").sumOf { it.text().length }
                // Or just the heading: AS fills in its headlines later, with scripts.
                if (links >= text.length * RELATED_LINK_SHARE || (!isAside && text.length <= RELATED_HEADING_ONLY_CHARS)) e.remove()
            }
        }

        /**
         * Other stories a page loads below its own as the reader scrolls (Univision's "Más
         * para leer"): an `<article>` that names its own address in a data attribute
         * (data-permalink, data-url…) that isn't this page's. Without this, Readability
         * can pick the next story when it's longer than this one. The one holding the
         * page's headline (`h1`) always stays.
         */
        private fun removeOtherArticles(document: Document, url: String) {
            val here = setOfNotNull(
                pageKey(url),
                pageKey(document.selectFirst("link[rel=canonical]")?.absUrl("href")),
                pageKey(document.selectFirst("meta[property=og:url]")?.absUrl("content")),
            )
            if (here.isEmpty()) return
            for (e in document.select("article")) {
                if (e.parent() == null || e.selectFirst("h1") != null) continue
                val own = ARTICLE_URL_ATTRIBUTES.filter { e.hasAttr(it) }.mapNotNull { pageKey(e.absUrl(it)) }
                if (own.isNotEmpty() && own.none { it in here }) e.remove()
            }
        }

        /**
         * The site's pointers to its own other stories (Xataka): a card with just a
         * picture and title linking to one other page of the same site, and a closing
         * line like "En Xataka | <another story>". Credit lines ("Imágenes | Mistral AI")
         * link elsewhere, and links within sentences have text around them, so they stay.
         */
        private const val TEASER_MAX_CHARS = 300

        private fun removeOwnSiteTeasers(document: Document, url: String) {
            val host = url.toHttpUrlOrNull()?.host?.removePrefix("www.") ?: return
            val here = pageKey(url)
            fun otherOwnPage(a: Element): String? {
                val key = pageKey(a.absUrl("href")) ?: return null
                return key.takeIf { it.startsWith("$host/") && it != here }
            }
            for (e in document.select("div, aside, figure, section")) {
                if (e.parent() == null || e.selectFirst("img") == null) continue
                val text = e.text()
                if (text.length >= TEASER_MAX_CHARS || e.selectFirst("p, h1") != null) continue
                val targets = e.select("a[href]").map { otherOwnPage(it) }
                if (targets.isEmpty() || targets.any { it == null } || targets.toSet().size != 1) continue
                if (e.select("a").sumOf { it.text().length } >= text.length) e.remove()
            }
            for (p in document.select("p")) {
                val links = p.select("a[href]")
                if (links.size != 1 || otherOwnPage(links[0]) == null) continue
                val before = p.text().substringBefore('|', "")
                if (before.isBlank() || before.length > TEASER_LABEL_MAX_CHARS) continue
                if (squash(p.text().substringAfter('|')) == squash(links[0].text())) p.remove()
            }
            // A list of just links to other stories of the site, with a short label like
            // "Relacionados:" (Microsiervos): both go.
            for (list in document.select("ul, ol")) {
                if (list.parent() == null) continue
                val items = list.children().filter { it.tagName() == "li" }
                if (items.isEmpty() || items.size != list.children().size) continue
                val allTeasers = items.all { li ->
                    val links = li.select("a[href]")
                    links.size == 1 && otherOwnPage(links[0]) != null &&
                        squash(li.text()) == squash(links[0].text())
                }
                if (!allTeasers) continue
                val label = list.previousElementSibling()
                if (label == null || label.tagName() != "p" || label.children().isNotEmpty()) continue
                val text = squash(label.text())
                if (!text.endsWith(':') || text.length > TEASER_LABEL_MAX_CHARS) continue
                label.remove()
                list.remove()
            }
        }

        private const val TEASER_LABEL_MAX_CHARS = 40

        private val ARTICLE_URL_ATTRIBUTES =
            setOf("data-permalink", "data-url", "data-href", "data-canonical", "data-link")

        /** The host (without "www.") and path (without a trailing "/") of [url]. */
        private fun pageKey(url: String?): String? {
            val u = url?.takeIf { it.isNotBlank() }?.toHttpUrlOrNull() ?: return null
            return u.host.removePrefix("www.") + u.encodedPath.trimEnd('/')
        }

        /**
         * Promo boxes ("Descubre la nueva app de Cadena SER … Descargar", newsletter or
         * channel sign-ups): a short block whose link carries campaign tracking (utm_…).
         * Links in the article text are in long paragraphs, so they're never matched.
         */
        private const val PROMO_MAX_CHARS = 200

        /**
         * A closing paragraph whose links all carry campaign tracking: AS ends each
         * article with "¡Lleva el deporte contigo! Descarga la App de AS…". Only the last
         * paragraph, so a link in the middle of the text is never taken for one.
         */
        private const val PROMO_PARAGRAPH_MAX_CHARS = 300

        private fun removePromoBoxes(document: Document) {
            for (e in document.select("section, aside, div")) {
                if (e.parent() == null || e.text().length >= PROMO_MAX_CHARS) continue
                if (e.select("a[href*=utm_campaign], a[href*=utm_source]").isNotEmpty()) e.remove()
            }
            for (p in document.select("p")) {
                if (p.parent() == null || p.text().length >= PROMO_PARAGRAPH_MAX_CHARS) continue
                if (p.nextElementSiblings().any { it.tagName() == "p" }) continue
                val links = p.select("a[href]")
                if (links.isNotEmpty() && links.all { "utm_campaign" in it.attr("href") || "utm_source" in it.attr("href") }) p.remove()
            }
        }

        /**
         * A class or id that names an author's bio box ("author_bio", "author-box",
         * "signature_author"). La Vanguardia ends each article with one per author
         * ("Redactor de la sección de Economía…"), and Readability kept it as the last
         * paragraphs.
         */
        private val AUTHOR_BIO_NAME = Regex(
            "(?i)(?:^|[-_])(?:author|autor)[-_]?(?:bio|box|card|info|details)(?:$|[-_\\d])|^signature[-_]author$",
        )
        /** A photo, a name and a few lines; anything longer is kept. */
        private const val AUTHOR_BIO_MAX_CHARS = 1_000

        private fun removeAuthorBios(document: Document) {
            for (e in document.select("[class], [id]")) {
                if (e.tagName() == "body" || e.parent() == null || !named(e, AUTHOR_BIO_NAME)) continue
                if (e.text().length < AUTHOR_BIO_MAX_CHARS && e.selectFirst("article") == null) e.remove()
            }
        }

        /**
         * schema.org's mark for subscriber-only articles, in the page's JSON-LD:
         * `"isAccessibleForFree": false` (or "false"), as on elconfidencial.com.
         */
        private val NOT_FREE = Regex("\"isAccessibleForFree\"\\s*:\\s*\"?false\"?", RegexOption.IGNORE_CASE)

        fun isSubscriberOnly(document: Document): Boolean =
            document.select("script[type=application/ld+json]").any { NOT_FREE.containsMatchIn(it.data()) }

        /** What a page hides; on a subscriber-only page, that's the subscribers' text. */
        private const val HIDDEN = "[hidden], [style~=(?i)display\\s*:\\s*none], [style~=(?i)visibility\\s*:\\s*hidden]"

        /**
         * Removes the hidden elements of a subscriber-only page. elconfidencial.com sends the whole article to everyone inside a
         * `hidden` element that only subscribers' pages show; Readability chose it (the
         * most text) and then nothing was left to read. Without it, Readability takes
         * what non-subscribers see: the first paragraph. Only that is shown, with no note
         * about the rest. True when that took out a good piece of the article: of its [paid]
         * parts, when the page names them (elpais.com also hides long texts that aren't
         * the article's), or of any text.
         */
        private fun removeHidden(document: Document, paid: Set<Element>): Boolean {
            val hidden = document.select(HIDDEN)
            val closed = hidden.any { e ->
                e.text().length >= MIN_TEXT_CHARS &&
                    (paid.isEmpty() || paid.any { it == e || it in e.parents() || e in it.parents() })
            }
            hidden.remove()
            return closed
        }

        /**
         * Removes the offer that takes the paid part's place (elpais.com's
         * #ctn_freemium_article: "6,99€: 1 año de EL PAÍS…", which Readability kept as
         * text) and, when the page is [closed], the parts that schema.org's data names as
         * not free: `"hasPart": {"isAccessibleForFree": false, "cssSelector": ".a_b_wall"}`.
         * Otherwise those parts stay: abc.es opens them to everyone with its scripts, and
         * elpais.com sends the rest of the article in them (see [joinPaidPart]). True when
         * part of the article is missing.
         */
        private fun removePaidParts(document: Document, paid: Set<Element>, closed: Boolean): Boolean {
            val offers = document.select("[class], [id]").filter { e ->
                e.tagName() != "body" && named(e, SUBSCRIBE_BOX) && e !in paid &&
                    e.text().length < SUBSCRIBE_BOX_MAX_CHARS && e.selectFirst("article") == null
            }
            offers.forEach { it.remove() }
            if (closed) {
                paid.forEach { if (it.parent() != null) it.remove() }
                return offers.isNotEmpty() || paid.isNotEmpty()
            }
            for (part in paid) {
                if (part.parent() == null) continue // hidden, and already taken out
                part.select(CHART_LABELS).remove()
                joinPaidPart(part)
                // Its box would stand apart, and Readability leave out a short text before it.
                part.unwrap()
            }
            return offers.isNotEmpty() && paid.isEmpty()
        }

        /**
         * elpais.com splits an article in the middle of a sentence, even inside a link's
         * tag: the free part ends with "…del crecimiento actual:" and the paid [part] starts
         * with `lo.html" target="_self" …> la inteligencia artificial`. Drops the piece of
         * the tag and puts the two halves of the paragraph together again. The "..." the page
         * may add to the free part ("está acabándose....") goes too.
         */
        private fun joinPaidPart(part: Element) {
            val second = part.children().firstOrNull()?.takeIf { it.tagName() == "p" } ?: return
            val start = second.childNodes().firstOrNull() as? TextNode ?: return
            val text = start.wholeText
            val rest = text.replaceFirst(CUT_TAG, "")
            start.text(rest)
            val split = rest != text || rest.trimStart().firstOrNull()?.isLowerCase() == true
            val first = generateSequence(part.previousElementSibling()) { it.previousElementSibling() }
                .firstOrNull { it.hasText() }?.takeIf { it.tagName() == "p" } ?: return
            val end = first.childNodes().lastOrNull() as? TextNode
            if (end != null) {
                val kept = end.wholeText.trimEnd().removeSuffix("...")
                // After a whole sentence they are the page's; elsewhere they can be the author's.
                if (split || kept.lastOrNull()?.let { it in SENTENCE_ENDS } == true) end.text(kept)
            }
            if (!split || first.text().trimEnd().lastOrNull()?.let { it in SENTENCE_ENDS } != false) return
            first.appendText(" ")
            second.childNodesCopy().forEach { first.appendChild(it) }
            second.remove()
        }

        /** The end of a tag that was cut in two: `lo.html" target="_self" rel="">`. */
        private val CUT_TAG = Regex("^[^<>\"]*\"(?:\\s+[\\w-]+=\"[^\"]*\")*\\s*>\\s*")
        private const val SENTENCE_ENDS = ".!?…"

        /** The loose labels of an ai2html chart, which mean nothing without the drawing. */
        private const val CHART_LABELS = "p[class^=g-pstyle]"

        /** The elements that schema.org's data on the page names as not free. */
        private fun paidParts(document: Document): Set<Element> {
            val parts = document.select("script[type=application/ld+json]").flatMap { script ->
                try {
                    schemaItems(JSONArray("[" + script.data() + "]"))
                } catch (e: Exception) {
                    emptyList()
                }
            }.flatMap { item ->
                when (val part = item.opt("hasPart")) {
                    is JSONObject -> listOf(part)
                    is JSONArray -> schemaItems(part)
                    else -> emptyList()
                }
            }
            val found = mutableSetOf<Element>()
            for (part in parts) {
                if (part.optString("isAccessibleForFree").lowercase() != "false") continue
                val selector = part.optString("cssSelector").trim()
                if (selector.isEmpty()) continue
                try {
                    found += document.select(selector)
                } catch (e: Exception) {
                    // A selector jsoup can't read: leave the page as it is.
                }
            }
            return found
        }

        private val SUBSCRIBE_BOX = Regex("(?i)freemium|paywall")
        private const val SUBSCRIBE_BOX_MAX_CHARS = 1_000

        /** A free part can be short: a subtitle and a paragraph. */
        private const val MIN_FREE_PART_CHARS = 100

        /** Shorter descriptions are labels, not subtitles. */
        private const val SUBTITLE_MIN_CHARS = 40
        private val SPACES = Regex("\\s+")
        private fun squash(text: String): String = SPACES.replace(text, " ").trim()

        /**
         * The page's subtitle (standfirst): its meta description, when the page also shows
         * that text in an element of its own. Readability leaves out the header it sits in
         * (elconfidencial.com's h2.landscapePhotoRight__subTitle, next to the h1), so it's
         * put back above the text. Read before anything is removed from [document].
         */
        private fun subtitle(document: Document): String? {
            val description = document.select("meta[property=og:description], meta[name=description]")
                .map { squash(it.attr("content")) }.firstOrNull { it.length >= SUBTITLE_MIN_CHARS }
                ?: return null
            val shown = document.body()?.select("h2, h3, h4, p, div, span")?.any { e ->
                e.text().length == description.length && squash(e.text()) == description &&
                    !e.`is`(HIDDEN) && e.parents().none { it.`is`(HIDDEN) }
            } ?: false
            return description.takeIf { shown }
        }

        /**
         * A podcast or radio episode's page (cadenaser.com/audio/…): no article, only the
         * player, a summary and the list of other episodes, which Readability would take
         * for the text. Found by its schema.org data: an AudioObject or PodcastEpisode, and
         * no article. Kept: its title and summary, and a link to the audio with its length.
         * Null for other pages, or an episode without a summary.
         */
        internal fun audioEpisode(document: Document): CleanResult? {
            val items = document.select("script[type=application/ld+json]").flatMap { script ->
                try {
                    schemaItems(JSONArray("[" + script.data() + "]"))
                } catch (e: Exception) {
                    emptyList()
                }
            }
            fun types(o: JSONObject): List<String> = when (val t = o.opt("@type")) {
                is String -> listOf(t)
                is JSONArray -> List(t.length()) { t.optString(it) }
                else -> emptyList()
            }
            if (items.any { o -> types(o).any { it.endsWith("Article") || it == "BlogPosting" || it == "LiveBlogPosting" } }) return null
            val episode = items.firstOrNull { o -> types(o).any { it == "AudioObject" || it == "PodcastEpisode" } } ?: return null
            val description = squash(Jsoup.parse(episode.optString("description")).text())
                .ifEmpty { document.select("meta[property=og:description], meta[name=description]").map { squash(it.attr("content")) }.firstOrNull { it.isNotEmpty() }.orEmpty() }
            if (description.isEmpty()) return null
            val title = squash(episode.optString("name")).ifEmpty { document.selectFirst("h1")?.text()?.let(::squash).orEmpty() }
            val audioUrl = episode.optString("contentUrl").takeIf { it.startsWith("http") }
            val minutes = try {
                java.time.Duration.parse(episode.optString("duration")).let { (it.seconds + 30) / 60 }.takeIf { it > 0 }
            } catch (e: Exception) {
                null
            }
            var html = "<p>${Entities.escape(description)}</p>"
            if (audioUrl != null) {
                val label = if (minutes != null) "Listen to the episode ($minutes min)" else "Listen to the episode"
                html += "\n<p><a href=\"${Entities.escape(audioUrl)}\">$label</a></p>"
            }
            return CleanResult.Success(html, description, title.ifEmpty { null })
        }

        /** The objects in schema.org data: those in arrays and in "@graph" included. */
        private fun schemaItems(a: JSONArray): List<JSONObject> = (0 until a.length()).flatMap { i ->
            when (val v = a.opt(i)) {
                is JSONArray -> schemaItems(v)
                is JSONObject -> listOf(v) + (v.optJSONArray("@graph")?.let(::schemaItems) ?: emptyList())
                else -> emptyList()
            }
        }

        /**
         * [title], or the article's first heading in [html] when [title] is only its end:
         * Readability keeps the part after a colon of a long page title ("El Frontón
         * Recoletos de Madrid: la obra de…" became "la obra de…"), so the reader showed
         * that and then the whole heading.
         */
        internal fun fullHeadline(html: String, title: String?): String? {
            if (title == null) return null
            val heading = Jsoup.parseBodyFragment(html).selectFirst("h1, h2") ?: return title
            val full = squash(heading.text())
            val key = comparable(title)
            return if (key.isNotEmpty() && full.length > title.length && comparable(full).endsWith(key)) full else title
        }

        /** Letters and digits only, to compare texts whatever their spacing and punctuation. */
        private fun comparable(text: String): String = text.lowercase().filter { it.isLetterOrDigit() }

        private fun named(e: Element, name: Regex): Boolean =
            e.classNames().any { name.containsMatchIn(it) } || name.containsMatchIn(e.id())

        private inline fun extract(url: String, parse: () -> Document): CleanResult {
            return try {
                val document = parse()
                if (isBrowserCheck(document)) return CleanResult.Failure(BROWSERS_ONLY, blocked = true)
                audioEpisode(document)?.let { return it }
                val subscriberOnly = isSubscriberOnly(document)
                val subtitle = subtitle(document)
                var partial = false
                if (subscriberOnly) {
                    val paid = paidParts(document)
                    val closed = removeHidden(document, paid)
                    partial = removePaidParts(document, paid, closed) || closed
                }
                removeConsentDialogs(document)
                removeAdBoxes(document)
                removeModals(document)
                removeRelatedBoxes(document)
                removeOtherArticles(document, url)
                removeOwnSiteTeasers(document, url)
                removePromoBoxes(document)
                removeAuthorBios(document)
                keepLongShareElements(document)
                unwrapPageForms(document)
                val article = Readability4JExtended(url, document).parse()
                var html = article.content
                    ?: return CleanResult.Failure("Couldn't find the article text on this page")
                var text = Html.toParagraphs(html).joinToString("\n\n")
                val title = fullHeadline(html, article.title?.trim()?.takeIf { it.isNotEmpty() })
                when {
                    subscriberOnly && text.length < MIN_FREE_PART_CHARS ->
                        return CleanResult.Failure("This article is for subscribers only")
                    !subscriberOnly && text.length < MIN_TEXT_CHARS ->
                        return CleanResult.Failure("Couldn't find the article text on this page (paywall or consent page?)")
                }
                if (subtitle != null) {
                    val key = comparable(subtitle)
                    if (key !in comparable(text) && key != comparable(title.orEmpty())) {
                        html = "<p><strong>${Entities.escape(subtitle)}</strong></p>\n$html"
                        text = "$subtitle\n\n$text"
                    }
                }
                CleanResult.Success(html, text, title, partial)
            } catch (e: Exception) {
                CleanResult.Failure("Couldn't read this page")
            }
        }
    }
}
