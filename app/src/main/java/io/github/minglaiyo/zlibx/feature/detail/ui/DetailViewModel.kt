package io.github.minglaiyo.zlibx.feature.detail.ui

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.minglaiyo.zlibx.R
import io.github.minglaiyo.zlibx.core.auth.SessionManager
import io.github.minglaiyo.zlibx.core.cache.ContentCache
import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.feature.detail.data.EapiDetailSource
import io.github.minglaiyo.zlibx.feature.detail.data.SimilarBooksSource
import io.github.minglaiyo.zlibx.feature.search.domain.SearchBook
import io.github.minglaiyo.zlibx.feature.detail.domain.BookDetail
import io.github.minglaiyo.zlibx.feature.download.data.DownloadDao
import io.github.minglaiyo.zlibx.feature.download.data.DownloadEntity
import io.github.minglaiyo.zlibx.feature.download.data.DownloadRepository
import io.github.minglaiyo.zlibx.feature.favorites.data.FavoritesLocalStore
import io.github.minglaiyo.zlibx.feature.favorites.data.FavoritesRepository
import io.github.minglaiyo.zlibx.feature.history.data.ViewHistoryStore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 详情页加载状态。错误带分类，UI 侧映射文案（与搜索页同一套）。 */
sealed interface DetailStatus {
    data object Loading : DetailStatus
    data class Success(val book: BookDetail) : DetailStatus
    data class Failure(val error: AppError? = null) : DetailStatus
}

/** 心形切换的一次性反馈：文案资源 + 服务端原文（诊断用探针）。 */
data class DetailMessage(
    @StringRes val res: Int,
    val serverMessage: String? = null,
)

