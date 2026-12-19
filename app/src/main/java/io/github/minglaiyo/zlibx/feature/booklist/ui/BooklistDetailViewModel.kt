package io.github.minglaiyo.zlibx.feature.booklist.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.minglaiyo.zlibx.core.cache.ContentCache
import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.core.common.userFacingText
import io.github.minglaiyo.zlibx.feature.booklist.data.BooklistDetailRepository
import io.github.minglaiyo.zlibx.feature.booklist.data.BooklistRepository
import io.github.minglaiyo.zlibx.feature.search.domain.SearchBook
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class BooklistDetailUiState(
    val loading: Boolean = true,
    val loadingMore: Boolean = false,
    val books: List<SearchBook> = emptyList(),
    val hasMore: Boolean = false,
    val error: String? = null,
    /** 一次性提示（移除书成功/失败明文），仅 mine 模式出现。 */
    val message: String? = null,
    /** 正在移除的书 id。 */
    val busyBookIds: Set<String> = emptySet(),
)

@HiltViewModel
class BooklistDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: BooklistDetailRepository,
    private val membershipRepository: BooklistRepository,
    private val contentCache: ContentCache,
) : ViewModel() {
    private val booklistId: String = savedStateHandle.get<String>(ARG_ID).orEmpty()
    private val url: String = savedStateHandle.get<String>(ARG_URL).orEmpty()
    val title: String = savedStateHandle.get<String>(ARG_TITLE).orEmpty()

    /** 从"我的书单"进入时为 true：允许把书移出书单。 */
    val mine: Boolean = savedStateHandle.get<String>(ARG_MINE) == "true"

    private val _uiState = MutableStateFlow(BooklistDetailUiState())
    val uiState: StateFlow<BooklistDetailUiState> = _uiState.asStateFlow()

    private var page = 1

    init {
        load()
    }

    fun load() {
        page = 1
        _uiState.value = BooklistDetailUiState(loading = true)
        viewModelScope.launch {
            // 第一页缓存先显（7 天 TTL、上限 50 条，照原版 Hive 语义），
            // 后台刷新覆盖；刷新失败且已显缓存就不报错。续页不缓存。
            val cached = booklistId.takeIf { it.isNotEmpty() }
                ?.let { contentCache.booklistFirstPage(it) }
            if (cached != null) {
                _uiState.value = BooklistDetailUiState(
                    loading = false,
                    books = cached.value.books,
                    hasMore = cached.value.hasMore,
                )
            }
            when (val result = repository.fetchFirstPage(url)) {
                is AppResult.Success -> {
                    if (booklistId.isNotEmpty()) {
                        contentCache.putBooklistFirstPage(
                            booklistId,
                            result.value.books,
                            result.value.hasMore,
                        )
                    }
                    _uiState.value = BooklistDetailUiState(
                        loading = false,
                        books = result.value.books,
                        hasMore = result.value.hasMore,
                    )
                }
                is AppResult.Failure -> {
                    if (cached == null) {
                        _uiState.value = BooklistDetailUiState(
                            loading = false,
                            error = errorText(result.error),
                        )
                    }
                }
            }
        }
    }

    fun loadMore() {
        val s = _uiState.value
        if (!s.hasMore || s.loadingMore || s.loading) return
        _uiState.value = s.copy(loadingMore = true)
        val nextPage = page + 1
        viewModelScope.launch {
            when (val result = repository.fetchPage(booklistId, nextPage)) {
                is AppResult.Success -> {
                    page = nextPage
                    val cur = _uiState.value
                    val merged = (cur.books + result.value.books).distinctBy { it.id }
                    _uiState.value = cur.copy(
                        loadingMore = false,
                        books = merged,
                        hasMore = result.value.hasMore,
                    )
                }
                is AppResult.Failure -> _uiState.value = _uiState.value.copy(
                    loadingMore = false,
                    hasMore = false,
                )
            }
        }
    }

    /**
     * 把一本书移出本（自己的）书单。entryId 不能用 book id：先查
     * `/papi/booklist/current-user/{bookId}` 拿到 (book, list) 的成员行 id，
     * 再调 remove-book —— 直接发 book id 服务端会回通用 500（原版
     * getReadlistBookId 注释里的实测结论）。
     */
    fun removeBook(book: SearchBook) {
        if (!mine) return
        val bookId = book.id
        if (bookId.isBlank() || bookId in _uiState.value.busyBookIds) return
        _uiState.value = _uiState.value.copy(busyBookIds = _uiState.value.busyBookIds + bookId)
        viewModelScope.launch {
            val entryId = when (val r = membershipRepository.listsForBook(bookId)) {
                is AppResult.Success ->
                    r.value.firstOrNull { it.booklistId.toString() == booklistId }?.readlistBookId
                is AppResult.Failure -> {
                    _uiState.value = _uiState.value.copy(
                        busyBookIds = _uiState.value.busyBookIds - bookId,
                        message = r.error.userFacingText("移除失败"),
                    )
                    return@launch
                }
            }
            if (entryId == null) {
                _uiState.value = _uiState.value.copy(
                    busyBookIds = _uiState.value.busyBookIds - bookId,
                    message = "移除失败：本书已不在这个书单里",
                )
                return@launch
            }
            val listIdLong = booklistId.toLongOrNull()
            if (listIdLong == null) {
                _uiState.value = _uiState.value.copy(
                    busyBookIds = _uiState.value.busyBookIds - bookId,
                    message = "移除失败：书单 id 无效",
                )
                return@launch
            }
            when (val r2 = membershipRepository.remove(listIdLong, entryId)) {
                is AppResult.Success -> {
                    // 内容变了：第一页缓存失效，下次进页重新拉。
                    contentCache.invalidateBooklist(booklistId)
                    _uiState.value = _uiState.value.copy(
                        busyBookIds = _uiState.value.busyBookIds - bookId,
                        books = _uiState.value.books.filterNot { it.id == bookId },
                        message = "已从书单移除",
                    )
                }
                is AppResult.Failure -> _uiState.value = _uiState.value.copy(
                    busyBookIds = _uiState.value.busyBookIds - bookId,
                    message = r2.error.userFacingText("移除失败"),
                )
            }
        }
    }

    fun consumeMessage() {
        _uiState.value = _uiState.value.copy(message = null)
    }

    private fun errorText(error: AppError): String {
        val detail = when (error) {
            is AppError.Network -> listOfNotNull(
                error.message?.takeIf { it.isNotBlank() },
                error.httpCode?.let { "HTTP ${error.httpCode}" },
            ).joinToString(" · ").ifEmpty { error.kind.name }
            is AppError.Auth -> error.message?.takeIf { it.isNotBlank() } ?: error.kind.name
            is AppError.Parse -> "页面格式无法解析"
            else -> error.javaClass.simpleName
        }
        return "书单加载失败：$detail"
    }

    companion object {
        const val ARG_ID = "listId"
        const val ARG_URL = "listUrl"
        const val ARG_TITLE = "listTitle"
        const val ARG_MINE = "mine"
    }
}
