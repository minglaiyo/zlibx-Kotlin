package io.github.minglaiyo.zlibx.feature.comments.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.minglaiyo.zlibx.core.auth.SessionManager
import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.feature.comments.data.BookComment
import io.github.minglaiyo.zlibx.feature.comments.data.CommentsRepository
import io.github.minglaiyo.zlibx.feature.comments.data.orderCommentsNewestFirst
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class CommentsUiState(
    val loading: Boolean = true,
    val needLogin: Boolean = false,
    val comments: List<BookComment> = emptyList(),
    val disabled: Boolean = false,
    val error: String? = null,
    val visibleCount: Int = 0,
    val posting: Boolean = false,
    val replyTo: BookComment? = null,
    val message: String? = null,
)

@HiltViewModel
class CommentsViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: CommentsRepository,
    private val sessionManager: SessionManager,
) : ViewModel() {
    private val bookId: String = savedStateHandle.get<String>(ARG_ID).orEmpty()
    val bookTitle: String = savedStateHandle.get<String>(ARG_TITLE).orEmpty().takeIf { it != "-" }.orEmpty()

    private val _uiState = MutableStateFlow(CommentsUiState())
    val uiState: StateFlow<CommentsUiState> = _uiState.asStateFlow()

    /** 本地排序后的评论（最新线程在前，回复紧跟父评论）——UI 展示用。 */
    private var ordered: List<BookComment> = emptyList()

    init {
        load()
    }

    fun load() {
        // 原版：评论读取需要登录会话，未登录显示登录提示而不是发匿名请求。
        if (sessionManager.current() == null) {
            ordered = emptyList()
            _uiState.value = CommentsUiState(loading = false, needLogin = true)
            return
        }
        _uiState.value = CommentsUiState(loading = true)
        viewModelScope.launch {
            when (val result = repository.loadAll(bookId)) {
                is AppResult.Success -> {
                    ordered = orderCommentsNewestFirst(result.value.comments)
                    _uiState.value = CommentsUiState(
                        loading = false,
                        comments = ordered,
                        disabled = result.value.disabled,
                        visibleCount = minOf(PAGE_SIZE, ordered.size),
                    )
                }
                is AppResult.Failure -> _uiState.value = CommentsUiState(
                    loading = false,
                    error = serverMessageOf(result.error) ?: "评论加载失败",
                )
            }
        }
    }

    fun revealMore() {
        val s = _uiState.value
        _uiState.value = s.copy(visibleCount = minOf(s.visibleCount + PAGE_SIZE, s.comments.size))
    }

    fun beginReply(comment: BookComment) {
        _uiState.value = _uiState.value.copy(replyTo = comment)
    }

    fun cancelReply() {
        _uiState.value = _uiState.value.copy(replyTo = null)
    }

    fun post(text: String) {
        val trimmed = text.trim()
        // 原版：服务端要求至少 4 个字符，1–3 字符前端直接拦掉。
        if (trimmed.length <= 3) {
            _uiState.value = _uiState.value.copy(message = "评论至少需要 4 个字符")
            return
        }
        if (_uiState.value.posting) return
        _uiState.value = _uiState.value.copy(posting = true)
        viewModelScope.launch {
            val parentId = _uiState.value.replyTo?.id
            when (val result = repository.post(bookId, trimmed, parentId)) {
                is AppResult.Success -> {
                    _uiState.value = _uiState.value.copy(posting = false, replyTo = null, message = "发表成功")
                    load()
                }
                is AppResult.Failure -> _uiState.value = _uiState.value.copy(
                    posting = false,
                    message = serverMessageOf(result.error)?.let { "发表失败：$it" } ?: "发表失败，请重试",
                )
            }
        }
    }

    fun like(comment: BookComment) {
        val target = !comment.isLiked
        // 乐观更新
        updateComment(comment.id) {
            it.copy(isLiked = target, likeCount = (it.likeCount + if (target) 1 else -1).coerceAtLeast(0))
        }
        viewModelScope.launch {
            when (val result = repository.like(comment.id, target)) {
                is AppResult.Success -> updateComment(comment.id) {
                    it.copy(isLiked = result.value.liked, likeCount = result.value.count)
                }
                is AppResult.Failure -> {
                    updateComment(comment.id) {
                        it.copy(isLiked = comment.isLiked, likeCount = comment.likeCount)
                    }
                    _uiState.value = _uiState.value.copy(
                        message = serverMessageOf(result.error)?.let { "点赞失败：$it" } ?: "点赞失败，请重试",
                    )
                }
            }
        }
    }

    fun delete(comment: BookComment) {
        viewModelScope.launch {
            when (val result = repository.delete(comment.id)) {
                is AppResult.Success -> load()
                is AppResult.Failure -> _uiState.value = _uiState.value.copy(
                    message = serverMessageOf(result.error)?.let { "删除失败：$it" } ?: "删除失败，请重试",
                )
            }
        }
    }

    fun consumeMessage() {
        _uiState.value = _uiState.value.copy(message = null)
    }

    private fun serverMessageOf(error: AppError): String? = when (error) {
        is AppError.Network -> error.message
        is AppError.Auth -> error.message
        else -> null
    }

    private fun updateComment(id: Long, transform: (BookComment) -> BookComment) {
        ordered = ordered.map { if (it.id == id) transform(it) else it }
        _uiState.value = _uiState.value.copy(comments = ordered)
    }

    companion object {
        const val ARG_ID = "id"
        const val ARG_TITLE = "title"
        const val PAGE_SIZE = 50
    }
}
