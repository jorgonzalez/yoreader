package com.yoreader.app.ui.reader

import com.yoreader.app.data.Article
import com.yoreader.app.data.SearchText
import com.yoreader.app.fetch.Html
import java.text.DateFormat
import java.util.Date

/**
 * Builds the page the reader's WebView shows: a header (source, date, title) and the
 * article body from the feed, styled to match the app's dark theme.
 *
 * The page and the text read aloud come from the same [readable] call, so the reader
 * can highlight the paragraph being read: paragraph 0 is the title, then the body's.
 */
internal object ArticleHtml {

    /**
     * The article body as shown ([cleaned]: the cleaned-up page, if there is one) and
     * the paragraphs read aloud from it, numbered from 1 (0 is the title). Null when
     * the feed has nothing but the title.
     */
    fun readable(article: Article, cleaned: Boolean): Html.Readable? {
        val body = if (cleaned && article.cleanedHtml != null) {
            article.cleanedHtml
        } else {
            article.contentHtml ?: article.summary
        }
        return body?.let { readable(it, article.title) }
    }

    /** Same, for any body HTML with this [title] (e.g. a cleaned web page). */
    fun readable(bodyHtml: String, title: String): Html.Readable =
        Html.readable(withoutRepeatedTitle(bodyHtml, title), firstIndex = 1)

