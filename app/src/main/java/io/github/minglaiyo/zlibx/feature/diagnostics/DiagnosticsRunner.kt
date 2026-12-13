package io.github.minglaiyo.zlibx.feature.diagnostics

import io.github.minglaiyo.zlibx.BuildConfig
import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.core.network.BaseUrlRepository
import io.github.minglaiyo.zlibx.core.network.DohDns
import io.github.minglaiyo.zlibx.core.network.NetworkClient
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
 * 设备端网络诊断：把当前网络下 App 真实看到的 DNS 解析、线路连通性和
 * eAPI 搜索状态整理成一份可截图/复制的报告。
 *
 * 设计动机：多次"沙箱能通、设备不通"的分歧无法靠环境复现，必须让设备
 * 自己说话。报告只包含公开域名与 HTTP 状态，不含任何凭据/账号信息。
 */
@Singleton
class DiagnosticsRunner @Inject constructor(
    private val networkClient: NetworkClient,
    private val dohDns: DohDns,
    private val baseUrlRepository: BaseUrlRepository,
) {

    private val dnsSourceNames = listOf("阿里", "腾讯", "Cloudflare", "Google", "系统")

    /** 诊断里逐一测连通性的线路（覆盖服务端 advertise + 内置主力）。 */
    private val probeHosts = listOf(
        "bookroom.lifestyle",
        "bibliotheca.world",
        "z-library.sk",
        "1lib.sk",
        "article.sk",
        "articles.sk",
        "proxy.zlibraryproxies.workers.dev",
    )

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

        report.appendLine("== DNS 解析（逐源） ==")
        for (host in resolveHosts) {
            report.appendLine("$host")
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
                    "失败 ${e.javaClass.simpleName}"
                }
                report.appendLine("  $name: $answer")
            }
        }
        report.appendLine()

        report.appendLine("== 线路连通性（GET /eapi/info/languages，2xx 算通） ==")
        for (host in (listOf(currentHost) + probeHosts).distinct()) {
            if (host.isBlank()) continue
            val startedAt = System.nanoTime()
            val response = networkClient.probeGet(
                "https://$host${io.github.minglaiyo.zlibx.core.network.DomainFailover.HEALTH_PATH}",
                followRedirects = true,
            )
            val elapsed = (System.nanoTime() - startedAt) / 1_000_000
            report.appendLine(
                "  $host -> " + (
                    response?.let { "HTTP ${it.status}, ${elapsed}ms" }
                        ?: "连接失败, ${elapsed}ms"
                    ),
            )
        }
        report.appendLine()

        report.appendLine("== eAPI 搜索（当前线路，匿名） ==")
        val search = networkClient.postForm(
            urlOrPath = "$current/eapi/book/search",
            fields = mapOf("message" to "test", "page" to 1, "limit" to 5),
            headers = mapOf("source" to "android"),
            parse = { it },
        )
        when (search) {
            is AppResult.Success -> report.appendLine(
                "  OK ${search.value.length} 字节: " + search.value.take(90),
            )
            is AppResult.Failure -> report.appendLine("  失败: " + describe(search.error))
        }

        report.toString()
    }

    private fun describe(error: AppError): String = when (error) {
        is AppError.Network -> buildString {
            append("Network(").append(error.kind)
            error.httpCode?.let { append(", http=").append(it) }
            append(")")
            error.cause?.let { cause ->
                append(" cause=").append(cause.javaClass.simpleName)
                cause.message?.take(60)?.let { append(": ").append(it) }
            }
        }
        is AppError.Parse -> "Parse(" + (error.detail ?: "") + ")"
        is AppError.Auth -> "Auth(" + error.kind + ")"
        is AppError.Storage -> "Storage(" + error.kind + ")"
        is AppError.Cancelled -> "Cancelled"
        is AppError.Unknown -> "Unknown"
    }
}
