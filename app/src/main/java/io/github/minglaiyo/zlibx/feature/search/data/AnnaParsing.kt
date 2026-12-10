package io.github.minglaiyo.zlibx.feature.search.data

import io.github.minglaiyo.zlibx.feature.search.domain.SearchBook
import io.github.minglaiyo.zlibx.feature.search.domain.SearchSource
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.net.URI
import java.net.URLEncoder
import java.util.Locale

/**
 * Anna's Archive 搜索解析。照搬 Flutter 版 lib/core/annas_archive.dart
 * 的 `ArchiveParsing`（`package:html` 选择器按 jsoup 1:1 翻译）：
 *
 * - 容器 `div.flex.pt-3.pb-3.border-b`；没有容器时退到所有
 *   `a[href*="/md5/"]`，按最近的父 div 去重。
 * - 标题链接是 `a.js-vim-focus`（Flutter 写的是
 *   `a.line-clamp-[3].js-vim-focus`；同一元素，这里不用带方括号
 *   的转义选择器）。
 * - 作者/出版社是标题链接后的两个 `/search?q=` 兄弟链接（按文档顺序）；
 *   作者文本含 `icon-` 时跳过第一个词。
 * - info 取 `div.text-gray-800` 的可见文本（去掉 script/style）；
 *   空作者/出版社变 `"unknown"`，缺失则保持 null。
 * - 格式按词边界在 info 里匹配已知格式，未知默认 `epub`。
 *
 * 与 Flutter 的两处有意偏差：
 * - 字段词（`author:"…"`) 之间用 `+` 而不用裸空格拼：OkHttp
 *   拒收含裸空格的 URL，`+` 在查询串里与 Dart 经 Dio 发出的
 *   `%20` 等价。
 * - `URLEncoder.encode`（空格变 `+`）与 Dart 的
 *   `Uri.encodeQueryComponent`（空格变 `+`）在个别保留字符的
 *   转义上可能有差异。
 */
object AnnaParsing {

    data class AnnaBook(
        val title: String,
        val author: String?,
        val publisher: String?,
        val md5: String,
        val link: String,
        val thumbnail: String?,
        val info: String,
    )

    private val KNOWN_FORMATS = listOf(
        "pdf", "epub", "mobi", "azw3", "fb2", "djvu",
        "cbz", "cbr", "txt", "rtf", "doc", "docx", "lit", "chm",
    )

    private val FORMAT_MATCHERS = KNOWN_FORMATS.associateWith { format ->
        Regex("\\b${Regex.escape(format)}\\b")
    }

    /** cleanText 去掉的 emoji 区间（与 Flutter 的五个 RegExp 相同）。 */
    private val EMOJI_RANGES = listOf(
        0x1F300..0x1F9FF,
        0x2600..0x26FF,
        0x2700..0x27BF,
        0x1F600..0x1F64F,
        0x1F680..0x1F6FF,
    )

    private val WHITESPACE_REGEX = Regex("\\s+")

    private val TITLE_REGEX =
        Regex("<title[^>]*>([^<]*)</title>", RegexOption.IGNORE_CASE)

    private val CHALLENGE_TITLES = listOf(
        "just a moment",
        "ddos-guard",
        "checking your browser",
        "attention required",
    )

    private val CHALLENGE_HARD_MARKERS = listOf(
        "cf-browser-verification",
        "cf-challenge-running",
        "/cdn-cgi/challenge-platform/",
        "check.ddos-guard.net",
        "data-ddg-origin",
        "__ddg",
    )

    private val CHALLENGE_SOFT_MARKERS = listOf(
        "checking your browser",
        "enable javascript and cookies",
        "needs to review the security of your connection",
        "verifying you are human",
        "browser check",
        "security check",
    )

