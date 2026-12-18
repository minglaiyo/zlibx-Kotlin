package io.github.minglaiyo.zlibx.feature.lines

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.minglaiyo.zlibx.core.network.BaseUrlRepository
import io.github.minglaiyo.zlibx.core.network.BaseUrls
import io.github.minglaiyo.zlibx.core.network.LineCatalog
import io.github.minglaiyo.zlibx.core.network.LineSpeedTest
import io.github.minglaiyo.zlibx.core.network.LineTestResult
import io.github.minglaiyo.zlibx.feature.search.data.MirrorProvider
import io.github.minglaiyo.zlibx.feature.search.domain.SearchSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 单条线路在列表里的状态。 */
enum class LineStatus { TESTING, AVAILABLE, FAILED }

/** 线路列表的一行。 */
data class LineItem(
    val url: String,
    val host: String,
    val custom: Boolean,
    val isCurrent: Boolean,
    val status: LineStatus = LineStatus.TESTING,
    val elapsedMillis: Long? = null,
    val httpCode: Int? = null,
)

/** 线路页状态。列表始终按速度排序：可用（耗时升序）→ 测速中 → 不可用。 */
data class LinesUiState(
    val items: List<LineItem> = emptyList(),
    val currentUrl: String = "",
    val pinned: Boolean = false,
    val testing: Boolean = false,
    val doneCount: Int = 0,
    val totalCount: Int = 0,
    val customLines: List<String> = emptyList(),
    val customInput: String = "",
    val inputInvalid: Boolean = false,
) {
    /** 当前可用线路数。 */
    val availableCount: Int get() = items.count { it.status == LineStatus.AVAILABLE }

    /** 当前线路 host（列表里没有时退回 baseUrl 文本）。 */
    val currentHost: String get() = BaseUrls.hostOf(currentUrl)
}

/**
 * 列表排序：可用线路按耗时升序在最前；测速中其次（保持候选原顺序）；
 * 不可用沉底。测速过程中每来一条结果就重排一次，速度快的自动冒到顶部。
 */
internal fun sortLineItems(items: List<LineItem>): List<LineItem> =
    items.sortedWith(
        compareBy<LineItem> { item ->
            when (item.status) {
                LineStatus.AVAILABLE -> 0
                LineStatus.TESTING -> 1
                LineStatus.FAILED -> 2
            }
        }.thenBy { item ->
            if (item.status == LineStatus.AVAILABLE) item.elapsedMillis ?: Long.MAX_VALUE else 0L
        },
    )

/**
 * 线路页 ViewModel：
 *
 * - 进入即自动对「自定义 + SLUM + 内置」全部候选并发测速，结果渐进到达、
 *   每来一条自动按速度重排（快的在上，不可用沉底）；
 * - 点某条线路 = 切换并固定为当前线路（故障转移不再自动换线）；
 * - 「自动选择（最快）」= 解除固定并立刻切到当前最快可用线路；
 * - 自定义线路持久化到 [BaseUrlRepository.customLines]，增删后自动并入
 *   候选重新测速排序；删除当前线路时回退到已知最快可用线路并解除固定。
 */
