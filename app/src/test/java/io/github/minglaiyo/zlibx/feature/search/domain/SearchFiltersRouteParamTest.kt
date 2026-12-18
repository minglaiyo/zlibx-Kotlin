package io.github.minglaiyo.zlibx.feature.search.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** SearchFilters 路由参数编解码（详情页标签点击 → 搜索页过滤器）。 */
class SearchFiltersRouteParamTest {

    @Test
    fun `默认值编码为 null`() {
        assertNull(SearchFilters().toRouteParam())
    }

    @Test
    fun `扩展名编码解码往返`() {
        // 编码统一转小写（API 原值），往返结果也是小写。
        val f = SearchFilters(extension = "PDF")
        assertEquals("ext=pdf", f.toRouteParam())
        assertEquals(SearchFilters(extension = "pdf"), SearchFilters.fromRouteParam(f.toRouteParam()))
    }

    @Test
    fun `年份区间编码解码往返`() {
        val f = SearchFilters(yearFrom = 2015, yearTo = 2015)
        assertEquals(f, SearchFilters.fromRouteParam(f.toRouteParam()))
    }

    @Test
    fun `语言大小写归一`() {
        assertEquals(
            SearchFilters(language = "english"),
            SearchFilters.fromRouteParam("language=English"),
        )
    }

    @Test
    fun `损坏输入返回 null`() {
        assertNull(SearchFilters.fromRouteParam(null))
        assertNull(SearchFilters.fromRouteParam(""))
        assertNull(SearchFilters.fromRouteParam(";;=;abc"))
        assertNull(SearchFilters.fromRouteParam("yearFrom=abc"))
        assertNull(SearchFilters.fromRouteParam("unknown=1"))
    }

    @Test
    fun `空段与无效键被忽略`() {
        assertEquals(
            SearchFilters(extension = "epub"),
            SearchFilters.fromRouteParam(";ext=epub;junk"),
        )
    }
}
