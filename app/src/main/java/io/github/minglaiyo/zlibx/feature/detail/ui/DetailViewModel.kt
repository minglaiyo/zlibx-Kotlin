package io.github.minglaiyo.zlibx.feature.detail.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.feature.detail.data.EapiDetailSource
import io.github.minglaiyo.zlibx.feature.detail.domain.BookDetail
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 详情页加载状态。错误带分类，UI 侧映射文案（与搜索页同一套）。 */
sealed interface DetailStatus {
    data object Loading : DetailStatus
    data class Success(val book: BookDetail) : DetailStatus
    data class Failure(val error: AppError? = null) : DetailStatus
}

/**
 * 详情 ViewModel。导航参数：`id` 必填，`hash` 必填（搜索行已有）。
 * 首次进入自动加载；失败可重试。
 */
@HiltViewModel
class DetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val detailSource: EapiDetailSource,
) : ViewModel() {

    val bookId: String = savedStateHandle.get<String>(ARG_ID).orEmpty()
    val hash: String = savedStateHandle.get<String>(ARG_HASH).orEmpty()

    private val _status = MutableStateFlow<DetailStatus>(DetailStatus.Loading)
    val status: StateFlow<DetailStatus> = _status.asStateFlow()

    init {
        load()
    }

    fun load() {
        if (bookId.isEmpty() || hash.isEmpty()) {
            _status.value = DetailStatus.Failure(null)
            return
        }
        _status.value = DetailStatus.Loading
        viewModelScope.launch {
            when (val result = detailSource.fetch(bookId, hash)) {
                is AppResult.Success -> _status.value = DetailStatus.Success(result.value)
                is AppResult.Failure -> _status.value = DetailStatus.Failure(result.error)
            }
        }
    }

    companion object {
        const val ARG_ID: String = "id"
        const val ARG_HASH: String = "hash"
    }
}
