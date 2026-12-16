package io.github.minglaiyo.zlibx.feature.diagnostics

import io.github.minglaiyo.zlibx.BuildConfig
import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.core.errorreport.ErrorReportFormatter
import io.github.minglaiyo.zlibx.core.errorreport.ErrorReporter
import io.github.minglaiyo.zlibx.core.network.BaseUrlRepository
import io.github.minglaiyo.zlibx.core.network.BaseUrls
import io.github.minglaiyo.zlibx.core.network.DohDns
import io.github.minglaiyo.zlibx.core.network.DomainFailover
import io.github.minglaiyo.zlibx.core.network.NetworkClient
import io.github.minglaiyo.zlibx.feature.search.data.MirrorProvider
import io.github.minglaiyo.zlibx.feature.search.domain.SearchSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 设备端网络诊断：把当前网络下 App 真实看到的网络状态、DNS 解析、线路
 * 连通性和 eAPI 搜索状态整理成一份可截图/复制的报告。
 *
 * 设计动机：多次"沙箱能通、设备不通"的分歧无法靠环境复现，必须让设备
 * 自己说话。报告只包含公开域名与 HTTP 状态，不含任何凭据/账号信息。
 *
 * 0.5.0 起先测**不依赖 DNS 的裸 TCP**：若到公共 DNS 的 IP:端口都不通，
 * 问题在 App 出站链路（代理/联网权限/网络本身），继续换域名没有意义。
 */
