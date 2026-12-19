package io.github.minglaiyo.zlibx.feature.feed.data

import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.core.common.BackgroundParsing
import io.github.minglaiyo.zlibx.core.network.DomainFailover
import io.github.minglaiyo.zlibx.core.network.NetworkClient
import io.github.minglaiyo.zlibx.feature.feed.domain.FeedDedupRules
import io.github.minglaiyo.zlibx.feature.search.data.MirrorProvider
import io.github.minglaiyo.zlibx.feature.search.domain.SearchBook
import io.github.minglaiyo.zlibx.feature.search.domain.SearchSource
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random

/**
 * 随机推送流。对照 Flutter 版 lib/providers/home_feed_provider.dart 的
 * fetchRandomFeedBatch：
 *
 * - 两级抽分类：先在 39 个一级门类里均匀挑，再在「它自己 + 它的子类」
 *   里均匀挑（见 [pickRandomCategoryId]——直接从 841 个里均匀抽会被
 *   子类多的大门类压过概率）。
 * - 页码窗口 [RANDOM_FEED_PAGE_WINDOW]：只在分类前 30 页里抽（一页约 50
 *   本 ≈ 1500 本的面）；深页越往后越冷门还慢，不值得。
 * - 一个分类取满 [RANDOM_FEED_TARGET] 本：未知总页数先探第 1 页（顺便
 *   解析 `pagerOptions.pagesTotal`，本会话记住），已知就直接抽随机页；
 *   不够时顺取下一页补，最多 [RANDOM_FEED_MAX_FETCHES] 次请求；分类空则
 *   换分类重试，最多 [RANDOM_FEED_MAX_CATEGORY_ATTEMPTS] 个。
 * - 分类页是 HTML（`/category/{id}?page=N`），走 getHtml（浏览器验证
 *   墙自动求解），解析 `#searchResultBox` 的 `z-bookcard`——与作者页/
 *   书单页同构。
 */
