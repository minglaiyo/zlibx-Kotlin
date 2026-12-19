package io.github.minglaiyo.zlibx.feature.bookactions

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.minglaiyo.zlibx.R
import io.github.minglaiyo.zlibx.core.auth.SessionManager
import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.feature.favorites.data.FavoritesLocalStore
import io.github.minglaiyo.zlibx.feature.favorites.data.FavoritesRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 一次长按操作后的提示（字符串资源 + 服务端附言）。 */
data class BookActionMessage(
    @StringRes val res: Int,
    val serverMessage: String? = null,
)

/**
 * 长按书籍弹出的「收藏 / 加入书单」操作（对照详情页收藏语义）：
 * - 收藏状态读本地镜像（按账号隔离），切换乐观更新后打服务端，失败回滚；
 * - 未登录只提示，不写镜像、不发请求；
 * - 加入书单交给已有的 [io.github.minglaiyo.zlibx.feature.booklist.AddToBooklistDialog]，
 *   这里不重复书单逻辑。
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class BookActionsViewModel @Inject constructor(
    private val favoritesRepository: FavoritesRepository,
    private val favoritesLocalStore: FavoritesLocalStore,
    private val sessionManager: SessionManager,
) : ViewModel() {

    /** 当前账号的收藏 id 集（与 [io.github.minglaiyo.zlibx.feature.favorites.ui.FavoritesViewModel] 同源）。 */
    val savedIds: StateFlow<Set<String>> = sessionManager.sessionFlow
        .flatMapLatest { session ->
            if (session == null) flowOf(emptySet()) else favoritesLocalStore.idsFor(session.userId)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptySet(),
        )

    private val _message = MutableStateFlow<BookActionMessage?>(null)
    val message: StateFlow<BookActionMessage?> = _message.asStateFlow()

    /** 同一本书收藏/取消在途时忽略重复触发（长按连点不叠请求）。 */
    private val inFlight = mutableSetOf<String>()

    fun toggleFavorite(bookId: String) {
        val session = sessionManager.current()
        if (session == null) {
            _message.value = BookActionMessage(R.string.detail_favorite_need_login)
            return
        }
        if (!inFlight.add(bookId)) return
        val userId = session.userId
        viewModelScope.launch {
            try {
                // 以本地镜像的即时快照判定方向（不依赖 UI 是否正在收集 savedIds）。
                val save = bookId !in favoritesLocalStore.idsFor(userId).first()
                if (save) {
                    favoritesLocalStore.add(userId, bookId)
                    when (val result = favoritesRepository.save(bookId)) {
                        is AppResult.Failure -> {
                            favoritesLocalStore.remove(userId, bookId)
                            _message.value = failureMessage(result.error)
                        }
                        is AppResult.Success ->
                            _message.value = BookActionMessage(R.string.detail_favorite_added)
                    }
                } else {
                    favoritesLocalStore.remove(userId, bookId)
                    when (val result = favoritesRepository.unsave(bookId)) {
                        is AppResult.Failure -> {
                            favoritesLocalStore.add(userId, bookId)
                            _message.value = failureMessage(result.error)
                        }
                        is AppResult.Success ->
                            _message.value = BookActionMessage(R.string.detail_favorite_removed)
                    }
                }
            } finally {
                inFlight.remove(bookId)
            }
        }
    }

    /** UI 消费完 snackbar 后调用，允许同一条消息再次触发。 */
    fun consumeMessage() {
        _message.value = null
    }

    private fun failureMessage(error: AppError) = BookActionMessage(
        R.string.detail_favorite_failed,
        serverMessageOf(error),
    )

    private fun serverMessageOf(error: AppError): String? = when (error) {
        is AppError.Network -> error.message
        is AppError.Auth -> error.message
        else -> null
    }
}
