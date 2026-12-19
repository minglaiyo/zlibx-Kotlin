package io.github.minglaiyo.zlibx.core.cache

import io.github.minglaiyo.zlibx.feature.detail.domain.BookDetail
import io.github.minglaiyo.zlibx.feature.search.domain.SearchBook
import io.github.minglaiyo.zlibx.feature.search.domain.SearchSource
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class JsonDiskCacheTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private var now = 1_000_000L

    private fun cache(maxEntries: Int = 200) = JsonDiskCache(
        rootDir = File(tempFolder.root, "json-cache"),
        maxEntriesPerNamespace = maxEntries,
        clock = { now },
    )

    @Test
    fun `put then get hits with payload and timestamp`() {
        val cache = cache()
        cache.put("detail", "123", JSONObject().put("title", "三体"))
        val entry = cache.get("detail", "123")
        assertEquals("三体", entry?.payload?.optString("title"))
        assertEquals(now, entry?.storedAtMillis)
    }

    @Test
    fun `missing key and wrong namespace miss`() {
        val cache = cache()
        cache.put("detail", "123", JSONObject().put("title", "三体"))
        assertNull(cache.get("detail", "456"))
        assertNull(cache.get("feed", "123"))
    }

    @Test
    fun `freshness follows ttl`() {
        val cache = cache()
        cache.put("feed", "popular", JSONObject().put("books", 1))
        now += 30 * 60 * 1000
        val entry = cache.get("feed", "popular")
        assertTrue(entry!!.isFresh(60 * 60 * 1000, now))
        now += 31 * 60 * 1000
        // 过期条目仍可读出（先显旧的），只是不再 fresh。
        val stale = cache.get("feed", "popular")
        assertFalse(stale!!.isFresh(60 * 60 * 1000, now))
    }

    @Test
    fun `corrupt entry is skipped and removed`() {
        val cache = cache()
        cache.put("detail", "123", JSONObject().put("title", "三体"))
        val dir = File(tempFolder.root, "json-cache/detail")
        val file = dir.listFiles()!!.single()
        file.writeText("{not json")
        assertNull(cache.get("detail", "123"))
        assertFalse(file.exists())
    }

    @Test
    fun `entry with mismatched key in envelope is rejected`() {
        val cache = cache()
        cache.put("detail", "123", JSONObject().put("title", "三体"))
        val dir = File(tempFolder.root, "json-cache/detail")
        val file = dir.listFiles()!!.single()
        val envelope = JSONObject(file.readText()).put("key", "999")
        file.writeText(envelope.toString())
        assertNull(cache.get("detail", "123"))
    }

    @Test
    fun `capacity evicts least recently used`() {
        val cache = cache(maxEntries = 2)
        cache.put("booklist", "a", JSONObject().put("v", 1))
        now += 1_000
        cache.put("booklist", "b", JSONObject().put("v", 2))
        now += 1_000
        // 读 a 使其成为最近使用，写 c 时应淘汰 b。
        cache.get("booklist", "a")
        now += 1_000
        cache.put("booklist", "c", JSONObject().put("v", 3))
        assertTrue(cache.get("booklist", "a") != null)
        assertNull(cache.get("booklist", "b"))
        assertTrue(cache.get("booklist", "c") != null)
    }

    @Test
    fun `remove deletes entry`() {
        val cache = cache()
        cache.put("booklist", "a", JSONObject().put("v", 1))
        cache.remove("booklist", "a")
        assertNull(cache.get("booklist", "a"))
    }

    @Test
    fun `detail codec round trips all fields`() {
        val book = BookDetail(
            id = "42",
            title = "三体",
            hash = "abc123",
            author = "刘慈欣",
            cover = "https://example.com/c.jpg",
            description = "简介",
            year = 2008,
            language = "chinese",
            categories = listOf("Fiction - Science Fiction", "Literature"),
            categoryIds = listOf(123, null),
            pages = 302,
            extension = "epub",
            filesizeBytes = 1_234_567L,
            isbn13 = "9787536692930",
            ratingInterest = 4.5,
        )
        val decoded = BookCacheCodecs.decodeDetail(BookCacheCodecs.encodeDetail(book))
        assertEquals(book, decoded)
    }

    @Test
    fun `books codec round trips and skips broken rows`() {
        val books = listOf(
            SearchBook(
                id = "1",
                title = "三体",
                author = "刘慈欣",
                year = 2008,
                format = "epub",
                sizeBytes = 100L,
                hash = "abc",
                interestScore = 4.5,
                source = SearchSource.ZLIBRARY,
            ),
            SearchBook(id = "2", title = "球状闪电", source = SearchSource.ANNA),
        )
        val encoded = BookCacheCodecs.encodeBooks(books)
        assertEquals(books, BookCacheCodecs.decodeBooks(encoded))
        // 坏行（无 id）跳过，不整页作废。
        encoded.getJSONArray("books").put(JSONObject().put("title", "无 id"))
        assertEquals(books, BookCacheCodecs.decodeBooks(encoded))
    }

    @Test
    fun `detail codec rejects payload without id`() {
        assertNull(BookCacheCodecs.decodeDetail(JSONObject().put("title", "x")))
    }
}
