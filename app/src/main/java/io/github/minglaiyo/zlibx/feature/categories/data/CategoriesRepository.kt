package io.github.minglaiyo.zlibx.feature.categories.data

import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.core.common.BackgroundParsing
import io.github.minglaiyo.zlibx.core.network.DomainFailover
import io.github.minglaiyo.zlibx.core.network.NetworkClient
import io.github.minglaiyo.zlibx.feature.booklist.data.BooklistDetailRepository
import io.github.minglaiyo.zlibx.feature.search.domain.SearchBook
import kotlinx.coroutines.flow.first
import org.jsoup.Jsoup
import javax.inject.Inject

/** 分类目录树的一个链接节点（父级没有 slug，子级带 slug 和书量计数）。 */
data class CategoryLink(
    val id: Int,
    /** 子级的 slug（`/category/{id}/{slug}`）；父级为 null。 */
    val slug: String? = null,
    val name: String,
    /** 子级链接文本里带的藏书计数（"(23282)"）；解析不出为 null。 */
    val count: Int? = null,
)

/** 分类目录树的一个分组：顶级分类 + 它的子分类。 */
data class CategoryGroup(
    val parent: CategoryLink,
    val children: List<CategoryLink>,
)

/** 分类浏览页的一页书。 */
data class CategoryBooksPage(
    val books: List<SearchBook>,
    val hasMore: Boolean,
)

/**
 * 分类目录与分类浏览的数据层，对照原版 category_repository.dart：
 *
 * - 目录：站点 `/categories` 页 HTML。文档顺序即树序——裸 `/category/{id}`
 *   链接开新组（顶级分类），紧跟的 `/category/{id}/{slug}` 链接（文本带
 *   "(计数)"）挂进最近的组；裸链接之前的导航杂项全部跳过。
 * - 分类书页：`/category/{id}?page=N` 的 HTML 路由（z-bookcard 卡片，
 *   解析复用书单详情的同款解析器）；总页数来自内联脚本
 *   `pagerOptions.pagesTotal`，缺失时用满页启发。
 */
class CategoriesRepository @Inject constructor(
    private val networkClient: NetworkClient,
    private val domainFailover: DomainFailover,
) {

    suspend fun fetchDirectory(): AppResult<List<CategoryGroup>> {
        val html = when (val raw = getHtml(CATEGORIES_PATH)) {
            is AppResult.Success -> raw.value
            is AppResult.Failure -> return raw
        }
        // Jsoup 解析是 CPU 工作，放后台线程。
        return AppResult.Success(BackgroundParsing.run { parseDirectory(html) })
    }

    suspend fun fetchCategoryBooks(categoryId: Int, page: Int): AppResult<CategoryBooksPage> {
        val html = when (val raw = getHtml("/category/$categoryId?page=$page")) {
            is AppResult.Success -> raw.value
            is AppResult.Failure -> return raw
        }
        // 挑战页判定（整页转小写）与 Jsoup 解析都是 CPU 工作，放后台线程。
        if (BackgroundParsing.run { looksLikeChallenge(html) }) {
            return AppResult.Failure(
                AppError.Network(
                    kind = io.github.minglaiyo.zlibx.core.common.NetworkKind.CLIENT,
                    message = "browser check page",
                ),
            )
        }
        val baseUrl = currentBase()
        val parsed = BackgroundParsing.runCatching {
            val doc = Jsoup.parse(html)
            val books = BooklistDetailRepository.parseDetailBooks(doc, baseUrl)
            val totalPages = PAGES_TOTAL.find(html)?.groupValues?.get(1)?.toIntOrNull()
            val hasMore = if (totalPages != null && totalPages > 0) {
                page < totalPages
            } else {
                books.size >= PAGE_SIZE_FALLBACK
            }
            CategoryBooksPage(books = books, hasMore = hasMore)
        }.getOrElse {
            return AppResult.Failure(AppError.Parse(it.message ?: "category parse failed"))
        }
        return AppResult.Success(parsed)
    }

    private suspend fun getHtml(path: String): AppResult<String> = domainFailover.run { override ->
        networkClient.getHtml(
            urlOrPath = path,
            headers = mapOf("source" to "android", "Accept" to "text/html"),
            baseUrlOverride = override,
        )
    }

    private suspend fun currentBase(): String =
        runCatching { networkClient.baseUrlRepository.baseUrl.first() }
            .getOrDefault("https://z-library.sk")

    private fun looksLikeChallenge(html: String): Boolean {
        val lower = html.lowercase()
        return lower.contains("checking your browser") ||
            lower.contains("ddos-guard") ||
            lower.contains("cf-challenge") ||
            lower.contains("just a moment") ||
            lower.contains("attention required")
    }

    companion object {
        const val CATEGORIES_PATH: String = "/categories"

        /** `/categories` 页解析成树（纯函数，便于单测）。文档顺序即树序。 */
        internal fun parseDirectory(html: String): List<CategoryGroup> {
            val doc = Jsoup.parse(html)
            val groups = mutableListOf<CategoryGroup>()
            var currentParent: CategoryLink? = null
            var currentChildren: MutableList<CategoryLink>? = null
            for (a in doc.select("a[href]")) {
                val match = LINK_PATTERN.matchEntire(a.attr("href").trim()) ?: continue
                val id = match.groupValues[1].toIntOrNull() ?: continue
                val text = a.text().trim()
                if (text.isEmpty()) continue
                var name = text
                var count: Int? = null
                val countMatch = COUNT_PATTERN.find(text)
                if (countMatch != null) {
                    count = countMatch.groupValues[1].toIntOrNull()
                    name = text.substring(0, countMatch.range.first).trim()
                }
                if (name.isEmpty()) continue
                val slug = match.groupValues[2].ifEmpty { null }
                if (slug == null) {
                    // 父级。同一父链接在页内可能重复出现（吸顶导航等）：跳过。
                    if (currentParent?.id == id) continue
                    val parent = CategoryLink(id = id, name = name, count = count)
                    val children = mutableListOf<CategoryLink>()
                    groups.add(CategoryGroup(parent, children))
                    currentParent = parent
                    currentChildren = children
                } else {
                    // 子级挂最近的父级组；父级未出现（导航杂项）时丢弃。
                    (currentChildren ?: continue).add(
                        CategoryLink(id = id, slug = slug, name = name, count = count),
                    )
                }
            }
            return groups
        }

        /** 裸 `/category/{id}` 或带 slug 的 `/category/{id}/{slug}`（尾部可带 / 或 ?）。 */
        internal val LINK_PATTERN = Regex("""^/category/(\d+)(?:/([^/?#]+))?[/?#]?$""")

        /** 链接文本尾部的藏书计数。 */
        internal val COUNT_PATTERN = Regex("""\((\d+)\)\s*$""")

        /** 分类页内联脚本的总页数。 */
        internal val PAGES_TOTAL = Regex("""pagesTotal\s*:\s*(\d+)""")

        /** 总页数缺失时的满页启发值。 */
        const val PAGE_SIZE_FALLBACK: Int = 20
    }
}
