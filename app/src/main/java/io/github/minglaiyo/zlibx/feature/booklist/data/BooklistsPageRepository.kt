package io.github.minglaiyo.zlibx.feature.booklist.data

import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.core.common.BackgroundParsing
import io.github.minglaiyo.zlibx.core.common.HtmlText
import io.github.minglaiyo.zlibx.core.common.NetworkKind
import io.github.minglaiyo.zlibx.core.network.NetworkClient
import kotlinx.coroutines.flow.first
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import javax.inject.Inject

/**
 * 一张 `<z-booklist>` 书单卡（列表页/收藏页/发现页通用）。
 * 字段对照原版 Rust booklist.rs 的 Booklist 模型。
 */
data class BooklistCard(
    val id: String,
    val name: String,
    val description: String = "",
    val author: String = "",
    val authorProfile: String = "",
    val count: Int? = null,
    val views: String = "",
    val comments: String = "",
    val color: Int? = null,
    val isPrivate: Boolean = false,
    val isFavorite: Boolean = false,
    /** 当前线路下的绝对地址（/booklist/{id}/{hash}/...）。 */
    val url: String = "",
    val coverUrl: String? = null,
    /** 卡片里服务端渲染的预览封面（最多取 5 张）。 */
    val previewCovers: List<String> = emptyList(),
)

data class BooklistsCardsPage(
    val lists: List<BooklistCard>,
    val totalPages: Int,
)

/** 书单列表页分区：我的 / 收藏 / 公开发现。路径对照原版 booklistsPageUrl。 */
enum class BooklistsSection(val path: String) {
    MINE("/booklists/my"),
    FAVORITE("/booklists/favorite"),
    PUBLIC("/booklists"),
}

/**
 * 我的书单数据层。对照原版：
 * - 列表页：`GET /booklists/my|favorite|booklists?searchQuery={q}&page={n}`
 *   HTML，`<z-booklist>` 卡片 + 脚本里的 `pagesTotal:\s*(\d+)`（booklist.rs
 *   parse_booklists_page）；HTML 路由走 getHtml，挑战墙自动求解。
 * - 写端点（zlibrary_booklist_writes.dart）：create/edit 是
 *   `POST /papi/booklist/{create|edit}` JSON 以 text/plain 发送（空体 2xx
 *   即成功，JSON 则读 success/readlist）；delete 是
 *   `GET /papi/booklist/{id}/delete`（空体 2xx 即成功）；public 是
 *   `GET /papi/booklist/{id}/public`（服务端翻转，响应不带新状态）；
 *   favorite add 是 `POST /papi/booklist/{id}/favorite/add`（body '{}'），
 *   remove 是 `DELETE /papi/booklist/{id}/favorite/remove`。
 */