@Singleton
class RandomFeedRepository @Inject constructor(
    private val networkClient: NetworkClient,
    private val domainFailover: DomainFailover,
    private val shownHistory: FeedShownHistory,
) {

    /** 单测用：不启用域名故障转移（与 EapiSearchSource 的次构造同理）。 */
    constructor(
        networkClient: NetworkClient,
        shownHistory: FeedShownHistory,
    ) : this(
        networkClient = networkClient,
        domainFailover = DomainFailover(
            networkClient,
            networkClient.baseUrlRepository,
            object : MirrorProvider {
                override suspend fun mirrors(source: SearchSource): List<String> = emptyList()
            },
        ).also { it.enabled = false },
        shownHistory = shownHistory,
    )

    /** 随机源可注入（单测复现抽样序列）。 */
    internal var random: Random = Random.Default

    /**
     * 本会话各分类的总页数：同分类再抽中可省第 1 页探针。单例会被多个
     * 协程并发读写（首页首批、上滑加载、重抽），用线程安全容器。
     */
    private val categoryTotalPages = ConcurrentHashMap<Int, Int>()

    /**
     * 取一批随机书。[excludeIds] 是要跳过的书 id（疲劳名单 + 收藏）；
     * 凑不满时用排除名单里的补齐（原版 pickUnseen：去重永不抽空）。
     * 全部分类都空 → Success(emptyList())（合法空态，不报错）；首个
     * 请求失败 → 原样透传 Failure。
     */
    suspend fun fetchBatch(excludeIds: Set<String>): AppResult<List<SearchBook>> {
        for (attempt in 0 until RANDOM_FEED_MAX_CATEGORY_ATTEMPTS) {
            val categoryId = pickRandomCategoryId(random)
            when (val result = fetchCategoryBooks(categoryId, excludeIds)) {
                is AppResult.Success ->
                    if (result.value.isNotEmpty()) return result
                is AppResult.Failure -> return result
            }
        }
        return AppResult.Success(emptyList())
    }

    /** 从一个分类取书：探页 → 随机页 → 顺页补满。 */
    private suspend fun fetchCategoryBooks(
        categoryId: Int,
        excludeIds: Set<String>,
    ): AppResult<List<SearchBook>> {
        val fetched = mutableListOf<SearchBook>()
        var fetches = 0
        var lastPage = 0
        while (fetched.size < RANDOM_FEED_TARGET && fetches <= RANDOM_FEED_MAX_FETCHES) {
            val page = when {
                // 已知总页数：第一批就抽随机页（窗口 1..min(total,30)）。
                fetches == 0 && categoryTotalPages.containsKey(categoryId) ->
                    pickRandomPage(random, categoryTotalPages.getValue(categoryId))
                // 未知总页数：第 1 页当探针（顺带解析 pagesTotal）。
                fetches == 0 -> 1
                // 补页：顺取下一页。
                else -> lastPage + 1
            }
            when (val result = fetchCategoryPage(categoryId, page)) {
                is AppResult.Success -> {
                    if (!categoryTotalPages.containsKey(categoryId)) {
                        categoryTotalPages[categoryId] =
                            result.value.totalPages ?: maxOf(result.value.books.size, 1)
                    }
                    fetched += result.value.books
                    if (result.value.books.isEmpty()) break
                }
                is AppResult.Failure ->
                    // 探页/首抽失败即失败；补页失败就用已有的凑数。
                    if (fetched.isEmpty()) return result else break
            }
            lastPage = page
            fetches++
        }
        // 去重（页间可能重叠；同一本书的多个格式是不同 id 的条目），
        // 再跳过排除名单，不足用看过的补。
        val deduped = FeedDedupRules.dedupe(fetched)
        val unseen = deduped.filter { it.id !in excludeIds }
        val recycled = deduped.filter { it.id in excludeIds }
        return AppResult.Success((unseen + recycled).take(RANDOM_FEED_TARGET))
    }

    private suspend fun fetchCategoryPage(
        categoryId: Int,
        page: Int,
    ): AppResult<CategoryPageBooks> {
        val raw = domainFailover.run { override ->
            networkClient.getHtml(
                urlOrPath = "/category/$categoryId?page=$page",
                headers = mapOf("source" to "android", "Accept" to "text/html"),
                baseUrlOverride = override,
            )
        }
        val html = when (raw) {
            is AppResult.Success -> raw.value
            is AppResult.Failure -> return raw
        }
        // Jsoup 解析是 CPU 工作，放后台线程。
        return BackgroundParsing.runCatching { parseCategoryPage(html) }
            .fold(
                onSuccess = { AppResult.Success(it) },
                onFailure = { AppResult.Failure(AppError.Parse(it.message)) },
            )
    }

}

/** 一批的目标本数（对齐原版 target=50）。 */
internal const val RANDOM_FEED_TARGET: Int = 50

/** 页码窗口（原版 kRandomPageWindow）。 */
internal const val RANDOM_FEED_PAGE_WINDOW: Int = 30

/** 单个分类的取页上限（探针页 + 补页）。 */
internal const val RANDOM_FEED_MAX_FETCHES: Int = 3

/** 分类空时最多换几个分类。 */
internal const val RANDOM_FEED_MAX_CATEGORY_ATTEMPTS: Int = 3

/** 一页分类书 + 解析到的总页数（页面没内联 pagerOptions 时为 null）。 */
data class CategoryPageBooks(
    val books: List<SearchBook>,
    val totalPages: Int?,
)

/**
 * 两级抽分类：先在一级门类里均匀挑，再在「它自己 + 它的子类」里均匀挑。
 * 对齐原版 pickRandomCategoryId。
 */
internal fun pickRandomCategoryId(random: Random): Int {
    val top = TOP_CATEGORY_IDS[random.nextInt(TOP_CATEGORY_IDS.size)]
    val candidates = BOOK_CATEGORY_PARENTS.entries
        .filter { it.value == top }
        .map { it.key }
        .toMutableList()
        .apply { add(top) }
        .sorted()
    return candidates[random.nextInt(candidates.size)]
}

