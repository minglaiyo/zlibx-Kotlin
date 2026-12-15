package io.github.minglaiyo.zlibx.feature.author.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.core.common.userFacingText
import io.github.minglaiyo.zlibx.feature.author.data.AuthorRepository
import io.github.minglaiyo.zlibx.feature.search.domain.SearchBook
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AuthorUiState(
    val loading: Boolean = true,
    val loadingMore: Boolean = false,
    val books: List<SearchBook> = emptyList(),
    val hasMore: Boolean = false,
    val error: String? = null,
)

@HiltViewModel
class AuthorViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: AuthorRepository,
) : ViewModel() {
    val author: String = savedStateHandle.get<String>(ARG_AUTHOR).orEmpty()

    private val _uiState = MutableStateFlow(AuthorUiState())
    val uiState: StateFlow<AuthorUiState> = _uiState.asStateFlow()

    private var page = 1

    init { load() }

    fun load() {
        page = 1
        _uiState.value = AuthorUiState(loading = true)
        viewModelScope.launch { fetchPage(1, append = false) }
    }

    fun loadMore() {
        val s = _uiState.value
        if (!s.hasMore || s.loadingMore || s.loading) return
        _uiState.value = s.copy(loadingMore = true)
        viewModelScope.launch { fetchPage(page + 1, append = true) }
    }

    private suspend fun fetchPage(p: Int, append: Boolean) {
        when (val result = repository.fetch(author, p)) {
            is AppResult.Success -> {
                page = p
                val s = _uiState.value
                val merged = if (append) (s.books + result.value.books).distinctBy { it.id } else result.value.books
                _uiState.value = AuthorUiState(
                    books = merged,
                    hasMore = result.value.hasMore,
                    error = null,
                )
            }
            is AppResult.Failure -> {
                val s = _uiState.value
                _uiState.value = if (append) {
                    s.copy(loadingMore = false, hasMore = false)
                } else {
                    AuthorUiState(
                        error = result.error.userFacingText("作者页加载失败"),
                    )
                }
            }
        }
    }

    companion object {
        const val ARG_AUTHOR = "author"
    }
}
