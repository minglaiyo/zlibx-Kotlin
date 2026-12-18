package io.github.minglaiyo.zlibx.feature.feed.domain

import io.github.minglaiyo.zlibx.feature.search.domain.SearchBook
import io.github.minglaiyo.zlibx.feature.search.domain.SearchSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 信息流去重规则：同一本书的不同格式/版本条目（id 不同）只留第一条，
 * 不同的书不合并，续页只放行没展示过的书。
 */
class FeedDedupRulesTest {

    private fun book(id: String, title: String, author: String? = "作者", format: String? = "epub") =
        SearchBook(id = id, title = title, author = author, format = format, source = SearchSource.ZLIBRARY)

    @Test
    fun `same book in another format is dropped keeping the first entry`() {
        // 2026-12-18 实测形态：最新上架里同一本书的 mobi/pdf 两条 id 相邻。
        val result = FeedDedupRules.dedupe(
            listOf(
                book("1", "当代英雄-莱蒙托夫", "【俄罗斯】莱蒙托夫", "mobi"),
                book("2", "当代英雄-莱蒙托夫", "【俄罗斯】莱蒙托夫", "pdf"),
                book("3", "冲突中的宽容", "【德】莱纳·福斯特", "epub"),
            ),
        )

        assertEquals(listOf("1", "3"), result.map { it.id })
        assertEquals("mobi", result.first().format)
    }

    @Test
    fun `matching ignores case punctuation and whitespace`() {
        assertEquals(
            FeedDedupRules.workKey(book("1", "Thinking, Fast and Slow", "Daniel Kahneman")),
            FeedDedupRules.workKey(book("2", "thinking fast and slow", "daniel  kahneman.")),
        )
    }

    @Test
    fun `matching normalizes roman numerals and full-width letters`() {
        // 罗马数字 Ⅱ 经 NFKC 变 II，全角 Ａ 变半角 A。
        assertEquals(
            FeedDedupRules.workKey(book("1", "卷 Ⅱ", "Ａuthor")),
            FeedDedupRules.workKey(book("2", "卷II", "Author")),
        )
    }

    @Test
    fun `a symbol is not the same as the word it abbreviates`() {
        // 归一化只丢标点，不做同义词：「War & Peace」≠「War and Peace」。
        assertTrue(
            FeedDedupRules.workKey(book("1", "War and Peace", "X")) !=
                FeedDedupRules.workKey(book("2", "War & Peace", "X")),
        )
    }

    @Test
    fun `different title or author stays separate`() {
        val result = FeedDedupRules.dedupe(
            listOf(
                book("1", "思考，快与慢", "丹尼尔·卡尼曼"),
                book("2", "思考，快与慢", "丹尼尔·卡尼曼; 苏希"),
                book("3", "思考，快与慢（纪念版）", "丹尼尔·卡尼曼"),
                book("4", "三国演义", "罗贯中"),
                book("5", "三国演义", "易中天"),
            ),
        )

        assertEquals(listOf("1", "2", "3", "4", "5"), result.map { it.id })
    }

    @Test
    fun `repeated ids collapse`() {
        // 同 id 的重复条目在 Lazy 网格里是重复 key（会崩），首屏必须先去重。
        val result = FeedDedupRules.dedupe(listOf(book("7", "甲"), book("8", "乙"), book("7", "甲")))

        assertEquals(listOf("7", "8"), result.map { it.id })
    }

    @Test
    fun `books without author match on title alone`() {
        val result = FeedDedupRules.dedupe(
            listOf(
                book("1", "诗经", author = null),
                book("2", "诗 经", author = ""),
                book("3", "楚辞", author = null),
            ),
        )

        assertEquals(listOf("1", "3"), result.map { it.id })
    }

    @Test
    fun `unseen keeps order and drops shown books other formats and in-batch repeats`() {
        val shown = listOf(
            book("1", "Sunrise On The Reaping", "Suzanne Collins"),
            book("3", "别的书"),
        )

        val result = FeedDedupRules.unseen(
            shown,
            listOf(
                book("1", "Sunrise On The Reaping", "Suzanne Collins"), // 同 id
                book("9", "Sunrise on the Reaping", "Suzanne Collins", "pdf"), // 同书另一格式
                book("4", "新书甲"),
                book("4", "新书甲"), // 批内重复
                book("5", "新书乙"),
            ),
        )

        assertEquals(listOf("4", "5"), result.map { it.id })
    }

    @Test
    fun `dedupe of nothing is nothing`() {
        assertTrue(FeedDedupRules.dedupe(emptyList()).isEmpty())
    }
}
