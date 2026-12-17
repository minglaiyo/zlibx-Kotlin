package io.github.minglaiyo.zlibx.feature.categories.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.core.common.userFacingText
import io.github.minglaiyo.zlibx.feature.categories.data.CategoriesRepository
import io.github.minglaiyo.zlibx.feature.search.domain.SearchBook
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 分类浏览 UI 状态：累积书列 + 首屏/续页加载。 */
data class CategoryBooksUiState(
    val categoryId: Int = 0,
    val name: String = "",
    val books: List<SearchBook> = emptyList(),
    val loading: Boolean = true,
    val loadingMore: Boolean = false,
    val hasMore: Boolean = false,
    val error: String? = null,
    val message: String? = null,
)

/** 分类浏览视图模型：HTML 分页路由累积加载，对照书单详情的翻页骨架。 */
@HiltViewModel
class CategoryBooksViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: CategoriesRepository,
) : ViewModel() {

    // 路由参数类型（IntType/StringType）历史上不一致过，这里自适应读取，
    // 避免 SavedStateHandle 强转导致的 ClassCastException。
    val categoryId: Int = when (val raw = savedStateHandle.get<Any?>(ARG_ID)) {
        is Int -> raw
        is String -> raw.toIntOrNull() ?: raw.toDoubleOrNull()?.toInt() ?: 0
        else -> 0
    }
    val name: String = savedStateHandle.get<String>(ARG_NAME).orEmpty()

    private val _uiState = MutableStateFlow(CategoryBooksUiState(categoryId = categoryId, name = name))
    val uiState: StateFlow<CategoryBooksUiState> = _uiState.asStateFlow()

    private var nextPage = 1

    init {
        load()
    }

    fun load() {
        _uiState.value = _uiState.value.copy(loading = true, error = null)
        viewModelScope.launch { applyPage(fetchPage(1), reset = true) }
    }

    fun loadMore() {
        val state = _uiState.value
        if (state.loading || state.loadingMore || !state.hasMore) return
        viewModelScope.launch {
            _uiState.value = state.copy(loadingMore = true, message = null)
            applyPage(fetchPage(nextPage), reset = false)
        }
    }

    private suspend fun fetchPage(page: Int): AppResult<List<SearchBook>> = when (
        val result = repository.fetchCategoryBooks(categoryId, page)
    ) {
        is AppResult.Success -> AppResult.Success(result.value.books)
        is AppResult.Failure -> result
    }

    private fun applyPage(result: AppResult<List<SearchBook>>, reset: Boolean) {
        when (result) {
            is AppResult.Success -> {
                val books = result.value
                if (reset) {
                    nextPage = 2
                    _uiState.value = _uiState.value.copy(
                        books = books,
                        loading = false,
                        loadingMore = false,
                        hasMore = books.isNotEmpty(),
                        error = if (books.isEmpty()) "该分类暂时没有内容" else null,
                    )
                    return
                }
                if (books.isEmpty()) {
                    _uiState.value = _uiState.value.copy(
                        loadingMore = false,
                        hasMore = false,
                    )
                    return
                }
                val seen = _uiState.value.books.mapTo(HashSet()) { it.id }
                val added = books.filter { seen.add(it.id) }
                if (added.isEmpty()) {
                    // 整页重复：跳到下一页继续。
                    nextPage += 1
                    viewModelScope.launch { applyPage(fetchPage(nextPage), reset = false) }
                    return
                }
                nextPage += 1
                _uiState.value = _uiState.value.copy(
                    books = _uiState.value.books + added,
                    loadingMore = false,
                    hasMore = true,
                )
            }
            is AppResult.Failure -> {
                if (reset) {
                    _uiState.value = _uiState.value.copy(
                        loading = false,
                        hasMore = false,
                        error = result.error.userFacingText(name.ifEmpty { "分类" }),
                    )
                } else {
                    // 失败：保 hasMore 与游标，下次滚动原地重试。
                    _uiState.value = _uiState.value.copy(
                        loadingMore = false,
                        message = result.error.userFacingText("加载更多失败"),
                    )
                }
            }
        }
    }

    companion object {
        const val ARG_ID: String = "id"
        const val ARG_NAME: String = "name"
    }
}
