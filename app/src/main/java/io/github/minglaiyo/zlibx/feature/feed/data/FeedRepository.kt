package io.github.minglaiyo.zlibx.feature.feed.data

import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.core.common.BackgroundParsing
import io.github.minglaiyo.zlibx.core.network.DomainFailover
import io.github.minglaiyo.zlibx.core.network.NetworkClient
import io.github.minglaiyo.zlibx.feature.search.data.EapiBookJson
import io.github.minglaiyo.zlibx.feature.search.data.MirrorProvider
import io.github.minglaiyo.zlibx.feature.search.domain.SearchPage
import io.github.minglaiyo.zlibx.feature.search.domain.SearchSource
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 信息流页数据层。对照 Flutter 版 zlibrary_search.dart 的
 * getMostPopular / getRecently 与 feed_controller.dart 的分页规则：
 *
 * - 热门：第 1 页走 eapi 快照（`/eapi/book/most-popular`，连字符拼法
 *   是真端点，下划线拼法是历史拼写；镜像上两种各试一次），404 / 拒绝
 *   / 空列表都回退 popular 排序搜索——社区镜像常用 success:0 或空
 *   payload 回答本端点而不是 404，只认 404 会让首页空白。续页**必须**
 *   走可翻页的 popular 搜索：快照端点无视 page 参数。
 * - 最新：直接走 date 排序搜索（`/eapi/book/recently` 在真实线路上只
 *   回 success=1 空壳，插件本来就活在搜索回退上）。
 * - 一页 50 本（对齐原版 feed 的 limit=50）。
 *
 * 单例：[recentCandidateIndex] 记住的「可用候选」要跨页面存活——每个
 * ViewModel 各拿一个实例的话，每次进信息流都从空词候选重扫一遍，白付请求。
 */
@Singleton
class FeedRepository @Inject constructor(
    private val networkClient: NetworkClient,
    private val domainFailover: DomainFailover,
) {

    /**
     * 最新页当前可用的候选（页序里记住，避免每页重扫级联）。单例后会被
     * 多个页面的协程读写（解析在后台线程，见 BackgroundParsing），加
     * [Volatile]；竞争的后果只是多重扫一次候选，无害。
     */
    @Volatile internal var recentCandidateIndex: Int? = null

    /** 单测用：不启用域名故障转移（与 EapiSearchSource 的次构造同理）。 */
    constructor(networkClient: NetworkClient) : this(
        networkClient,
        DomainFailover(
            networkClient,
            networkClient.baseUrlRepository,
            object : MirrorProvider {
                override suspend fun mirrors(source: SearchSource): List<String> = emptyList()
            },
        ).also { it.enabled = false },
    )

    /**
     * 热门第 1 页：eapi 快照两种拼法各试一次，全部不行回退
     * popular 排序搜索（失败语义随最后一次尝试）。
     */
    suspend fun fetchPopularInitial(): AppResult<SearchPage> {
        for (path in POPULAR_SNAPSHOT_PATHS) {
            val raw = get(path, page = 1)
            if (raw !is AppResult.Success) continue
            // success != 1 → 换下一个拼法；success == 1 但没书也是
            // 「这个拼法不行」（社区镜像的空 payload 形态）。
            val empty = raw.value.books.isEmpty()
            if (!empty) return raw
        }
        return searchPage(order = ORDER_POPULAR, page = 1)
    }

    /** 热门续页：popular 排序搜索。 */
    suspend fun fetchPopularPage(page: Int): AppResult<SearchPage> =
        searchPage(order = ORDER_POPULAR, page = page)

    /**
     * 最新页：date 排序搜索，**候选级联**。原版路径是空词 date 搜索，
     * 但实测当前线路（bookroom.lifestyle 2026-12-15）对空词 date 搜索
     * 稳定回 success:0 "Search service temporary unavailable!"（空词
     * popular 却正常），而带语言过滤的 date 搜索可用（分页正常）。
     * 所以按候选序试到可用为止并记住，续页直接用同一候选：
     * 空词（原版路径，其他镜像可能可用）→ 中文 → 俄文 → 英文。
     */
    suspend fun fetchRecentPage(page: Int): AppResult<SearchPage> {
        recentCandidateIndex?.let { index ->
            val result = searchPage(order = ORDER_DATE, page = page, extra = RECENT_CANDIDATES[index])
            if (result is AppResult.Success && result.value.books.isNotEmpty()) {
                return result
            }
            recentCandidateIndex = null
        }
        for (index in RECENT_CANDIDATES.indices) {
            val result = searchPage(order = ORDER_DATE, page = page, extra = RECENT_CANDIDATES[index])
            if (result is AppResult.Success && result.value.books.isNotEmpty()) {
                recentCandidateIndex = index
                return result
            }
        }
        // 全部候选都没有书：返回最后一个候选的结果（成功空页或失败）。
        return searchPage(order = ORDER_DATE, page = page, extra = RECENT_CANDIDATES.last())
    }

    private suspend fun searchPage(
        order: String,
        page: Int,
        extra: Map<String, Any?> = emptyMap(),
    ): AppResult<SearchPage> {
        val raw = domainFailover.run { override ->
            networkClient.postForm(
                urlOrPath = "/eapi/book/search",
                fields = mapOf(
                    "page" to page,
                    "limit" to PAGE_SIZE,
                    "order" to order,
                ) + extra,
                headers = mapOf("source" to "android"),
                parse = { it },
                baseUrlOverride = override,
            )
        }
        return when (raw) {
            is AppResult.Success -> BackgroundParsing.run { EapiBookJson.parseSearchResponse(raw.value, page) }
            is AppResult.Failure -> raw
        }
    }

    private suspend fun get(path: String, page: Int): AppResult<SearchPage> {
        val raw = domainFailover.run { override ->
            networkClient.get(
                urlOrPath = "$path?page=$page",
                headers = mapOf("source" to "android"),
                parse = { it },
                baseUrlOverride = override,
            )
        }
        return when (raw) {
            is AppResult.Success -> BackgroundParsing.run { EapiBookJson.parseSearchResponse(raw.value, page) }
            is AppResult.Failure -> raw
        }
    }

    companion object {
        /** 与原版 feed 的 limit=50 对齐。 */
        const val PAGE_SIZE: Int = 50

        /** 快照端点的两种拼法（真端点是连字符，下划线是历史拼写）。 */
        internal val POPULAR_SNAPSHOT_PATHS: List<String> = listOf(
            "/eapi/book/most-popular",
            "/eapi/book/most_popular",
        )

        const val ORDER_POPULAR: String = "popular"
        const val ORDER_DATE: String = "date"

        /**
         * 最新页 date 搜索的候选过滤器（空词 → 依次带语言过滤）。
         * 单语言能用、多语言组合视线路索引健康度时好时坏，所以候选
         * 全是单语言；按中文用户的使用面排序。
         */
        internal val RECENT_CANDIDATES: List<Map<String, Any?>> = listOf(
            emptyMap(),
            mapOf("languages" to listOf("chinese")),
            mapOf("languages" to listOf("russian")),
            mapOf("languages" to listOf("english")),
        )
    }
}

