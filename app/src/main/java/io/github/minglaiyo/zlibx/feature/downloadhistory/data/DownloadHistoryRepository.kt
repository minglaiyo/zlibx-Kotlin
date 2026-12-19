package io.github.minglaiyo.zlibx.feature.downloadhistory.data

import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.core.common.BackgroundParsing
import io.github.minglaiyo.zlibx.core.common.NetworkKind
import io.github.minglaiyo.zlibx.core.common.TransientRetry
import io.github.minglaiyo.zlibx.core.network.DomainFailover
import io.github.minglaiyo.zlibx.core.network.NetworkClient
import io.github.minglaiyo.zlibx.feature.search.data.EapiBookJson
import org.json.JSONObject
import org.jsoup.Jsoup
import javax.inject.Inject

/**
 * 云端下载历史数据层。对照 Flutter 版
 * `services/download_stats_repository.dart` +
 * vendor `zlibrary_dstats.dart` / `download_stats.dart`：
 *
 * - 权威列表是网站「下载历史」页 `GET /users/downloads[?page=N]`
 *   （服务端渲染 HTML，逐次下载一行、50 行/页、最新在前）。eapi 的
 *   `/eapi/user/book/downloaded` 不是这份数据：其他设备/网页端的
 *   记录不在里面，只拿它补作者/封面/格式/大小。
 * - 页面路由会被镜像的浏览器验证墙拦：走 [NetworkClient.getHtml]
 *   的 PoW 自动解墙（Kotlin 侧等价物，替代原版 WebView solver；
 *   解不开返回墙错误明文，绝不把墙页/登录页解析成空历史）。
 * - wrong-page 守卫同原版：HTML 不含 dstats 标记就不是下载历史页
 *   （落在登录页等），按失败返回而不是空列表；真 dstats 页无行
 *   才是空历史。
 */
