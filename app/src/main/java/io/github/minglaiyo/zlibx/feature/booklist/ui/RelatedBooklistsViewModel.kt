package io.github.minglaiyo.zlibx.feature.booklist.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.feature.booklist.data.RelatedBooklist
import io.github.minglaiyo.zlibx.feature.booklist.data.RelatedBooklistsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class RelatedBooklistsUiState(
    val loading: Boolean = true,
    val lists: List<RelatedBooklist> = emptyList(),
    val error: String? = null,
)

@HiltViewModel
class RelatedBooklistsViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: RelatedBooklistsRepository,
) : ViewModel() {
    private val href: String = savedStateHandle.get<String>(ARG_HREF).orEmpty()

    private val _uiState = MutableStateFlow(RelatedBooklistsUiState())
    val uiState: StateFlow<RelatedBooklistsUiState> = _uiState.asStateFlow()

    init {
        load()
    }

    fun load() {
        _uiState.value = RelatedBooklistsUiState(loading = true)
        viewModelScope.launch {
            when (val result = repository.fetch(href)) {
                is AppResult.Success -> _uiState.value = RelatedBooklistsUiState(
                    loading = false,
                    lists = result.value,
                )
                is AppResult.Failure -> _uiState.value = RelatedBooklistsUiState(
                    loading = false,
                    error = errorText(result.error),
                )
            }
        }
    }

    private fun errorText(error: AppError): String = when (error) {
        is AppError.Network -> error.message?.takeIf { it.isNotBlank() }
            ?.let { "关联书单加载失败：$it" } ?: "关联书单加载失败"
        is AppError.Auth -> error.message?.let { "关联书单加载失败：$it" } ?: "关联书单加载失败"
        is AppError.Parse -> "关联书单加载失败：页面格式无法解析"
        else -> "关联书单加载失败"
    }

    companion object {
        const val ARG_HREF = "href"
    }
}
