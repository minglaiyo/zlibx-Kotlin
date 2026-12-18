package io.github.minglaiyo.zlibx.feature.downloadhistory.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.minglaiyo.zlibx.core.auth.SessionManager
import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.feature.detail.data.EapiDetailSource
import io.github.minglaiyo.zlibx.feature.downloadhistory.data.DownloadHistoryRepository
import io.github.minglaiyo.zlibx.feature.downloadhistory.data.DownloadHistoryStore
import io.github.minglaiyo.zlibx.feature.downloadhistory.data.DownloadRecord
import io.github.minglaiyo.zlibx.feature.downloadhistory.data.DownloadedMeta
import io.github.minglaiyo.zlibx.feature.downloadhistory.data.withMeta
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import javax.inject.Inject

/** 下载记录页状态。 */
sealed interface DownloadHistoryStatus {
    data object Loading : DownloadHistoryStatus
    data object NotLoggedIn : DownloadHistoryStatus
    data object Empty : DownloadHistoryStatus
    data class Loaded(val records: List<DownloadRecord>) : DownloadHistoryStatus
    data class Failure(val error: AppError? = null) : DownloadHistoryStatus
}

/**
 * 云端下载历史（下载记录）ViewModel。对照 Flutter 版
 * `providers/downloaded_books_notifier.dart` 的语义移植：
 *
 * - 缓存先显：进页先上屏账号缓存的完整列表（秒出），再静默后台
 *   刷新；无缓存才 loading。静默刷新失败保留已有列表，绝不用
 *   error 覆盖好数据；无数据时失败才报 Failure 明文。
 * - 全量翻页 dstats（50/页、最多 30 页）：空页或整页无新增即停
 *   （服务端忽略 page 参数时不空转）；逐页上屏但绝不把可见列表
 *   换短（新列表没长到旧长度前旧列表顶着）；最终完整列表不受
 *   缩短守卫限制（服务端已删记录照常消失），非空才写缓存。
 * - 元数据：持久缓存先播种（第一页即带封面/作者），dstats 拉完
 *   后只补缺失 id 才翻 eapi（缺失集清空/整页无新 id/到
 *   total_pages 即停）；eapi 失败只损失元数据，不影响列表。
 * - 静默 TTL 3 分钟：本会话刚完整拉取过，进页静默对账跳过；
 *   下拉 force 绕过。代际守卫：只有最新一代拉取能写状态。
 * - 与原版的差异：dstats 页串行抓取（原版窗口化预取 2→4 并行；
 *   Kotlin 侧 getHtml 解墙后 cookie 进 jar，后续页快路径，串行
 *   语义一致、只是慢镜像上总时长更长）。
 */
