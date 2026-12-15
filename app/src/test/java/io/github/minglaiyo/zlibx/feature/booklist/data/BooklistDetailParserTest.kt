package io.github.minglaiyo.zlibx.feature.booklist.data

import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BooklistDetailParserTest {

    @Test
    fun `parse readlist view book cards`() {
        val html = """
            <html><body>
            <div class="readlist-view">
              <z-bookcard id="12345" href="/book/abc123/some-slug.html" publisher="O'Reilly" year="2020" language="english" extension="pdf" filesize="1.2MB" rating="4.5">
                <div slot="title">深入理解计算机系统</div>
                <div slot="author">Randal</div>
                <img data-src="/covers100/abc.jpg">
              </z-bookcard>
              <z-bookcard id="222" href="/book/def456/x.html">
                <div slot="title">第二本</div>
              </z-bookcard>
              <z-bookcard id="333" href="/book/ghi789/y.html" deleted="1">
                <div slot="title">已删除</div>
              </z-bookcard>
            </div>
            </body></html>
        """.trimIndent()
        val books = BooklistDetailRepository.parseDetailBooks(Jsoup.parse(html), "https://z-library.sk")
        assertEquals(2, books.size)
        val b = books[0]
        assertEquals("12345", b.id)
        assertEquals("深入理解计算机系统", b.title)
        assertEquals("Randal", b.author)
        assertEquals("abc123", b.hash)
        assertEquals("pdf", b.format)
        assertEquals(2020, b.year)
        assertEquals("https://z-library.sk/covers100/abc.jpg", b.coverUrl)
        assertEquals("O'Reilly", b.publisher)
        assertEquals(4.5, b.interestScore)
        assertNull(books[1].author)
    }
}
