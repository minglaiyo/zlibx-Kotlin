package io.github.minglaiyo.zlibx.feature.search.domain

import io.github.minglaiyo.zlibx.core.common.AppResult
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/**
 * 搜索用例：调仓储搜一页，再把屏蔽过滤套上去。
 *
 * 屏蔽只对新搜索生效：每次搜索开始时读一次当时的关键词表，
 * 已在屏上的结果不动；服务端的总数 / hasMore 不因过滤改写
 * （与 Flutter 版 SearchNotifier._filterBlocked 一致）。
 */
class SearchBooksUseCase @Inject constructor(
    private val repository: SearchRepository,
    private val searchPreferences: SearchPreferences,
) {
    suspend operator fun invoke(
        source: SearchSource,
        query: String,
        page: Int,
    ): AppResult<SearchPage> {
        val blocked = searchPreferences.blockedKeywords.first()
        return when (val result = repository.search(source, query, page)) {
            is AppResult.Success -> AppResult.Success(
                result.value.copy(
                    books = BlockedKeywords.filter(result.value.books, blocked),
                ),
            )
            is AppResult.Failure -> result
        }
    }
}
