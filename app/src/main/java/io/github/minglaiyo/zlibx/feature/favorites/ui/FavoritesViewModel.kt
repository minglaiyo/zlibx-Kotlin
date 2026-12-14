package io.github.minglaiyo.zlibx.feature.favorites.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.minglaiyo.zlibx.core.auth.SessionManager
import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.feature.favorites.data.FavoritesLocalStore
import io.github.minglaiyo.zlibx.feature.favorites.data.FavoritesRepository
import io.github.minglaiyo.zlibx.feature.search.domain.SearchBook
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 收藏页列表状态。 */
sealed interface FavoritesStatus {
    data object Loading : FavoritesStatus
    data object NotLoggedIn : FavoritesStatus
    data object Empty : FavoritesStatus
    data class Loaded(
        val books: List<SearchBook>,
        val hasMore: Boolean,
    ) : FavoritesStatus
    data class Failure(val error: AppError? = null) : FavoritesStatus
}

/**
 * 我的图书馆（收藏）ViewModel。对照原版收藏书架的 z 站收藏部分：
 * 服务端 saved 列表 100/页翻页，回填本地镜像（心形状态数据源）。
 * 列表每次进页重拉（与原版「下拉重拉」语义一致的最简形态）。
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@HiltViewModel
class FavoritesViewModel @Inject constructor(
    private val favoritesRepository: FavoritesRepository,
    private val favoritesLocalStore: FavoritesLocalStore,
    private val sessionManager: SessionManager,
) : ViewModel() {

    private val _status = MutableStateFlow<FavoritesStatus>(FavoritesStatus.Loading)
    val status: StateFlow<FavoritesStatus> = _status.asStateFlow()

    /** 当前账号的收藏 id 集（心形/角标数据源；服务端拉回时回填）。 */
    val savedIds: StateFlow<Set<String>> = sessionManager.sessionFlow
        .flatMapLatest { session ->
            if (session == null) flowOf(emptySet()) else favoritesLocalStore.idsFor(session.userId)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptySet(),
        )

    private var nextPage: Int = 1

    init {
        refresh()
    }

    /** 重新从第 1 页拉（进页/下拉）。 */
    fun refresh() {
        if (sessionManager.current() == null) {
            _status.value = FavoritesStatus.NotLoggedIn
            return
        }
        _status.value = FavoritesStatus.Loading
        nextPage = 1
        loadPage(reset = true)
    }

    /** 滚动到底加载下一页（短页即止）。 */
    fun loadMore() {
        val current = _status.value as? FavoritesStatus.Loaded ?: return
        if (!current.hasMore) return
        loadPage(reset = false)
    }

    private fun loadPage(reset: Boolean) {
        val session = sessionManager.current() ?: run {
            _status.value = FavoritesStatus.NotLoggedIn
            return
        }
        val page = nextPage
        viewModelScope.launch {
            when (val result = favoritesRepository.savedPage(page)) {
                is io.github.minglaiyo.zlibx.core.common.AppResult.Failure ->
                    _status.value = if (reset) {
                        FavoritesStatus.Failure(result.error)
                    } else {
                        // 加载更多失败不清空已有列表（对照搜索页横幅重试）。
                        ( _status.value as? FavoritesStatus.Loaded )?.copy(hasMore = true)
                            ?: FavoritesStatus.Failure(result.error)
                    }
                is io.github.minglaiyo.zlibx.core.common.AppResult.Success -> {
                    val books = result.value
                    // 服务端列表回填本地镜像（按账号）。
                    favoritesLocalStore.mergeAll(
                        session.userId,
                        books.mapNotNull { it.id.takeIf { id -> id.isNotEmpty() && id != "0" } },
                    )
                    val merged = if (reset) {
                        books
                    } else {
                        (( _status.value as? FavoritesStatus.Loaded )?.books ?: emptyList()) + books
                    }
                    nextPage = page + 1
                    _status.value = if (merged.isEmpty()) {
                        FavoritesStatus.Empty
                    } else {
                        FavoritesStatus.Loaded(books = merged, hasMore = books.size >= FavoritesRepository.PAGE_SIZE)
                    }
                }
            }
        }
    }
}