@HiltViewModel
class DownloadHistoryViewModel @Inject constructor(
    private val repository: DownloadHistoryRepository,
    private val store: DownloadHistoryStore,
    private val sessionManager: SessionManager,
    private val detailSource: EapiDetailSource,
) : ViewModel() {

    private val _status = MutableStateFlow<DownloadHistoryStatus>(DownloadHistoryStatus.Loading)
    val status: StateFlow<DownloadHistoryStatus> = _status.asStateFlow()

    /** 下拉刷新转圈（静默对账不转圈，与原版 RefreshIndicator 一致）。 */
    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    /**
     * 详情端点补回的封面（id → cover），对照原版 HistoryCoverNotifier：
     * 列表封面缺失/无效/加载失败的行才来要，每本每会话只试一次，
     * 最多 3 个详情请求并发，失败留占位不重试。
     */
    private val _resolvedCovers = MutableStateFlow<Map<String, String>>(emptyMap())
    val resolvedCovers: StateFlow<Map<String, String>> = _resolvedCovers.asStateFlow()
    private val coverAttempted = HashSet<String>()
    private val coverSemaphore = Semaphore(MAX_COVER_IN_FLIGHT)

    private var generation: Int = 0
    private var silentInFlight: Boolean = false
    private var lastFullLoadAt: Long = 0L
    private var loadJob: Job? = null

    init {
        viewModelScope.launch {
            val session = sessionManager.current()
            if (session == null) {
                _status.value = DownloadHistoryStatus.NotLoggedIn
                return@launch
            }
            val cached = store.cachedHistory(session.userId)
            if (cached.isNotEmpty()) {
                // 缓存先显，再静默对账（失败保留缓存列表）。
                _status.value = DownloadHistoryStatus.Loaded(cached)
                load(silent = true, force = false)
            } else {
                load(silent = false, force = false)
            }
        }
    }

    /** 下拉手动对账：force 绕过静默 TTL，老列表保持可见。 */
    fun refresh() {
        if (sessionManager.current() == null) {
            _status.value = DownloadHistoryStatus.NotLoggedIn
            return
        }
        load(silent = true, force = true, showRefreshing = true)
    }

    /** 失败态重试：无数据时走非静默全量拉。 */
    fun retry() {
        if (sessionManager.current() == null) {
            _status.value = DownloadHistoryStatus.NotLoggedIn
            return
        }
        val hasData = (_status.value as? DownloadHistoryStatus.Loaded)?.records?.isNotEmpty() == true
        load(silent = hasData, force = true)
    }

    private fun load(silent: Boolean, force: Boolean, showRefreshing: Boolean = false) {
        if (silent && silentInFlight && !force) return
        val current = (_status.value as? DownloadHistoryStatus.Loaded)?.records
        if (silent && !force &&
            lastFullLoadAt > 0 &&
            System.currentTimeMillis() - lastFullLoadAt < SILENT_TTL_MILLIS &&
            !current.isNullOrEmpty()
        ) {
            return
        }
        val session = sessionManager.current() ?: run {
            _status.value = DownloadHistoryStatus.NotLoggedIn
            return
        }
        if (silent) silentInFlight = true
        if (showRefreshing) _refreshing.value = true
        val gen = ++generation
        fun isCurrent() = gen == generation
        if (!silent) _status.value = DownloadHistoryStatus.Loading
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            try {
                val records = ArrayList<DownloadRecord>()
                val seen = HashSet<String>()
                // 元数据持久缓存先播种：第一页上屏即带封面/作者。
                val meta = LinkedHashMap(store.cachedMeta())

                fun overlay(): List<DownloadRecord> = records.map { it.withMeta(meta[it.id]) }

                // 上屏守卫：空累积不上屏；绝不把可见列表换短。
                fun paint() {
                    if (!isCurrent() || records.isEmpty()) return
                    val next = overlay()
                    val visible = (_status.value as? DownloadHistoryStatus.Loaded)?.records
                    if (visible != null && next.size < visible.size) return
                    _status.value = DownloadHistoryStatus.Loaded(next)
                }

                // ── 1. dstats 全量翻页 ──
                var page = 1
                while (page <= MAX_PAGES) {
                    val result = repository.statsPage(page)
                    if (!isCurrent()) return@launch
                    val batch = when (result) {
                        is AppResult.Success -> result.value
                        is AppResult.Failure -> {
                            onLoadFailure(silent, result.error)
                            return@launch
                        }
                    }
                    val before = seen.size
                    for (record in batch) {
                        if (seen.add(record.dedupeKey)) records += record
                    }
                    // 终止：空页，或整页都是已见记录。
                    if (batch.isEmpty() || seen.size == before) break
                    paint()
                    page++
                }
                if (!isCurrent()) return@launch

                // ── 2. eapi 只补缺失元数据 ──
                val missing = records.mapTo(HashSet()) { it.id }
                    .filterTo(HashSet()) { it !in meta }
                if (missing.isNotEmpty()) {
                    fillMissingMeta(missing, meta) { if (isCurrent()) paint() }
                    if (!isCurrent()) return@launch
                    store.mergeMeta(meta)
                }

                // 最终上屏不受缩短守卫限制；只缓存非空完整列表。
                val finalList = overlay()
                _status.value = if (finalList.isEmpty()) {
                    DownloadHistoryStatus.Empty
                } else {
                    DownloadHistoryStatus.Loaded(finalList)
                }
                lastFullLoadAt = System.currentTimeMillis()
                if (finalList.isNotEmpty()) {
                    store.saveHistory(session.userId, finalList)
                }
            } finally {
                if (silent) silentInFlight = false
                if (showRefreshing) _refreshing.value = false
            }
        }
    }

    /** 静默失败保留已有数据；无数据才报 Failure（明文，不装空）。 */
    private fun onLoadFailure(silent: Boolean, error: AppError) {
        val visible = (_status.value as? DownloadHistoryStatus.Loaded)?.records
        if (silent && !visible.isNullOrEmpty()) return
        _status.value = DownloadHistoryStatus.Failure(error)
    }

    /**
     * eapi downloaded 翻页补缺失：每页到达即并入并回调渐进叠加；
     * 缺失集清空 / 到 total_pages / 整页无任何新 id 即停。
     * 失败只损失元数据，吞掉不影响列表（原版同语义）。
     */
    private suspend fun fillMissingMeta(
        missing: MutableSet<String>,
        meta: MutableMap<String, DownloadedMeta>,
        onPage: () -> Unit,
    ) {
        var page = 1
        while (page <= MAX_META_PAGES) {
            val result = repository.metaPage(page)
            val metaPage = (result as? AppResult.Success)?.value ?: return
            val before = meta.size
            for ((id, value) in metaPage.meta) {
                missing.remove(id)
                meta[id] = value
            }
            onPage()
            if (missing.isEmpty()) break
            val totalPages = metaPage.totalPages
            if ((totalPages != null && page >= totalPages) || meta.size == before) break
            page++
        }
    }

    /**
     * 行封面缺失/无效/加载失败时补详情封面（原版 HistoryCoverNotifier
     * 语义）：每本每会话只试一次、最多 3 并发、失败留占位。
     */
    fun resolveCover(record: DownloadRecord) {
        if (record.id.isEmpty() || record.id == "0") return
        synchronized(coverAttempted) {
            if (!coverAttempted.add(record.id)) return
        }
        viewModelScope.launch {
            coverSemaphore.withPermit {
                val detail = detailSource.fetch(
                    bookId = record.id,
                    hash = record.hash.orEmpty(),
                    title = record.title,
                ).getOrNull()
                val cover = detail?.cover?.takeIf { it.isNotBlank() } ?: return@withPermit
                _resolvedCovers.value = _resolvedCovers.value + (record.id to cover)
            }
        }
    }

    companion object {
        /** dstats 最多翻页数（原版 maxPages 同值，50 行/页）。 */
        const val MAX_PAGES: Int = 30

        /** eapi 元数据最多翻页数（原版同值，100/页）。 */
        const val MAX_META_PAGES: Int = 100

        /** 静默对账 TTL（原版 silentRefreshTtl 同值）。 */
        const val SILENT_TTL_MILLIS: Long = 3 * 60 * 1000L

        /** 封面补取并发上限（原版同值）。 */
        const val MAX_COVER_IN_FLIGHT: Int = 3
    }
}
