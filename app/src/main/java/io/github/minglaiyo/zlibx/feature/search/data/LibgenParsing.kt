package io.github.minglaiyo.zlibx.feature.search.data

import io.github.minglaiyo.zlibx.feature.search.domain.SearchBook
import io.github.minglaiyo.zlibx.feature.search.domain.SearchSource
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.util.Locale

/**
 * LibGen 搜索结果解析。照搬 Flutter 版
 * lib/services/external_search.dart（LibgenProvider.parseResults）：
 *
 * - 两种表都认：libgen.li/vg 系的 `#tablelibgen`（行里 ≥9 个 td
 *   才算），否则旧版 `table.c tbody tr`。
 * - li 系行位序：[标题(+链接), 作者, 系列, 年份, 语言, 页数,
 *   大小, 扩展名, 镜像]；标题取 `series.php` 链接，退到
 *   `index.php?` 链接，再退到第一个链接。
 * - 旧版行位序：[id, 作者, 标题(+链接), 出版社, 年份, 页数,
 *   语言, 大小, 扩展名, 镜像链接]。
 * - md5 从镜像格的 `md5=` 链接取，取不到时 li 系退到标题格
 *   edition 链接的 `id=`，旧版退到标题本身；链接是
 *   `{baseUrl}/ads.php?md5={md5}`，取不到 md5 时退到原 href。
 * - 搜索行恒无封面（封面要到 ads.php 另取，阶段 3 的事）。
 */
object LibgenParsing {

    data class LibgenBook(
        val title: String,
        val author: String?,
        val publisher: String?,
        val md5: String,
        val link: String,
        val info: String?,
    )

    private val MD5_IN_HREF_REGEX = Regex("[?&]md5=([0-9a-fA-F]{32})")
    private val EDITION_ID_REGEX = Regex("id=(\\d+)")
    private val YEAR_REGEX = Regex("\\b(19|20)\\d{2}\\b")
    private val SIZE_REGEX = Regex("\\d+(\\.\\d+)?\\s*(B|KB|MB|GB)", RegexOption.IGNORE_CASE)
    private val WHITESPACE_REGEX = Regex("\\s+")

    fun parseResults(html: String, baseUrl: String): List<LibgenBook> {
        val document = Jsoup.parse(html)
        val liRows = document.select("#tablelibgen tr")
        if (liRows.any { it.select("td").size >= 9 }) {
            return liRows.mapNotNull { liRowToBook(it, baseUrl) }
        }
        val legacyRows = document.select("table.c tbody tr")
        return legacyRows.mapNotNull { legacyRowToBook(it, baseUrl) }
    }

    private fun liRowToBook(row: Element, baseUrl: String): LibgenBook? {
        val cells = row.select("td")
        if (cells.size < 9) return null
        val titleCell = cells[0]
        val seriesLink = titleCell.selectFirst("a[href*=\"series.php\"], a[href*=\"index.php?\"]")
        val title = (seriesLink ?: titleCell.selectFirst("a"))?.text()?.trim()
            ?: titleCell.text().trim()
        if (title.isEmpty()) return null

        val md5LinkHrefs = cells[8].select("a[href*=\"md5=\"]").map { it.attr("href") }
        val idMatches = cells[0].select("a[href*=\"id=\"]").mapNotNull {
            EDITION_ID_REGEX.find(it.attr("href"))?.groupValues?.getOrNull(1)
        }
        val md5 = md5FromHref(md5LinkHrefs) ?: idMatches.firstOrNull()

        fun cell(i: Int): String = if (cells.size > i) cells[i].text().trim() else ""
        val info = listOfNotNull(
            cell(4).takeIf { it.isNotEmpty() },
            cell(7).takeIf { it.isNotEmpty() }?.uppercase(Locale.ROOT),
            cell(6).replace(WHITESPACE_REGEX, " ").takeIf { it.isNotEmpty() },
            cell(3).takeIf { it.isNotEmpty() },
        ).joinToString(", ")

        val fallbackHref = titleCell.selectFirst("a")?.attr("href") ?: ""
        val link = if (md5 != null) {
            "$baseUrl/ads.php?md5=$md5"
        } else if (fallbackHref.startsWith("http")) {
            fallbackHref
        } else {
            "$baseUrl$fallbackHref"
        }
        return LibgenBook(
            title = title,
            author = cell(1).takeIf { it.isNotEmpty() } ?: "Unknown",
            link = link,
            md5 = md5 ?: title,
            publisher = cell(2).takeIf { it.isNotEmpty() },
            info = info.takeIf { it.isNotEmpty() },
        )
    }

