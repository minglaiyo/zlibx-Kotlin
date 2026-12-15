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

    /** 失败详情：类型 + 服务端原文 + HTTP 码，实机排障要靠这一行。 */
    private fun errorText(error: AppError): String {
        val detail = when (error) {
            is AppError.Network -> listOfNotNull(
                kindLabel(error.kind),
                error.message?.takeIf { it.isNotBlank() },
                error.httpCode?.let { "HTTP $it" },
            ).joinToString(" · ")
            is AppError.Auth -> listOfNotNull(
                "登录态问题",
                error.message?.takeIf { it.isNotBlank() },
            ).joinToString(" · ")
            is AppError.Parse -> "页面格式无法解析"
            else -> error.javaClass.simpleName
        }
        return "关联书单加载失败：${detail.ifEmpty { "未知错误" }}"
    }

    private fun kindLabel(kind: io.github.minglaiyo.zlibx.core.common.NetworkKind): String = when (kind) {
        io.github.minglaiyo.zlibx.core.common.NetworkKind.TIMEOUT -> "网络超时"
        io.github.minglaiyo.zlibx.core.common.NetworkKind.NO_ROUTE -> "无法连接（DNS/断网）"
        io.github.minglaiyo.zlibx.core.common.NetworkKind.IO -> "连接中断"
        io.github.minglaiyo.zlibx.core.common.NetworkKind.TLS -> "TLS 握手失败"
        io.github.minglaiyo.zlibx.core.common.NetworkKind.SERVER -> "线路服务端错误"
        io.github.minglaiyo.zlibx.core.common.NetworkKind.RATE_LIMITED -> "请求被限流"
        io.github.minglaiyo.zlibx.core.common.NetworkKind.CLIENT -> "站点拒绝"
        io.github.minglaiyo.zlibx.core.common.NetworkKind.UNEXPECTED -> "未知网络错误"
    }

    companion object {
        const val ARG_HREF = "href"
    }
}
