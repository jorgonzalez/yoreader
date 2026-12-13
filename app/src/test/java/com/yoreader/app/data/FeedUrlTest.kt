package com.yoreader.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class FeedUrlTest {

    @Test
    fun plainHttpBecomesHttps() {
        // Menéame's "noticia original" link; Android blocks plain http.
        assertEquals("https://www.meneame.net/go?id=4241179", FeedUrl.secure("http://www.meneame.net/go?id=4241179"))
        assertEquals("https://Example.com/a", FeedUrl.secure("HTTP://Example.com/a"))
        assertEquals("https://example.com/a", FeedUrl.secure("https://example.com/a"))
        assertEquals("mailto:a@example.com", FeedUrl.secure("mailto:a@example.com"))
        assertEquals("", FeedUrl.secure(""))
    }
}
