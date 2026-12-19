package io.github.minglaiyo.zlibx.feature.feed.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.minglaiyo.zlibx.core.auth.SessionManager
import io.github.minglaiyo.zlibx.core.cache.ContentCache
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.core.common.userFacingText
import io.github.minglaiyo.zlibx.feature.favorites.data.FavoritesLocalStore
import io.github.minglaiyo.zlibx.feature.feed.data.FeedRepository
import io.github.minglaiyo.zlibx.feature.feed.data.FeedShownHistory
import io.github.minglaiyo.zlibx.feature.feed.data.RandomFeedRepository
import io.github.minglaiyo.zlibx.feature.feed.domain.FeedDedupRules
import io.github.minglaiyo.zlibx.feature.search.domain.SearchBook
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** 信息流类型（路由参数）。 */
enum class FeedType(val routeKey: String) {
    POPULAR("popular"),
    RECENT("recent"),
    RANDOM("random"),
    ;

    companion object {
        fun fromRouteKey(key: String?): FeedType = entries.firstOrNull { it.routeKey == key } ?: POPULAR
    }
}

/** 信息流 UI 状态：累积书列 + 首屏/续页加载 + 明文错误（测试版约定）。 */
data class FeedUiState(
    val type: FeedType = FeedType.POPULAR,
    val books: List<SearchBook> = emptyList(),
    val loading: Boolean = true,
    val loadingMore: Boolean = false,
    val refreshing: Boolean = false,
    val hasMore: Boolean = false,
    val error: String? = null,
    val message: String? = null,
)

/**
 * 信息流 ViewModel。分页骨架对照 Flutter 版 feed_controller.dart 的
 * PagedFeedController：
 *
 * - 累积信息流：首屏与续页都去重（同 id、或同书名+作者的不同格式/
 *   版本条目都算同一本书，见 [FeedDedupRules]）；上滑 loadMore 顺序
 *   吃页，整页全是重复就自动翻到下一个有新书的页；页空 = 源耗尽
 *   （hasMore 收口）；页失败 = 保持 hasMore 与游标，下次滚动原地重试
 *   （显示明文提示）。
 * - 续页上限 15 页（原版 maxLoadMorePages：深页换来的多样性和把信息
 *   流拖没的速度不成比例）。
 * - 热门：第 1 页 eapi 快照（回退 popular 搜索），续页从搜索第 1 页起；
 *   最新：date 搜索第 1 页起（续页从第 2 页续）。
 * - 随机：无固定页序——刷新换新一批（两级抽分类 + 页码窗口抽样），
 *   loadMore 追加一批；抽样跳过疲劳名单与本账号收藏。
 */
