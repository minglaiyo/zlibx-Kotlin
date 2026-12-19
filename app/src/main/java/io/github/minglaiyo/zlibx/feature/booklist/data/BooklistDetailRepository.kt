package io.github.minglaiyo.zlibx.feature.booklist.data

import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.core.common.BackgroundParsing
import io.github.minglaiyo.zlibx.core.common.NetworkKind
import io.github.minglaiyo.zlibx.core.network.DomainFailover
import io.github.minglaiyo.zlibx.core.network.NetworkClient
import io.github.minglaiyo.zlibx.feature.search.data.EapiBookJson
import io.github.minglaiyo.zlibx.feature.search.domain.SearchBook
import io.github.minglaiyo.zlibx.feature.search.domain.SearchSource
import kotlinx.coroutines.flow.first
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import javax.inject.Inject

/**
 * 书单详情（只读）数据层。对照原版 zlibrary_booklists.dart：
 *
 * - 第 1 页来自书单详情页 HTML（`/booklist/{id}/{hash}/{slug}.html`，
 *   服务端已渲染 `.readlist-view` 里的 `<z-bookcard>`）；JSON 端点对
 *   page 1 返回 "Requested page not found"。
 * - 第 2 页起：`GET /papi/booklist/{id}/get-books/{page}`，响应
 *   `{books:[{book:{...}}], pagination:{total_pages}}`。
 */