/**
 * 详情 ViewModel。导航参数：`id` 必填，`hash` 必填（搜索行已有）。
 * 首次进入自动加载；失败可重试。
 *
 * 下载：按 bookId 观察任务状态（进度/完成/失败）；入队走
 * DownloadRepository（前台服务承载）。
 * 收藏：心形状态读本地镜像（按账号隔离），切换乐观更新后打服务端。
 * 浏览历史：加载成功置顶记录一条（本地，≤200，失败静默）。
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class DetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val detailSource: EapiDetailSource,
    private val downloadRepository: DownloadRepository,
    downloadDao: DownloadDao,
    private val favoritesRepository: FavoritesRepository,
    private val favoritesLocalStore: FavoritesLocalStore,
    private val viewHistoryStore: ViewHistoryStore,
    private val sessionManager: SessionManager,
    private val similarBooksSource: SimilarBooksSource,
    private val contentCache: ContentCache,
) : ViewModel() {

    val bookId: String = savedStateHandle.get<String>(ARG_ID).orEmpty()
    val hash: String = savedStateHandle.get<String>(ARG_HASH).orEmpty()
    private val title: String = savedStateHandle.get<String>(ARG_TITLE).orEmpty()

    private val _status = MutableStateFlow<DetailStatus>(DetailStatus.Loading)
    val status: StateFlow<DetailStatus> = _status.asStateFlow()

    /** 相似书籍（详情页横向列表）；加载失败/为空时 UI 退回列表入口。 */
    private val _similarBooks = MutableStateFlow<List<SearchBook>>(emptyList())
    val similarBooks: StateFlow<List<SearchBook>> = _similarBooks.asStateFlow()

    private val _favoriteMessage = MutableStateFlow<DetailMessage?>(null)
    val favoriteMessage: StateFlow<DetailMessage?> = _favoriteMessage.asStateFlow()

    /** UI 消费完 snackbar 后调用，允许同一条消息再次触发。 */
    fun consumeFavoriteMessage() {
        _favoriteMessage.value = null
    }

    private fun serverMessageOf(error: AppError): String? = when (error) {
        is AppError.Network -> error.message
        is AppError.Auth -> error.message
        else -> null
    }

    val downloadState: StateFlow<DownloadEntity?> = downloadDao.observeByBookId(bookId)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = null,
        )

    /** 本书是否已收藏（本地镜像，按当前账号；未登录恒 false）。 */
    val isFavorited: StateFlow<Boolean> = sessionManager.sessionFlow
        .flatMapLatest { session ->
            if (session == null) {
                flowOf(emptySet<String>())
            } else {
                favoritesLocalStore.idsFor(session.userId)
            }
        }
        .map { ids -> bookId.isNotEmpty() && bookId in ids }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = false,
        )

    init {
        load()
    }

    fun load() {
        if (bookId.isEmpty() || hash.isEmpty()) {
            _status.value = DetailStatus.Failure(null)
            return
        }
        _status.value = DetailStatus.Loading
        viewModelScope.launch {
            // 缓存先显（7 天 TTL，过期也先显），后台刷新覆盖；
            // 刷新失败且有缓存就不报错——断网也能看上次的详情。
            val cached = contentCache.detail(bookId)
            if (cached != null) {
                _status.value = DetailStatus.Success(cached.value)
                loadSimilar(cached.value)
            }
            when (val result = detailSource.fetch(bookId, hash, title)) {
                is AppResult.Success -> {
                    _status.value = DetailStatus.Success(result.value)
                    contentCache.putDetail(result.value)
                    // 浏览历史：每次打开详情置顶一条；失败静默（原版行为）。
                    viewHistoryStore.add(result.value)
                    loadSimilar(result.value)
                }
                is AppResult.Failure -> {
                    if (cached == null) {
                        _status.value = DetailStatus.Failure(result.error)
                    }
                }
            }
        }
    }

    /** 相似书籍静默加载：失败保持空列表，UI 退回「相似书籍」入口行。 */
    private fun loadSimilar(book: BookDetail) {
        if (book.isArticle) return
        val bookHash = book.hash?.takeIf { it.isNotBlank() } ?: return
        viewModelScope.launch {
            val result = similarBooksSource.fetch(book.id, bookHash, book.title)
            if (result is AppResult.Success) {
                _similarBooks.value = result.value.filterNot { it.id == book.id }
            }
        }
    }

    /**
     * 心形切换：乐观更新本地镜像 → 打服务端；失败回滚并出提示。
     * 未登录不乐观更新，直接提示需要登录（原版会话拒绝同语义）。
     */
    fun toggleFavorite() {
        val session = sessionManager.current()
        if (session == null) {
            _favoriteMessage.value = DetailMessage(R.string.detail_favorite_need_login)
            return
        }
        val userId = session.userId
        val target = !isFavorited.value
        viewModelScope.launch {
            if (target) {
                favoritesLocalStore.add(userId, bookId)
                val result = favoritesRepository.save(bookId)
                if (result is AppResult.Failure) {
                    favoritesLocalStore.remove(userId, bookId)
                    _favoriteMessage.value = DetailMessage(
                        R.string.detail_favorite_failed,
                        serverMessageOf(result.error),
                    )
                } else {
                    _favoriteMessage.value = DetailMessage(R.string.detail_favorite_added)
                }
            } else {
                favoritesLocalStore.remove(userId, bookId)
                val result = favoritesRepository.unsave(bookId)
                if (result is AppResult.Failure) {
                    favoritesLocalStore.add(userId, bookId)
                    _favoriteMessage.value = DetailMessage(
                        R.string.detail_favorite_failed,
                        serverMessageOf(result.error),
                    )
                } else {
                    _favoriteMessage.value = DetailMessage(R.string.detail_favorite_removed)
                }
            }
        }
    }

    /** 点下载：检查同名文件 → 已存在则提示，否则入队。 */
    fun startDownload(subfolder: String? = null) {
        val book = (_status.value as? DetailStatus.Success)?.book ?: return
        val existing = downloadRepository.findExistingFile(book.title, book.extension, subfolder)
        if (existing != null && subfolder == null && downloadState.value?.state != DownloadEntity.STATE_COMPLETED) {
            _existingFile.value = existing
            return
        }
        viewModelScope.launch { downloadRepository.enqueue(book, subfolder = subfolder, force = true) }
    }

    /** 长按"指定文件夹"下载：直接用指定子目录入队（不弹已存在对话框，与原版一致）。 */
    fun downloadToFolder(subfolder: String) {
        val book = (_status.value as? DetailStatus.Success)?.book ?: return
        viewModelScope.launch { downloadRepository.enqueue(book, subfolder = subfolder, force = true) }
    }

    private val _existingFile = MutableStateFlow<String?>(null)
    /** 同名文件已存在时的 content:// URI（UI 弹"打开/重新下载"对话框）。 */
    val existingFile: StateFlow<String?> = _existingFile.asStateFlow()

    fun dismissExistingFile() { _existingFile.value = null }

    fun redownloadAfterExisting(subfolder: String? = null) {
        val book = (_status.value as? DetailStatus.Success)?.book ?: return
        _existingFile.value = null
        viewModelScope.launch { downloadRepository.enqueue(book, subfolder = subfolder, force = true) }
    }

    /** 清除失败记录（书架/详情页的删除）。 */
    fun removeDownload() {
        val entity = downloadState.value ?: return
        viewModelScope.launch { downloadRepository.remove(entity.id) }
    }

    companion object {
        const val ARG_ID: String = "id"
        const val ARG_HASH: String = "hash"
        const val ARG_TITLE: String = "title"
    }
}
