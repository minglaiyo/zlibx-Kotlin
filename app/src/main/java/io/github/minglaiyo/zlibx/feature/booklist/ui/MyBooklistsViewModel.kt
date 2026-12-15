package io.github.minglaiyo.zlibx.feature.booklist.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.minglaiyo.zlibx.core.auth.SessionManager
import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.core.common.userFacingText
import io.github.minglaiyo.zlibx.feature.booklist.data.BooklistCard
import io.github.minglaiyo.zlibx.feature.booklist.data.BooklistsPageRepository
import io.github.minglaiyo.zlibx.feature.booklist.data.BooklistsSection
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class MyBooklistsUiState(
    val loading: Boolean = true,
    val needLogin: Boolean = false,
    val section: BooklistsSection = BooklistsSection.MINE,
    val query: String = "",
    /** 搜索框当前输入（提交才生效，避免每敲一个字就打一次请求）。 */
    val queryDraft: String = "",
    val lists: List<BooklistCard> = emptyList(),
    val page: Int = 1,
    val totalPages: Int = 0,
    val hasMore: Boolean = false,
    val loadingMore: Boolean = false,
    val error: String? = null,
    /** 一次性提示（创建/删除/收藏成功与失败明文）。 */
    val message: String? = null,
    /** 进行中的一次性操作（收藏切换/公私切换/删除）的书单 id。 */
    val busyIds: Set<String> = emptySet(),
    val creating: Boolean = false,
)