class BooklistsPageRepository @Inject constructor(
    private val networkClient: NetworkClient,
) {

    suspend fun fetchPage(
        section: BooklistsSection,
        query: String = "",
        page: Int = 1,
        order: String? = null,
    ): AppResult<BooklistsCardsPage> {
        val sb = StringBuilder(section.path)
            .append("?searchQuery=").append(java.net.URLEncoder.encode(query, "UTF-8"))
            .append("&page=").append(page)
        if (!order.isNullOrBlank()) sb.append("&order=").append(order)
        val raw = networkClient.getHtml(
            urlOrPath = sb.toString(),
            headers = mapOf("source" to "android", "Accept" to "text/html"),
        )
        val html = when (raw) {
            is AppResult.Success -> raw.value
            is AppResult.Failure -> return raw
        }
        val baseUrl = currentBase()
        // Jsoup 解析是 CPU 工作，放后台线程。
        return BackgroundParsing.runCatching {
            val doc = Jsoup.parse(html)
            parseBooklistsPage(doc, html, baseUrl)
        }.fold(
            onSuccess = { AppResult.Success(it) },
            onFailure = { AppResult.Failure(AppError.Parse(it.message)) },
        )
    }

    /** 创建书单；返回带 id 的新书单（响应只给空体时为 null，调用方刷新列表）。 */
    suspend fun create(
        title: String,
        description: String = "",
        isPrivate: Boolean = false,
    ): AppResult<BooklistCard?> {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) {
            return AppResult.Failure(AppError.Network(NetworkKind.CLIENT, message = "书单名称不能为空"))
        }
        val body = JSONObject().apply {
            put("title", cleanTitle)
            put("description", description.trim())
            put("private", isPrivate)
        }
        val raw = networkClient.postRaw(
            urlOrPath = "/papi/booklist/create",
            body = body.toString(),
            contentType = "text/plain; charset=utf-8",
            parse = { it },
        )
        return when (val result = readWriteJsonOrEmpty(raw, "创建书单失败")) {
            is AppResult.Failure -> result
            is AppResult.Success -> AppResult.Success(result.value?.let { readlistFromResponse(it) })
        }
    }

    /** 编辑书单（标题/描述/公开）。返回更新后的书单（响应为空体时为 null）。 */
    suspend fun edit(
        id: String,
        title: String,
        description: String = "",
        isPrivate: Boolean = false,
    ): AppResult<BooklistCard?> {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) {
            return AppResult.Failure(AppError.Network(NetworkKind.CLIENT, message = "书单名称不能为空"))
        }
        val body = JSONObject().apply {
            put("title", cleanTitle)
            put("description", description.trim())
            put("private", isPrivate)
        }
        val raw = networkClient.postRaw(
            urlOrPath = "/papi/booklist/$id/edit",
            body = body.toString(),
            contentType = "text/plain; charset=utf-8",
            parse = { it },
        )
        return when (val result = readWriteJsonOrEmpty(raw, "保存书单失败")) {
            is AppResult.Failure -> result
            is AppResult.Success -> AppResult.Success(result.value?.let { readlistFromResponse(it) })
        }
    }

    suspend fun delete(id: String): AppResult<Unit> =
        readWriteUnit(networkClient.getText("/papi/booklist/$id/delete"), "删除书单失败")

    /** 公私切换：服务端翻转当前状态，响应不带新状态，调用方本地翻转。 */
    suspend fun togglePublic(id: String): AppResult<Unit> =
        readWriteUnit(networkClient.getText("/papi/booklist/$id/public"), "更改书单可见性失败")

    suspend fun favorite(id: String): AppResult<Unit> =
        readWriteUnit(
            networkClient.postRaw("/papi/booklist/$id/favorite/add", "{}", parse = { it }),
            "收藏书单失败",
        )

    suspend fun unfavorite(id: String): AppResult<Unit> =
        readWriteUnit(
            networkClient.delete("/papi/booklist/$id/favorite/remove", parse = { it }),
            "取消收藏失败",
        )

    private suspend fun currentBase(): String =
        runCatching { networkClient.baseUrlRepository.baseUrl.first() }
            .getOrDefault("https://z-library.sk")

    // ---- 写响应的统一读取（对照 _boolFromWriteRaw） ----

    /** 空体 2xx 即成功（data=null）；JSON success != 1 按失败返回服务端原文。 */
    private fun readWriteJsonOrEmpty(
        raw: AppResult<String>,
        fallbackError: String,
    ): AppResult<JSONObject?> = when (raw) {
        is AppResult.Failure -> raw
        is AppResult.Success -> {
            val text = raw.value.trim()
            if (text.isEmpty()) {
                AppResult.Success(null)
            } else {
                val json = runCatching { JSONObject(text) }.getOrNull()
                when {
                    json == null -> AppResult.Failure(AppError.Parse("write response not json"))
                    !isSuccess(json) -> AppResult.Failure(writeError(json, fallbackError))
                    else -> AppResult.Success(json)
                }
            }
        }
    }

    private fun readWriteUnit(raw: AppResult<String>, fallbackError: String): AppResult<Unit> =
        when (raw) {
            is AppResult.Failure -> raw
            is AppResult.Success -> {
                val text = raw.value.trim()
                if (text.isEmpty()) {
                    AppResult.Success(Unit)
                } else {
                    val json = runCatching { JSONObject(text) }.getOrNull()
                    when {
                        json == null -> AppResult.Failure(AppError.Parse("write response not json"))
                        !isSuccess(json) -> AppResult.Failure(writeError(json, fallbackError))
                        else -> AppResult.Success(Unit)
                    }
                }
            }
        }

    private fun writeError(json: JSONObject, fallback: String): AppError.Network =
        AppError.Network(
            NetworkKind.CLIENT,
            message = json.optString("error").trim()
                .ifEmpty { json.optString("message").trim() }
                .ifEmpty { fallback },
        )

    private fun isSuccess(json: JSONObject): Boolean {
        if (!json.has("success") || json.isNull("success")) return true
        return when (val s = json.opt("success")) {
            is Boolean -> s
            is Number -> s.toInt() != 0
            else -> s.toString() == "1" || s.toString().equals("true", ignoreCase = true)
        }
    }

    /** create/edit 响应里的 readlist 容器（readlist/booklist/list/data/根）。 */
    private fun readlistFromResponse(json: JSONObject): BooklistCard? {
        val candidates = listOfNotNull(
            json.optJSONObject("readlist"),
            json.optJSONObject("booklist"),
            json.optJSONObject("list"),
            json.optJSONObject("data"),
        ) + listOf(json)
        for (candidate in candidates) {
            val id = candidate.optString("id").trim()
            if (!Regex("^\\d+$").matches(id)) continue
            val name = candidate.optString("title").trim()
                .ifEmpty { candidate.optString("topic").trim() }
            return BooklistCard(
                id = id,
                name = name,
                description = HtmlText.toPlainText(candidate.optString("description")).orEmpty(),
                url = "/booklist/$id",
            )
        }
        return null
    }

    companion object {
        /** 原版 booklist.rs 的页数正则（pagesTotal:\s*(\d+)）。 */
        private val PAGES_TOTAL = Regex("pagesTotal:\\s*(\\d+)")
        private val NUMERIC = Regex("^\\d+$")

        fun parseBooklistsPage(doc: Document, rawHtml: String, baseUrl: String): BooklistsCardsPage {
            val lists = doc.select("z-booklist").mapNotNull { parseCard(it, baseUrl) }
            val totalPages = PAGES_TOTAL.find(rawHtml)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
            return BooklistsCardsPage(lists = lists, totalPages = totalPages)
        }

        private fun parseCard(el: Element, baseUrl: String): BooklistCard? {
            val name = el.attr("topic").trim()
            if (name.isEmpty()) return null
            val href = el.attr("href").trim()
            val idAttr = el.attr("id").trim()
            val id = if (NUMERIC.matches(idAttr)) {
                idAttr
            } else {
                idFromHref(href)
            } ?: return null
            // 预览封面：每个 z-cover 的 img data-src（原版同时取书信息，
            // 这里只取封面图，UI 预览用足够）。
            val previews = el.select("z-cover").mapNotNull { cover ->
                val img = cover.selectFirst("img") ?: return@mapNotNull null
                resolveUrl(
                    img.attr("data-src").trim().ifEmpty { img.attr("src").trim() },
                    baseUrl,
                )
            }
            val coverUrl = previews.firstOrNull()
                ?: el.select("img").firstNotNullOfOrNull { img ->
                    resolveUrl(
                        img.attr("data-src").trim().ifEmpty { img.attr("src").trim() },
                        baseUrl,
                    )
                }
            return BooklistCard(
                id = id,
                name = name,
                description = HtmlText.toPlainText(el.attr("description")).orEmpty(),
                author = el.attr("author").trim().ifEmpty { el.attr("authorprofile").trim() },
                authorProfile = el.attr("authorprofile").trim(),
                count = el.attr("quantity").trim().toIntOrNull(),
                views = el.attr("views").trim(),
                comments = el.attr("comments").trim(),
                color = el.attr("color").trim().toIntOrNull(),
                // 布尔属性：在即是真（原版 containsKey 语义）。
                isPrivate = el.hasAttr("private"),
                isFavorite = el.hasAttr("favorite"),
                url = resolveUrl(href, baseUrl) ?: "",
                coverUrl = coverUrl,
                previewCovers = previews.take(PREVIEW_LIMIT),
            )
        }

        /** 列表 id：/booklists/ 或 /booklist/ 后的下一段（原版 _idFromHref）。 */
        internal fun idFromHref(href: String): String? {
            if (href.isEmpty()) return null
            val path = href.substringBefore('?').substringBefore('#')
            val segments = path.split('/').filter { it.isNotEmpty() }
            val at = segments.indexOfFirst { it == "booklists" }.let { if (it >= 0) it else segments.indexOfFirst { s -> s == "booklist" } }
            if (at < 0) return null
            val id = segments.getOrNull(at + 1) ?: return null
            return id.ifEmpty { null }
        }

        private fun resolveUrl(raw: String, baseUrl: String): String? {
            if (raw.isEmpty()) return null
            return when {
                raw.startsWith("http://") || raw.startsWith("https://") -> raw
                raw.startsWith("//") -> "https:$raw"
                raw.startsWith("/") -> baseUrl.trimEnd('/') + raw
                else -> raw
            }
        }

        /** 卡片预览封面上限。 */
        const val PREVIEW_LIMIT: Int = 5
    }
}
