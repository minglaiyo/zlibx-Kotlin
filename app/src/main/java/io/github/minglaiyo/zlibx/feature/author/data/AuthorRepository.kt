package io.github.minglaiyo.zlibx.feature.author.data

import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.core.common.BackgroundParsing
import io.github.minglaiyo.zlibx.core.network.DomainFailover
import io.github.minglaiyo.zlibx.core.network.NetworkClient
import io.github.minglaiyo.zlibx.feature.search.domain.SearchBook
import io.github.minglaiyo.zlibx.feature.search.domain.SearchSource
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.net.URLEncoder
import javax.inject.Inject

/** 作者聚合页的一本书（复用 SearchBook，source=ZL）。 */
typealias AuthorBook = SearchBook

/**
 * 作者聚合页数据层（方案 F2）：`GET /author/{name}?page=N` 的 HTML，
 * 解析 `z-bookcard` 列表（与分类页同构，对照 flutter category.dart）。
 * 不持久化缓存，每次打开重新拉。
 *
 * 页面常有浏览器验证墙——此时返回 CLIENT 错，UI 提供"按作者名搜索"
 * 兜底（z 站字段搜索命中率稳定）。
 */
class AuthorRepository @Inject constructor(
    private val networkClient: NetworkClient,
    private val domainFailover: DomainFailover,
) {

    suspend fun fetch(author: String, page: Int = 1): AppResult<AuthorPage> {
        val encoded = URLEncoder.encode(author, "UTF-8")
        val path = "/author/$encoded?page=$page"
        val raw = domainFailover.run { override ->
            networkClient.getHtml(
                urlOrPath = path,
                headers = mapOf("source" to "android", "Accept" to "text/html"),
                baseUrlOverride = override,
            )
        }
        val html = when (raw) {
            is AppResult.Success -> raw.value
            is AppResult.Failure -> return raw
        }
        // Jsoup 解析、整页转小写都是 CPU 工作，放后台线程。
        val books = BackgroundParsing.runCatching { parseAuthorPage(html, BASE_PLACEHOLDER) }
            .getOrElse { return AppResult.Failure(AppError.Parse(it.message)) }
        if (books.isEmpty() && BackgroundParsing.run { looksLikeChallenge(html) }) {
            return AppResult.Failure(
                AppError.Network(io.github.minglaiyo.zlibx.core.common.NetworkKind.CLIENT, message = "challenge"),
            )
        }
        return AppResult.Success(AuthorPage(books = books, hasMore = books.size >= PAGE_SIZE))
    }

    /** 用真实 baseUrl 重解析封面相对路径（fetch 里用占位，UI 层再解析）。 */
    fun resolveCover(cover: String?): String? {
        if (cover == null || cover.startsWith("http") || cover.startsWith("//")) return cover
        // 封面解析在解析时已完成（相对路径拼 base），这里保留 no-op 兼容。
        return cover
    }

    private fun parseAuthorPage(html: String, baseUrl: String): List<AuthorBook> {
        val doc = Jsoup.parse(html)
        val cards = doc.select("z-bookcard")
        val out = mutableListOf<AuthorBook>()
        for (card in cards) {
            val book = parseCard(card, baseUrl) ?: continue
            out.add(book)
        }
        return out
    }

    private fun parseCard(card: Element, baseUrl: String): AuthorBook? {
        val termshash = card.attr("termshash").trim()
        if (termshash.isEmpty() && card.hasClass("fit")) return null
        val id = card.attr("id").trim().toLongOrNull() ?: return null
        val href = card.attr("href").trim()
        val hash = hashFromHref(href) ?: return null
        val img = card.selectFirst("img")
        val coverRaw = img?.attr("data-src")?.takeIf { it.isNotBlank() }
            ?: img?.attr("src")?.takeIf { it.isNotBlank() }
        val cover = coverRaw?.let { resolveCardUrl(it, baseUrl) }
        val title = card.selectFirst("div[slot=title]")?.text()?.trim().orEmpty()
        if (title.isEmpty()) return null
        val author = card.selectFirst("div[slot=author]")?.text()?.trim()
        return AuthorBook(
            id = id.toString(),
            title = title,
            author = author?.ifEmpty { null },
            coverUrl = cover,
            hash = hash,
            detailLink = href.ifEmpty { null },
            source = SearchSource.ZLIBRARY,
        )
    }

    private fun hashFromHref(href: String): String? {
        val segs = href.substringBefore("?").trim('/').split('/')
        return if (segs.size >= 2 && segs[0] == "book") segs[1].ifEmpty { null } else null
    }

    private fun resolveCardUrl(raw: String, baseUrl: String): String = when {
        raw.startsWith("http://") || raw.startsWith("https://") -> raw
        raw.startsWith("//") -> "https:$raw"
        raw.startsWith("/") -> baseUrl + raw
        else -> raw
    }

    private fun looksLikeChallenge(html: String): Boolean {
        val lower = html.lowercase()
        return lower.contains("challenge") ||
            lower.contains("are you a human") ||
            lower.contains("captcha") ||
            lower.contains("cf-challenge")
    }

    data class AuthorPage(
        val books: List<AuthorBook>,
        val hasMore: Boolean,
    )

    companion object {
        const val PAGE_SIZE = 50
        // 封面多为绝对 URL 或 // 协议相对；相对路径用占位（解析时基本用不到）。
        private const val BASE_PLACEHOLDER = "https://z-library.sk"
    }
}