    /** [cleaned]: show the cleaned-up page instead of the feed's own content. */
    fun build(article: Article, feedTitle: String, cleaned: Boolean): String {
        val body = readable(article, cleaned)?.html
        val date = article.publishedAt?.let {
            DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(it))
        }
        val meta = listOfNotNull(feedTitle, date, if (cleaned) "Cleaned up" else null)
        return page(
            title = article.title,
            titleLink = article.link.takeIf { it.isNotBlank() },
            meta = meta,
            body = body
                ?: "<p class=\"empty\">This feed only includes the title. Use \"Clean up\" to fetch the full article.</p>",
            language = article.language,
        )
    }

    /** A cleaned web page opened from a link (not stored as an article). */
    fun webPage(title: String, host: String, bodyHtml: String, language: String?): String =
        page(title, listOf(host, "Cleaned up"), readable(bodyHtml, title).html, language)

    /** A short made-up article, to preview the text size in Options. */
    fun sample(): String = page(
        title = "A quiet morning on the river",
        meta = listOf("yoreader", "Preview"),
        body = "<p>The first boats left before sunrise, carrying fresh bread and the morning " +
            "papers to the villages downstream.</p>" +
            "<p>By nine the fog had lifted, and the market by the old bridge was already busy.</p>",
        language = "en",
    )

    private val HEADING = Regex("(?is)<h([1-3])\\b[^>]*>(.*?)</h\\1\\s*>")

    /**
     * Cleaned pages often repeat the headline as their first heading; we already show
     * the title in our header, so an early heading with the same text is removed.
     * Only letters and digits are compared: the page's title often drops the
     * headline's quotes (“No es el camino” in the headline, No es el camino in the title).
     * The title may also carry the site or section after a separator ("… | Noticias de
     * Madrid"): the heading still counts as the same when it matches without that.
     */
    internal fun withoutRepeatedTitle(bodyHtml: String, title: String): String {
        val match = repeatedHeading(bodyHtml, title) ?: return bodyHtml
        return bodyHtml.removeRange(match.range)
    }

    /**
     * [title] without the site or section a page adds after a separator ("… | Noticias
     * de Madrid", "… - EL PAÍS"), when the article's own heading shows that part isn't
     * the headline; otherwise [title] as it is.
     */
    fun titleWithoutSite(bodyHtml: String, title: String): String {
        val match = repeatedHeading(bodyHtml, title) ?: return title
        val heading = comparable(match.groupValues[2])
        return titleCandidates(title).first { comparable(it) == heading }
    }

    /** The early heading of [bodyHtml] that repeats [title] (or [title] without its site). */
    private fun repeatedHeading(bodyHtml: String, title: String): MatchResult? {
        val match = HEADING.find(bodyHtml) ?: return null
        if (match.range.first > 3_000) return null
        val heading = comparable(match.groupValues[2])
        if (heading.isEmpty()) return null
        return match.takeIf { titleCandidates(title).any { comparable(it) == heading } }
    }

    /** [title], then [title] cut at each site separator from the end ("A | B | C", "A | B", "A"). */
    private fun titleCandidates(title: String): List<String> =
        generateSequence(title.trim()) { t ->
            SITE_SEPARATOR.findAll(t).lastOrNull()?.let { t.substring(0, it.range.first).trim() }
                ?.takeIf { it.isNotEmpty() }
        }.toList()

    /** " | ", " - ", " – ", " — ", " · " between a headline and a site or section name. */
    private val SITE_SEPARATOR = Regex("\\s+[|·\\-–—]\\s+")

    private val NOT_LETTER_OR_DIGIT = Regex("[^\\p{L}\\p{N}]+")

    /** [html]'s text, folded, with only its letters and digits. */
    private fun comparable(html: String): String =
        SearchText.normalize(Html.toPlainText(html)).replace(NOT_LETTER_OR_DIGIT, "")

    /** [body]: already prepared by [readable] (or our own placeholder). */
    /**
     * [titleLink]: the article's own page. The headline then links to it (opened in the
     * app, like any link in the article), with a small ↗ after it.
     */
    private fun page(
        title: String,
        meta: List<String>,
        body: String,
        language: String?,
        titleLink: String? = null,
    ): String {
        val metaLine = meta.joinToString(" · ") { Html.escape(it) }
        val headline = titleLink?.let { "<a class=\"yr-title\" href=\"${Html.escape(it)}\">${Html.escape(title)}</a>" }
            ?: Html.escape(title)
        val lang = language?.let { " lang=\"${Html.escape(it)}\"" }.orEmpty()

        return """
            <!DOCTYPE html>
            <html$lang style="--yr-zoom: $ZOOM_TOKEN">
            <head>
            <meta charset="utf-8">
            <meta name="viewport" content="width=device-width, initial-scale=1">
            <style>$CSS</style>
            <script>$SCRIPT</script>
            </head>
            <body>
            <header>
              <p class="meta">$metaLine</p>
              <h1 ${Html.PARAGRAPH_ATTR}="0">$headline</h1>
            </header>
            <article>
            $body
            </article>
            </body>
            </html>
        """.trimIndent()
    }

    // Colors mirror ui/theme/Color.kt. Feed HTML often hard-codes black text or white
    // backgrounds, which would be unreadable on a dark page, so those are overridden.
    private val CSS = """
        html { -webkit-text-size-adjust: 100%; }
        body {
          margin: 0; padding: 8px 18px 48px;
          background: #0E0F12; color: #E6E7EA;
          font-family: sans-serif; font-size: calc(18px * var(--yr-zoom, 1)); line-height: 1.6;
          overflow-wrap: break-word;
        }
        article * { color: inherit !important; background-color: transparent !important; }
        a, article a { color: #7CB7FF !important; }
        h1 a.yr-title { text-decoration: none; }
        h1 a.yr-title::after { content: " ↗"; color: #7CB7FF; font-weight: normal; font-size: 0.8em; }
        .meta { color: #9AA0AB; font-size: calc(14px * var(--yr-zoom, 1)); margin: 8px 0 4px; }
        /* The headline grows half as much as the text, so large sizes don't fill the screen with it. */
        h1 { font-size: calc(26px * (0.5 + var(--yr-zoom, 1) / 2)); line-height: 1.25; margin: 0 0 20px; }
        h2, h3, h4 { line-height: 1.3; }
        img, video, iframe, svg { max-width: 100%; height: auto; border-radius: 6px; }
        figure { margin: 16px 0; }
        figcaption { color: #9AA0AB !important; font-size: calc(14px * var(--yr-zoom, 1)); }
        blockquote { margin: 16px 0; padding-left: 14px; border-left: 3px solid #3A3F4A; color: #9AA0AB !important; }
        pre, code { font-family: monospace; font-size: calc(15px * var(--yr-zoom, 1)); }
        pre { overflow-x: auto; padding: 12px; background-color: #1F222A !important; border-radius: 6px; }
        table { display: block; overflow-x: auto; border-collapse: collapse; }
        td, th { border: 1px solid #3A3F4A; padding: 4px 8px; }
        hr { border: none; border-top: 1px solid #3A3F4A; }
        .empty { color: #9AA0AB; font-style: italic; }
        /* The paragraph being read aloud. */
        .yr-reading, article .yr-reading {
          background-color: rgba(124, 183, 255, 0.13) !important;
          box-shadow: 0 0 0 6px rgba(124, 183, 255, 0.13);
          border-radius: 4px;
          transition: background-color 0.3s;
        }
    """.trimIndent()

    /**
     * Called by the app (WebView.evaluateJavascript) as reading moves on:
     * yrRead(paragraph, progress 0..1, follow). Highlights that paragraph's element
     * (-1: none) and, with follow, scrolls smoothly to keep the text being read in
     * view: a short paragraph as a whole, a long one at the line being read.
     */
    const val READ_FUNCTION = "yrRead"

    /**
     * Where a tap on a paragraph goes: the page navigates to "yoreader-tap:<paragraph>",
     * which the app catches as a link ([tappedParagraph]) and reads aloud from there.
     * Taps on links are left alone.
     */
    const val TAP_SCHEME = "yoreader-tap"

    /** The paragraph a tap reported through [TAP_SCHEME], or null for any other link. */
    fun tappedParagraph(url: String): Int? =
        url.takeIf { it.startsWith("$TAP_SCHEME:") }?.substringAfter(':')?.toIntOrNull()

    /**
     * Stands for the text size in a built page; [ArticleWebView] fills it in when loading
     * (so a size change doesn't count as new content) and later changes it with
     * [zoomScript], without reloading.
     */
    const val ZOOM_TOKEN = "__YR_ZOOM__"

    /** CSS value for a text size in percent (100 -> "1"). */
    fun zoomValue(percent: Int): String = (percent / 100.0).toString().removeSuffix(".0")

    fun zoomScript(percent: Int): String =
        "document.documentElement.style.setProperty('--yr-zoom', '${zoomValue(percent)}')"

    private val SCRIPT = """
        var yrEl = null;
        function yrFind(i) {
          for (var k = i; k >= 0; k--) {
            var el = document.querySelector('[${Html.PARAGRAPH_ATTR}~="' + k + '"]');
            if (el) return el;
          }
          return null;
        }
        document.addEventListener('click', function (e) {
          if (!e.target.closest || e.target.closest('a')) return;
          var el = e.target.closest('[${Html.PARAGRAPH_ATTR}]');
          if (!el) return;
          var n = parseInt(el.getAttribute('${Html.PARAGRAPH_ATTR}').split(' ')[0], 10);
          if (!isNaN(n)) window.location.href = '$TAP_SCHEME:' + n;
        });
        function $READ_FUNCTION(i, progress, follow) {
          var el = i >= 0 ? yrFind(i) : null;
          if (el !== yrEl) {
            if (yrEl) yrEl.classList.remove('yr-reading');
            if (el) el.classList.add('yr-reading');
            yrEl = el;
          }
          if (!el || !follow) return;
          // An element can hold several paragraphs (lines split by <br>): progress then
          // counts through the whole element, so reaching the next one never jumps back.
          var ids = (el.getAttribute('${Html.PARAGRAPH_ATTR}') || '').split(' ');
          var lens = (el.getAttribute('${Html.PARAGRAPH_LENGTHS_ATTR}') || '').split(' ').map(Number);
          var k = ids.indexOf(String(i));
          if (ids.length > 1 && k >= 0 && lens.length === ids.length) {
            var total = 0, before = 0;
            for (var n = 0; n < lens.length; n++) { total += lens[n]; if (n < k) before += lens[n]; }
            if (total > 0) progress = (before + lens[k] * progress) / total;
          }
          var r = el.getBoundingClientRect(), h = window.innerHeight, y;
          if (r.height < h * 0.6) {
            if (r.top >= h * 0.08 && r.bottom <= h * 0.85) return;
            y = r.top - h * 0.2;
          } else {
            var line = r.top + r.height * progress;
            if (line >= h * 0.15 && line <= h * 0.7) return;
            y = line - h * 0.3;
          }
          window.scrollTo({ top: Math.max(0, window.scrollY + y), behavior: 'smooth' });
        }
    """.trimIndent()
}
