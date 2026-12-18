package io.github.minglaiyo.zlibx.feature.downloadhistory

import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.feature.downloadhistory.data.DownloadHistoryRepository
import io.github.minglaiyo.zlibx.feature.downloadhistory.data.DownloadHistoryStore
import io.github.minglaiyo.zlibx.feature.downloadhistory.data.DownloadRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 云端下载历史解析/缓存：样本结构对照 Flutter 版
 * vendor download_stats.dart 的实测 dstats 行形态。
 */
class DownloadHistoryParsingTest {

    private val page = """
        <html><body><div class="dstats-content"><form class="dstats-form">
        <table>
        <tr class="dstats-row" data-item_id="23787383">
          <td class="lg-w-60 hidden-xs">1</td>
          <td class="lg-w-120">
            <span class="hidden-xs">11.11.2026</span>
            <span class="visible-xs">11.11.26</span>
            <p>21:02</p>
          </td>
          <td class="lg-w-530"><div class="book-title">
            <a href="https://z-library.sk/book/AbC123/some-title.html">Some Title</a>
          </div></td>
          <td class="col-buttons"></td>
        </tr>
        <tr class="dstats-row" data-item_id="23787383">
          <td>2</td>
          <td><span>01.11.2026</span><p>08:15</p></td>
          <td><div class="book-title">
            <a href="/book/AbC123/some-title.html">Some Title</a>
          </div></td>
        </tr>
        <tr class="dstats-row" data-item_id="bad">
          <td><div class="book-title"><a href="/book/Xx/y.html">Broken</a></div></td>
        </tr>
        <tr class="dstats-row" data-item_id="123">
          <td><span>02.11.2026</span></td>
          <td><div class="book-title"><a href="/book/Zz9/other.html">No Time</a></div></td>
        </tr>
        </table></form></div></body></html>
    """.trimIndent()

    @Test
    fun `parses rows with short hash and stamp, skips broken id`() {
        val records = DownloadHistoryRepository.parseStatsPage(page)
        assertEquals(3, records.size)
        assertEquals("23787383", records[0].id)
        assertEquals("Some Title", records[0].title)
        assertEquals("AbC123", records[0].hash)
        assertEquals("2026-11-11 21:02", records[0].downloadedAt)
        // 同书第二次下载是独立记录（去重键靠时间戳区分）。
        assertEquals("2026-11-01 08:15", records[1].downloadedAt)
        assertTrue(records[0].dedupeKey != records[1].dedupeKey)
        // 缺时间不伪造午夜。
        assertNull(records[2].downloadedAt)
    }

    @Test
    fun `empty dstats page parses to empty list`() {
        val html = """<div class="dstats-content"><form class="dstats-form"></form></div>"""
        assertTrue(DownloadHistoryRepository.parseStatsPage(html).isEmpty())
    }

    @Test
    fun `meta page parses overlay fields and total pages`() {
        val body = """
            {"success":1,"books":[
              {"id":23787383,"title":"Some Title","author":"A U Thor",
               "cover":"https://cdn.example/collections/ab/c.jpg",
               "extension":"epub","filesize":1048576,"filesizeString":"1.00 MB","year":2020}
            ],"pagination":{"total_pages":3}}
        """.trimIndent()
        val result = DownloadHistoryRepository.parseMetaPage(body)
        val metaPage = (result as AppResult.Success).value
        assertEquals(3, metaPage.totalPages)
        val meta = metaPage.meta["23787383"]
        assertEquals("A U Thor", meta?.author)
        assertEquals("epub", meta?.format)
        assertEquals(1048576L, meta?.sizeBytes)
        assertEquals(2020, meta?.year)
    }

    @Test
    fun `cache decode sorts newest first and tolerates corruption`() {
        val records = listOf(
            DownloadRecord(id = "1", title = "Old", downloadedAt = "2026-01-01 10:00"),
            DownloadRecord(id = "2", title = "New", downloadedAt = "2026-02-01 10:00"),
            DownloadRecord(id = "3", title = "NoStamp"),
        )
        val json = org.json.JSONArray().apply {
            records.forEach { put(DownloadHistoryStore.encodeRecord(it)) }
        }.toString()
        val decoded = DownloadHistoryStore.decodeHistory(json)
        assertEquals(listOf("2", "1", "3"), decoded.map { it.id })
        assertTrue(DownloadHistoryStore.decodeHistory("not json").isEmpty())
        assertTrue(DownloadHistoryStore.decodeMeta("[]").isEmpty())
    }
}
