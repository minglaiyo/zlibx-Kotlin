package io.github.minglaiyo.zlibx.feature.detail.data

import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.core.common.TransientRetry
import io.github.minglaiyo.zlibx.core.network.DomainFailover
import io.github.minglaiyo.zlibx.core.network.NetworkClient
import io.github.minglaiyo.zlibx.feature.detail.domain.BookDetail
import io.github.minglaiyo.zlibx.feature.search.data.EapiBookJson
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
 * - 匿名请求（详情页是公开路由；登录会话是阶段 4 的事）。
 * - `hash` 用搜索行带的那颗。它是 URL 短 hash 时端点会答 success=0，
 *   上层据此显示可重试的错误——原版的 resolveEapiHash（按标题重搜
 *   换真 hash）是昂贵兜底，本阶段先不做，避免详情页悄悄发起第二轮
 *   搜索流量。
 */
class EapiDetailSource @Inject constructor(
    private val networkClient: NetworkClient,
    private val domainFailover: DomainFailover,
) {

    suspend fun fetch(bookId: String, hash: String): AppResult<BookDetail> {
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
            is AppResult.Success -> EapiBookJson.parseDetailResponse(raw.value)
            is AppResult.Failure -> raw
        }
    }
}
