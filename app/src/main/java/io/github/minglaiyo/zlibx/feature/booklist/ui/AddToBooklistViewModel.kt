package io.github.minglaiyo.zlibx.feature.booklist.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.minglaiyo.zlibx.core.auth.SessionManager
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.core.common.userFacingText
import io.github.minglaiyo.zlibx.feature.booklist.data.BooklistMembership
import io.github.minglaiyo.zlibx.feature.booklist.data.BooklistRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AddToBooklistUiState(
    val loading: Boolean = true,
    val needLogin: Boolean = false,
    val lists: List<BooklistMembership> = emptyList(),
    val busyIds: Set<Long> = emptySet(),
    val message: String? = null,
    val done: Boolean = false,
)

@HiltViewModel
class AddToBooklistViewModel @Inject constructor(
    private val repository: BooklistRepository,
    private val sessionManager: SessionManager,
) : ViewModel() {

    private val _uiState = MutableStateFlow(AddToBooklistUiState())
    val uiState: StateFlow<AddToBooklistUiState> = _uiState.asStateFlow()

    private var bookId: String = ""

    fun init(id: String) {
        if (bookId == id && _uiState.value.lists.isNotEmpty()) return
        bookId = id
        load()
    }

    fun load() {
        if (sessionManager.current() == null) {
            _uiState.value = AddToBooklistUiState(needLogin = true)
            return
        }
        _uiState.value = AddToBooklistUiState(loading = true)
        viewModelScope.launch {
            when (val result = repository.listsForBook(bookId)) {
                is AppResult.Success -> _uiState.value = AddToBooklistUiState(lists = result.value)
                is AppResult.Failure -> _uiState.value = AddToBooklistUiState(
                    needLogin = result.error is io.github.minglaiyo.zlibx.core.common.AppError.Auth,
                    message = result.error.userFacingText("书单加载失败"),
                )
            }
        }
    }

    /** 点击某书单行：已加入→移除，未加入→加入（即时生效，不关窗）。 */
    fun toggle(item: BooklistMembership) {
        if (item.booklistId in _uiState.value.busyIds) return
        val wasMember = item.isMember
        val busy = _uiState.value.busyIds + item.booklistId
        // 乐观更新
        update(item.booklistId) {
            it.copy(readlistBookId = if (wasMember) null else PLACEHOLDER_ENTRY_ID)
        }
        _uiState.value = _uiState.value.copy(busyIds = busy)
        viewModelScope.launch {
            val result = if (wasMember) {
                repository.remove(item.booklistId, item.readlistBookId!!)
            } else {
                repository.add(item.booklistId, bookId)
            }
            val ok = result is AppResult.Success
            if (!ok) {
                // 回滚
                update(item.booklistId) {
                    it.copy(readlistBookId = if (wasMember) item.readlistBookId else null)
                }
            }
            _uiState.value = _uiState.value.copy(
                busyIds = _uiState.value.busyIds - item.booklistId,
                message = if (ok) {
                    if (wasMember) "已从书单移除" else "已加入书单"
                } else {
                    (result as? AppResult.Failure)?.error?.userFacingText("操作失败") ?: "操作失败"
                },
            )
        }
    }

    fun consumeMessage() {
        _uiState.value = _uiState.value.copy(message = null)
    }

    private fun update(id: Long, transform: (BooklistMembership) -> BooklistMembership) {
        _uiState.value = _uiState.value.copy(
            lists = _uiState.value.lists.map { if (it.booklistId == id) transform(it) else it },
        )
    }

    companion object {
        const val PLACEHOLDER_ENTRY_ID: Long = -1
    }
}
