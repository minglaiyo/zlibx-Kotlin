package io.github.minglaiyo.zlibx.feature.search.data

import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.core.common.HtmlText
import io.github.minglaiyo.zlibx.core.common.NetworkKind
import io.github.minglaiyo.zlibx.feature.detail.domain.BookDetail
import io.github.minglaiyo.zlibx.feature.search.domain.Doi
import io.github.minglaiyo.zlibx.feature.search.domain.SearchBook
import io.github.minglaiyo.zlibx.feature.search.domain.SearchPage
import io.github.minglaiyo.zlibx.feature.search.domain.SearchSource
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.util.Locale

/**
 * eAPI 搜索响应解析。照搬 Flutter 版
 * vendor/olib_api_plugin/lib/src/book.dart（Book.fromJson）与
 * zlibrary_api.dart（_booksOf / _metaOf）：
 *
 * - 顶层 `{"success":1,"books":[...],"pagination":{"total_pages":N}}`；
 *   书数组也接受 `data` / `results` 键；分页也接受 `meta` 键。
 * - `success != 1` 是服务端拒绝（例如缺 `source: android` 头时
 *   400 `{"success":0,"error":"Access denied"}`），按 CLIENT 错
 *   返回，不误判成解析失败。
 * - `total_pages` 缺失时按 Flutter 默认为 1。
 */
object EapiBookJson {

    /** get-books 响应的 href 形如 `/book/{hash}/{slug}.html`，hash 是第一段。 */
    // 图书 href 是 /book/{hash}/...，文章是 /article/{hash}/...，两种都派生。
    private val HREF_HASH_REGEX = Regex("/(?:book|article)/([^/]+)")

    fun parseSearchResponse(body: String, page: Int): AppResult<SearchPage> {
        val root = try {
            JSONObject(body)
        } catch (e: JSONException) {
            return AppResult.Failure(AppError.Parse(cause = e))
        }
        if (root.optInt("success", 0) != 1) {
            return AppResult.Failure(AppError.Network(NetworkKind.CLIENT))
        }
        val booksArray = root.optJSONArray("books")
            ?: root.optJSONArray("data")
            ?: root.optJSONArray("results")
        val books = ArrayList<SearchBook>()
        if (booksArray != null) {
            for (i in 0 until booksArray.length()) {
                val obj = booksArray.optJSONObject(i) ?: continue
                books += parseBook(obj)
            }
        }
        val pagination = root.optJSONObject("pagination") ?: root.optJSONObject("meta")
        val totalPages = pagination?.optInt("total_pages", 1) ?: 1
        return AppResult.Success(
            SearchPage(
                books = books,
                page = page,
                totalPages = totalPages,
                source = SearchSource.ZLIBRARY,
            ),
        )
    }

    /**
     * eAPI 对缺失的字符串字段会返回**字面量 `"null"` 字符串**（真机
     * 2026-12-14 验证：搜索行的 publisher 就是 `"null"`，直接渲染成
     * 了「null」一行）。统一在这里兜掉：JSON null、`"null"`、空白都
     * 归一成 Kotlin null。
     */
    fun cleanString(raw: Any?): String? = when (raw) {
        is String -> raw.takeIf { it.isNotEmpty() && it != "null" }
        else -> null
    }