class DownloadHistoryRepository @Inject constructor(
    private val networkClient: NetworkClient,
    private val domainFailover: DomainFailover,
) {

    /** 一页 `/users/downloads`（50 行，最新在前）。 */
    suspend fun statsPage(page: Int): AppResult<List<DownloadRecord>> {
        val path = if (page > 1) "/users/downloads?page=$page" else "/users/downloads"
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
        if (html.isBlank()) {
            return AppResult.Failure(
                AppError.Network(NetworkKind.CLIENT, message = "download history: empty response"),
            )
        }
        // wrong-page 守卫：标记一个都没有就不是 dstats 页。
        if (MARKERS.none { html.contains(it) }) {
            return AppResult.Failure(
                AppError.Network(
                    NetworkKind.CLIENT,
                    message = "download history page not recognized",
                ),
            )
        }
        // Jsoup 解析是 CPU 工作，放后台线程。
        return AppResult.Success(BackgroundParsing.run { parseStatsPage(html) })
    }

    /**
     * 一页 eapi 已下载元数据（100/页）：id → 叠加字段，外带
     * total_pages（缺失为 null，调用方按「整页无新 id」停）。
     */
    suspend fun metaPage(page: Int): AppResult<MetaPage> {
        val raw = TransientRetry.run { _attempt ->
            domainFailover.run { override ->
                networkClient.get(
                    urlOrPath = "/eapi/user/book/downloaded?page=$page&limit=$META_PAGE_SIZE",
                    headers = mapOf("source" to "android"),
                    parse = { it },
                    baseUrlOverride = override,
                )
            }
        }
        val body = when (raw) {
            is AppResult.Success -> raw.value
            is AppResult.Failure -> return raw
        }
        return BackgroundParsing.run { parseMetaPage(body) }
    }

    data class MetaPage(
        val meta: Map<String, DownloadedMeta>,
        val totalPages: Int?,
    )

    companion object {
        /** eapi 元数据页大小（原版 _fillMissingMetadata 同值）。 */
        const val META_PAGE_SIZE: Int = 100

        /** dstats 页标记（原版 parsePage 同组）。 */
        private val MARKERS = listOf("dstats-row", "dstats-content", "dstats-form")

        private val HREF_HASH_REGEX = Regex("/book/([^/]+)")
        private val DATE_REGEX = Regex("""^\d{1,2}\.\d{1,2}\.\d{4}$""")
        private val TIME_REGEX = Regex("""^\d{1,2}:\d{2}$""")

        /**
         * 解析一页 dstats HTML（对照 vendor download_stats.dart
         * parseDownloadStatsPage，逐条同规则）：
         * `tr.dstats-row[data-item_id]`，标题/链接在 `.book-title a`，
         * 日期 `dd.mm.yyyy` 与时间 `HH:MM` 按文本形态在 span/p 里找
         * （不靠响应式可见性 class，站点会重排）；两位年份 span 不读。
         * 无 id 或空标题的行跳过。日期或时间任一缺失则无时间戳
         * （不伪造午夜）。
         */
        fun parseStatsPage(html: String): List<DownloadRecord> {
            val doc = runCatching { Jsoup.parse(html) }.getOrNull() ?: return emptyList()
            val records = ArrayList<DownloadRecord>()
            for (row in doc.select("tr.dstats-row")) {
                val id = row.attr("data-item_id").trim().toLongOrNull() ?: continue
                if (id <= 0) continue
                val link = row.selectFirst(".book-title a")
                val title = link?.text()?.trim().orEmpty()
                if (title.isEmpty()) continue
                val href = link?.attr("href")?.trim().orEmpty()
                var dateText: String? = null
                for (span in row.select("span")) {
                    val text = span.text().trim()
                    if (DATE_REGEX.matches(text)) {
                        dateText = text
                        break
                    }
                }
                var timeText: String? = null
                for (p in row.select("p")) {
                    val text = p.text().trim()
                    if (TIME_REGEX.matches(text)) {
                        timeText = text
                        break
                    }
                }
                records += DownloadRecord(
                    id = id.toString(),
                    title = title,
                    hash = HREF_HASH_REGEX.find(href)?.groupValues?.getOrNull(1)
                        ?.takeIf { it.isNotEmpty() },
                    downloadedAt = stampOf(dateText, timeText),
                )
            }
            return records
        }

        /** `dd.mm.yyyy` + `HH:MM` → `yyyy-MM-dd HH:mm`，任一缺失为 null。 */
        fun stampOf(dateText: String?, timeText: String?): String? {
            if (dateText == null || timeText == null) return null
            val d = Regex("""(\d{1,2})\.(\d{1,2})\.(\d{4})""").find(dateText) ?: return null
            val t = Regex("""(\d{1,2}):(\d{2})""").find(timeText) ?: return null
            val day = d.groupValues[1].toIntOrNull() ?: return null
            val month = d.groupValues[2].toIntOrNull() ?: return null
            val year = d.groupValues[3].toIntOrNull() ?: return null
            val hour = t.groupValues[1].toIntOrNull() ?: return null
            val minute = t.groupValues[2].toIntOrNull() ?: return null
            return "%04d-%02d-%02d %02d:%02d".format(year, month, day, hour, minute)
        }

        /** eapi downloaded 列表响应解析：books + total_pages。 */
        fun parseMetaPage(body: String): AppResult<MetaPage> {
            val root = runCatching { JSONObject(body) }.getOrElse {
                return AppResult.Failure(AppError.Parse(cause = it))
            }
            if (root.optInt("success", 1) != 1) {
                return AppResult.Failure(
                    AppError.Network(
                        NetworkKind.CLIENT,
                        message = root.optString("error").takeIf { it.isNotEmpty() }
                            ?: root.optString("message").takeIf { it.isNotEmpty() },
                    ),
                )
            }
            val array = root.optJSONArray("books")
                ?: root.optJSONArray("data")
                ?: root.optJSONArray("results")
            val meta = LinkedHashMap<String, DownloadedMeta>()
            if (array != null) {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val book = EapiBookJson.parseBook(obj)
                    if (book.id.isBlank() || book.id == "0") continue
                    meta[book.id] = DownloadedMeta(
                        author = book.author,
                        coverUrl = book.coverUrl,
                        format = book.format,
                        sizeText = book.sizeText,
                        sizeBytes = book.sizeBytes,
                        year = book.year,
                    )
                }
            }
            val totalPages = root.optJSONObject("pagination")?.optInt("total_pages", 0)
                ?.takeIf { it > 0 }
                ?: root.optInt("total_pages", 0).takeIf { it > 0 }
            return AppResult.Success(MetaPage(meta = meta, totalPages = totalPages))
        }
    }
}
