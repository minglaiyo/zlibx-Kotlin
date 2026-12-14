package io.github.minglaiyo.zlibx.feature.search.data

import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.feature.search.domain.SearchFilters
import io.github.minglaiyo.zlibx.feature.search.domain.SearchPage
import io.github.minglaiyo.zlibx.feature.search.domain.SearchRepository
import io.github.minglaiyo.zlibx.feature.search.domain.SearchSource
import javax.inject.Inject

/**
 * 搜索仓储：按源分发到三个源实现。Repository 层不缓存跨查询
 * 的结果（取消与去重由 ViewModel 管）。
 */
class SearchRepositoryImpl @Inject constructor(
    private val eapiSearchSource: EapiSearchSource,
    private val annasSearchSource: AnnasSearchSource,
    private val libgenSearchSource: LibgenSearchSource,
) : SearchRepository {

    override suspend fun search(
        source: SearchSource,
        query: String,
        page: Int,
        filters: SearchFilters,
    ): AppResult<SearchPage> = when (source) {
        // 高级过滤器现阶段只有 eapi 源实现：其余源是 HTML 站点，
        // 不映射参数（UI 在非 eapi 源上禁用入口）。
        SearchSource.ZLIBRARY -> eapiSearchSource.search(query, page, filters)
        SearchSource.ANNA -> annasSearchSource.search(query, page, filters)
        SearchSource.LIBGEN -> libgenSearchSource.search(query, page, filters)
    }
}
