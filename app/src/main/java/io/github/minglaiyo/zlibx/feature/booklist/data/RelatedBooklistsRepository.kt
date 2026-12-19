package io.github.minglaiyo.zlibx.feature.booklist.data

import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.core.common.BackgroundParsing
import io.github.minglaiyo.zlibx.core.common.NetworkKind
import io.github.minglaiyo.zlibx.core.network.DomainFailover
import io.github.minglaiyo.zlibx.core.network.NetworkClient
import kotlinx.coroutines.flow.first
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import javax.inject.Inject

/** 关联书单卡片（详情页底部 `.related-booklists-block` 里的一张 z-booklist）。 */
data class RelatedBooklist(
    val id: String,
    val name: String,
    /** 当前线路下的绝对地址（/booklist/{id}/{hash}/...）。 */
    val url: String,
    val coverUrl: String? = null,
    val count: Int? = null,
    val author: String? = null,
)

/**
 * 详情页"关联书单"数据层。对照原版 book_detail_extras.dart
 * parseRelatedBooklists + Booklist.fromElement：
 *
 * - 进入关联书单页时抓一次书的详情页 HTML（`/book/{hash}/{slug}.html`，
 *   `Accept: text/html`），服务端已把 `z-booklist` 卡片渲染进
 *   `.related-booklists-block`，无需额外 AJAX。
 * - 卡片：`id`/`href` 定位书单，`topic` 是名称、`quantity` 是册数、
 *   `author` 是作者；封面取第一个 `<z-cover>` 的 `<img data-src>`。
 * - 抓回来是浏览器验证墙（DDoS-Guard/Cloudflare 挑战页）时按失败返回，
 *   UI 给重试而不是误报"没有书单"。
 */
class RelatedBooklistsRepository @Inject constructor(
    private val networkClient: NetworkClient,
    private val domainFailover: DomainFailover,
) {

    suspend fun fetch(href: String): AppResult<List<RelatedBooklist>> {
        val path = pagePath(href)
        if (!path.startsWith("/book/")) {
            return AppResult.Failure(AppError.Parse("bad book href"))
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
        val baseUrl = runCatching { networkClient.baseUrlRepository.baseUrl.first() }
            .getOrDefault("https://z-library.sk")
        // 挑战页判定（整页转小写）与 Jsoup 解析都是 CPU 工作，放后台线程。
        return BackgroundParsing.runCatching {
            if (looksLikeChallenge(html)) {
                return@runCatching AppResult.Failure(
                    AppError.Network(NetworkKind.CLIENT, message = "browser check page"),
                )
            }
            val doc = Jsoup.parse(html)
            // 连书页骨架都没有：多半是服务器错误页/软 404，不当作"确实没有关联书单"。
            if (doc.selectFirst(".related-booklists-block") == null &&
                doc.selectFirst(".bookDetailsBox") == null &&
                doc.selectFirst("z-booklist") == null
            ) {
                return@runCatching AppResult.Failure(AppError.Parse("not a book page"))
            }
            AppResult.Success(parseRelatedBooklists(doc, baseUrl))
        }.getOrElse { AppResult.Failure(AppError.Parse(it.message)) }
    }

    /** 只取路径（保留 query）：原版只认同域路径，换线后仍走当前主镜像。 */
    private fun pagePath(href: String): String {
        val trimmed = href.trim()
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

    companion object {
        private val NUMERIC = Regex("^\\d+$")

        fun parseRelatedBooklists(doc: Document, baseUrl: String): List<RelatedBooklist> {
            val block = doc.selectFirst(".related-booklists-block")
            val cards: List<Element> = if (block != null) {
                block.select("z-booklist")
            } else {
                doc.select("z-booklist")
            }
            val out = mutableListOf<RelatedBooklist>()
            val seen = HashSet<String>()
            for (el in cards) {
                val name = el.attr("topic").trim()
                if (name.isEmpty()) continue
                val href = el.attr("href").trim()
                val idAttr = el.attr("id").trim()
                val id = if (NUMERIC.matches(idAttr)) {
                    idAttr
                } else {
                    Regex("/booklist/(\\d+)").find(href)?.groupValues?.getOrNull(1)
                } ?: continue
                if (!seen.add(id)) continue
                val coverRaw = el.selectFirst("z-cover img")?.let { img ->
                    img.attr("data-src").trim().ifEmpty { img.attr("src").trim() }
                }.orEmpty()
                    .ifEmpty {
                        el.select("img").firstNotNullOfOrNull { img ->
                            img.attr("data-src").trim().ifEmpty { img.attr("src").trim() }
                                .ifEmpty { null }
                        }.orEmpty()
                    }
                val url = when {
                    href.startsWith("http://") || href.startsWith("https://") -> href
                    href.startsWith("/") -> baseUrl.trimEnd('/') + href
                    href.isNotEmpty() -> baseUrl.trimEnd('/') + "/" + href
                    else -> ""
                }
                if (url.isEmpty()) continue
                out.add(
                    RelatedBooklist(
                        id = id,
                        name = name,
                        url = url,
                        coverUrl = resolveUrl(coverRaw, baseUrl),
                        count = el.attr("quantity").trim().toIntOrNull(),
                        author = el.attr("author").trim().ifEmpty { null },
                    ),
                )
            }
            return out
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
    }
}