    fun parseBook(obj: JSONObject): SearchBook {
        val id = when (val raw = obj.opt("id")) {
            is Number -> raw.toLong().toString()
            is String -> raw
            else -> "0"
        }
        val title = cleanString(obj.opt("title")) ?: ""
        val href = cleanString(obj.opt("href"))
        // 空 hash 不能挡住 href 派生：`hash: ""` 会拼出
        // `/eapi/book/{id}/` 这种只有昂贵重搜才能修的请求。
        val hash = cleanString(obj.opt("hash"))
            ?: cleanString(obj.opt("hashId"))
            ?: href?.let { HREF_HASH_REGEX.find(it)?.groupValues?.getOrNull(1) }
        val author = when (val raw = obj.opt("author")) {
            is JSONArray -> (0 until raw.length())
                .joinToString(", ") { raw.optString(it) }
            else -> cleanString(raw)
        }?.takeIf { it.isNotEmpty() }
        val year = when (val raw = obj.opt("year")) {
            is Number -> raw.toInt()
            is String -> raw.toIntOrNull()
            else -> null
        }
        val sizeBytes = when (val raw = obj.opt("filesize")) {
            is Number -> raw.toLong()
            is String -> raw.toLongOrNull()
            else -> null
        }
        val sizeText = cleanString(obj.opt("filesizeString"))
            ?: sizeBytes?.let { formatFileSize(it) }
        val interestScore = listOf("interestScore", "interest_score", "qualityScore")
            .firstNotNullOfOrNull { key ->
                obj.optDouble(key, Double.NaN).takeIf { !it.isNaN() }
            }
        return SearchBook(
            id = id,
            title = title,
            author = author,
            publisher = cleanString(obj.opt("publisher")),
            year = year,
            language = cleanString(obj.opt("language")),
            format = cleanString(obj.opt("extension"))?.lowercase(Locale.ROOT),
            sizeText = sizeText,
            sizeBytes = sizeBytes,
            coverUrl = cleanString(obj.opt("cover")),
            hash = hash?.takeIf { it.isNotEmpty() },
            // 文章响应的 identifier 是 DOI；图书的 identifier 是 ISBN/ASIN，
            // 用 DOI 语法过滤，不误标。
            doi = cleanString(obj.opt("identifier"))?.takeIf { Doi.isDoi(it) },
            detailLink = href,
            // 列表行不解析简介：eAPI 的 description 带 HTML，转纯文本要过一串
            // 正则，占整页搜索响应解析开销的约 87%，而列表 UI 不读这个字段
            // （只有详情页读 BookDetail.description）。
            description = null,
            interestScore = interestScore,
            source = SearchSource.ZLIBRARY,
        )
    }

    /** 与 Flutter 版 _filesizeString 相同的派生规则。 */
    fun formatFileSize(bytes: Long): String = when {
        bytes < 1_024 -> "$bytes B"
        bytes < 1_024 * 1_024 -> "%.1f KB".format(Locale.US, bytes / 1_024.0)
        bytes < 1_024 * 1_024 * 1_024 -> "%.2f MB".format(Locale.US, bytes / (1_024.0 * 1_024.0))
        else -> "%.2f GB".format(Locale.US, bytes / (1_024.0 * 1_024.0 * 1_024.0))
    }

    /**
     * 详情响应解析（`GET /eapi/book/{id}/{hash}`）。响应是
     * `{"success":1,"book":{...}}`；部分端点把书字段放在顶层，两种都接
     * （与原版一致：顶层有 `title` 就当书对象）。`success != 1` 是服务端
     * 拒绝，按 CLIENT 错返回，不误判成解析失败。
     */
    fun parseDetailResponse(body: String): AppResult<BookDetail> {
        val root = try {
            JSONObject(body)
        } catch (e: JSONException) {
            return AppResult.Failure(AppError.Parse(cause = e))
        }
        if (root.optInt("success", 0) != 1) {
            val serverMessage = cleanString(root.opt("error")) ?: cleanString(root.opt("message"))
            return AppResult.Failure(AppError.Network(NetworkKind.CLIENT, message = serverMessage))
        }
        val bookJson = root.optJSONObject("book") ?: root.optJSONObject("article")
            ?: if (root.has("title")) root else null
            ?: return AppResult.Failure(AppError.Parse())
        return AppResult.Success(parseDetail(bookJson))
    }