@Singleton
class DiagnosticsRunner @Inject constructor(
    private val networkClient: NetworkClient,
    private val dohDns: DohDns,
    private val baseUrlRepository: BaseUrlRepository,
    private val deviceNetworkProbe: DeviceNetworkProbe,
    private val mirrorProvider: MirrorProvider,
    private val domainFailover: DomainFailover,
    private val errorReporter: ErrorReporter,
) {

    private val dnsSourceNames = listOf("阿里", "腾讯", "Cloudflare", "Google", "系统")

    /** 诊断里逐源解析的域名（一个旧主力 + 一个新域 + workers 代理）。 */
    private val resolveHosts = listOf(
        "bookroom.lifestyle",
        "z-library.sk",
        "proxy.zlibraryproxies.workers.dev",
    )

    suspend fun run(): String = withContext(Dispatchers.IO) {
        val report = StringBuilder()
        val current = runCatching { baseUrlRepository.baseUrl.first() }
            .getOrDefault("(读取失败)")
        val currentHost = current.toHttpUrlOrNull()?.host ?: current

        report.appendLine("zlibx ${BuildConfig.VERSION_NAME} 网络诊断")
        report.appendLine(
            "时间: " + SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date()),
        )
        report.appendLine("当前线路: $current")
        report.appendLine()

        report.appendLine("== 设备网络 ==")
        report.appendLine(
            runCatching { deviceNetworkProbe.snapshot() }
                .getOrElse { "读取网络状态失败: " + it.javaClass.simpleName + ": " + (it.message ?: "") },
        )
        report.appendLine("裸 TCP（不经 DNS，4s 超时）:")
        report.appendLine(
            runCatching { deviceNetworkProbe.tcpProbes().joinToString("\n") }
                .getOrElse { "  探测失败: " + it.javaClass.simpleName },
        )
        report.appendLine()

        report.appendLine("== DNS 解析（逐源） ==")
        for (host in resolveHosts) {
            report.appendLine(host)
            dohDns.sources.forEachIndexed { index, dns ->
                val name = dnsSourceNames.getOrElse(index) { "源${index + 1}" }
                val answer = try {
                    withTimeout(5_000) { dns.lookup(host) }
                        .joinToString(",") { address ->
                            val mark = if (DohDns.isPoisonAddress(address)) "(假IP?)" else ""
                            address.hostAddress + mark
                        }
                        .ifEmpty { "空结果" }
                } catch (e: Exception) {
                    "失败 " + e.javaClass.simpleName +
                        (e.message?.take(100)?.let { ": $it" } ?: "")
                }
                report.appendLine("  $name: $answer")
            }
        }
        report.appendLine()

        report.appendLine("== 线路连通性（全部候选并发，GET /eapi/info/languages，2xx 算通） ==")
        val candidates = candidates()
        val semaphore = Semaphore(PROBE_CONCURRENCY)
        val startedAll = System.nanoTime()
        val results = candidates.map { candidate ->
            async {
                semaphore.withPermit {
                    val startedAt = System.nanoTime()
                    val response = networkClient.probeGet(
                        "$candidate${DomainFailover.HEALTH_PATH}",
                        followRedirects = true,
                        timeoutMillis = PER_HOST_TIMEOUT_MILLIS,
                    )
                    val elapsed = (System.nanoTime() - startedAt) / 1_000_000
                    Triple(candidate, response?.status, elapsed)
                }
            }
        }.awaitAll()
        val working = results
            .filter { it.second != null && it.second!! in 200..299 }
            .sortedBy { it.third }
        report.appendLine(
            "  可用 ${working.size}/${candidates.size} 条，总耗时 " +
                "${(System.nanoTime() - startedAll) / 1_000_000}ms",
        )
        working.take(15).forEach { (candidate, status, elapsed) ->
            report.appendLine("  OK $candidate -> HTTP $status, ${elapsed}ms")
        }
        if (working.isEmpty()) {
            results.take(8).forEach { (candidate, status, elapsed) ->
                report.appendLine(
                    "  失败 $candidate -> " +
                        (status?.let { "HTTP $it" } ?: "连接失败") + ", ${elapsed}ms",
                )
            }
        }
        // 当前线路不可用（或明显更慢）时直接切到最快可用线路：诊断不只
        // 报病，顺手把 App 修好，用户下一次搜索就走可用线路。
        val best = working.firstOrNull()
        if (best != null && best.first != current) {
            runCatching { baseUrlRepository.setBaseUrl(best.first) }
            report.appendLine("  已切换到最快可用线路: ${best.first}")
        }
        report.appendLine()

        report.appendLine("== eAPI 搜索（走过线路故障转移，匿名） ==")
        val search = domainFailover.run { base ->
            networkClient.postForm(
                urlOrPath = "$base/eapi/book/search",
                fields = mapOf("message" to "test", "page" to 1, "limit" to 5),
                headers = mapOf("source" to "android"),
                parse = { it },
                baseUrlOverride = base,
            )
        }
        when (search) {
            is AppResult.Success -> report.appendLine(
                "  OK ${search.value.length} 字节: " + search.value.take(90),
            )
            is AppResult.Failure -> report.appendLine("  失败: " + describe(search.error))
        }
        val after = runCatching { baseUrlRepository.baseUrl.first() }
            .getOrDefault(current)
        if (after != current) report.appendLine("  已自动切换到: $after")
        report.appendLine()

        report.appendLine("== 最近错误（最多 5 条，完整列表见 设置 → 错误报告） ==")
        val recentErrors = errorReporter.listReports()
        report.appendLine("  共 ${recentErrors.size} 条")
        report.appendLine(ErrorReportFormatter.formatSummary(recentErrors))

        report.toString()
    }

    /** SLUM 镜像（前）+ 内置全表（后），按 host 去重，与 DomainFailover 一致。 */
    private suspend fun candidates(): List<String> {
        val slum = runCatching { mirrorProvider.mirrors(SearchSource.ZLIBRARY) }
            .getOrDefault(emptyList())
        val seen = HashSet<String>()
        val merged = ArrayList<String>()
        for (raw in slum + BaseUrls.ZLIBRARY_MIRRORS.map { "https://$it" }) {
            val trimmed = raw.trim().trimEnd('/')
            val url = if (trimmed.startsWith("http")) trimmed else "https://$trimmed"
            val host = url.toHttpUrlOrNull()?.host?.lowercase() ?: continue
            if (seen.add(host)) merged.add(url.substringBefore("://") + "://" + host)
        }
        return merged
    }

    private fun describe(error: AppError): String = when (error) {
        is AppError.Network -> buildString {
            append("Network(").append(error.kind)
            error.httpCode?.let { append(", http=").append(it) }
            append(")")
            error.cause?.let { cause ->
                append(" cause=").append(cause.javaClass.simpleName)
                cause.message?.take(80)?.let { append(": ").append(it) }
            }
        }
        is AppError.Parse -> "Parse(" + (error.detail ?: "") + ")"
        is AppError.Auth -> "Auth(" + error.kind + ")"
        is AppError.Storage -> "Storage(" + error.kind + ")"
        is AppError.Cancelled -> "Cancelled"
        is AppError.Unknown -> "Unknown"
    }

    private companion object {
        /** 每条线路的探测超时；与 DomainFailover 一致，避免整页卡太久。 */
        const val PER_HOST_TIMEOUT_MILLIS = 4_000L

        /** 并发探测条数：太高会把 DoH 的每主机配额与连接池一起打爆。 */
        const val PROBE_CONCURRENCY = 6
    }
}
