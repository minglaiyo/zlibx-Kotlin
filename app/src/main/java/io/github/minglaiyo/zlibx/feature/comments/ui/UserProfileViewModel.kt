package io.github.minglaiyo.zlibx.feature.comments.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.core.common.userFacingText
import io.github.minglaiyo.zlibx.feature.booklist.data.BooklistCard
import io.github.minglaiyo.zlibx.feature.comments.data.CommentsRepository
import io.github.minglaiyo.zlibx.feature.comments.data.UserCommentEntry
import io.github.minglaiyo.zlibx.feature.comments.data.UserProfileRepository
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 用户资料页 UI 状态：头部信息来自点进来的评论，内容是 ta 的书单与评论。 */
data class UserProfileUiState(
    val userId: String = "",
    val userName: String = "",
    val avatarUrl: String = "",
    val booklists: List<BooklistCard> = emptyList(),
    val booklistsPagesTotal: Int = 1,
    val booklistsPage: Int = 1,
    val booklistsLoadingMore: Boolean = false,
    val comments: List<UserCommentEntry> = emptyList(),
    val loading: Boolean = true,
    val error: String? = null,
    val message: String? = null,
)

/**
 * 用户资料页视图模型（对照原版 UserProfileScreen）：点评论头像进入，
 * 头部（头像 + 名字）来自点进来的那条评论；内容为 ta 的书单（资料
 * 文档服务端渲染，每页最多 10 张，更多按需取下一页）与 ta 发过的
 * 评论（同一用户评论端点）。资料页不显示 ta 的收藏书（站端其他用户
 * 没有图书馆 tab）。
 */
@HiltViewModel
class UserProfileViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val commentsRepository: CommentsRepository,
    private val profileRepository: UserProfileRepository,
) : ViewModel() {

    val userId: String = savedStateHandle.get<String>(ARG_USER_ID).orEmpty()
    private val userHash: String = savedStateHandle.get<String>(ARG_USER_HASH).orEmpty()
    private val _uiState = MutableStateFlow(
        UserProfileUiState(
            userId = userId,
            userName = savedStateHandle.get<String>(ARG_USER_NAME).orEmpty(),
            avatarUrl = savedStateHandle.get<String>(ARG_USER_AVATAR).orEmpty(),
        ),
    )
    val uiState: StateFlow<UserProfileUiState> = _uiState.asStateFlow()

    init {
        load()
    }

    fun load() {
        if (userId.isEmpty()) {
            _uiState.value = _uiState.value.copy(loading = false, error = "缺少用户信息")
            return
        }
        _uiState.value = _uiState.value.copy(loading = true, error = null)
        viewModelScope.launch {
            // 评论列表：任意一条失败只降级评论分区，不顶掉整页。
            var entries: List<UserCommentEntry> = emptyList()
            var commentsError: String? = null
            when (val result = commentsRepository.userComments(userId)) {
                is AppResult.Success -> entries = result.value.entries.asReversed()
                is AppResult.Failure -> commentsError = result.error.userFacingText("评论")
            }
            val booklistsResult = profileRepository.fetchBooklistsPage(userId, userHash, 1)
            when {
                booklistsResult is AppResult.Success || entries.isNotEmpty() -> {
                    val page = (booklistsResult as? AppResult.Success)?.value
                    _uiState.value = _uiState.value.copy(
                        loading = false,
                        comments = entries,
                        booklists = page?.lists ?: _uiState.value.booklists,
                        booklistsPagesTotal = page?.pagesTotal ?: 1,
                        booklistsPage = if (page != null) 1 else _uiState.value.booklistsPage,
                        error = if (booklistsResult is AppResult.Failure && entries.isEmpty()) {
                            (booklistsResult as AppResult.Failure).error.userFacingText("资料")
                        } else {
                            commentsError
                        },
                    )
                }
                booklistsResult is AppResult.Failure -> _uiState.value = _uiState.value.copy(
                    loading = false,
                    error = (booklistsResult as AppResult.Failure).error.userFacingText("资料"),
                )
            }
        }
    }

    /** 书单加载更多：取下一份文档（每页最多 10 张卡），失败保旧可重试。 */
    fun loadMoreBooklists() {
        val state = _uiState.value
        if (state.loading || state.booklistsLoadingMore) return
        if (state.booklistsPage >= state.booklistsPagesTotal) return
        viewModelScope.launch {
            _uiState.value = state.copy(booklistsLoadingMore = true, message = null)
            when (
                val result = profileRepository.fetchBooklistsPage(
                    userId, userHash, state.booklistsPage + 1,
                )
            ) {
                is AppResult.Success -> {
                    val seen = state.booklists.mapTo(HashSet()) { it.id }
                    val added = result.value.lists.filter { seen.add(it.id) }
                    _uiState.value = _uiState.value.copy(
                        booklists = _uiState.value.booklists + added,
                        booklistsPage = state.booklistsPage + 1,
                        booklistsPagesTotal = result.value.pagesTotal,
                        booklistsLoadingMore = false,
                    )
                }
                is AppResult.Failure -> _uiState.value = _uiState.value.copy(
                    booklistsLoadingMore = false,
                    message = result.error.userFacingText("书单加载失败"),
                )
            }
        }
    }

    fun consumeMessage() {
        _uiState.value = _uiState.value.copy(message = null)
    }

    companion object {
        const val ARG_USER_ID: String = "userId"
        const val ARG_USER_HASH: String = "hash"
        const val ARG_USER_NAME: String = "name"
        const val ARG_USER_AVATAR: String = "avatar"
    }
}
