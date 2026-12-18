package io.github.minglaiyo.zlibx.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.minglaiyo.zlibx.core.auth.SessionManager
import io.github.minglaiyo.zlibx.core.auth.SessionSnapshot
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.core.common.userFacingText
import io.github.minglaiyo.zlibx.feature.favorites.data.FavoritesLocalStore
import io.github.minglaiyo.zlibx.feature.feed.data.FeedShownHistory
import io.github.minglaiyo.zlibx.feature.feed.data.RandomFeedRepository
import io.github.minglaiyo.zlibx.feature.feed.domain.FeedDedupRules
import io.github.minglaiyo.zlibx.feature.search.domain.SearchBook
import io.github.minglaiyo.zlibx.feature.update.UpdateChecker
import io.github.minglaiyo.zlibx.feature.update.UpdateInfo
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** 首页推荐流 UI 状态：累积书列 + 首屏/续页加载 + 下拉刷新。 */
data class HomeUiState(
    val books: List<SearchBook> = emptyList(),
    val loading: Boolean = true,
    val loadingMore: Boolean = false,
    val refreshing: Boolean = false,
    val hasMore: Boolean = false,
    val error: String? = null,
    val message: String? = null,
)

/**
 * 首页（发现）推荐流视图模型，对照 Flutter 版 feed_controller.dart 的
 * HomeFeedController 随机流分支：
 *
 * - 首屏/下拉刷新各抽一批全新的（随机抽样：两级抽分类 + 页码窗口，
 *   跳过疲劳名单与本账号收藏）；
 * - 首屏与续批都去重（同 id、或同书名+作者的不同格式/版本条目都算
 *   同一本书，见 [FeedDedupRules]）；上滑 loadMore 追加新批，整批
 *   重复最多再抽 3 次，抽不出新书就收口（疲劳名单循环回来了）；
 * - 条目到上限（300 本 ≈ 六屏）收口，防无界累积；
 * - 刷新失败静默保旧（别让一次网络抖动掀掉已滚到的流），首屏失败
 *   顶错误页给重试。
 */
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val randomFeedRepository: RandomFeedRepository,
    private val shownHistory: FeedShownHistory,
    private val favoritesLocalStore: FavoritesLocalStore,
    private val sessionManager: SessionManager,
) : ViewModel() {

    /** 登录态（问候语显示昵称/邮箱，未登录显示「读者」）。 */
    val session: StateFlow<SessionSnapshot?> = sessionManager.sessionFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = sessionManager.current(),
        )

    private fun currentSession(): SessionSnapshot? = sessionManager.current()

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    /**
     * 待提示的新版本。更新检查放在 ViewModel（随首页栈条目存活）里只跑
     * 一次：旧写法在 HomeScreen 组合里 `LaunchedEffect(Unit)` 检查，从详情
     * 页返回首页时页面重新组合会再发一次 GitHub 请求并触发状态变化，
     * 正好叠在返回动画首帧上。
     */
    private val _pendingUpdate = MutableStateFlow<UpdateInfo?>(null)
    val pendingUpdate: StateFlow<UpdateInfo?> = _pendingUpdate.asStateFlow()

    init {
        load()
        viewModelScope.launch {
            val info = UpdateChecker.check()
            if (info?.isNewer == true) _pendingUpdate.value = info
        }
    }

    /** 关闭更新提示（本次首页生命周期内不再弹）。 */
    fun dismissUpdate() {
        _pendingUpdate.value = null
    }

    fun load() {
        _uiState.value = _uiState.value.copy(loading = true, error = null)
        viewModelScope.launch {
            applyFirstPage(fetchBatch())
        }
    }

    /** 下拉刷新：重新随机抽一批全新的替换（用户定：每次都换）。 */
    fun refresh() {
        val state = _uiState.value
        if (state.loading || state.refreshing) return
        _uiState.value = state.copy(refreshing = true, error = null)
        viewModelScope.launch {
            when (val result = fetchBatch()) {
                is AppResult.Success -> {
                    val books = FeedDedupRules.dedupe(result.value)
                    if (books.isNotEmpty()) {
                        seed(books)
                        _uiState.value = _uiState.value.copy(
                            books = books,
                            loading = false,
                            refreshing = false,
                            hasMore = true,
                            error = null,
                            message = null,
                        )
                    } else if (_uiState.value.books.isEmpty()) {
                        _uiState.value = _uiState.value.copy(
                            loading = false,
                            refreshing = false,
                            hasMore = false,
                            error = "没有抽到可推送的书，稍后再试",
                        )
                    } else {
                        // 有旧内容但新一轮空了：保旧。
                        _uiState.value = _uiState.value.copy(
                            loading = false,
                            refreshing = false,
                            hasMore = false,
                        )
                    }
                }
                is AppResult.Failure -> _uiState.value = if (_uiState.value.books.isEmpty()) {
                    _uiState.value.copy(
                        loading = false,
                        refreshing = false,
                        error = result.error.userFacingText("推荐"),
                    )
                } else {
                    // 静默保旧：已滚到的流不因一次抖动被掀掉。
                    _uiState.value.copy(loading = false, refreshing = false)
                }
            }
        }
    }

    /** 上滑加载：追加一批新的（去重 + 最多 3 次重抽 + 条目上限）。 */
    fun loadMore() {
        val state = _uiState.value
        if (state.loading || state.loadingMore || state.refreshing || !state.hasMore) return
        if (state.books.size >= MAX_HOME_FEED_BOOKS) {
            _uiState.value = state.copy(hasMore = false)
            return
        }
        viewModelScope.launch {
            _uiState.value = state.copy(loadingMore = true, message = null)
            val shown = _uiState.value.books
            var added = mutableListOf<SearchBook>()
            var failed: io.github.minglaiyo.zlibx.core.common.AppError? = null
            for (attempt in 0 until LOAD_MORE_ATTEMPTS) {
                when (val result = fetchBatch()) {
                    is AppResult.Success -> {
                        added += FeedDedupRules.unseen(shown + added, result.value)
                        if (added.isNotEmpty()) break
                    }
                    is AppResult.Failure -> {
                        failed = result.error
                        break
                    }
                }
            }
            when {
                added.isNotEmpty() -> {
                    shownHistory.recordShown(added.map { it.id })
                    _uiState.value = _uiState.value.copy(
                        books = _uiState.value.books + added,
                        loadingMore = false,
                        hasMore = _uiState.value.books.size + added.size < MAX_HOME_FEED_BOOKS,
                    )
                }
                failed != null -> _uiState.value = _uiState.value.copy(
                    loadingMore = false,
                    // 保 hasMore：下次滚动原地重试（原版同款）。
                    message = failed.userFacingText("加载更多失败"),
                )
                else -> _uiState.value = _uiState.value.copy(
                    loadingMore = false,
                    hasMore = false,
                )
            }
        }
    }

    private suspend fun fetchBatch(): AppResult<List<SearchBook>> =
        randomFeedRepository.fetchBatch(excludeIdsForSampling())

    private fun applyFirstPage(result: AppResult<List<SearchBook>>) {
        when (result) {
            is AppResult.Success -> {
                val books = FeedDedupRules.dedupe(result.value)
                if (books.isNotEmpty()) {
                    seed(books)
                    _uiState.value = _uiState.value.copy(
                        books = books,
                        loading = false,
                        hasMore = true,
                        error = null,
                    )
                } else {
                    _uiState.value = _uiState.value.copy(
                        loading = false,
                        hasMore = false,
                        error = "没有抽到可推送的书，刷新试试",
                    )
                }
            }
            is AppResult.Failure -> _uiState.value = _uiState.value.copy(
                loading = false,
                hasMore = false,
                error = result.error.userFacingText("推荐"),
            )
        }
    }

    private fun seed(books: List<SearchBook>) {
        shownHistory.recordShown(books.map { it.id })
    }

    /** 随机抽样的排除名单：疲劳名单 + 当前账号收藏的本地镜像。 */
    private suspend fun excludeIdsForSampling(): Set<String> {
        val excluded = shownHistory.readSnapshot().toMutableSet()
        val session = currentSession()
        if (session != null) {
            excluded += favoritesLocalStore.idsFor(session.userId).first()
        }
        return excluded
    }

    companion object {
        /** 随机流条目上限（原版 _maxHomeFeedBooks：无界累积是内存隐患）。 */
        const val MAX_HOME_FEED_BOOKS: Int = 300

        /** 整批重复时的重抽次数（原版 loadMore 同款）。 */
        const val LOAD_MORE_ATTEMPTS: Int = 3
    }
}
