package io.github.minglaiyo.zlibx.feature.search.data

import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.core.common.NetworkKind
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
    private val HREF_HASH_REGEX = Regex("/book/([^/]+)")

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

    fun parseBook(obj: JSONObject): SearchBook {
        val id = when (val raw = obj.opt("id")) {
            is Number -> raw.toLong().toString()
            is String -> raw
            else -> "0"
        }
        val title = obj.optString("title", "")
        val href = obj.optString("href", "").takeIf { it.isNotEmpty() }
        // 空 hash 不能挡住 href 派生：`hash: ""` 会拼出
        // `/eapi/book/{id}/` 这种只有昂贵重搜才能修的请求。
        val hash = obj.optString("hash", "").takeIf { it.isNotEmpty() }
            ?: obj.optString("hashId", "").takeIf { it.isNotEmpty() }
            ?: href?.let { HREF_HASH_REGEX.find(it)?.groupValues?.getOrNull(1) }
        val author = when (val raw = obj.opt("author")) {
            is String -> raw
            is JSONArray -> (0 until raw.length())
                .joinToString(", ") { raw.optString(it) }
            else -> null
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
        val sizeText = obj.optString("filesizeString", "").takeIf { it.isNotEmpty() }
            ?: sizeBytes?.let { formatFileSize(it) }
        val interestScore = listOf("interestScore", "interest_score", "qualityScore")
            .firstNotNullOfOrNull { key ->
                obj.optDouble(key, Double.NaN).takeIf { !it.isNaN() }
            }
        return SearchBook(
            id = id,
            title = title,
            author = author,
            publisher = obj.optString("publisher", "").takeIf { it.isNotEmpty() },
            year = year,
            language = obj.optString("language", "").takeIf { it.isNotEmpty() },
            format = obj.optString("extension", "").takeIf { it.isNotEmpty() }
                ?.lowercase(Locale.ROOT),
            sizeText = sizeText,
            sizeBytes = sizeBytes,
            coverUrl = obj.optString("cover", "").takeIf { it.isNotEmpty() },
            hash = hash?.takeIf { it.isNotEmpty() },
            detailLink = href,
            description = obj.optString("description", "").takeIf { it.isNotEmpty() },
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
}
