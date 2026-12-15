package io.github.minglaiyo.zlibx.feature.booklist.data

import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RelatedBooklistsParserTest {

    @Test
    fun `parse related booklist cards from block`() {
        val html = """
            <html><body>
            <div class="bookDetailsBox">book</div>
            <div class="related-booklists-block">
              <div class="z-booklists-carousel">
                <z-booklist tile="" href="/booklist/498889/f77552/1.html" id="498889" topic="管理经典" quantity="32" author="alice">
                  <z-cover id="5748099"><img data-src="https://cdn.example/c1.jpg"></z-cover>
                  <z-cover id="5748100"><img data-src="https://cdn.example/c2.jpg"></z-cover>
                </z-booklist>
                <z-booklist href="/booklist/777/abc/1.html" topic="编程" quantity="5">
                  <z-cover id="1"><img src="/covers100/rel.jpg"></z-cover>
                </z-booklist>
                <z-booklist id="88" topic="" href="/booklist/88/x/1.html"></z-booklist>
              </div>
            </div>
            </body></html>
        """.trimIndent()
        val doc = Jsoup.parse(html)
        val lists = RelatedBooklistsRepository.parseRelatedBooklists(doc, "https://z-library.sk")
        assertEquals(2, lists.size)

        val first = lists[0]
        assertEquals("498889", first.id)
        assertEquals("管理经典", first.name)
        assertEquals(32, first.count)
        assertEquals("alice", first.author)
        assertEquals("https://z-library.sk/booklist/498889/f77552/1.html", first.url)
        assertEquals("https://cdn.example/c1.jpg", first.coverUrl)

        val second = lists[1]
        assertEquals("777", second.id)
        assertEquals("https://z-library.sk/covers100/rel.jpg", second.coverUrl)
        assertNull(second.author)
    }

    @Test
    fun `page without block yields empty list`() {
        val doc = Jsoup.parse("<html><body><div class='bookDetailsBox'></div></body></html>")
        assertTrue(RelatedBooklistsRepository.parseRelatedBooklists(doc, "https://z-library.sk").isEmpty())
    }
}
