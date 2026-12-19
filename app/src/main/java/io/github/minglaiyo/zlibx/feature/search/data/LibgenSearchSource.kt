package io.github.minglaiyo.zlibx.feature.search.data

import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.core.common.BackgroundParsing
import io.github.minglaiyo.zlibx.core.common.NetworkKind
import io.github.minglaiyo.zlibx.core.network.NetworkClient
import io.github.minglaiyo.zlibx.feature.search.domain.SearchFilters
import io.github.minglaiyo.zlibx.feature.search.domain.SearchPage
import io.github.minglaiyo.zlibx.feature.search.domain.SearchSource
import io.github.minglaiyo.zlibx.feature.search.domain.SearchSourceApi
import okhttp3.OkHttpClient
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Named

/**
 * LibGen 搜索源。对照 Flutter 版
 * lib/services/external_search.dart（LibgenProvider）：
 *
 * - 逐个镜像试：GET `{mirror}/index.php?req={…}&res=100`
 *   （page > 1 时中间插 `&page=N`；无过滤器时不发 extension /
 *   language / year；字段限定时才发 `columns[]=a|p`——
 *   阶段 2 没有字段限定入口）。
 * - 空解析结果只有落在真 LibGen 页面上才算“没有结果”（页面含
 *   `Library Genesis` 或 `libgen` 且不是挑战页），否则换下一个镜像。
 */
class LibgenSearchSource @Inject constructor(
    private val networkClient: NetworkClient,
    private val mirrorProvider: MirrorProvider,
    @Named("external") private val externalClient: OkHttpClient,
) : SearchSourceApi {

    override val source: SearchSource = SearchSource.LIBGEN

    override suspend fun search(query: String, page: Int, filters: SearchFilters): AppResult<SearchPage> {
        var lastError: AppError? = null
        for (mirror in mirrorProvider.mirrors(SearchSource.LIBGEN)) {
            val url = buildString {
                append(mirror)
                append("/index.php?req=")
                append(URLEncoder.encode(query.trim(), "UTF-8"))
                if (page > 1) append("&page=").append(page)
                append("&res=100")
            }
            when (val result = networkClient.getText(url, client = externalClient)) {
                is AppResult.Success -> {
                    val html = result.value
                    // Jsoup 解析 + 一串正则是 CPU 工作，放后台线程。
                    val books = BackgroundParsing.run {
                        LibgenParsing.parseResults(html, mirror).map { LibgenParsing.toSearchBook(it) }
                    }
                    if (books.isNotEmpty()) {
                        return AppResult.Success(
                            SearchPage(books, page, page + 1, source),
                        )
                    }
                    val looksLikeLibgenPage =
                        (html.contains("Library Genesis") || html.contains("libgen")) &&
                            // 挑战页判定要整页转小写，放后台线程。
                        !BackgroundParsing.run { LibgenParsing.looksLikeChallengePage(html) }
                    if (looksLikeLibgenPage) {
                        return AppResult.Success(SearchPage(emptyList(), page, page, source))
                    }
                    lastError = AppError.Network(NetworkKind.SERVER)
                }
                is AppResult.Failure -> {
                    lastError = result.error
                }
            }
        }
        return AppResult.Failure(lastError ?: AppError.Network(NetworkKind.SERVER))
    }
}
