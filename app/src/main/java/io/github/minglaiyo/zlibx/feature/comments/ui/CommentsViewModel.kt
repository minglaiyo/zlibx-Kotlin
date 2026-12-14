package io.github.minglaiyo.zlibx.feature.comments.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.feature.comments.data.BookComment
import io.github.minglaiyo.zlibx.feature.comments.data.CommentsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class CommentsUiState(
    val loading: Boolean = true,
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
) : ViewModel() {
    private val bookId: String = savedStateHandle.get<String>(ARG_ID).orEmpty()
    val bookTitle: String = savedStateHandle.get<String>(ARG_TITLE).orEmpty()

    private val _uiState = MutableStateFlow(CommentsUiState())
    val uiState: StateFlow<CommentsUiState> = _uiState.asStateFlow()

    /** 本地排序后的评论（最新在前，回复插在父评论下方）——UI 展示用。 */
    private var ordered: List<BookComment> = emptyList()

    init {
        load()
    }

    fun load() {
        _uiState.value = CommentsUiState(loading = true)
        viewModelScope.launch {
            when (val result = repository.loadAll(bookId)) {
                is AppResult.Success -> {
                    ordered = threadComments(result.value.comments)
                    _uiState.value = CommentsUiState(
                        comments = ordered,
                        disabled = result.value.disabled,
                        visibleCount = minOf(PAGE_SIZE, ordered.size),
                    )
                }
                is AppResult.Failure -> _uiState.value = CommentsUiState(error = "评论加载失败")
            }
        }
    }

    /** 把扁平评论按 parentId 组装成「顶层最新在前，回复紧跟父评论」。 */
    private fun threadComments(all: List<BookComment>): List<BookComment> {
        val children = all.filter { it.parentId != null }
            .groupBy { it.parentId }
        val tops = all.filter { it.parentId == null || it.parentId !in all.map { c -> c.id }.toSet() }
        val out = mutableListOf<BookComment>()
        for (top in tops) {
            out.add(top)
            children[top.id]?.let { out.addAll(it) }
        }
        return out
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
        if (trimmed.length < 3) {
            _uiState.value = _uiState.value.copy(message = "评论至少需要 3 个字符")
            return
        }
        if (_uiState.value.posting) return
        _uiState.value = _uiState.value.copy(posting = true)
        viewModelScope.launch {
            val parentId = _uiState.value.replyTo?.id
            when (val result = repository.post(bookId, trimmed, parentId)) {
                is AppResult.Success -> {
                    load()
                    _uiState.value = _uiState.value.copy(
                        posting = false,
                        replyTo = null,
                        message = "发表成功",
                    )
                }
                is AppResult.Failure -> _uiState.value = _uiState.value.copy(
                    posting = false,
                    message = "发表失败，请重试",
                )
            }
        }
    }

    fun like(comment: BookComment) {
        val target = !comment.isLiked
        // 乐观更新
        updateComment(comment.id) { it.copy(isLiked = target, likeCount = it.likeCount + if (target) 1 else -1) }
        viewModelScope.launch {
            val result = repository.like(comment.id, target)
            if (result is AppResult.Failure) {
                updateComment(comment.id) { it.copy(isLiked = comment.isLiked, likeCount = comment.likeCount) }
                _uiState.value = _uiState.value.copy(message = "点赞失败，请重试")
            }
        }
    }

    fun delete(comment: BookComment) {
        viewModelScope.launch {
            when (repository.delete(comment.id)) {
                is AppResult.Success -> load()
                is AppResult.Failure -> _uiState.value = _uiState.value.copy(message = "删除失败，请重试")
            }
        }
    }

    fun consumeMessage() {
        _uiState.value = _uiState.value.copy(message = null)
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
