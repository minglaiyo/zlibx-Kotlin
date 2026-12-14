package io.github.minglaiyo.zlibx.feature.similar.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.feature.detail.data.SimilarBooksSource
import io.github.minglaiyo.zlibx.feature.search.domain.SearchBook
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 相似书籍页状态。一次性加载无分页（与原版一致）。 */
sealed interface SimilarStatus {
    data object Loading : SimilarStatus
    data object Empty : SimilarStatus
    data class Loaded(val books: List<SearchBook>) : SimilarStatus
    data class Failure(val error: AppError? = null) : SimilarStatus
}

/**
 * 相似书籍 ViewModel。导航参数：id/hash 必填，title 用于 404 兜底
 * 按标题搜（原版 similar 逻辑）。
 */
@HiltViewModel
class SimilarViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val similarBooksSource: SimilarBooksSource,
) : ViewModel() {

    private val bookId: String = savedStateHandle.get<String>(ARG_ID).orEmpty()
    private val hash: String = savedStateHandle.get<String>(ARG_HASH).orEmpty()

    /** 原书名（顶栏展示 + 404 兜底搜索词）。 */
    val title: String = savedStateHandle.get<String>(ARG_TITLE).orEmpty()

    private val _status = MutableStateFlow<SimilarStatus>(SimilarStatus.Loading)
    val status: StateFlow<SimilarStatus> = _status.asStateFlow()

    init {
        load()
    }

    fun load() {
        if (bookId.isEmpty() || hash.isEmpty()) {
            _status.value = SimilarStatus.Failure(null)
            return
        }
        _status.value = SimilarStatus.Loading
        viewModelScope.launch {
            when (val result = similarBooksSource.fetch(bookId, hash, title)) {
                is AppResult.Success ->
                    _status.value = if (result.value.isEmpty()) {
                        SimilarStatus.Empty
                    } else {
                        SimilarStatus.Loaded(result.value)
                    }
                is AppResult.Failure -> _status.value = SimilarStatus.Failure(result.error)
            }
        }
    }

    companion object {
        const val ARG_ID: String = "id"
        const val ARG_HASH: String = "hash"
        const val ARG_TITLE: String = "title"
    }
}
