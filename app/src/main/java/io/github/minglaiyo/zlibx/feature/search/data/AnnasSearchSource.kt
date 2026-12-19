package io.github.minglaiyo.zlibx.feature.search.data

import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.core.common.AuthKind
import io.github.minglaiyo.zlibx.core.common.BackgroundParsing
import io.github.minglaiyo.zlibx.core.common.NetworkKind
import io.github.minglaiyo.zlibx.core.network.NetworkClient
import io.github.minglaiyo.zlibx.feature.search.domain.SearchFilters
import io.github.minglaiyo.zlibx.feature.search.domain.SearchPage
import io.github.minglaiyo.zlibx.feature.search.domain.SearchSource
import io.github.minglaiyo.zlibx.feature.search.domain.SearchSourceApi
import okhttp3.OkHttpClient
import javax.inject.Inject
import javax.inject.Named

/**
 * Anna's Archive 搜索源。对照 Flutter 版
 * lib/services/annas_archive_service.dart 与
 * lib/services/external_search.dart（AnnasProvider）：
 *
 * - 逐个镜像试：GET `buildSearchUrl`（阶段 2 只有无过滤器的
 *   `$baseUrl/search?q=…` 分支，page 1 不带 `&page=`）。
 * - 200 但挑战页 / 非 Anna 站页面 → 换下一个镜像；空解析结果
 *   只有落在真 Anna 站页面上才算“没有结果”。
 * - Flutter 说所有镜像都被 DDoS-Guard 保护、Dio 拿不到结果；
 *   阶段 2 沿用阶段 1 的直通 DiamWall 拦截器（挑战求解是后续
 *   阶段），503 按 AppError 映射返回，走到下一个镜像。
 */
class AnnasSearchSource @Inject constructor(
    private val networkClient: NetworkClient,
    private val mirrorProvider: MirrorProvider,
    @Named("external") private val externalClient: OkHttpClient,
) : SearchSourceApi {

    override val source: SearchSource = SearchSource.ANNA

    override suspend fun search(query: String, page: Int, filters: SearchFilters): AppResult<SearchPage> {
        var lastError: AppError? = null
        for (mirror in mirrorProvider.mirrors(SearchSource.ANNA)) {
            val url = AnnaParsing.buildSearchUrl(mirror, query, page)
            when (val result = networkClient.getText(url, client = externalClient)) {
                is AppResult.Success -> {
                    val html = result.value
                    if (AnnaParsing.isChallengeResponse(statusCode = 200, body = html)) {
                        lastError = AppError.Auth(AuthKind.CHALLENGE_REQUIRED)
                        continue
                    }
                    if (!AnnaParsing.isArchivePage(html)) {
                        lastError = AppError.Network(NetworkKind.SERVER)
                        continue
                    }
                    // Jsoup 解析 + 一串正则是 CPU 工作，放后台线程。
                    val books = BackgroundParsing.run {
                        AnnaParsing.parseSearchResults(html, mirror).map { AnnaParsing.toSearchBook(it) }
                    }
                    return AppResult.Success(
                        SearchPage(
                            books = books,
                            page = page,
                            totalPages = if (books.isEmpty()) page else page + 1,
                            source = source,
                        ),
                    )
                }
                is AppResult.Failure -> {
                    lastError = result.error
                }
            }
        }
        return AppResult.Failure(lastError ?: AppError.Network(NetworkKind.SERVER))
    }
}
