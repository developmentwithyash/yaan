package com.yaan.feature.capture

import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class OpenGraphMetadataParserTest {

    @Test
    fun `parses og title description and image from standard HTML`() {
        val html = """
            <!doctype html>
            <html>
              <head>
                <meta property="og:title" content="Yaan Local-First &amp; Private AI" />
                <meta content="Zero-cloud vault with encrypted CRDT sync." property='og:description'>
                <meta property="og:image" content="https://yaan.dev/assets/og-card.png">
              </head>
              <body></body>
            </html>
        """.trimIndent()

        val parser = OpenGraphMetadataParser()
        val bookmark: CaptureItem.WebBookmark = parser.parseHtml("https://yaan.dev", html)

        assertEquals("https://yaan.dev", bookmark.url)
        assertEquals("Yaan Local-First & Private AI", bookmark.ogTitle)
        assertEquals("Zero-cloud vault with encrypted CRDT sync.", bookmark.ogDescription)
        assertEquals("https://yaan.dev/assets/og-card.png", bookmark.ogImageUrl)
    }

    @Test
    fun `handles missing tags malformed html and stream timeout safely`() = runTest {
        val parser = OpenGraphMetadataParser()

        val malformed = "<html><head><meta property='og:title' content=unterminated <broken"
        val partial = parser.parseHtml("https://example.com/a", malformed)
        assertNull(partial.ogTitle)
        assertNull(partial.ogDescription)
        assertNull(partial.ogImageUrl)

        val timedOut = parser.parseFromStream("https://slow.example.com", timeoutMs = 25L) {
            delay(250L)
            "<meta property=\"og:title\" content=\"Too Late\">"
        }
        assertEquals("https://slow.example.com", timedOut.url)
        assertNull(timedOut.ogTitle)
    }
}