    private fun legacyRowToBook(row: Element, baseUrl: String): LibgenBook? {
        val cells = row.select("td")
        if (cells.size < 5) return null
        val titleCell = cells[2]
        val titleLink = titleCell.selectFirst("a") ?: return null
        val href = titleLink.attr("href")
        if (href.isEmpty()) return null
        val title = titleLink.text().trim().ifEmpty { titleCell.text().trim() }
        if (title.isEmpty()) return null

        fun cell(i: Int): String = if (cells.size > i) cells[i].text().trim() else ""
        val info = listOfNotNull(
            cell(6).takeIf { it.isNotEmpty() },
            cell(8).takeIf { it.isNotEmpty() }?.uppercase(Locale.ROOT),
            cell(7).takeIf { it.isNotEmpty() },
            cell(4).takeIf { it.isNotEmpty() },
        ).joinToString(", ")

        val md5 = md5FromHref(listOf(href))
        val link = if (md5 != null) {
            "$baseUrl/ads.php?md5=$md5"
        } else if (href.startsWith("http")) {
            href
        } else {
            "$baseUrl$href"
        }
        return LibgenBook(
            title = title,
            author = cell(1).takeIf { it.isNotEmpty() } ?: "Unknown",
            link = link,
            md5 = md5 ?: title,
            publisher = cell(3).takeIf { it.isNotEmpty() },
            info = info.takeIf { it.isNotEmpty() },
        )
    }

    fun md5FromHref(hrefs: List<String>): String? {
        for (href in hrefs) {
            val match = MD5_IN_HREF_REGEX.find(href)
            if (match != null) return match.groupValues[1]
        }
        return null
    }

    /**
     * info 是 `[语言, 扩展名大写, 大小, 年份]` 的固定位序拼接（两种
     * 表都一样），按位序拆回字段；Anna 的 info 是自由文本，不这么拆。
     */
    fun toSearchBook(book: LibgenBook): SearchBook {
        val infoParts = book.info
            ?.split(",")
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?: emptyList()
        val language = infoParts.firstOrNull()
        // 扩展名位是 info 里的格式词；formatFromInfo 对未知文本默认
        // 返回 epub，所以要再核对该词确实出现在这一段里才认。
        val format = infoParts.firstNotNullOfOrNull { part ->
            val found = AnnaParsing.formatFromInfo(part)
            val lower = part.lowercase(Locale.ROOT)
            if (Regex("\\b${Regex.escape(found)}\\b").containsMatchIn(lower)) found else null
        }
        val sizeText = infoParts.firstOrNull { SIZE_REGEX.containsMatchIn(it) }
        val year = infoParts.firstNotNullOfOrNull { YEAR_REGEX.find(it)?.value?.toIntOrNull() }
        return SearchBook(
            id = book.md5,
            title = book.title,
            author = book.author,
            publisher = book.publisher,
            year = year,
            language = language,
            format = format,
            sizeText = sizeText,
            detailLink = book.link,
            source = SearchSource.LIBGEN,
        )
    }

    /** 挑战页壳不得被当成权威的 LibGen 空结果页（与 Flutter 共用标记表）。 */
    fun looksLikeChallengePage(body: String): Boolean {
        val lower = body.lowercase(Locale.ROOT)
        return lower.contains("checking your browser") ||
            lower.contains("ddos-guard") ||
            lower.contains("cf-challenge") ||
            lower.contains("just a moment") ||
            lower.contains("attention required")
    }
}
