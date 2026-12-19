package io.github.minglaiyo.zlibx.feature.detail.data

import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.core.common.BackgroundParsing
import io.github.minglaiyo.zlibx.core.common.NetworkKind
import io.github.minglaiyo.zlibx.core.common.map
import io.github.minglaiyo.zlibx.core.network.DomainFailover
import io.github.minglaiyo.zlibx.core.network.NetworkClient
import io.github.minglaiyo.zlibx.feature.search.data.EapiBookJson
import io.github.minglaiyo.zlibx.feature.search.domain.SearchBook
import javax.inject.Inject

/**
 * 相似书籍源。对照 Flutter 版
 * vendor/olib_api_plugin/lib/src/zlibrary_search.dart `similar`
 * （:453–479）：`GET /eapi/book/{bookId}/{hashId}/similar`；
 *
 * **404 兜底**：端点 404 时按标题搜（limit 20），剔除本书 id。
 * 原版兜底前先 getBookInfo 取标题；详情页路由本来就带标题，这里
 * 直接用调用方传入的标题，省一次详情请求。
 *
 * 一次性加载无分页（与原版相似书籍页一致）。
 */
class SimilarBooksSource @Inject constructor(
    private val networkClient: NetworkClient,
    private val domainFailover: DomainFailover,
) {

    /** 单测用：不启用域名故障转移，保持直连当前域名的契约断言。 */
    constructor(networkClient: NetworkClient) : this(
        networkClient,
        DomainFailover(
            networkClient,
            networkClient.baseUrlRepository,
            object : io.github.minglaiyo.zlibx.feature.search.data.MirrorProvider {
                override suspend fun mirrors(
                    source: io.github.minglaiyo.zlibx.feature.search.domain.SearchSource,
                ): List<String> = emptyList()
            },
        ).also { it.enabled = false },
    )

    suspend fun fetch(bookId: String, hash: String, title: String): AppResult<List<SearchBook>> {
        val raw = domainFailover.run { baseUrlOverride ->
            networkClient.get(
                urlOrPath = "/eapi/book/$bookId/$hash/similar",
                headers = mapOf("source" to "android"),
                parse = { it },
                baseUrlOverride = baseUrlOverride,
            )
        }
        // 404：端点对部分书不存在 → 按标题搜兜底，剔除本书。
        if (raw is AppResult.Failure) {
            val error = raw.error
            val isNotFound = error is AppError.Network &&
                error.kind == NetworkKind.CLIENT &&
                error.httpCode == 404
            if (!isNotFound) return raw
            val search = domainFailover.run { baseUrlOverride ->
                networkClient.postForm(
                    urlOrPath = "/eapi/book/search",
                    fields = mapOf<String, Any?>("message" to title, "page" to 1, "limit" to FALLBACK_LIMIT),
                    headers = mapOf("source" to "android"),
                    parse = { it },
                    baseUrlOverride = baseUrlOverride,
                )
            }
            return when (search) {
                is AppResult.Success -> parseBooks(search.value).map { books ->
                    books.filterNot { it.id == bookId }
                }
                is AppResult.Failure -> search
            }
        }
        return (raw as AppResult.Success).let { parseBooks(it.value) }
    }

    /** 解析放后台线程（见 BackgroundParsing），所以是 suspend。 */
    private suspend fun parseBooks(body: String): AppResult<List<SearchBook>> {
        val parsed = BackgroundParsing.run { EapiBookJson.parseSearchResponse(body, page = 1) }
        return when (parsed) {
            is AppResult.Success -> AppResult.Success(parsed.value.books)
            is AppResult.Failure -> parsed
        }
    }

    companion object {
        /** 与原版兜底一致：按标题搜 limit 20。 */
        const val FALLBACK_LIMIT: Int = 20
    }
}
