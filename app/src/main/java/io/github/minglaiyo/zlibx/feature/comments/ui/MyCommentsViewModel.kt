package io.github.minglaiyo.zlibx.feature.comments.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.minglaiyo.zlibx.core.auth.SessionManager
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.core.common.userFacingText
import io.github.minglaiyo.zlibx.feature.comments.data.CommentsRepository
import io.github.minglaiyo.zlibx.feature.comments.data.UserCommentEntry
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 我的评论 UI 状态。 */
data class MyCommentsUiState(
    val entries: List<UserCommentEntry> = emptyList(),
    val loading: Boolean = true,
    val needLogin: Boolean = false,
    val error: String? = null,
    val deletingId: Long? = null,
)

/**
 * 我的评论视图模型（对照原版 MyCommentsScreen）：当前登录用户发过的
 * 全部书评（站端收藏序最旧在前，展示时反转成最新在前）。删除走
 * comments/delete，删掉本地即时移除。
 */
@HiltViewModel
class MyCommentsViewModel @Inject constructor(
    private val repository: CommentsRepository,
    sessionManager: SessionManager,
) : ViewModel() {

    private val userId: String = sessionManager.current()?.userId.orEmpty()

    private val _uiState = MutableStateFlow(
        MyCommentsUiState(needLogin = userId.isEmpty()),
    )
    val uiState: StateFlow<MyCommentsUiState> = _uiState.asStateFlow()

    init {
        if (userId.isNotEmpty()) load()
    }

    fun load() {
        if (userId.isEmpty()) return
        _uiState.value = _uiState.value.copy(loading = true, error = null)
        viewModelScope.launch {
            when (val result = repository.userComments(userId)) {
                is AppResult.Success -> _uiState.value = MyCommentsUiState(
                    entries = result.value.entries.asReversed(),
                    loading = false,
                    needLogin = false,
                )
                is AppResult.Failure -> _uiState.value = _uiState.value.copy(
                    loading = false,
                    error = result.error.userFacingText("我的评论"),
                )
            }
        }
    }

    fun delete(entry: UserCommentEntry) {
        val id = entry.comment.id
        if (_uiState.value.deletingId != null) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(deletingId = id)
            when (repository.delete(id)) {
                is AppResult.Success -> _uiState.value = _uiState.value.copy(
                    deletingId = null,
                    entries = _uiState.value.entries.filterNot { it.comment.id == id },
                )
                is AppResult.Failure -> _uiState.value = _uiState.value.copy(
                    deletingId = null,
                    error = "删除失败，请稍后再试",
                )
            }
        }
    }

    fun consumeError() {
        _uiState.value = _uiState.value.copy(error = null)
    }
}