/** 页码：在 1..min(totalPages, PAGE_WINDOW) 里均匀抽一个（原版同款）。 */
internal fun pickRandomPage(random: Random, totalPages: Int): Int {
    val span = (totalPages.takeIf { it >= 1 } ?: 1).coerceAtMost(RANDOM_FEED_PAGE_WINDOW)
    return 1 + random.nextInt(span)
}

/**
 * 解析 `/category/{id}` 页：卡片在 `#searchResultBox .book-item >
 * z-bookcard`（跳过 hidden 与 counter=0 的模板），总页数从内联
 * `pagerOptions.pagesTotal` 正则提取。对照 Flutter category.dart。
 */
internal fun parseCategoryPage(html: String): CategoryPageBooks {
    val doc = Jsoup.parse(html)
    val box = doc.selectFirst("#searchResultBox")
    val cards = mutableListOf<Element>()
    if (box != null) {
        for (item in box.select(".book-item")) {
            if (item.hasAttr("hidden")) continue
            if (item.selectFirst(".counter")?.text()?.trim() == "0") continue
            item.selectFirst("z-bookcard")?.let { cards.add(it) }
        }
    } else {
        cards.addAll(doc.select("z-bookcard"))
    }
    val books = cards.mapNotNull { card ->
        val termshash = card.attr("termshash").trim()
        if (termshash.isEmpty() && card.hasClass("fit")) return@mapNotNull null
        parseCategoryCard(card)
    }
    val totalPages = Regex("pagesTotal\\s*:\\s*(\\d+)")
        .find(html)?.groupValues?.get(1)?.toIntOrNull()
    return CategoryPageBooks(books = books, totalPages = totalPages)
}

/** z-bookcard → SearchBook（与 AuthorRepository.parseCard 同构）。 */
internal fun parseCategoryCard(card: Element): SearchBook? {
    val id = card.attr("id").trim().toLongOrNull() ?: return null
    val href = card.attr("href").trim()
    val hash = href.substringBefore("?").trim('/').split('/')
        .takeIf { it.size >= 2 && it[0] == "book" }?.get(1)?.ifEmpty { null }
        ?: return null
    val img = card.selectFirst("img")
    val coverRaw = img?.attr("data-src")?.takeIf { it.isNotBlank() }
        ?: img?.attr("src")?.takeIf { it.isNotBlank() }
    val title = card.selectFirst("div[slot=title]")?.text()?.trim().orEmpty()
    if (title.isEmpty()) return null
    val author = card.selectFirst("div[slot=author]")?.text()?.trim()
    val year = card.attr("year").trim().toIntOrNull()
    val extension = card.attr("extension").trim().lowercase().ifEmpty { null }
    return SearchBook(
        id = id.toString(),
        title = title,
        author = author?.ifEmpty { null },
        year = year,
        format = extension,
        coverUrl = coverRaw,
        hash = hash,
        detailLink = href.ifEmpty { null },
        source = SearchSource.ZLIBRARY,
    )
}

/**
 * 疲劳名单（会话级单例，内存不落盘）：随机推送最近展示过的书 id，
 * 下一批抽样跳过它们——对齐原版 RandomFeedHistory（原版落盘，这里
 * 先做会话级，轻量起步）。展示后记入，容量上限环形淘汰。
 */
@Singleton
class FeedShownHistory @Inject constructor() {
    private val shown = LinkedHashSet<String>()

    @Synchronized
    fun recordShown(ids: Collection<String>) {
        ids.forEach {
            shown.remove(it) // LinkedHashSet：重插保最新
            shown.add(it)
        }
        while (shown.size > MAX_ENTRIES) {
            shown.remove(shown.first())
        }
    }

    @Synchronized
    fun readSnapshot(): Set<String> = shown.toSet()

    @Synchronized
    fun clear() = shown.clear()

    companion object {
        const val MAX_ENTRIES: Int = 500
    }
}