@HiltViewModel
class FeedViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val feedRepository: FeedRepository,
    private val randomFeedRepository: RandomFeedRepository,
    private val shownHistory: FeedShownHistory,
    private val favoritesLocalStore: FavoritesLocalStore,
    private val sessionManager: SessionManager,
    private val contentCache: ContentCache,
) : ViewModel() {

    val type: FeedType = FeedType.fromRouteKey(
        savedStateHandle.get<String>(ARG_TYPE),
    )

    private val _uiState = MutableStateFlow(FeedUiState(type = type))
    val uiState: StateFlow<FeedUiState> = _uiState

    private var nextPage = 1
    private var loadMoreJob: kotlinx.coroutines.Job? = null

    init {
        load()
    }

    fun load() {
        _uiState.value = _uiState.value.copy(loading = true, error = null)
        viewModelScope.launch {
            // 热门/最新第一页缓存先显（1 小时 TTL，过期也先显），后台刷新覆盖；
            // 刷新失败且已显缓存就不报错。随机流不缓存，每次现抽。
            val feedKey = cacheKey()
            val cached = feedKey?.let { contentCache.feedFirstPage(it) }
            if (cached != null) {
                applyFirstPage(AppResult.Success(cached.value))
            }
            val result = fetchFirstPage()
            if (result is AppResult.Success) {
                feedKey?.let { contentCache.putFeedFirstPage(it, result.value) }
                applyFirstPage(result)
            } else if (cached == null) {
                applyFirstPage(result)
            }
        }
    }

    /** 第一页缓存 key：只有热门/最新进缓存，随机流返回 null。 */
    private fun cacheKey(): String? = when (type) {
        FeedType.POPULAR -> FeedType.POPULAR.routeKey
        FeedType.RECENT -> FeedType.RECENT.routeKey
        FeedType.RANDOM -> null
    }

    /** 首页数据：热门/最新是 SearchPage，随机是书列表——统一成书列表。 */
    private suspend fun fetchFirstPage(): AppResult<List<SearchBook>> = when (type) {
        FeedType.POPULAR -> feedRepository.fetchPopularInitial().toBooks()
        FeedType.RECENT -> feedRepository.fetchRecentPage(1).toBooks()
        FeedType.RANDOM -> randomFeedRepository.fetchBatch(excludeIdsForSampling())
    }

    private fun AppResult<io.github.minglaiyo.zlibx.feature.search.domain.SearchPage>.toBooks():
        AppResult<List<SearchBook>> = when (this) {
            is AppResult.Success -> AppResult.Success(value.books)
            is AppResult.Failure -> this
        }

    /** 下拉刷新：清空重来。随机流刷新会抽一批全新的（用户定：每次都换）。 */
    fun refresh() {
        if (_uiState.value.loading || _uiState.value.refreshing) return
        _uiState.value = _uiState.value.copy(refreshing = true, error = null)
        viewModelScope.launch {
            when (val result = fetchFirstPage()) {
                is AppResult.Success -> {
                    cacheKey()?.let { contentCache.putFeedFirstPage(it, result.value) }
                    val books = FeedDedupRules.dedupe(result.value)
                    if (books.isNotEmpty()) {
                        seed(books)
                        _uiState.value = _uiState.value.copy(
                            books = books,
                            loading = false,
                            refreshing = false,
                            hasMore = type != FeedType.RANDOM || books.size >= RANDOM_HAS_MORE_THRESHOLD,
                            error = null,
                            message = null,
                        )
                    } else if (_uiState.value.books.isEmpty()) {
                        _uiState.value = _uiState.value.copy(
                            loading = false,
                            refreshing = false,
                            hasMore = false,
                            error = stringForEmpty(),
                        )
                    } else {
                        // 有旧内容但新一轮空了：保旧。
                        _uiState.value = _uiState.value.copy(
                            loading = false,
                            refreshing = false,
                            hasMore = false,
                            message = null,
                        )
                    }
                }
                is AppResult.Failure -> {
                    if (_uiState.value.books.isEmpty()) {
                        _uiState.value = _uiState.value.copy(
                            loading = false,
                            refreshing = false,
                            error = result.error.userFacingText(titleText()),
                        )
                    } else {
                        _uiState.value = _uiState.value.copy(
                            loading = false,
                            refreshing = false,
                            message = result.error.userFacingText("刷新失败"),
                        )
                    }
                }
            }
        }
    }

    /** 上滑加载：热门/最新顺序翻页；随机追加一批新的。 */
    fun loadMore() {
        val state = _uiState.value
        if (state.loading || state.loadingMore || state.refreshing || !state.hasMore) return
        loadMoreJob?.cancel()
        loadMoreJob = viewModelScope.launch {
            _uiState.value = state.copy(loadingMore = true, message = null)
            when (type) {
                FeedType.RANDOM -> loadMoreRandom()
                else -> loadMorePaged()
            }
        }
    }

    private suspend fun loadMorePaged() {
        var page = nextPage
        val added = mutableListOf<SearchBook>()
        var exhausted = false
        while (added.isEmpty() && page <= MAX_LOAD_MORE_PAGES) {
            val result = when (type) {
                FeedType.POPULAR -> feedRepository.fetchPopularPage(page)
                else -> feedRepository.fetchRecentPage(page)
            }
            when (result) {
                is AppResult.Failure -> {
                    // 失败：保 hasMore 与游标，下次滚动原地重试（原版同款）。
                    _uiState.value = _uiState.value.copy(
                        loadingMore = false,
                        message = result.error.userFacingText("加载更多失败"),
                    )
                    return
                }
                is AppResult.Success -> {
                    val books = result.value.books
                    if (books.isEmpty()) {
                        exhausted = true
                        break
                    }
                    added += FeedDedupRules.unseen(_uiState.value.books + added, books)
                    if (added.isEmpty()) page++ // 整页重复：跳到下一页
                }
            }
        }
        if (added.isEmpty()) {
            nextPage = if (exhausted) page else page + 1
            _uiState.value = _uiState.value.copy(loadingMore = false, hasMore = false)
        } else {
            nextPage = page + 1
            _uiState.value = _uiState.value.copy(
                books = _uiState.value.books + added,
                loadingMore = false,
            )
        }
    }

    private suspend fun loadMoreRandom() {
        when (val result = randomFeedRepository.fetchBatch(excludeIdsForSampling())) {
            is AppResult.Success -> {
                if (result.value.isEmpty()) {
                    _uiState.value = _uiState.value.copy(loadingMore = false, hasMore = false)
                    return
                }
                val added = FeedDedupRules.unseen(_uiState.value.books, result.value)
                shownHistory.recordShown(result.value.map { it.id })
                _uiState.value = _uiState.value.copy(
                    books = _uiState.value.books + added,
                    loadingMore = false,
                    hasMore = true,
                )
            }
            is AppResult.Failure -> _uiState.value = _uiState.value.copy(
                loadingMore = false,
                message = result.error.userFacingText("加载更多失败"),
            )
        }
    }

    private fun applyFirstPage(result: AppResult<List<SearchBook>>) {
        when (result) {
            is AppResult.Success -> {
                val books = FeedDedupRules.dedupe(result.value)
                if (books.isNotEmpty()) {
                    seed(books)
                    _uiState.value = _uiState.value.copy(
                        books = books,
                        loading = false,
                        hasMore = type != FeedType.RANDOM || books.size >= RANDOM_HAS_MORE_THRESHOLD,
                        error = null,
                    )
                } else {
                    _uiState.value = _uiState.value.copy(
                        loading = false,
                        hasMore = false,
                        error = stringForEmpty(),
                    )
                }
            }
            is AppResult.Failure -> _uiState.value = _uiState.value.copy(
                loading = false,
                hasMore = false,
                error = result.error.userFacingText(titleText()),
            )
        }
    }

    private fun seed(books: List<SearchBook>) {
        nextPage = when (type) {
            // 热门第 1 页不是搜索源本身 → 续页从搜索第 1 页续（原版同款）。
            FeedType.POPULAR -> 1
            FeedType.RECENT -> 2
            FeedType.RANDOM -> 1
        }
        if (type == FeedType.RANDOM) {
            shownHistory.recordShown(books.map { it.id })
        }
    }

    /** 随机抽样的排除名单：疲劳名单 + 当前账号收藏的本地镜像。 */
    private suspend fun excludeIdsForSampling(): Set<String> {
        val excluded = shownHistory.readSnapshot().toMutableSet()
        val session = sessionManager.current()
        if (session != null) {
            excluded += favoritesLocalStore.idsFor(session.userId).first()
        }
        return excluded
    }

    private fun titleText(): String = when (type) {
        FeedType.POPULAR -> "热门"
        FeedType.RECENT -> "最新上架"
        FeedType.RANDOM -> "随机推送"
    }

    private fun stringForEmpty(): String = when (type) {
        FeedType.RANDOM -> "没有抽到可推送的书，刷新试试"
        else -> "${titleText()}暂时没有内容"
    }

    companion object {
        const val ARG_TYPE: String = "type"

        /** 续页上限（原版 maxLoadMorePages=15：整页重复自动跳页在 15 页内无新书就收口）。 */
        const val MAX_LOAD_MORE_PAGES: Int = 15

        /** 随机流「还有下一批」的判定阈值：一批明显少于目标数就收口。 */
        const val RANDOM_HAS_MORE_THRESHOLD: Int = 10
    }
}
