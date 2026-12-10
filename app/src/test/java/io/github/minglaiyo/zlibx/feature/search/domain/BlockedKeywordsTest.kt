package io.github.minglaiyo.zlibx.feature.search.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 屏蔽规则单测。对照 Flutter 版 lib/utils/blocked_keywords.dart：
 * 大小写不敏感子串匹配，标题/作者/出版社三字段，空关键词不过滤。
 */
class BlockedKeywordsTest {

    private fun book(
        title: String = "三体",
        author: String? = "刘慈欣",
        publisher: String? = "重庆出版社",
    ) = SearchBook(
        id = "1",
        title = title,
        author = author,
        publisher = publisher,
        source = SearchSource.ZLIBRARY,
    )

    @Test
    fun `title match is case-insensitive`() {
        assertTrue(BlockedKeywords.isBlocked(book(title = "Harry Potter"), listOf("harry")))
        assertTrue(BlockedKeywords.isBlocked(book(title = "harry potter"), listOf("HARRY")))
        assertFalse(BlockedKeywords.isBlocked(book(title = "Harry Potter"), listOf("hermione")))
    }

    @Test
    fun `substring match not whole word`() {
        assertTrue(BlockedKeywords.isBlocked(book(title = "三体"), listOf("三")))
        assertFalse(BlockedKeywords.isBlocked(book(title = "三体"), listOf("四")))
    }

    @Test
    fun `author match blocks`() {
        assertTrue(BlockedKeywords.isBlocked(book(author = "刘慈欣"), listOf("刘慈欣")))
        assertTrue(BlockedKeywords.isBlocked(book(author = "Liu Cixin"), listOf("cixin")))
        assertFalse(BlockedKeywords.isBlocked(book(author = "刘慈欣"), listOf("金庸")))
    }

    @Test
    fun `publisher match blocks`() {
        assertTrue(BlockedKeywords.isBlocked(book(publisher = "重庆出版社"), listOf("重庆")))
        assertFalse(BlockedKeywords.isBlocked(book(publisher = "重庆出版社"), listOf("人民")))
    }

    @Test
    fun `empty keyword list never blocks`() {
        assertFalse(BlockedKeywords.isBlocked(book(), emptyList()))
    }

    @Test
    fun `blank keywords never match`() {
        assertFalse(BlockedKeywords.isBlocked(book(), listOf("", "   ")))
        assertFalse(BlockedKeywords.isBlocked(book(), listOf(" ", "四")))
        assertTrue(BlockedKeywords.isBlocked(book(), listOf(" ", "三体")))
    }

    @Test
    fun `book without any field never blocks`() {
        val empty = SearchBook(id = "0", title = "", author = null, publisher = null, source = SearchSource.ANNA)
        assertFalse(BlockedKeywords.isBlocked(empty, listOf("x")))
    }

    @Test
    fun `filter keeps unblocked books only`() {
        val books = listOf(
            book(title = "三体"),
            book(title = "Harry Potter"),
            book(title = "流浪地球"),
        )
        val filtered = BlockedKeywords.filter(books, listOf("harry"))
        assertEquals(listOf("三体", "流浪地球"), filtered.map { it.title })
    }

    @Test
    fun `filter with no keywords returns the same list`() {
        val books = listOf(book(title = "三体"))
        assertEquals(books, BlockedKeywords.filter(books, emptyList()))
    }

    @Test
    fun `normalize trims drops empties and dedups exactly`() {
        assertEquals(
            listOf("a", "b"),
            BlockedKeywords.normalize(listOf(" a ", "", "a", "b", "  ")),
        )
    }

    @Test
    fun `withAdded ignores empty and exact duplicates`() {
        assertEquals(listOf("a"), BlockedKeywords.withAdded(" ", listOf("a")))
        assertEquals(listOf("a"), BlockedKeywords.withAdded("a", listOf("a")))
        assertEquals(listOf("a", "b"), BlockedKeywords.withAdded(" b ", listOf("a")))
    }

    @Test
    fun `withRemoved is exact match`() {
        assertEquals(listOf("a"), BlockedKeywords.withRemoved("b", listOf("a", "b")))
        assertEquals(listOf("a", "b"), BlockedKeywords.withRemoved("A", listOf("a", "b")))
    }
}
