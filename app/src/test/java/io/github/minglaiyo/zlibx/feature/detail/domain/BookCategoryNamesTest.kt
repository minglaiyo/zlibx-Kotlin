package io.github.minglaiyo.zlibx.feature.detail.domain

import org.junit.Assert.assertEquals
import org.junit.Test

/** 分类本地化：zh 表命中 + 重复父级词去重（对照原版 localizedBookCategoryName）。 */
class BookCategoryNamesTest {

    @Test
    fun `中文界面命中表内 id 显示中文名`() {
        val localized = BookCategoryNames.localize(307, "History - World history", true)
        assertEquals("世界史", localized)
    }

    @Test
    fun `619 显示社会政治哲学`() {
        assertEquals(
            "社会政治哲学",
            BookCategoryNames.localize(619, "Society, Politics & Philosophy - Politics", true),
        )
    }

    @Test
    fun `英语界面显示 API 原名`() {
        assertEquals(
            "History - World history",
            BookCategoryNames.localize(307, "History - World history", false),
        )
    }

    @Test
    fun `未知 id 回退原名并做父级去重`() {
        assertEquals(
            "Psychology - theory, history & research",
            BookCategoryNames.localize(
                999999,
                "Psychology - Psychology - theory, history & research",
                true,
            ),
        )
    }

    @Test
    fun `无 id 原名直接父级去重`() {
        assertEquals("A - child", BookCategoryNames.dedupeParent("A - A - child"))
        assertEquals("Fiction", BookCategoryNames.dedupeParent("Fiction"))
    }
}
