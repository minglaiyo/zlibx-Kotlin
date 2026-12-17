package io.github.minglaiyo.zlibx.feature.categories.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 分类目录树解析测试：文档顺序即树序（对照原版 parseCategoriesDirectory）。
 * 注意链接形态：裸 `/category/{id}` 是父级，`/category/{id}/{slug}` 是
 * 子级（文本带 "(计数)"）；带 `/s/` 后缀的是分类内搜索表单路径，不属于
 * 目录树（原版解析同样不收）。
 */
class CategoriesRepositoryParseTest {

    @Test
    fun `bare link starts group, slugged links join it with counts`() {
        val html = """
            <html><body>
              <a href="/sitemap">导航杂项</a>
              <a href="/category/75">科幻</a>
              <a href="/category/75/ke-huan">全部 (23282)</a>
              <a href="/category/75/ying-ke-huan">硬科幻 (1024)</a>
              <a href="/category/12">文学</a>
              <a href="/category/12/xiao-shuo">小说 (881)</a>
            </body></html>
        """.trimIndent()
        val groups = CategoriesRepository.parseDirectory(html)
        assertEquals(2, groups.size)
        val g1 = groups[0]
        assertEquals(75, g1.parent.id)
        assertEquals("科幻", g1.parent.name)
        assertNull(g1.parent.slug)
        assertNull(g1.parent.count)
        assertEquals(2, g1.children.size)
        assertEquals("全部", g1.children[0].name)
        assertEquals("ke-huan", g1.children[0].slug)
        assertEquals(23282, g1.children[0].count)
        assertEquals("硬科幻", g1.children[1].name)
        assertEquals(1024, g1.children[1].count)
        assertEquals(12, groups[1].parent.id)
        assertEquals(1, groups[1].children.size)
    }

    @Test
    fun `duplicate parent link and orphan links are skipped`() {
        val html = """
            <html><body>
              <a href="/category/99/orphan">孤儿 (5)</a>
              <a href="/category/75">科幻</a>
              <a href="/category/75">科幻</a>
              <a href="/category/75/x">子类 (1)</a>
            </body></html>
        """.trimIndent()
        val groups = CategoriesRepository.parseDirectory(html)
        assertEquals(1, groups.size)
        assertEquals(75, groups[0].parent.id)
        assertEquals(1, groups[0].children.size)
        assertEquals("子类", groups[0].children[0].name)
    }
}
