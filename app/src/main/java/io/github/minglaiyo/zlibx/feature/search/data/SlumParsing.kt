package io.github.minglaiyo.zlibx.feature.search.data

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.util.Locale

/** SLUM 目录服务的种类。阶段 2 只用 Anna 与 LibGen。 */
enum class MirrorService {
    ANNAS,
    LIBGEN,
}

enum class SlumStatus {
    UP,
    PROTECTED,
    DEGRADED,
    DOWN,
    UNKNOWN,
}

/** 保护厂商的“难缠程度”：无保护 0 → DiamWall 1 → DDoS-Guard 2 → Cloudflare 3 → 未知 4。 */
enum class Protection(val rank: Int) {
    NONE(0),
    DIAMWALL(1),
    DDOS_GUARD(2),
    CLOUDFLARE(3),
    UNKNOWN(4),
}

data class SlumSite(
    val service: MirrorService,
    val url: String,
    val host: String,
    val status: SlumStatus,
    val protection: Protection,
    val httpStatus: Int? = null,
    val latencyMs: Int? = null,
) {
    /** SLUM 说 down：绝不拿它搜索或下载。 */
    val isDown: Boolean get() = status == SlumStatus.DOWN

    /** 排序用的状态档：up 0、degraded 1、protected 2、unknown 3、down 9。 */
    val statusTier: Int
        get() = when (status) {
            SlumStatus.UP -> 0
            SlumStatus.DEGRADED -> 1
            SlumStatus.PROTECTED -> 2
            SlumStatus.UNKNOWN -> 3
            SlumStatus.DOWN -> 9
        }
}

/**
 * SLUM 目录页解析。照搬 Flutter 版 lib/core/slum.dart 的
 * parseSlumPage / sortSlumSites：
 *
 * - 每页是 `<div class="card" id="service.host">` 块，内有
 *   `a.card-title` 链接、`status-badge <status>`、受保护站点的
 *   "Protected Site" 厂商块、`Status:` / `Latency:` 两行。
 * - 状态先读 badge class，缺失时退到最后一个 `[data-status]`
 *   时间线读数；保护厂商从 "Protected Site" 后一个兄弟元素读，
 *   无厂商标注且状态为 UP 时才算无保护。
 * - `http://` 镜像升成 `https://`（应用禁明文流量）。
 * - 排序：down 最后 → 保护难度 → 状态档 → 延迟 → host。
 */
object SlumParsing {

    private val STATUS_WORD_REGEX =
        Regex("\\b(up|protected|degraded|down|unknown)\\b", RegexOption.IGNORE_CASE)
    private val NUMBER_REGEX = Regex("\\d+")

    fun parseSlumPage(
        html: String,
        service: MirrorService,
        skipHosts: Set<String> = emptySet(),
    ): List<SlumSite> {
        val document = Jsoup.parse(html)
        val sites = ArrayList<SlumSite>()
        for (card in document.select("div.card[id]")) {
            val href = card.selectFirst("a.card-title")?.attr("href")
            if (href.isNullOrEmpty()) continue
            val host = hostOf(href) ?: continue
            if (skipHosts.contains(host)) continue
            val status = parseStatus(card)
            val protection = parseProtection(card, status)
            sites += SlumSite(
                service = service,
                url = preferHttps(normalizeSlumUrl(href)),
                host = host,
                status = status,
                protection = protection,
                httpStatus = parseIntAfterLabel(card, "Status:"),
                latencyMs = parseIntAfterLabel(card, "Latency:"),
            )
        }
        return sites
    }

    fun sortSlumSites(sites: Iterable<SlumSite>): List<SlumSite> {
        return sites.sortedWith(
            compareBy<SlumSite> { it.isDown }
                .thenBy { it.protection.rank }
                .thenBy { it.statusTier }
                .thenBy { it.latencyMs ?: (1 shl 30) }
                .thenBy { it.host },
        )
    }

    /** 补 scheme（缺失时）、去尾部斜杠，供调用方直接拼路径。 */
    fun normalizeSlumUrl(href: String): String {
        var url = href.trim()
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            url = "https://$url"
        }
        while (url.endsWith('/')) {
            url = url.substring(0, url.length - 1)
        }
        return url
    }

    private fun preferHttps(url: String): String =
        if (url.startsWith("http://")) "https://${url.substring(7)}" else url

    private fun hostOf(href: String): String? {
        return try {
            val uri = java.net.URI(href.trim())
            uri.host?.takeIf { it.isNotEmpty() }
                ?: href.trim().removePrefix("https://").removePrefix("http://")
                    .substringBefore('/').substringBefore(':')
                    .takeIf { it.isNotEmpty() }
        } catch (e: Exception) {
            null
        }
    }

    private fun parseStatus(card: Element): SlumStatus {
        val badgeClass = card.selectFirst(".status-badge")?.attr("class") ?: ""
        val fromBadge = STATUS_WORD_REGEX.find(badgeClass)
            ?.groupValues?.getOrNull(1)?.let { statusFromWord(it) }
        if (fromBadge != null) return fromBadge
        // 时间线读数是旧到新排列，最后一个最新。
        val readings = card.select("[data-status]").map { it.attr("data-status") }
        for (value in readings.asReversed()) {
            val parsed = statusFromWord(value)
            if (parsed != null) return parsed
        }
        return SlumStatus.UNKNOWN
    }

    private fun statusFromWord(word: String?): SlumStatus? = when (word?.lowercase(Locale.ROOT)) {
        "up" -> SlumStatus.UP
        "protected" -> SlumStatus.PROTECTED
        "degraded" -> SlumStatus.DEGRADED
        "down" -> SlumStatus.DOWN
        "unknown" -> SlumStatus.UNKNOWN
        else -> null
    }

    private fun parseProtection(card: Element, status: SlumStatus): Protection {
        val vendor = vendorName(card)
        if (vendor != null) {
            val lower = vendor.lowercase(Locale.ROOT)
            return when {
                lower.contains("diamwall") -> Protection.DIAMWALL
                lower.contains("ddos") -> Protection.DDOS_GUARD
                lower.contains("cloudflare") -> Protection.CLOUDFLARE
                else -> Protection.UNKNOWN
            }
        }
        return if (status == SlumStatus.UP) Protection.NONE else Protection.UNKNOWN
    }

    private fun vendorName(card: Element): String? {
        for (strong in card.select("strong")) {
            if (strong.text().trim().lowercase(Locale.ROOT).contains("protected site")) {
                val name = strong.nextElementSibling()?.text()?.trim() ?: ""
                if (name.isNotEmpty()) return name
            }
        }
        return null
    }

    private fun parseIntAfterLabel(card: Element, label: String): Int? {
        for (div in card.select("div")) {
            val text = div.text()
            val index = text.indexOf(label)
            if (index == -1) continue
            val match = NUMBER_REGEX.find(text.substring(index + label.length))
            if (match != null) return match.value.toIntOrNull()
        }
        return null
    }
}
