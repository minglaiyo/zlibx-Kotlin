package io.github.minglaiyo.zlibx.feature.detail.data

import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.core.common.BackgroundParsing
import io.github.minglaiyo.zlibx.core.common.TransientRetry
import io.github.minglaiyo.zlibx.core.network.DomainFailover
import io.github.minglaiyo.zlibx.core.network.NetworkClient
import io.github.minglaiyo.zlibx.feature.detail.domain.BookDetail
import io.github.minglaiyo.zlibx.feature.search.data.EapiBookJson
import io.github.minglaiyo.zlibx.feature.search.data.EapiSearchSource
import io.github.minglaiyo.zlibx.feature.search.domain.SearchContentType
import io.github.minglaiyo.zlibx.feature.search.domain.SearchFilters
import javax.inject.Inject

/**
 * eAPI 书籍详情源。对照 Flutter 版
 * vendor/olib_api_plugin/lib/src/zlibrary_search.dart `_fetchBookInfo`：
 *
 * - `GET /eapi/book/{id}/{hash}`（相对路径，走当前 baseUrl），响应是
 *   `{"success":1,"book":{...}}`；部分端点把书字段放在顶层，两种都接
 *   （与原版一致：顶层有 `title` 就当书对象）。
 * - `success != 1` 是服务端拒绝（可能带 `error` / `message`），按
 *   CLIENT 错返回并把服务端消息带出来，不误判成解析失败。
 * - 网页/书单 HTML 里的 href 带的是短 hash，eapi 对它会答
 *   `Invalid hash`；与原版 resolveEapiHash 一致，调用方带了标题时按标题
 *   搜一次，取同 id 结果的真 hash 重放。
 */
class EapiDetailSource @Inject constructor(
    private val networkClient: NetworkClient,
    private val domainFailover: DomainFailover,
    private val searchSource: EapiSearchSource,
) {

    suspend fun fetch(bookId: String, hash: String, title: String? = null): AppResult<BookDetail> {
        val first = fetchOnce(bookId, hash)
        if (first is AppResult.Success) return first
        val failure = first as AppResult.Failure
        val message = (failure.error as? AppError.Network)?.message.orEmpty()
        if (title.isNullOrBlank() || !message.contains("invalid hash", ignoreCase = true)) {
            return first
        }
        val resolved = resolveEapiHash(bookId, title) ?: return first
        if (resolved == hash) return first
        return fetchOnce(bookId, resolved)
    }

    private suspend fun fetchOnce(bookId: String, hash: String): AppResult<BookDetail> {
        // 与搜索同一策略：间歇性线路阻断自动补一次重试，不甩给用户手点。
        val raw = TransientRetry.run { _attempt ->
            domainFailover.run { baseUrlOverride ->
                networkClient.get(
                    urlOrPath = "/eapi/book/$bookId/$hash",
                    headers = mapOf("source" to "android"),
                    parse = { it },
                    baseUrlOverride = baseUrlOverride,
                )
            }
        }
        return when (raw) {
            // 解析是 CPU 工作，放后台线程（见 BackgroundParsing）。
            is AppResult.Success -> BackgroundParsing.run { EapiBookJson.parseDetailResponse(raw.value) }
            is AppResult.Failure -> raw
        }
    }

    /** 按标题搜索，取 id 相同的书结果里的真 hash（原版 resolveEapiHash）。 */
    private suspend fun resolveEapiHash(bookId: String, title: String): String? {
        // 文章 id 在图书搜索里查不到，图书没命中再按文章搜一次。
        val page = searchSource.search(title, 1, SearchFilters()).getOrNull()
        val hit = page?.books?.firstOrNull { it.id == bookId }
            ?: searchSource.search(
                title,
                1,
                SearchFilters(contentType = SearchContentType.ARTICLE),
            ).getOrNull()?.books?.firstOrNull { it.id == bookId }
        return hit
            ?.hash
            ?.takeIf { it.isNotBlank() }
    }
}
