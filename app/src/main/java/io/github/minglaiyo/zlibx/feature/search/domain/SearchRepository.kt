package io.github.minglaiyo.zlibx.feature.search.domain

import io.github.minglaiyo.zlibx.core.common.AppResult

/** 搜索仓储：ViewModel 只认这个接口，不认具体源。 */
interface SearchRepository {
    suspend fun search(
        source: SearchSource,
        query: String,
        page: Int,
        filters: SearchFilters = SearchFilters(),
    ): AppResult<SearchPage>
}

/** 单个源的搜索实现（eAPI / Anna / LibGen 各一个）。 */
interface SearchSourceApi {
    val source: SearchSource
    suspend fun search(query: String, page: Int, filters: SearchFilters): AppResult<SearchPage>
}
