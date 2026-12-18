package io.github.minglaiyo.zlibx.feature.diagnostics

import io.github.minglaiyo.zlibx.BuildConfig
import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.core.errorreport.ErrorReportFormatter
import io.github.minglaiyo.zlibx.core.errorreport.ErrorReporter
import io.github.minglaiyo.zlibx.core.network.BaseUrlRepository
import io.github.minglaiyo.zlibx.core.network.DohDns
import io.github.minglaiyo.zlibx.core.network.DomainFailover
import io.github.minglaiyo.zlibx.core.network.LineCatalog
import io.github.minglaiyo.zlibx.core.network.LineSpeedTest
import io.github.minglaiyo.zlibx.core.network.NetworkClient
import io.github.minglaiyo.zlibx.feature.search.data.MirrorProvider
import io.github.minglaiyo.zlibx.feature.search.domain.SearchSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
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
 *
 * 线路连通性复用 [LineSpeedTest]（与线路页、故障转移同一套并发测速判据），
 * 结果按速度排序，并把最快可用线路写回（手动固定线路时不自动改）。
 */
@Singleton
class DiagnosticsRunner @Inject constructor(
    private val networkClient: NetworkClient,
    private val dohDns: DohDns,
    private val baseUrlRepository: BaseUrlRepository,
    private val deviceNetworkProbe: DeviceNetworkProbe,
    private val mirrorProvider: MirrorProvider,
    private val domainFailover: DomainFailover,
    private val lineSpeedTest: LineSpeedTest,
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

        report.appendLine("== 线路连通性（全部候选并发测速，GET /eapi/info/languages，2xx 算通；按速度排序） ==")
        val candidates = candidates()
        val startedAll = System.nanoTime()
        val results = lineSpeedTest.testAll(candidates)
        val working = results.filter { it.available }
        report.appendLine(
            "  可用 ${working.size}/${candidates.size} 条，总耗时 " +
                "${(System.nanoTime() - startedAll) / 1_000_000}ms",
        )
        working.take(15).forEach { result ->
            report.appendLine("  OK ${result.url} -> HTTP ${result.httpCode}, ${result.elapsedMillis}ms")
        }
        if (working.isEmpty()) {
            results.take(8).forEach { result ->
                report.appendLine(
                    "  失败 ${result.url} -> " +
                        (result.httpCode?.let { "HTTP $it" } ?: "连接失败") + ", ${result.elapsedMillis}ms",
                )
            }
        }
        // 当前线路不是最快可用线路时直接切过去：诊断不只报病，顺手把 App
        // 修好，用户下一次搜索就走最快线路。手动固定的线路尊重用户选择。
        val best = working.firstOrNull()
        val pinned = runCatching { baseUrlRepository.pinned.first() }.getOrDefault(false)
        if (best != null && best.url != current) {
            if (pinned) {
                report.appendLine("  当前为手动固定线路，未自动切换（最快可用: ${best.url}）")
            } else {
                runCatching { baseUrlRepository.setBaseUrl(best.url) }
                report.appendLine("  已切换到最快可用线路: ${best.url}")
            }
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

    /** 自定义线路（前）+ SLUM 镜像 + 内置全表（后），按 host 去重，与 DomainFailover 一致。 */
    private suspend fun candidates(): List<String> {
        val custom = runCatching { baseUrlRepository.customLines.first() }
            .getOrDefault(emptyList())
        val slum = runCatching { mirrorProvider.mirrors(SearchSource.ZLIBRARY) }
            .getOrDefault(emptyList())
        return LineCatalog.merge(custom, slum)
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
}
