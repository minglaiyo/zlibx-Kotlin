package io.github.minglaiyo.zlibx.feature.search.data

import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.core.common.BackgroundParsing
import io.github.minglaiyo.zlibx.core.network.DomainFailover
import io.github.minglaiyo.zlibx.core.network.NetworkClient
import io.github.minglaiyo.zlibx.feature.search.domain.Doi
import io.github.minglaiyo.zlibx.feature.search.domain.SearchContentType
import io.github.minglaiyo.zlibx.feature.search.domain.SearchFilters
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
    private val domainFailover: DomainFailover,
) : SearchSourceApi {

    /** 单测用：不启用域名故障转移，保持直连当前域名的契约断言。 */
    constructor(networkClient: NetworkClient) : this(
        networkClient,
        // 必须与 NetworkClient 共用同一 BaseUrlRepository：run() 会把读到的
        // 当前域名作为 baseUrlOverride 传给请求，写死 DEFAULT 会让请求打到
        // 错误的域名（单测里就是打不到 MockWebServer）。
        DomainFailover(
            networkClient,
            networkClient.baseUrlRepository,
            object : MirrorProvider {
                override suspend fun mirrors(source: SearchSource): List<String> = emptyList()
            },
        ).also { it.enabled = false },
    )

    override val source: SearchSource = SearchSource.ZLIBRARY

    override suspend fun search(
        query: String,
        page: Int,
        filters: SearchFilters,
    ): AppResult<SearchPage> {
        // 过滤字段对照 Flutter 版 search()（zlibrary_api.dart）：
        // yearFrom/yearTo 整数、languages/extensions 发列表（postForm
        // 会编成 `key[]=` 括号重复项，裸重复 key 会被服务端静默丢弃）、
        // order 为 null 不发、精确匹配发表单字段 `e=1`。
        val article = filters.contentType == SearchContentType.ARTICLE
        val fields = mapOf<String, Any?>(
            // 文章：DOI 解析链接先还原成裸 DOI；图书原样。
            "message" to if (article) Doi.articleQuery(query) else query,
            // 图书省略该字段（空值会被服务端拒绝），文章发 article。
            "content_type" to if (article) "article" else null,
            "page" to page,
            "limit" to PAGE_SIZE,
            "yearFrom" to filters.yearFrom,
            "yearTo" to filters.yearTo,
            "languages" to filters.language?.let { listOf(it) },
            "extensions" to filters.extension?.let { listOf(it) },
            "order" to filters.order,
            "e" to if (filters.exact) "1" else null,
        )
        // 经 DomainFailover：当前域名不可达时按 Flutter 原版的候选域名族
        // 探测并切换，避免「网络不可用」无法换线路。
        val raw = domainFailover.run { baseUrlOverride ->
            networkClient.postForm(
                urlOrPath = "/eapi/book/search",
                fields = fields,
                headers = mapOf("source" to "android"),
                parse = { it },
                baseUrlOverride = baseUrlOverride,
            )
        }
        return when (raw) {
            // 解析是 CPU 工作，放后台线程（见 BackgroundParsing）。
            is AppResult.Success -> BackgroundParsing.run { EapiBookJson.parseSearchResponse(raw.value, page) }
            is AppResult.Failure -> raw
        }
    }

    companion object {
        /** 与 Flutter 版 SearchParams.limit 默认值一致。 */
        const val PAGE_SIZE: Int = 20
    }
}
