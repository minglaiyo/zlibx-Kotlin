package io.github.minglaiyo.zlibx.feature.search.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * LibGen 解析单测。样本按 Flutter 版
 * lib/services/external_search.dart（LibgenProvider.parseResults）
 * 的两种表位序手写——Flutter 的 libgen_test.dart 只覆盖了
 * ads.php 解析（阶段 3），搜索行样本是新写的。
 */
class LibgenParsingTest {

    private val baseUrl = "https://libgen.li"

    /** libgen.li/vg 系：[标题, 作者, 系列, 年份, 语言, 页数, 大小, 扩展名, 镜像]。 */
    private val liHtml = """
        <table id="tablelibgen">
        <tr><th>Title</th><th>Author</th><th>Series</th><th>Year</th><th>Language</th><th>Pages</th><th>Size</th><th>Extension</th><th>Mirrors</th></tr>
        <tr><td><a href="series.php?id=1">三体</a><br><a href="index.php?id=2">edition</a></td><td>刘慈欣</td><td>科幻</td><td>2008</td><td>Chinese</td><td>302</td><td>3.12 MB</td><td>epub</td><td><a href="get.php?md5=aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa">GET</a></td></tr>
        <tr><td><a href="series.php?id=3">Second Book</a></td><td>Author B</td><td></td><td>2020</td><td>English</td><td>100</td><td>2.06 MB</td><td>pdf</td><td><a href="get.php?md5=bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb">GET</a></td></tr>
        </table>
    """.trimIndent()

    /** 旧版：[id, 作者, 标题, 出版社, 年份, 页数, 语言, 大小, 扩展名, 镜像]。 */
    private val legacyHtml = """
        <table class="c"><tbody>
        <tr><td>1</td><td>刘慈欣</td><td><a href="book.php?id=1&amp;md5=aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa">三体</a></td><td>重庆出版社</td><td>2008</td><td>302</td><td>Chinese</td><td>3.12 MB</td><td>epub</td><td><a href="get.php?md5=aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa">GET</a></td></tr>
        </tbody></table>
    """.trimIndent()

    @Test
    fun `li layout parses rows with series publisher and md5 link`() {
        val books = LibgenParsing.parseResults(liHtml, baseUrl)
        assertEquals(2, books.size)

        val first = books[0]
        assertEquals("三体", first.title)
        assertEquals("刘慈欣", first.author)
        assertEquals("科幻", first.publisher)
        assertEquals("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", first.md5)
        assertEquals("$baseUrl/ads.php?md5=aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", first.link)
        assertEquals("Chinese, EPUB, 3.12 MB, 2008", first.info)

        assertEquals("Second Book", books[1].title)
        assertEquals("bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb", books[1].md5)
    }

    @Test
    fun `legacy layout parses rows`() {
        val books = LibgenParsing.parseResults(legacyHtml, baseUrl)
        assertEquals(1, books.size)

        val first = books[0]
        assertEquals("三体", first.title)
        assertEquals("刘慈欣", first.author)
        assertEquals("重庆出版社", first.publisher)
        assertEquals("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", first.md5)
        assertEquals("$baseUrl/ads.php?md5=aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", first.link)
        assertEquals("Chinese, EPUB, 3.12 MB, 2008", first.info)
    }

    @Test
    fun `header row with fewer than 9 cells is skipped`() {
        val books = LibgenParsing.parseResults(liHtml, baseUrl)
        // 首行是 th 表头，td 数为 0，不足 9 格被跳过，不计入结果。
        assertEquals(2, books.size)
    }

    @Test
    fun `no tables parses to an empty list`() {
        assertTrue(LibgenParsing.parseResults("<html><body>no results</body></html>", baseUrl).isEmpty())
    }

    @Test
    fun `toSearchBook splits the info line back into fields`() {
        val books = LibgenParsing.parseResults(liHtml, baseUrl)
        val searchBook = LibgenParsing.toSearchBook(books[0])
        assertEquals("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", searchBook.id)
        assertEquals(2008, searchBook.year)
        assertEquals("Chinese", searchBook.language)
        assertEquals("epub", searchBook.format)
        assertEquals("3.12 MB", searchBook.sizeText)
        assertNull(searchBook.coverUrl)
        assertEquals("$baseUrl/ads.php?md5=aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", searchBook.detailLink)
    }

    @Test
    fun `md5FromHref reads the 32-hex md5 query param`() {
        assertEquals(
            "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
            LibgenParsing.md5FromHref(listOf("get.php?md5=aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa&key=1")),
        )
        assertNull(LibgenParsing.md5FromHref(listOf("get.php?id=123")))
    }

    @Test
    fun `looksLikeChallengePage recognises bot walls`() {
        assertTrue(LibgenParsing.looksLikeChallengePage("checking your browser before accessing"))
        assertTrue(LibgenParsing.looksLikeChallengePage("<title>Just a moment...</title>"))
        assertFalse(LibgenParsing.looksLikeChallengePage("Library Genesis search results"))
    }
}
