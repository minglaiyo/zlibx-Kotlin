package io.github.minglaiyo.zlibx.feature.comments.data

import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.core.common.BackgroundParsing
import io.github.minglaiyo.zlibx.core.common.HtmlText
import io.github.minglaiyo.zlibx.core.network.DomainFailover
import io.github.minglaiyo.zlibx.core.network.NetworkClient
import io.github.minglaiyo.zlibx.feature.booklist.data.BooklistCard
import kotlinx.coroutines.flow.first
import org.jsoup.Jsoup
import javax.inject.Inject

/**
 * 用户资料页数据层（对照原版 profile_booklists_controller.dart）：
 * 资料文档 `GET /profile/{userId}/{hash}` 的服务端渲染书单 tab
 * （`div[z-tab="booklists"]` 里的 `<z-booklist>` 卡片，同 /booklists
 * 列表页形状），每份文档最多 10 张卡；更多书单在分页路由
 * `/profile/{userId}/{hash}/booklists?page=N`（同形状），页数从书单
 * tab 的分页器（`.paginator_booklists`）链接里最大的 `page=` 取。
 */
class UserProfileRepository @Inject constructor(
    private val networkClient: NetworkClient,
    private val domainFailover: DomainFailover,
) {

    /** 第 [page] 份书单文档（1 起页码；1 = 资料文档本体）。 */
    suspend fun fetchBooklistsPage(userId: String, userHash: String, page: Int): AppResult<ProfileBooklistsPage> {
        if (userId.isEmpty()) {
            return AppResult.Failure(AppError.Parse("missing user id"))
        }
        val path = if (page <= 1) {
            "/profile/$userId/$userHash"
        } else {
            "/profile/$userId/$userHash/booklists?page=$page"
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
                    AppError.Network(
                        kind = io.github.minglaiyo.zlibx.core.common.NetworkKind.CLIENT,
                        message = "browser check page",
                    ),
                )
            }
            val doc = Jsoup.parse(html)
            val tab = doc.selectFirst("div[z-tab=booklists]")
            val cards = (tab ?: doc).select("z-booklist")
                .mapNotNull { parseProfileCard(it, baseUrl) }
            AppResult.Success(
                ProfileBooklistsPage(
                    lists = cards,
                    pagesTotal = parsePagesTotal(tab ?: doc),
                ),
            )
        }.getOrElse { AppResult.Failure(AppError.Parse(it.message ?: "profile parse failed")) }
    }

    private fun parseProfileCard(el: org.jsoup.nodes.Element, baseUrl: String): BooklistCard? {
        val name = el.attr("topic").trim()
        val href = el.attr("href").trim()
        if (name.isEmpty() && href.isEmpty()) return null
        val idAttr = el.attr("id").trim().ifEmpty { href.trimEnd('/').substringAfterLast('/') }
        val covers = el.select("img").take(5).mapNotNull { img ->
            img.attr("data-src").trim().ifEmpty { img.attr("src").trim() }.ifEmpty { null }
        }
        return BooklistCard(
            id = idAttr,
            name = name,
            description = HtmlText.toPlainText(el.attr("description")).orEmpty(),
            author = el.attr("author").trim().ifEmpty { el.attr("authorprofile").trim() },
            authorProfile = el.attr("authorprofile").trim(),
            count = el.attr("quantity").trim().toIntOrNull(),
            color = el.attr("color").trim().toIntOrNull(),
            url = if (href.startsWith("http")) href else baseUrl.trimEnd('/') + href,
            coverUrl = covers.firstOrNull(),
        )
    }

    /** 书单 tab 分页器里的最大 `page=`；没有分页器就是 1 页。 */
    internal fun parsePagesTotal(tab: org.jsoup.nodes.Element): Int {
        val pag = tab.selectFirst(".paginator_booklists") ?: return 1
        var max = 1
        for (a in pag.select("a[href]")) {
            val match = Regex("""[?&]page=(\d+)""").find(a.attr("href")) ?: continue
            match.groupValues[1].toIntOrNull()?.let { if (it > max) max = it }
        }
        return max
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
        /** 每份文档服务端最多渲染的书单数（原版同款约束）。 */
        const val PAGE_SIZE: Int = 10
    }
}

/** 一份书单文档：卡片 + 总文档数。 */
data class ProfileBooklistsPage(
    val lists: List<BooklistCard>,
    val pagesTotal: Int = 1,
)