    /** 阶段 2 只用无过滤器的简单分支；过滤参数是后续阶段的入口。 */
    fun buildSearchUrl(
        baseUrl: String,
        query: String,
        page: Int = 1,
        author: String = "",
        publisher: String = "",
    ): String {
        val fieldTerms = StringBuilder()
        if (author.trim().isNotEmpty()) {
            fieldTerms.append("author:%22")
                .append(encode(author.trim()))
                .append("%22+")
        }
        if (publisher.trim().isNotEmpty()) {
            fieldTerms.append("publisher:%22")
                .append(encode(publisher.trim()))
                .append("%22+")
        }
        val encodedQuery = fieldTerms.toString() + encode(query.trim())
        val pageParam = if (page > 1) "&page=$page" else ""
        return "$baseUrl/search?q=$encodedQuery$pageParam"
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    fun parseSearchResults(
        html: String,
        baseUrl: String,
        fileType: String = "",
    ): List<AnnaBook> {
        val document = Jsoup.parse(html)
        var containers = document.select("div.flex.pt-3.pb-3.border-b")
        if (containers.isEmpty()) {
            val seen = LinkedHashSet<Element>()
            for (link in document.select("a[href*=\"/md5/\"]")) {
                var parent: Element? = link.parent()
                while (parent != null && parent.tagName() != "div") {
                    parent = parent.parent()
                }
                if (parent != null) seen += parent
            }
            containers = org.jsoup.select.Elements(seen)
        }
        val books = ArrayList<AnnaBook>()
        for (container in containers) {
            val mainLink = container.selectFirst("a.js-vim-focus")
            val md5Link = container.selectFirst("a[href*=\"/md5/\"]")
            val linkElement = mainLink ?: md5Link ?: continue
            val href = linkElement.attr("href")
            if (href.isEmpty()) continue
            val title = cleanText(linkElement.text().trim())
            val md5 = md5FromLink(href)
            val thumbnail = container.selectFirst("a[href*=\"/md5/\"] img")
                ?.attr("src")?.takeIf { it.isNotEmpty() }

            var authorElement = linkElement.nextElementSibling()
            var publisherElement = authorElement?.nextElementSibling()
            if (authorElement?.attr("href")?.startsWith("/search?q=") != true) {
                authorElement = null
            }
            if (publisherElement?.attr("href")?.startsWith("/search?q=") != true) {
                publisherElement = null
            }
            val authorRaw = authorElement?.text()?.trim()
            val author = when {
                authorRaw == null -> null
                authorRaw.contains("icon-") -> cleanText(
                    authorRaw.split(' ').drop(1).joinToString(" ").trim(),
                )
                else -> cleanText(authorRaw)
            }
            val publisherRaw = publisherElement?.text()?.trim()
            val publisher = publisherRaw?.let { cleanText(it) }

            val info = visibleText(container.selectFirst("div.text-gray-800"))
            if (fileType.isNotEmpty() &&
                !info.lowercase(Locale.ROOT).contains(fileType.lowercase(Locale.ROOT))
            ) {
                continue
            }
            books += AnnaBook(
                title = title,
                author = if (author?.isEmpty() == true) "unknown" else author,
                thumbnail = thumbnail,
                link = resolveUrl(baseUrl, href),
                md5 = md5,
                publisher = if (publisher?.isEmpty() == true) "unknown" else publisher,
                info = info,
            )
        }
        return books
    }

    /** 搜索行没有年份/语言/大小字段（Flutter 的 DisplayBook 同样没有），不硬拆 info。 */
    fun toSearchBook(book: AnnaBook): SearchBook = SearchBook(
        id = book.md5,
        title = book.title,
        author = book.author,
        publisher = book.publisher,
        format = formatFromInfo(book.info),
        coverUrl = book.thumbnail,
        detailLink = book.link,
        source = SearchSource.ANNA,
    )

    fun cleanText(text: String): String {
        val builder = StringBuilder()
        text.codePoints().forEach { codePoint ->
            if (EMOJI_RANGES.none { codePoint in it }) {
                builder.appendCodePoint(codePoint)
            }
        }
        return WHITESPACE_REGEX.replace(builder.toString(), " ").trim()
    }

    fun formatFromInfo(info: String?): String {
        val lower = (info ?: "").lowercase(Locale.ROOT)
        for ((format, matcher) in FORMAT_MATCHERS) {
            if (matcher.containsMatchIn(lower)) return format
        }
        return "epub"
    }

    fun md5FromLink(urlOrPath: String): String {
        val path = urlOrPath.substringBefore('?').substringBefore('#')
        val segments = path.split('/').filter { it.isNotEmpty() }
        val md5Index = segments.indexOf("md5")
        if (md5Index >= 0 && md5Index + 1 < segments.size) return segments[md5Index + 1]
        return segments.lastOrNull() ?: ""
    }

    /** 浏览器视角的文本：去掉 script/style 的内容。 */
    fun visibleText(element: Element?): String {
        if (element == null) return ""
        val clone = element.clone()
        clone.select("script, style").remove()
        return clone.text().trim()
    }

    fun resolveUrl(baseUrl: String, href: String): String {
        if (href.startsWith("http://") || href.startsWith("https://")) return href
        val base = if (baseUrl.endsWith('/')) baseUrl else "$baseUrl/"
        return URI(base).resolve(href).toString()
    }

    /** 挑战页判定：只看前 64KB（标记都在 head 里），与 Flutter 一致。 */
    fun isChallengeResponse(
        statusCode: Int,
        body: String,
        cfMitigated: String? = null,
    ): Boolean {
        if (cfMitigated?.lowercase(Locale.ROOT) == "challenge") return true
        val head = if (body.length > 65_536) body.substring(0, 65_536) else body
        val lower = head.lowercase(Locale.ROOT)
        if (lower.isEmpty()) return false
        val title = TITLE_REGEX.find(lower)?.groupValues?.getOrNull(1)?.trim() ?: ""
        if (CHALLENGE_TITLES.any { title.startsWith(it) }) return true
        if (CHALLENGE_HARD_MARKERS.any { lower.contains(it) }) return true
        if (statusCode == 403 || statusCode == 503) {
            if (CHALLENGE_SOFT_MARKERS.any { lower.contains(it) }) return true
        }
        return false
    }

    /** 标题同时含 anna 与 archive 才是 Anna 站页面（防镜像 host 被别人占了）。 */
    fun isArchivePage(html: String): Boolean {
        val title = TITLE_REGEX.find(html)?.groupValues?.getOrNull(1)
            ?.lowercase(Locale.ROOT) ?: ""
        return title.contains("anna") && title.contains("archive")
    }
}
