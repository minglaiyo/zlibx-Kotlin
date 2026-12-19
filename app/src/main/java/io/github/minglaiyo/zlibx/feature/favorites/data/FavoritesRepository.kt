package io.github.minglaiyo.zlibx.feature.favorites.data

import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.core.common.BackgroundParsing
import io.github.minglaiyo.zlibx.core.common.NetworkKind
import io.github.minglaiyo.zlibx.core.common.TransientRetry
import io.github.minglaiyo.zlibx.core.network.DomainFailover
import io.github.minglaiyo.zlibx.core.network.NetworkClient
import io.github.minglaiyo.zlibx.feature.search.data.EapiBookJson
import io.github.minglaiyo.zlibx.feature.search.domain.SearchBook
import org.json.JSONObject
import javax.inject.Inject

/**
 * Z-Library 收藏（My library）接口源。对照 Flutter 版
 * vendor/olib_api_plugin/lib/src/zlibrary_search.dart：
 *
 * - 收藏列表 `GET /eapi/user/book/saved?page=&limit=`（:369），
 *   100/页；响应走 eapi 列表封装（books/total_pages）。
 * - 收藏 `GET /eapi/user/book/{bookId}/save`（:420）、
 *   取消 `GET /eapi/user/book/{bookId}/unsave`（:437）。
 * - 成功判定与原版一致：**success 缺失视为 true**（save/unsave 的
 *   响应可能只有 `{"success":1}`）；空 body 按失败（原版 raw.json
 *   为 null 即 fail）。
 * - 需要登录会话；Cookie 由 SessionCookieInterceptor 按当前域名注入。
 */
class FavoritesRepository @Inject constructor(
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

    /** 拉一页服务端收藏（100/页，page 从 1 起）。 */
    suspend fun savedPage(page: Int): AppResult<List<SearchBook>> {
        val raw = TransientRetry.run { _attempt ->
            domainFailover.run { baseUrlOverride ->
                networkClient.get(
                    urlOrPath = "/eapi/user/book/saved?page=$page&limit=$PAGE_SIZE",
                    headers = mapOf("source" to "android"),
                    parse = { it },
                    baseUrlOverride = baseUrlOverride,
                )
            }
        }
        return when (raw) {
            // 解析是 CPU 工作，放后台线程（见 BackgroundParsing）。
            is AppResult.Success -> BackgroundParsing.run { parseList(raw.value) }
            is AppResult.Failure -> raw
        }
    }

    /** 收藏一本书。 */
    suspend fun save(bookId: String): AppResult<Unit> =
        toggle("/eapi/user/book/$bookId/save")

    /** 取消收藏一本书。 */
    suspend fun unsave(bookId: String): AppResult<Unit> =
        toggle("/eapi/user/book/$bookId/unsave")

    private suspend fun toggle(path: String): AppResult<Unit> {
        val raw = domainFailover.run { baseUrlOverride ->
            networkClient.get(
                urlOrPath = path,
                headers = mapOf("source" to "android"),
                parse = { it },
                baseUrlOverride = baseUrlOverride,
            )
        }
        return when (raw) {
            is AppResult.Failure -> raw
            is AppResult.Success -> parseToggle(raw.value)
        }
    }

    companion object {
        /** 与原版 getUserSaved 默认一致（原版收藏架 z收藏 100/页）。 */
        const val PAGE_SIZE: Int = 100

        /**
         * 列表响应解析：复用 eapi 列表封装的书籍解析，分页字段忽略
         * （分页由「短页即止」判断）。
         */
        fun parseList(body: String): AppResult<List<SearchBook>> {
            val root = runCatching { JSONObject(body) }.getOrElse {
                return AppResult.Failure(AppError.Parse(cause = it))
            }
            if (root.optInt("success", 1) != 1) {
                return AppResult.Failure(
                    AppError.Network(NetworkKind.CLIENT, message = root.optString("error").takeIf { it.isNotEmpty() }),
                )
            }
            val array = root.optJSONArray("books")
                ?: root.optJSONArray("data")
                ?: root.optJSONArray("results")
                ?: return AppResult.Success(emptyList())
            val books = ArrayList<SearchBook>(array.length())
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                books += EapiBookJson.parseBook(obj)
            }
            return AppResult.Success(books)
        }

        /**
         * save/unsave 响应解析：success 缺失 = true（原版 _isSuccess
         * 语义）；空 body = 失败。
         */
        fun parseToggle(body: String): AppResult<Unit> {
            if (body.isBlank()) {
                return AppResult.Failure(AppError.Network(NetworkKind.CLIENT))
            }
            val root = runCatching { JSONObject(body) }.getOrElse {
                // 非 JSON（如纯文本 ok）按成功兜底：success 缺失 = true。
                return AppResult.Success(Unit)
            }
            return if (root.optInt("success", 1) == 1) {
                AppResult.Success(Unit)
            } else {
                AppResult.Failure(
                    AppError.Network(NetworkKind.CLIENT, message = root.optString("error").takeIf { it.isNotEmpty() }),
                )
            }
        }
    }
}