class BooklistDetailRepository @Inject constructor(
    private val networkClient: NetworkClient,
    private val domainFailover: DomainFailover,
) {

    suspend fun fetchFirstPage(url: String): AppResult<BooklistBooksPage> {
        val path = pagePath(url)
        if (!path.startsWith("/booklist/")) {
            return AppResult.Failure(AppError.Parse("bad booklist url"))
        }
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
        // 挑战页判定（整页转小写）与 Jsoup 解析都是 CPU 工作，放后台线程。
        if (BackgroundParsing.run { looksLikeChallenge(html) }) {
            return AppResult.Failure(AppError.Network(NetworkKind.CLIENT, message = "browser check page"))
        }
        val baseUrl = currentBase()
        val books = BackgroundParsing.runCatching {
            parseDetailBooks(Jsoup.parse(html), baseUrl)
        }.getOrElse {
            return AppResult.Failure(AppError.Parse(it.message))
        }
        return AppResult.Success(BooklistBooksPage(books = books, hasMore = books.size >= PAGE_SIZE))
    }

    suspend fun fetchPage(booklistId: String, page: Int): AppResult<BooklistBooksPage> {
        val raw = domainFailover.run { override ->
            networkClient.get(
                urlOrPath = "/papi/booklist/$booklistId/get-books/$page",
                headers = mapOf("source" to "android"),
                parse = { it },
                baseUrlOverride = override,
            )
        }
        val body = when (raw) {
            is AppResult.Success -> raw.value
            is AppResult.Failure -> return raw
        }
        val json = BackgroundParsing.runCatching { JSONObject(body) }.getOrElse {
            return AppResult.Failure(AppError.Parse(it.message ?: "bad json"))
        }
        if (!isSuccess(json)) {
            val msg = json.optString("error").trim().ifEmpty { json.optString("message").trim() }
            return AppResult.Failure(
                AppError.Network(NetworkKind.CLIENT, message = msg.ifEmpty { "booklist failed" }),
            )
        }
        val list = json.optJSONArray("books")
            ?: return AppResult.Failure(AppError.Parse("booklist response had no books"))
        val baseUrl = currentBase()
        // 整页书的解析是 CPU 工作，放后台线程。
        val books = BackgroundParsing.run {
            ArrayList<SearchBook>(list.length()).apply {
                for (i in 0 until list.length()) {
                    val entry = list.optJSONObject(i) ?: continue
                    val inner = entry.optJSONObject("book") ?: continue
                    add(normalizeBook(EapiBookJson.parseBook(inner), baseUrl))
                }
            }
        }
        val pagination = json.optJSONObject("pagination")
        val totalPages = if (pagination != null) {
            pagination.optInt("total_pages", 1)
        } else {
            // 部分线路 papi 响应不带 pagination：满页视为还有下一页。
            if (books.size >= PAGE_SIZE) page + 1 else page
        }
        return AppResult.Success(
            BooklistBooksPage(books = books, hasMore = page < totalPages),
        )
    }

    private suspend fun currentBase(): String =
        runCatching { networkClient.baseUrlRepository.baseUrl.first() }
            .getOrDefault("https://z-library.sk")

    private fun pagePath(url: String): String {
        val trimmed = url.trim()
        if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) {
            return if (trimmed.startsWith("/")) trimmed else "/$trimmed"
        }
        return runCatching { android.net.Uri.parse(trimmed).encodedPath.orEmpty() }.getOrDefault("")
    }

    private fun looksLikeChallenge(html: String): Boolean {
        val lower = html.lowercase()
        return lower.contains("checking your browser") ||
            lower.contains("ddos-guard") ||
            lower.contains("cf-challenge") ||
            lower.contains("just a moment") ||
            lower.contains("attention required")
    }

    private fun isSuccess(json: JSONObject): Boolean {
        if (!json.has("success") || json.isNull("success")) return true
        return when (val s = json.opt("success")) {
            is Boolean -> s
            is Number -> s.toInt() != 0
            else -> s.toString() == "1" || s.toString().equals("true", ignoreCase = true)
        }
    }

    companion object {
        /** 原版分页启发值（每页 20 本）。 */
        const val PAGE_SIZE = 20

        private val HREF_HASH_REGEX = Regex("/book/([^/]+)")

        fun parseDetailBooks(doc: org.jsoup.nodes.Document, baseUrl: String): List<SearchBook> {
            val view = doc.selectFirst(".readlist-view")
            val cards = if (view != null) view.select("z-bookcard") else doc.select("z-bookcard")
            val out = mutableListOf<SearchBook>()
            val seen = HashSet<String>()
            for (card in cards) {
                val book = parseCard(card, baseUrl) ?: continue
                if (seen.add(book.id)) out.add(book)
            }
            return out
        }

        private fun parseCard(card: Element, baseUrl: String): SearchBook? {
            if (card.attr("deleted").trim() == "1") return null
            val id = card.attr("id").trim().toLongOrNull() ?: return null
            val href = card.attr("href").trim()
            val hash = HREF_HASH_REGEX.find(href)?.groupValues?.getOrNull(1)?.takeIf { it.isNotEmpty() }
            val img = card.selectFirst("img")
            val coverRaw = img?.attr("data-src")?.trim()?.ifEmpty { null }
                ?: img?.attr("src")?.trim()?.ifEmpty { null }
            val title = card.selectFirst("div[slot=title]")?.text()?.trim().orEmpty()
            if (title.isEmpty()) return null
            val author = card.selectFirst("div[slot=author]")?.text()?.trim()?.ifEmpty { null }
            return SearchBook(
                id = id.toString(),
                title = title,
                author = author,
                publisher = card.attr("publisher").trim().ifEmpty { null },
                year = card.attr("year").trim().toIntOrNull(),
                language = card.attr("language").trim().ifEmpty { null },
                format = card.attr("extension").trim().lowercase().ifEmpty { null },
                sizeText = card.attr("filesize").trim().ifEmpty { null },
                coverUrl = resolveUrl(coverRaw, baseUrl),
                hash = hash,
                detailLink = href.ifEmpty { null },
                interestScore = card.attr("rating").trim().toDoubleOrNull(),
                source = SearchSource.ZLIBRARY,
            )
        }

        private fun normalizeBook(book: SearchBook, baseUrl: String): SearchBook {
            val cover = resolveUrl(book.coverUrl, baseUrl)
            return if (cover == book.coverUrl) book else book.copy(coverUrl = cover)
        }

        private fun resolveUrl(raw: String?, baseUrl: String): String? {
            if (raw.isNullOrBlank()) return null
            return when {
                raw.startsWith("http://") || raw.startsWith("https://") -> raw
                raw.startsWith("//") -> "https:$raw"
                raw.startsWith("/") -> baseUrl.trimEnd('/') + raw
                else -> raw
            }
        }
    }

    data class BooklistBooksPage(
        val books: List<SearchBook>,
        val hasMore: Boolean,
    )
}
