package io.github.minglaiyo.zlibx.feature.search.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.feature.search.domain.SearchBooksUseCase
import io.github.minglaiyo.zlibx.feature.search.domain.SearchContentType
import io.github.minglaiyo.zlibx.feature.search.domain.SearchFilters
import io.github.minglaiyo.zlibx.feature.search.domain.SearchPreferences
import io.github.minglaiyo.zlibx.feature.search.domain.SearchSource
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 搜索 ViewModel。取消语义对照 Flutter 版
 * search_execution_controller.dart / search_notifier.dart：
 *
 * - 输入防抖 300ms：连续输入只对最后停稳的词发一次请求
 *   （Flutter 版没有防抖，是阶段 2 的要求）。
 * - 每次新搜索取消旧的 searchJob，并用递增 requestId 兜底：
 *   旧请求即使已返回，结果也被丢弃，只显示最新查询的结果。
 * - 换源用当前词重搜；加载更多追加并按 id 去重（与 Flutter
 *   的 _mergeBooks 一致），失败时保留已有列表。
 * - 空查询不发请求，回到 Idle。
 */
@HiltViewModel
class SearchViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val searchBooks: SearchBooksUseCase,
    private val searchPreferences: SearchPreferences,
) : ViewModel() {

    private val _query = MutableStateFlow("")
    private val _source = MutableStateFlow(SearchSource.ZLIBRARY)
    private val _status = MutableStateFlow<SearchStatus>(SearchStatus.Idle)
    private val _loadingMore = MutableStateFlow(false)
    private val _filters = MutableStateFlow(SearchFilters())

    private val recentSearches: StateFlow<List<String>> =
        searchPreferences.recentSearches.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList(),
        )

    val uiState: StateFlow<SearchUiState> = combine(
        _query,
        _source,
        _status,
        _loadingMore,
        recentSearches,
    ) { query, source, status, loadingMore, recent ->
        SearchUiState(
            query = query,
            source = source,
            status = status,
            recentSearches = recent,
            isLoadingMore = loadingMore,
        )
    }.combine(_filters) { state, filters ->
        state.copy(filters = filters)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SearchUiState(),
    )

    private var searchJob: Job? = null
    private var requestId: Int = 0
    private var lastSubmittedQuery: String? = null

    init {
        // 详情页标签点击带入：初始过滤条件 + 可空查询词（空词=按条件浏览，
        // 如「2015 年的全部书」）；非空时立即搜索。
        SearchFilters.fromRouteParam(savedStateHandle.get<String>(ARG_FILTERS))?.let {
            _filters.value = it
        }
        val initialQuery = savedStateHandle.get<String>(ARG_INITIAL_QUERY)?.trim().orEmpty()
        if (initialQuery.isNotEmpty() || _filters.value != SearchFilters()) {
            _query.value = initialQuery
            search(initialQuery)
        }
        viewModelScope.launch {
            _query
                .debounce(SEARCH_DEBOUNCE_MILLIS)
                .filter { it.isNotBlank() }
                .distinctUntilChanged()
                .collect { query ->
                    if (query != lastSubmittedQuery) search(query)
                }
        }
    }

    fun onQueryChange(text: String) {
        _query.value = text
    }

    /** 显式提交（键盘搜索键 / 历史点选）：不走防抖，立即搜。 */
    fun submitSearch(query: String = _query.value) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return
        _query.value = trimmed
        search(trimmed)
    }

    fun onHistorySearch(query: String) {
        submitSearch(query)
    }

    fun clearQuery() {
        searchJob?.cancel()
        _query.value = ""
        lastSubmittedQuery = null
        _status.value = SearchStatus.Idle
        _loadingMore.value = false
    }

    fun switchSource(source: SearchSource) {
        if (source == _source.value) return
        _source.value = source
        val query = _query.value.trim()
        if (query.isNotEmpty()) search(query)
    }

    /** 图书/文章切换（仅 Z-Library 源）：用当前词重搜。 */
    fun switchContentType(contentType: SearchContentType) {
        if (contentType == _filters.value.contentType) return
        _filters.value = _filters.value.copy(contentType = contentType)
        val query = _query.value.trim()
        if (query.isNotEmpty()) search(query)
    }

    fun loadMore() {
        val status = _status.value
        if (status !is SearchStatus.Success || !status.hasMore || _loadingMore.value) return
        val query = lastSubmittedQuery ?: return
        val source = _source.value
        val nextPage = status.page + 1
        _loadingMore.value = true
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            val id = ++requestId
            val result = searchBooks(source, query, nextPage, _filters.value)
            if (id != requestId) return@launch
            _loadingMore.value = false
            when (result) {
                is AppResult.Success -> {
                    val merged = (status.books + result.value.books)
                        .distinctBy { it.id }
                    _status.value = SearchStatus.Success(
                        books = merged,
                        page = nextPage,
                        hasMore = result.value.hasMore,
                    )
                }
                is AppResult.Failure -> {
                    // 加载更多失败不清空已有列表，也不改状态。
                }
            }
        }
    }

    fun retry() {
        lastSubmittedQuery?.let { search(it) }
    }

    /**
     * 应用过滤弹层结果：对照 Flutter 版 SearchFilters.apply —— 写回
     * 状态并立即重跑搜索（首页重置），「重置」按钮等价于空过滤器。
     */
    fun applyFilters(filters: SearchFilters) {
        if (filters == _filters.value) return
        _filters.value = filters
        lastSubmittedQuery?.let { search(it) }
    }

    fun deleteHistory(keyword: String) {
        viewModelScope.launch { searchPreferences.removeSearch(keyword) }
    }

    fun clearHistory() {
        viewModelScope.launch { searchPreferences.clearSearches() }
    }

    private fun search(query: String) {
        lastSubmittedQuery = query
        searchJob?.cancel()
        _status.value = SearchStatus.Loading
        _loadingMore.value = false
        // 空查询（纯过滤浏览）不进搜索历史。
        if (query.isNotBlank()) {
            viewModelScope.launch { searchPreferences.rememberSearch(query) }
        }
        searchJob = viewModelScope.launch {
            val id = ++requestId
            val result = searchBooks(_source.value, query, 1, _filters.value)
            if (id != requestId) return@launch
            _status.value = when (result) {
                is AppResult.Success -> SearchStatus.Success(
                    books = result.value.books,
                    page = 1,
                    hasMore = result.value.hasMore,
                )
                is AppResult.Failure -> SearchStatus.Error(result.error)
            }
        }
    }

    companion object {
        const val SEARCH_DEBOUNCE_MILLIS: Long = 300
        /** 外部（详情页可点字段）带入的初始查询词。 */
        const val ARG_INITIAL_QUERY: String = "initial_query"
        /** 详情页标签点击带入的路由参数编码过滤器（SearchFilters.toRouteParam）。 */
        const val ARG_FILTERS: String = "filters"
    }
}