    fun parseDetail(obj: JSONObject): BookDetail {
        val id = when (val raw = obj.opt("id")) {
            is Number -> raw.toLong().toString()
            is String -> raw
            else -> "0"
        }
        // 分类只解析一次：categories 与 categoryIds 平行对齐。
        val parsedCategories = parseCategories(obj.opt("categories"))
        val parsedCategoryNames = parsedCategories.map { it.name }
        val parsedCategoryIds = parsedCategories.map { it.id }
        return BookDetail(
            id = id,
            title = cleanString(obj.opt("title")) ?: "",
            hash = cleanString(obj.opt("hash")) ?: cleanString(obj.opt("hashId")),
            href = cleanString(obj.opt("href")),
            author = obj.optJSONArray("author")?.let { array ->
                (0 until array.length()).joinToString(", ") { array.optString(it) }
            }?.takeIf { it.isNotEmpty() }
                ?: cleanString(obj.opt("author")),
            cover = cleanString(obj.opt("cover")),
            description = HtmlText.toPlainText(cleanString(obj.opt("description"))),
            publisher = cleanString(obj.opt("publisher")),
            year = when (val raw = obj.opt("year")) {
                is Number -> raw.toInt()
                is String -> raw.toIntOrNull()
                else -> null
            },
            language = cleanString(obj.opt("language")),
            categories = parsedCategoryNames,
            categoryIds = parsedCategoryIds,
            pages = when (val raw = obj.opt("pages")) {
                is Number -> raw.toInt()
                is String -> raw.toIntOrNull()
                else -> null
            },
            series = cleanString(obj.opt("series")),
            volume = cleanString(obj.opt("volume")),
            edition = cleanString(obj.opt("edition")),
            extension = cleanString(obj.opt("extension")),
            filesizeBytes = when (val raw = obj.opt("filesize")) {
                is Number -> raw.toLong()
                is String -> raw.toLongOrNull()
                else -> null
            },
            filesizeString = cleanString(obj.opt("filesizeString")),
            isbn10 = cleanString(obj.opt("isbn10")),
            isbn13 = cleanString(obj.opt("isbn13")),
            ipfsCid = cleanString(obj.opt("ipfsCid")),
            ratingInterest = listOf("ratingInterest", "rating_interest")
                .firstNotNullOfOrNull { key ->
                    obj.optDouble(key, Double.NaN).takeIf { !it.isNaN() }
                },
            ratingQuality = listOf("ratingQuality", "rating_quality")
                .firstNotNullOfOrNull { key ->
                    obj.optDouble(key, Double.NaN).takeIf { !it.isNaN() }
                },
            readOnlineUrl = cleanString(obj.opt("readOnlineUrl")),
            doi = cleanString(obj.opt("identifier"))?.takeIf { Doi.isDoi(it) },
            contentType = cleanString(obj.opt("content_type")),
        )
    }

    /** 解析结果项：id 可空（纯名称字符串形态没有 id）。 */
    private data class ParsedCategory(val id: Int?, val name: String)

    /**
     * 站点分类解析。eAPI 的 `categories` 是 **{id: 名称} 映射**
     * （对照原版 zlibx book_info_section.dart 注释与 parseBookCategories
     * 正则解析），不是字符串数组——旧实现按数组读，分类永远为空。
     * 兼容三种形态：
     * - JSON 对象 `{"307":"History - World history"}`（按 id 数字序输出）
     * - 字符串数组（旧兼容）
     * - 字符串 `{307: History - World history}` / 纯名称（对照原版
     *   parseBookCategories 的正则切分，保留名称内逗号）
     */
    private fun parseCategories(raw: Any?): List<ParsedCategory> {
        return when (raw) {
            is JSONObject -> {
                val keys = raw.keys().asSequence()
                    .mapNotNull { it.toIntOrNull() }
                    .sorted()
                    .toList()
                keys.mapNotNull { key ->
                    val name = cleanString(raw.opt(key.toString()))
                    if (name.isNullOrBlank()) null else ParsedCategory(key, name)
                }
            }
            is org.json.JSONArray -> {
                (0 until raw.length()).mapNotNull { i ->
                    val name = cleanString(raw.opt(i))
                    if (name.isNullOrBlank()) null else ParsedCategory(null, name)
                }
            }
            is String -> parseCategoriesText(raw)
            else -> emptyList()
        }
    }

    /** 原版 parseBookCategories 的等价实现：`{id: Name, ...}` 或纯名称。 */
    private fun parseCategoriesText(text: String): List<ParsedCategory> {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || trimmed == "{}") return emptyList()
        val body = if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
            trimmed.substring(1, trimmed.length - 1)
        } else {
            trimmed
        }
        val idPattern = Regex("(\\d+)\\s*:\\s*")
        val matches = idPattern.findAll(body).toList()
        if (matches.isEmpty()) {
            val name = body.trim()
            return if (name.isEmpty()) emptyList() else listOf(ParsedCategory(null, name))
        }
        val out = mutableListOf<ParsedCategory>()
        for (i in matches.indices) {
            val start = matches[i].range.last + 1
            val end = if (i + 1 < matches.size) matches[i + 1].range.first else body.length
            var name = body.substring(start, end).trim()
            if (name.endsWith(",")) name = name.substring(0, name.length - 1).trim()
            if (name.isEmpty()) continue
            out.add(ParsedCategory(matches[i].groupValues[1].toInt(), name))
        }
        return out
    }
}