@HiltViewModel
class LinesViewModel @Inject constructor(
    private val baseUrlRepository: BaseUrlRepository,
    private val mirrorProvider: MirrorProvider,
    private val lineSpeedTest: LineSpeedTest,
) : ViewModel() {

    private val _state = MutableStateFlow(LinesUiState())
    val state: StateFlow<LinesUiState> = _state.asStateFlow()

    /** 本轮已出的测速结果：url -> 结果。每轮测速开始时清空。 */
    private val results = HashMap<String, LineTestResult>()

    /** 当前轮候选（含当前线路，即使它不在目录里）。 */
    private var candidates: List<String> = emptyList()
    private var currentUrl: String = ""
    private var pinned: Boolean = false
    private var customLines: List<String> = emptyList()
    private var testing: Boolean = false
    private var initialized: Boolean = false
    private var testJob: Job? = null
    private var testGeneration: Int = 0

    init {
        viewModelScope.launch {
            combine(
                baseUrlRepository.baseUrl,
                baseUrlRepository.pinned,
                baseUrlRepository.customLines,
            ) { base, isPinned, custom -> Triple(base, isPinned, custom) }
                .collect { (base, isPinned, custom) ->
                    val customChanged = custom != customLines
                    currentUrl = base
                    pinned = isPinned
                    customLines = custom
                    when {
                        !initialized -> {
                            initialized = true
                            startTest()
                        }
                        // 自定义线路增删：候选集合变了，重建并重测。
                        customChanged -> startTest()
                        else -> publish()
                    }
                }
        }
    }

    /** 重新测速全部候选（自动按速度重排）。 */
    fun refresh() {
        if (initialized) startTest()
    }

    /** 手动切换到某条线路：固定为当前线路（故障转移不再自动换线）。 */
    fun switchTo(url: String) {
        viewModelScope.launch {
            runCatching { baseUrlRepository.pinBaseUrl(url) }
        }
    }

    /** 恢复自动模式：解除固定，并立刻切到当前测速结果里最快的可用线路。 */
    fun useAuto() {
        viewModelScope.launch {
            val fastest = _state.value.items
                .firstOrNull { it.status == LineStatus.AVAILABLE }
                ?.url
            if (fastest != null) {
                runCatching { baseUrlRepository.setBaseUrl(fastest) }
            }
            runCatching { baseUrlRepository.unpin() }
        }
    }

    fun onCustomInputChange(value: String) {
        _state.update { it.copy(customInput = value, inputInvalid = false) }
    }

    /** 添加自定义线路：接受裸域名或 https URL；入库后自动并入候选并重新测速排序。 */
    fun addCustomLine() {
        val normalized = BaseUrls.normalizeInput(_state.value.customInput)
        if (normalized == null) {
            _state.update { it.copy(inputInvalid = true) }
            return
        }
        _state.update { it.copy(customInput = "", inputInvalid = false) }
        viewModelScope.launch {
            runCatching { baseUrlRepository.addCustomLine(normalized) }
        }
    }

    /** 删除自定义线路；若删掉的正是当前线路，先回到已知最快可用线路并解除固定。 */
    fun removeCustomLine(url: String) {
        viewModelScope.launch {
            if (currentUrl == url) {
                val fallback = _state.value.items
                    .firstOrNull { it.status == LineStatus.AVAILABLE && it.url != url }
                    ?.url
                    ?: defaultFallback(excluding = url)
                runCatching { baseUrlRepository.setBaseUrl(fallback) }
                runCatching { baseUrlRepository.unpin() }
            }
            runCatching { baseUrlRepository.removeCustomLine(url) }
        }
    }

    private fun defaultFallback(excluding: String): String =
        (listOf(BaseUrls.DEFAULT) + BaseUrls.ZLIBRARY_MIRRORS.map { "https://$it" })
            .firstOrNull { it != excluding }
            ?: BaseUrls.DEFAULT

    private fun startTest() {
        testGeneration++
        val generation = testGeneration
        testJob?.cancel()
        testing = true
        results.clear()
        publish()
        testJob = viewModelScope.launch {
            rebuildCandidates()
            if (generation != testGeneration) return@launch
            publish()
            try {
                lineSpeedTest.test(candidates).collect { result ->
                    if (generation == testGeneration) {
                        results[result.url] = result
                        publish()
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                if (generation == testGeneration) {
                    testing = false
                    publish()
                }
            }
        }
    }

    /** 重建候选：自定义线路 + SLUM 镜像 + 内置全表；当前线路不在目录里时补在最前。 */
    private suspend fun rebuildCandidates() {
        val slum = runCatching { mirrorProvider.mirrors(SearchSource.ZLIBRARY) }
            .getOrDefault(emptyList())
        val merged = LineCatalog.merge(customLines, slum)
        val current = currentUrl
        candidates = if (current.isNotEmpty() && current !in merged) {
            listOf(current) + merged
        } else {
            merged
        }
    }

    private fun publish() {
        val customSet = customLines.toHashSet()
        // 当前线路被切到目录外（例如上次固定的是已下线的自定义线路）时也要可见。
        val urls = if (currentUrl.isNotEmpty() && currentUrl !in candidates) {
            listOf(currentUrl) + candidates
        } else {
            candidates
        }
        val items = sortLineItems(
            urls.map { url ->
                val result = results[url]
                LineItem(
                    url = url,
                    host = BaseUrls.hostOf(url),
                    custom = url in customSet,
                    isCurrent = url == currentUrl,
                    status = when {
                        result == null -> LineStatus.TESTING
                        result.available -> LineStatus.AVAILABLE
                        else -> LineStatus.FAILED
                    },
                    elapsedMillis = result?.elapsedMillis,
                    httpCode = result?.httpCode,
                )
            },
        )
        _state.update { old ->
            old.copy(
                items = items,
                currentUrl = currentUrl,
                pinned = pinned,
                testing = testing,
                doneCount = urls.count { results.containsKey(it) },
                totalCount = urls.size,
                customLines = customLines,
            )
        }
    }
}
