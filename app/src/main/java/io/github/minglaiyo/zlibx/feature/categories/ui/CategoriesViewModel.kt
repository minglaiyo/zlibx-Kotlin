package io.github.minglaiyo.zlibx.feature.categories.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.core.common.userFacingText
import io.github.minglaiyo.zlibx.feature.categories.data.CategoriesRepository
import io.github.minglaiyo.zlibx.feature.categories.data.CategoryGroup
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 分类目录 UI 状态。 */
data class CategoriesUiState(
    val groups: List<CategoryGroup> = emptyList(),
    val loading: Boolean = true,
    val error: String? = null,
)

/** 分类目录视图模型：进入页面拉一次目录树，失败可重试。 */
@HiltViewModel
class CategoriesViewModel @Inject constructor(
    private val repository: CategoriesRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(CategoriesUiState())
    val uiState: StateFlow<CategoriesUiState> = _uiState.asStateFlow()

    init {
        load()
    }

    fun load() {
        _uiState.value = _uiState.value.copy(loading = true, error = null)
        viewModelScope.launch {
            when (val result = repository.fetchDirectory()) {
                is AppResult.Success -> _uiState.value = CategoriesUiState(
                    groups = result.value,
                    loading = false,
                )
                is AppResult.Failure -> _uiState.value = _uiState.value.copy(
                    loading = false,
                    error = result.error.userFacingText("分类目录"),
                )
            }
        }
    }
}
