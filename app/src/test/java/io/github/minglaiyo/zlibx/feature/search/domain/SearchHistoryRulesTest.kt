package io.github.minglaiyo.zlibx.feature.search.domain

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 搜索历史规则单测。对照 Flutter 版
 * lib/screens/search/recent_searches_store.dart：上限 12，
 * 大小写不敏感去重，删除精确匹配。
 */
class SearchHistoryRulesTest {

    @Test
    fun `remembered prepends the new query`() {
        assertEquals(
            listOf("三体", "哈利"),
            SearchHistoryRules.remembered("三体", listOf("哈利")),
        )
    }

    @Test
    fun `remembered dedups case-insensitively keeping the first`() {
        // 新词在最前，首次出现获胜——留的是新词本身的大小写。
        assertEquals(
            listOf("harry", "三体"),
            SearchHistoryRules.remembered("harry", listOf("三体", "Harry")),
        )
    }

    @Test
    fun `remembered trims and ignores empty queries`() {
        assertEquals(
            listOf("三体"),
            SearchHistoryRules.remembered("  三体  ", listOf("三体")),
        )
        assertEquals(
            listOf("a"),
            SearchHistoryRules.remembered("   ", listOf("a")),
        )
    }

    @Test
    fun `history is capped at 12 keeping the newest`() {
        val history = (1..12).map { "q$it" }
        val result = SearchHistoryRules.remembered("new", history)
        assertEquals(12, result.size)
        assertEquals("new", result.first())
        assertEquals("q11", result.last())
    }

    @Test
    fun `without removes by exact match only`() {
        assertEquals(
            listOf("a", "b"),
            SearchHistoryRules.without("A", listOf("a", "A", "b")),
        )
    }

    @Test
    fun `normalize trims dedups case-insensitively and caps at 12`() {
        val result = SearchHistoryRules.normalize(
            listOf("  a ", "A", "", "b") + (1..15).map { "x$it" },
        )
        assertEquals(12, result.size)
        assertEquals("a", result.first())
        assertEquals("b", result[1])
    }
}
