package io.github.minglaiyo.zlibx.feature.search.ui

import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.feature.search.domain.BlockedKeywords
import io.github.minglaiyo.zlibx.feature.search.domain.SearchBook
import io.github.minglaiyo.zlibx.feature.search.domain.SearchBooksUseCase
import io.github.minglaiyo.zlibx.feature.search.domain.SearchHistoryRules
import io.github.minglaiyo.zlibx.feature.search.domain.SearchPage
import io.github.minglaiyo.zlibx.feature.search.domain.SearchPreferences
import io.github.minglaiyo.zlibx.feature.search.domain.SearchRepository
import io.github.minglaiyo.zlibx.feature.search.domain.SearchFilters
import io.github.minglaiyo.zlibx.feature.search.domain.SearchSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 取消测试：防抖只发最后一次、连续两次查询只保留第二次的结果、
 * 空查询不发请求、加载更多追加去重、换源重搜。
 * 用 fake Repository，不依赖真网络。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModelTest {

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

    private class FakeSearchRepository : SearchRepository {
        val calls = mutableListOf<Quad<SearchSource, String, Int, SearchFilters>>()
        var delayMillis: Long = 0
        var pages: (SearchSource, String, Int, SearchFilters) -> SearchPage = { source, query, page, _ ->
            SearchPage(
                books = listOf(
                    SearchBook(
                        id = "$query-$page-a",
                        title = "Book $query $page",
                        source = source,
                    ),
                ),
                page = page,
                totalPages = 2,
                source = source,
            )
        }

        override suspend fun search(
            source: SearchSource,
            query: String,
            page: Int,
            filters: SearchFilters,
        ): AppResult<SearchPage> {
            calls += Quad(source, query, page, filters)
            if (delayMillis > 0) delay(delayMillis)
            return AppResult.Success(pages(source, query, page, filters))
        }
    }

    private class FakeSearchPreferences : SearchPreferences {
        private val _recent = MutableStateFlow<List<String>>(emptyList())
        private val _blocked = MutableStateFlow<List<String>>(emptyList())
        override val recentSearches: Flow<List<String>> = _recent
        override val blockedKeywords: Flow<List<String>> = _blocked

        override suspend fun rememberSearch(query: String) {
            _recent.value = SearchHistoryRules.remembered(query, _recent.value)
        }

        override suspend fun removeSearch(keyword: String) {
            _recent.value = SearchHistoryRules.without(keyword, _recent.value)
        }

        override suspend fun clearSearches() {
            _recent.value = emptyList()
        }

        override suspend fun addBlockedKeyword(keyword: String) {
            _blocked.value = BlockedKeywords.withAdded(keyword, _blocked.value)
        }

        override suspend fun removeBlockedKeyword(keyword: String) {
            _blocked.value = BlockedKeywords.withRemoved(keyword, _blocked.value)
        }
    }

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun createViewModel(
        repository: FakeSearchRepository,
        preferences: FakeSearchPreferences = FakeSearchPreferences(),
    ): SearchViewModel = SearchViewModel(
        androidx.lifecycle.SavedStateHandle(),
        SearchBooksUseCase(repository, preferences),
        preferences,
    )

    @Test
    fun `applyFilters re-runs the search with the new filters`() = runTest(testDispatcher) {
        val repository = FakeSearchRepository()
        val viewModel = createViewModel(repository)
        backgroundScope.launch { viewModel.uiState.collect { } }

        viewModel.onQueryChange("三体")
        advanceTimeBy(300)
        runCurrent()
        assertEquals(1, repository.calls.size)

        val filters = SearchFilters(language = "chinese", order = "year", yearFrom = 2000)
        viewModel.applyFilters(filters)
        runCurrent()

        assertEquals(2, repository.calls.size)
        assertEquals(filters, repository.calls[1].fourth)
        assertEquals(filters, viewModel.uiState.value.filters)
    }

    @Test
    fun `rapid typing debounces to a single search for the last query`() = runTest(testDispatcher) {
        val repository = FakeSearchRepository()
        val viewModel = createViewModel(repository)
        backgroundScope.launch { viewModel.uiState.collect { } }

        viewModel.onQueryChange("a")
        advanceTimeBy(100)
        viewModel.onQueryChange("ab")
        advanceTimeBy(100)
        viewModel.onQueryChange("abc")
        advanceTimeBy(300)
        runCurrent()

        assertEquals(listOf(Quad(SearchSource.ZLIBRARY, "abc", 1, SearchFilters())), repository.calls)
        val status = viewModel.uiState.value.status
        assertTrue(status is SearchStatus.Success)
        assertEquals("Book abc 1", (status as SearchStatus.Success).books.single().title)
    }

    @Test
    fun `a second query cancels the first and only its results are shown`() = runTest(testDispatcher) {
        val repository = FakeSearchRepository().also { it.delayMillis = 1_000 }
        val viewModel = createViewModel(repository)
        backgroundScope.launch { viewModel.uiState.collect { } }

        viewModel.onQueryChange("first")
        advanceTimeBy(300)
        runCurrent()
        viewModel.onQueryChange("second")
        advanceTimeBy(300)
        runCurrent()
        advanceTimeBy(1_000)
        runCurrent()

        assertEquals(2, repository.calls.size)
        val status = viewModel.uiState.value.status
        assertTrue(status is SearchStatus.Success)
        assertEquals("Book second 1", (status as SearchStatus.Success).books.single().title)
    }

    @Test
    fun `blank query sends no request and stays idle`() = runTest(testDispatcher) {
        val repository = FakeSearchRepository()
        val viewModel = createViewModel(repository)
        backgroundScope.launch { viewModel.uiState.collect { } }

        viewModel.submitSearch("   ")
        viewModel.onQueryChange("   ")
        advanceTimeBy(500)
        runCurrent()

        assertTrue(repository.calls.isEmpty())
        assertTrue(viewModel.uiState.value.status is SearchStatus.Idle)
    }

    @Test
    fun `load more appends and dedups by id`() = runTest(testDispatcher) {
        val repository = FakeSearchRepository()
        repository.pages = { source, query, page, _ ->
            when (page) {
                1 -> SearchPage(
                    books = listOf(
                        SearchBook(id = "a", title = "A", source = source),
                        SearchBook(id = "b", title = "B", source = source),
                    ),
                    page = 1,
                    totalPages = 2,
                    source = source,
                )
                else -> SearchPage(
                    books = listOf(
                        SearchBook(id = "b", title = "B", source = source),
                        SearchBook(id = "c", title = "C", source = source),
                    ),
                    page = 2,
                    totalPages = 2,
                    source = source,
                )
            }
        }
        val viewModel = createViewModel(repository)
        backgroundScope.launch { viewModel.uiState.collect { } }

        viewModel.submitSearch("x")
        runCurrent()
        viewModel.loadMore()
        runCurrent()

        val status = viewModel.uiState.value.status
        assertTrue(status is SearchStatus.Success)
        val success = status as SearchStatus.Success
        assertEquals(listOf("a", "b", "c"), success.books.map { it.id })
        assertEquals(2, success.page)
        assertEquals(false, success.hasMore)
    }

    @Test
    fun `switching source re-runs the current query on the new source`() = runTest(testDispatcher) {
        val repository = FakeSearchRepository()
        val viewModel = createViewModel(repository)
        backgroundScope.launch { viewModel.uiState.collect { } }

        viewModel.submitSearch("x")
        runCurrent()
        viewModel.switchSource(SearchSource.ANNA)
        runCurrent()

        assertEquals(
            listOf(
                Quad(SearchSource.ZLIBRARY, "x", 1, SearchFilters()),
                Quad(SearchSource.ANNA, "x", 1, SearchFilters()),
            ),
            repository.calls,
        )
        assertEquals(SearchSource.ANNA, viewModel.uiState.value.source)
    }
}
