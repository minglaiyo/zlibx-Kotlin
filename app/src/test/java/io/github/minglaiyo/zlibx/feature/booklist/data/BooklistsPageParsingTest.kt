package io.github.minglaiyo.zlibx.feature.booklist.data

import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 书单列表页解析契约（对照原版 rust/zlibx_parsers/src/booklist.rs 的
 * parse_booklists_page 测试基线）。
 */
class BooklistsPageParsingTest {

    private val base = "https://zh.z-library.sk"

    private val myBooklistsHtml = """
        <html><body>
        <z-booklist id="4088695" href="/booklist/4088695/62a0c2/001.html" topic="001" author="徕" authorprofile="/profile/35899435/5a9053" quantity="4" views="12" comments="3" color="4" private favorite>
        <a href="/book/abc123def456/slug-one.html"><z-cover id="5740686" author="霍格尔·丹贝克" title="你学的数学可能是假的"><img data-src="https://cdn.example.com/covers200/collections/userbooks/1.jpg"></z-cover></a>
        <a href="/book/9876543210abcdef/slug-two.html"><z-cover id="5288001" author="作者二" title="第二本书"><img data-src="https://cdn.example.com/covers200/collections/userbooks/2.jpg"></z-cover></a>
        </z-booklist>
        <z-booklist href="/booklists/777/xyz/公开书单.html" topic="公开书单" quantity="2"></z-booklist>
        <z-booklist href="/booklists/999/x/y.html"></z-booklist>
        <script>var pagerOptions = {pagesTotal: 3, foo: 1};</script>
        </body></html>
    """.trimIndent()

    @Test
    fun `parses cards previews badges and page count`() {
        val page = BooklistsPageRepository.parseBooklistsPage(
            Jsoup.parse(myBooklistsHtml), myBooklistsHtml, base,
        )
        assertEquals(3, page.totalPages)
        assertEquals(2, page.lists.size)

        val first = page.lists[0]
        assertEquals("4088695", first.id)
        assertEquals("001", first.name)
        assertEquals("徕", first.author)
        assertEquals("/profile/35899435/5a9053", first.authorProfile)
        assertEquals(4, first.count)
        assertEquals("12", first.views)
        assertEquals("3", first.comments)
        assertEquals(4, first.color)
        assertTrue(first.isPrivate)
        assertTrue(first.isFavorite)
        assertEquals("$base/booklist/4088695/62a0c2/001.html", first.url)
        assertEquals(
            "https://cdn.example.com/covers200/collections/userbooks/1.jpg",
            first.coverUrl,
        )
        assertEquals(2, first.previewCovers.size)
        assertEquals(
            "https://cdn.example.com/covers200/collections/userbooks/1.jpg",
            first.previewCovers[0],
        )
        assertEquals(
            "https://cdn.example.com/covers200/collections/userbooks/2.jpg",
            first.previewCovers[1],
        )
    }

    @Test
    fun `plural booklists href id fallback`() {
        val page = BooklistsPageRepository.parseBooklistsPage(
            Jsoup.parse(myBooklistsHtml), myBooklistsHtml, base,
        )
        val second = page.lists[1]
        assertEquals("777", second.id)
        assertEquals("公开书单", second.name)
        assertEquals(2, second.count)
        assertTrue(second.previewCovers.isEmpty())
        assertEquals("$base/booklists/777/xyz/公开书单.html", second.url)
    }

    @Test
    fun `singular booklist href regression build 46`() {
        val html = """<z-booklist href="/booklist/4088695/62a0c2/001.html" topic="001" quantity="4"></z-booklist>"""
        val page = BooklistsPageRepository.parseBooklistsPage(Jsoup.parse(html), html, base)
        assertEquals(1, page.lists.size)
        assertEquals("4088695", page.lists[0].id)
    }

    @Test
    fun `empty page empty list unknown count`() {
        val html = "<html><body><p>nothing here</p></body></html>"
        val page = BooklistsPageRepository.parseBooklistsPage(Jsoup.parse(html), html, base)
        assertTrue(page.lists.isEmpty())
        assertEquals(0, page.totalPages)
    }

    @Test
    fun `list without page count reports zero`() {
        val html = """<z-booklist id="1" href="/booklist/1/a/x.html" topic="X"></z-booklist>"""
        val page = BooklistsPageRepository.parseBooklistsPage(Jsoup.parse(html), html, base)
        assertEquals(1, page.lists.size)
        assertEquals(0, page.totalPages)
    }

    @Test
    fun `cards without topic are skipped`() {
        val html = """<z-booklist id="9" href="/booklist/9/a.html" topic=" "></z-booklist>"""
        val page = BooklistsPageRepository.parseBooklistsPage(Jsoup.parse(html), html, base)
        assertTrue(page.lists.isEmpty())
    }

    @Test
    fun `id from href helper handles both segments`() {
        assertEquals("777", BooklistsPageRepository.idFromHref("/booklists/777/xyz/a.html"))
        assertEquals("123", BooklistsPageRepository.idFromHref("/booklist/123/h/x.html"))
        assertNull(BooklistsPageRepository.idFromHref("/book/123/a.html"))
        assertNull(BooklistsPageRepository.idFromHref(""))
        assertNull(BooklistsPageRepository.idFromHref("/booklist/"))
    }

    @Test
    fun `boolean attributes use presence semantics`() {
        val html = """
            <z-booklist id="1" href="/booklist/1/a.html" topic="A" private></z-booklist>
            <z-booklist id="2" href="/booklist/2/b.html" topic="B" favorite></z-booklist>
            <z-booklist id="3" href="/booklist/3/c.html" topic="C"></z-booklist>
        """.trimIndent()
        val page = BooklistsPageRepository.parseBooklistsPage(Jsoup.parse(html), html, base)
        assertTrue(page.lists[0].isPrivate)
        assertFalse(page.lists[0].isFavorite)
        assertFalse(page.lists[1].isPrivate)
        assertTrue(page.lists[1].isFavorite)
        assertFalse(page.lists[2].isPrivate)
        assertFalse(page.lists[2].isFavorite)
    }
}
