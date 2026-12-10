package io.github.minglaiyo.zlibx.feature.search.data

import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.core.network.NetworkClient
import io.github.minglaiyo.zlibx.feature.search.domain.SearchPage
import io.github.minglaiyo.zlibx.feature.search.domain.SearchSource
import io.github.minglaiyo.zlibx.feature.search.domain.SearchSourceApi
import javax.inject.Inject

/**
 * eAPI（Z-Library）搜索源。对照 Flutter 版
 * vendor/olib_api_plugin/lib/src/zlibrary_api.dart 的 search 方法
 * 与 lib/providers/search_notifier.dart：
 *
 * - POST `/eapi/book/search`（相对路径，走当前 baseUrl），
 *   application/x-www-form-urlencoded；阶段 2 只发 `message` /
 *   `page` / `limit`（过滤器、排序、高级搜索入口不在本阶段，
 *   计划 §5 已明确不做；`e=1` 精确标题没有 UI 开关，不发）。
 * - **`source: android` 头是必需的**：缺它时 POST 直接答
 *   HTTP 400 `{"success":0,"error":"Access denied"}`。
 * - 未登录匿名搜（session Cookie 是阶段 4 的事）。
 */
class EapiSearchSource @Inject constructor(
    private val networkClient: NetworkClient,
) : SearchSourceApi {

    override val source: SearchSource = SearchSource.ZLIBRARY

    override suspend fun search(query: String, page: Int): AppResult<SearchPage> {
        val fields = mapOf<String, Any?>(
            "message" to query,
            "page" to page,
            "limit" to PAGE_SIZE,
        )
        val raw = networkClient.postForm(
            urlOrPath = "/eapi/book/search",
            fields = fields,
            headers = mapOf("source" to "android"),
            parse = { it },
        )
        return when (raw) {
            is AppResult.Success -> EapiBookJson.parseSearchResponse(raw.value, page)
            is AppResult.Failure -> raw
        }
    }

    companion object {
        /** 与 Flutter 版 SearchParams.limit 默认值一致。 */
        const val PAGE_SIZE: Int = 20
    }
}