@HiltViewModel
class MyBooklistsViewModel @Inject constructor(
    private val repository: BooklistsPageRepository,
    private val sessionManager: SessionManager,
) : ViewModel() {

    private val _uiState = MutableStateFlow(MyBooklistsUiState())
    val uiState: StateFlow<MyBooklistsUiState> = _uiState.asStateFlow()

    init {
        load()
    }

    fun load() {
        val s = _uiState.value
        if (sessionManager.current() == null) {
            _uiState.value = MyBooklistsUiState(
                loading = false,
                needLogin = true,
                section = s.section,
                query = s.query,
                queryDraft = s.queryDraft,
            )
            return
        }
        _uiState.value = s.copy(loading = true, error = null, needLogin = false)
        viewModelScope.launch {
            fetchFirstPage()
        }
    }

    private suspend fun fetchFirstPage() {
        val s = _uiState.value
        val result = repository.fetchPage(
            section = s.section,
            query = s.query,
            page = 1,
            order = if (s.section == BooklistsSection.PUBLIC) ORDER_PUBLIC_DEFAULT else null,
        )
        when (result) {
            is AppResult.Success -> _uiState.value = _uiState.value.copy(
                loading = false,
                lists = result.value.lists,
                page = 1,
                totalPages = result.value.totalPages,
                hasMore = result.value.totalPages > 1 || result.value.lists.size >= PAGE_TRIGGER,
                error = null,
            )
            is AppResult.Failure -> {
                val error = result.error
                _uiState.value = _uiState.value.copy(
                    loading = false,
                    needLogin = error is AppError.Auth,
                    error = error.userFacingText("书单加载失败"),
                )
            }
        }
    }

    fun setSection(section: BooklistsSection) {
        if (_uiState.value.section == section && !_uiState.value.needLogin && _uiState.value.error == null) return
        _uiState.value = _uiState.value.copy(
            section = section,
            query = "",
            queryDraft = "",
            lists = emptyList(),
            page = 1,
            totalPages = 0,
            hasMore = false,
            error = null,
        )
        load()
    }

    fun updateQueryDraft(value: String) {
        _uiState.value = _uiState.value.copy(queryDraft = value)
    }

    /** 提交搜索（搜索框确认键/放大镜）。 */
    fun submitQuery() {
        if (_uiState.value.query == _uiState.value.queryDraft.trim()) return
        _uiState.value = _uiState.value.copy(
            query = _uiState.value.queryDraft.trim(),
            lists = emptyList(),
            page = 1,
            hasMore = false,
        )
        load()
    }

    fun loadMore() {
        val s = _uiState.value
        if (!s.hasMore || s.loadingMore || s.loading || s.needLogin) return
        _uiState.value = s.copy(loadingMore = true)
        val nextPage = s.page + 1
        viewModelScope.launch {
            val result = repository.fetchPage(
                section = s.section,
                query = s.query,
                page = nextPage,
                order = if (s.section == BooklistsSection.PUBLIC) ORDER_PUBLIC_DEFAULT else null,
            )
            when (result) {
                is AppResult.Success -> {
                    val page = result.value
                    _uiState.value = _uiState.value.copy(
                        loadingMore = false,
                        lists = (_uiState.value.lists + page.lists).distinctBy { it.id },
                        page = nextPage,
                        totalPages = page.totalPages,
                        hasMore = if (page.totalPages > 0) nextPage < page.totalPages else page.lists.isNotEmpty(),
                    )
                }
                is AppResult.Failure -> _uiState.value = _uiState.value.copy(
                    loadingMore = false,
                    message = result.error.userFacingText("加载更多失败"),
                )
            }
        }
    }

    fun createBooklist(title: String, description: String, isPrivate: Boolean) {
        if (_uiState.value.creating) return
        _uiState.value = _uiState.value.copy(creating = true)
        viewModelScope.launch {
            when (val result = repository.create(title, description, isPrivate)) {
                is AppResult.Success -> {
                    _uiState.value = _uiState.value.copy(
                        creating = false,
                        message = "书单已创建",
                    )
                    load()
                }
                is AppResult.Failure -> _uiState.value = _uiState.value.copy(
                    creating = false,
                    message = result.error.userFacingText("创建书单失败"),
                )
            }
        }
    }

    fun editBooklist(id: String, title: String, description: String, isPrivate: Boolean) {
        if (id in _uiState.value.busyIds) return
        markBusy(id)
        viewModelScope.launch {
            when (val result = repository.edit(id, title, description, isPrivate)) {
                is AppResult.Success -> {
                    updateCard(id) { card ->
                        card.copy(
                            name = title.trim(),
                            description = description.trim(),
                            isPrivate = isPrivate,
                        )
                    }
                    _uiState.value = _uiState.value.copy(
                        busyIds = _uiState.value.busyIds - id,
                        message = "书单已保存",
                    )
                }
                is AppResult.Failure -> _uiState.value = _uiState.value.copy(
                    busyIds = _uiState.value.busyIds - id,
                    message = result.error.userFacingText("保存书单失败"),
                )
            }
        }
    }

    fun deleteBooklist(id: String) {
        if (id in _uiState.value.busyIds) return
        markBusy(id)
        viewModelScope.launch {
            when (val result = repository.delete(id)) {
                is AppResult.Success -> {
                    _uiState.value = _uiState.value.copy(
                        busyIds = _uiState.value.busyIds - id,
                        lists = _uiState.value.lists.filterNot { it.id == id },
                        message = "书单已删除",
                    )
                }
                is AppResult.Failure -> _uiState.value = _uiState.value.copy(
                    busyIds = _uiState.value.busyIds - id,
                    message = result.error.userFacingText("删除书单失败"),
                )
            }
        }
    }

    /** 公私切换：服务端翻转当前状态，成功后本地翻转。 */
    fun togglePublic(card: BooklistCard) {
        if (card.id in _uiState.value.busyIds) return
        markBusy(card.id)
        viewModelScope.launch {
            when (val result = repository.togglePublic(card.id)) {
                is AppResult.Success -> {
                    updateCard(card.id) { it.copy(isPrivate = !it.isPrivate) }
                    _uiState.value = _uiState.value.copy(
                        busyIds = _uiState.value.busyIds - card.id,
                        message = if (!card.isPrivate) "已设为私密" else "已设为公开",
                    )
                }
                is AppResult.Failure -> _uiState.value = _uiState.value.copy(
                    busyIds = _uiState.value.busyIds - card.id,
                    message = result.error.userFacingText("更改可见性失败"),
                )
            }
        }
    }

    /** 收藏/取消收藏（发现页与收藏页都可以点心形）。 */
    fun toggleFavorite(card: BooklistCard) {
        if (card.id in _uiState.value.busyIds) return
        val wasFavorite = card.isFavorite
        markBusy(card.id)
        // 乐观翻转
        updateCard(card.id) { it.copy(isFavorite = !wasFavorite) }
        viewModelScope.launch {
            val result = if (wasFavorite) repository.unfavorite(card.id) else repository.favorite(card.id)
            when (result) {
                is AppResult.Success -> _uiState.value = _uiState.value.copy(
                    busyIds = _uiState.value.busyIds - card.id,
                    message = if (wasFavorite) "已取消收藏" else "已收藏书单",
                )
                is AppResult.Failure -> {
                    // 回滚
                    updateCard(card.id) { it.copy(isFavorite = wasFavorite) }
                    _uiState.value = _uiState.value.copy(
                        busyIds = _uiState.value.busyIds - card.id,
                        message = result.error.userFacingText("收藏操作失败"),
                    )
                }
            }
        }
    }

    fun consumeMessage() {
        _uiState.value = _uiState.value.copy(message = null)
    }

    private fun markBusy(id: String) {
        _uiState.value = _uiState.value.copy(busyIds = _uiState.value.busyIds + id)
    }

    private fun updateCard(id: String, transform: (BooklistCard) -> BooklistCard) {
        _uiState.value = _uiState.value.copy(
            lists = _uiState.value.lists.map { if (it.id == id) transform(it) else it },
        )
    }

    companion object {
        /** 发现页默认排序（原版 searchPublicBooklists 的 order=popular）。 */
        const val ORDER_PUBLIC_DEFAULT: String = "popular"

        /** totalPages 缺席时的满页启发（与原版分页仲裁一致）。 */
        const val PAGE_TRIGGER: Int = 20
    }
}
