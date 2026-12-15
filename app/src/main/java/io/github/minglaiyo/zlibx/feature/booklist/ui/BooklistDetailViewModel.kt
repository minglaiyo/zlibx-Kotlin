package io.github.minglaiyo.zlibx.feature.booklist.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.feature.booklist.data.BooklistDetailRepository
import io.github.minglaiyo.zlibx.feature.search.domain.SearchBook
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class BooklistDetailUiState(
    val loading: Boolean = true,
    val loadingMore: Boolean = false,
    val books: List<SearchBook> = emptyList(),
    val hasMore: Boolean = false,
    val error: String? = null,
)

@HiltViewModel
class BooklistDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: BooklistDetailRepository,
) : ViewModel() {
    private val booklistId: String = savedStateHandle.get<String>(ARG_ID).orEmpty()
    private val url: String = savedStateHandle.get<String>(ARG_URL).orEmpty()
    val title: String = savedStateHandle.get<String>(ARG_TITLE).orEmpty()

    private val _uiState = MutableStateFlow(BooklistDetailUiState())
    val uiState: StateFlow<BooklistDetailUiState> = _uiState.asStateFlow()

    private var page = 1

    init {
        load()
    }

    fun load() {
        page = 1
        _uiState.value = BooklistDetailUiState(loading = true)
        viewModelScope.launch {
            when (val result = repository.fetchFirstPage(url)) {
                is AppResult.Success -> _uiState.value = BooklistDetailUiState(
                    loading = false,
                    books = result.value.books,
                    hasMore = result.value.hasMore,
                )
                is AppResult.Failure -> _uiState.value = BooklistDetailUiState(
                    loading = false,
                    error = errorText(result.error),
                )
            }
        }
    }

    fun loadMore() {
        val s = _uiState.value
        if (!s.hasMore || s.loadingMore || s.loading) return
        _uiState.value = s.copy(loadingMore = true)
        val nextPage = page + 1
        viewModelScope.launch {
            when (val result = repository.fetchPage(booklistId, nextPage)) {
                is AppResult.Success -> {
                    page = nextPage
                    val cur = _uiState.value
                    val merged = (cur.books + result.value.books).distinctBy { it.id }
                    _uiState.value = cur.copy(
                        loadingMore = false,
                        books = merged,
                        hasMore = result.value.hasMore,
                    )
                }
                is AppResult.Failure -> _uiState.value = _uiState.value.copy(
                    loadingMore = false,
                    hasMore = false,
                )
            }
        }
    }

    private fun errorText(error: AppError): String {
        val detail = when (error) {
            is AppError.Network -> listOfNotNull(
                error.message?.takeIf { it.isNotBlank() },
                error.httpCode?.let { "HTTP ${error.httpCode}" },
            ).joinToString(" · ").ifEmpty { error.kind.name }
            is AppError.Auth -> error.message?.takeIf { it.isNotBlank() } ?: error.kind.name
            is AppError.Parse -> "页面格式无法解析"
            else -> error.javaClass.simpleName
        }
        return "书单加载失败：$detail"
    }

    companion object {
        const val ARG_ID = "listId"
        const val ARG_URL = "listUrl"
        const val ARG_TITLE = "listTitle"
    }
}
