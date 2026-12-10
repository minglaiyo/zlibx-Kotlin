package io.github.minglaiyo.zlibx.feature.search.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Anna 解析单测。样本与断言照搬 Flutter 版
 * test/parsers/anna_parsing_test.dart（parseBookDetails /
 * extractSlowDownloadLink 是详情/下载阶段的，不在这里测）。
 */
class AnnaParsingTest {

    private val baseUrl = "https://annas-archive.org"

    private val searchHtml = """
        <div class="flex pt-3 pb-3 border-b">
        <a class="line-clamp-[3] js-vim-focus" href="/md5/aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa">三体</a>
        <a href="/search?q=author%3A%E5%88%98%E6%85%88%E6%AC%A3">刘慈欣</a>
        <a href="/search?q=publisher%3A%E9%87%8D%E5%BA%86%E5%87%BA%E7%89%88%E7%A4%BE">重庆出版社</a>
        <div class="text-gray-800">Chinese [zh] · EPUB · 3.12 MB</div>
        <a href="/md5/aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"><img src="https://covers.example.com/1.jpg"></a>
        </div>
        <div class="flex pt-3 pb-3 border-b">
        <a class="line-clamp-[3] js-vim-focus" href="/md5/bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb">Second Book</a>
        <a href="/search?q=author%3A...">Author B</a>
        <a href="/search?q=publisher%3A...">Publisher B</a>
        <div class="text-gray-800">English [en] · PDF · 2.06 MB</div>
        </div>
    """.trimIndent()

    @Test
    fun `cleanText removes emoji and collapses whitespace`() {
        assertEquals("Hello world", AnnaParsing.cleanText("  Hello 🌍  world 🔍 "))
        assertEquals("a b", AnnaParsing.cleanText("a\n\n  b"))
    }

    @Test
    fun `formatFromInfo detects pdf cbr cbz and defaults to epub`() {
        assertEquals("pdf", AnnaParsing.formatFromInfo("English [en] pdf 2 MB"))
        assertEquals("cbr", AnnaParsing.formatFromInfo("cbr 10 MB"))
        assertEquals("cbz", AnnaParsing.formatFromInfo("cbz 10 MB"))
        assertEquals("epub", AnnaParsing.formatFromInfo("EPUB 3 MB"))
        assertEquals("epub", AnnaParsing.formatFromInfo(null))
        assertEquals("epub", AnnaParsing.formatFromInfo(""))
    }

    @Test
    fun `md5FromLink takes the segment after md5`() {
        assertEquals("abc123", AnnaParsing.md5FromLink("/md5/abc123/"))
        assertEquals("def456", AnnaParsing.md5FromLink("https://annas-archive.org/md5/def456"))
        assertEquals("", AnnaParsing.md5FromLink(""))
    }

    @Test
    fun `parseSearchResults parses title author publisher info and thumbnail`() {
        val books = AnnaParsing.parseSearchResults(searchHtml, baseUrl = baseUrl)
        assertEquals(2, books.size)

        val first = books[0]
        assertEquals("三体", first.title)
        assertEquals("刘慈欣", first.author)
        assertEquals("重庆出版社", first.publisher)
        assertEquals("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", first.md5)
        assertEquals("$baseUrl/md5/aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", first.link)
        assertEquals("https://covers.example.com/1.jpg", first.thumbnail)
        assertEquals("Chinese [zh] · EPUB · 3.12 MB", first.info)
        assertEquals("epub", AnnaParsing.formatFromInfo(first.info))

        assertEquals("Second Book", books[1].title)
        assertEquals("pdf", AnnaParsing.formatFromInfo(books[1].info))
        assertNull(books[1].thumbnail)
    }

    @Test
    fun `fileType filter drops non-matching results`() {
        val books = AnnaParsing.parseSearchResults(searchHtml, baseUrl = baseUrl, fileType = "pdf")
        assertEquals(1, books.size)
        assertEquals("Second Book", books[0].title)
    }

    @Test
    fun `falls back to md5 links when containers are absent`() {
        val html = """
            <div class="results">
            <div><a href="/md5/cccccccccccccccccccccccccccccccc">Fallback Book</a></div>
            </div>
        """.trimIndent()
        val books = AnnaParsing.parseSearchResults(html, baseUrl = baseUrl)
        assertEquals(1, books.size)
        assertEquals("Fallback Book", books[0].title)
        assertEquals("cccccccccccccccccccccccccccccccc", books[0].md5)
        assertNull(books[0].author)
    }

    @Test
    fun `a page with no results parses to an empty list`() {
        assertTrue(
            AnnaParsing.parseSearchResults(
                "<html><body>no results</body></html>",
                baseUrl = baseUrl,
            ).isEmpty(),
        )
    }

    @Test
    fun `isChallengeResponse recognises bot walls`() {
        assertTrue(
            AnnaParsing.isChallengeResponse(
                statusCode = 403,
                body = "checking your browser before accessing the site",
            ),
        )
        assertTrue(
            AnnaParsing.isChallengeResponse(
                statusCode = 200,
                body = "<title>Just a moment...</title>",
            ),
        )
        assertTrue(
            AnnaParsing.isChallengeResponse(
                statusCode = 200,
                body = "plain page",
                cfMitigated = "challenge",
            ),
        )
        assertFalse(
            AnnaParsing.isChallengeResponse(
                statusCode = 200,
                body = "<title>Anna's Archive</title>results",
            ),
        )
    }

    @Test
    fun `isArchivePage checks the title`() {
        assertTrue(AnnaParsing.isArchivePage("<title>Anna's Archive</title>"))
        assertFalse(AnnaParsing.isArchivePage("<title>Google</title>"))
    }

    @Test
    fun `buildSearchUrl plain query omits page 1`() {
        assertEquals(
            "$baseUrl/search?q=harry+potter",
            AnnaParsing.buildSearchUrl(baseUrl = baseUrl, query = "harry potter"),
        )
    }

    @Test
    fun `buildSearchUrl appends page 2`() {
        val url = AnnaParsing.buildSearchUrl(baseUrl = baseUrl, query = "x", page = 2)
        assertTrue(url.contains("&page=2"))
    }

    @Test
    fun `resolveUrl keeps absolute hrefs and joins relative ones`() {
        assertEquals("$baseUrl/md5/abc", AnnaParsing.resolveUrl(baseUrl, "/md5/abc"))
        assertEquals(
            "https://other.example.com/md5/abc",
            AnnaParsing.resolveUrl(baseUrl, "https://other.example.com/md5/abc"),
        )
    }
}
