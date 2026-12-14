package io.github.minglaiyo.zlibx.feature.search.ui

import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.feature.search.domain.SearchBook
import io.github.minglaiyo.zlibx.feature.search.domain.SearchFilters
import io.github.minglaiyo.zlibx.feature.search.domain.SearchSource

data class SearchUiState(
    val query: String = "",
    val source: SearchSource = SearchSource.ZLIBRARY,
    val status: SearchStatus = SearchStatus.Idle,
    val recentSearches: List<String> = emptyList(),
    val isLoadingMore: Boolean = false,
    val filters: SearchFilters = SearchFilters(),
)

sealed interface SearchStatus {
    data object Idle : SearchStatus
    data object Loading : SearchStatus
    data class Success(
        val books: List<SearchBook>,
        val page: Int,
        val hasMore: Boolean,
    ) : SearchStatus
    data class Error(val error: AppError) : SearchStatus
}
