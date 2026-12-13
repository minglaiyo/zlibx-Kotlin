package io.github.minglaiyo.zlibx.feature.diagnostics

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import dagger.hilt.android.qualifiers.ApplicationContext
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.Socket
import java.net.URI
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 不依赖 DNS 的设备侧网络证据：App 进程看到的网络状态、系统代理、私人
 * DNS，以及到几个公共 IP 的裸 TCP 连通性。
 *
 * 为什么需要它：设备上「所有域名解析全失败」有两种完全不同的原因——
 * 一种是域名被墙（换 IP/DNS 能救），另一种是**这个 App 的流量根本出不去**
 * （系统代理黑洞、应用被禁止联网、当前网络无外网）。只看 DNS 报错分不清，
 * 而裸 TCP 到 IP 不经过 DNS，能一锤定音。
 */
@Singleton
class DeviceNetworkProbe @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    fun snapshot(): String = buildString {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE)
            as? ConnectivityManager
        if (cm == null) {
            appendLine("活动网络: 无法读取 ConnectivityManager")
        } else {
            val caps = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) }
            append("活动网络: ")
            append(if (caps == null) "无（系统没有默认网络）" else transports(caps))
            if (caps != null) {
                append(" | INTERNET=").append(yesNo(caps.hasCapability(
                    NetworkCapabilities.NET_CAPABILITY_INTERNET,
                )))
                append(" VALIDATED=").append(yesNo(caps.hasCapability(
                    NetworkCapabilities.NET_CAPABILITY_VALIDATED,
                )))
                append(" metered=").append(yesNo(cm.isActiveNetworkMetered))
            }
            appendLine()

            val privateDns = runCatching {
                val lp = cm.activeNetwork?.let { cm.getLinkProperties(it) }
                when {
                    lp == null -> "未知"
                    lp.isPrivateDnsActive -> lp.privateDnsServerName ?: "严格模式(自动)"
                    else -> "未启用"
                }
            }.getOrDefault("未知")
            append("私人DNS: ").append(privateDns)
            append(" | 后台数据: ").append(restrictBackground(cm))
            appendLine()
        }
        append("系统代理: ").append(systemProxy())
    }

    /**
     * 裸 TCP 连通性（目标都是 IP 字面量，不经过 DNS）。4 秒超时。
     * 全部失败 = 该 App 的出站流量在 IP 层就不通，与域名/污染无关。
     */
    fun tcpProbes(): List<String> = listOf(
        "223.5.5.5:443" to 443,      // 阿里 DoH
        "1.1.1.1:443" to 443,        // Cloudflare DoH
        "8.8.8.8:53" to 53,          // Google DNS
        "39.156.66.10:443" to 443,   // 百度（国内基线）
    ).map { (label, port) ->
        val host = label.substringBefore(':')
        val startedAt = System.nanoTime()
        val result = try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), TCP_TIMEOUT_MILLIS)
            }
            "OK"
        } catch (e: Exception) {
            "失败 " + e.javaClass.simpleName + ": " + (e.message ?: "").take(70)
        }
        val elapsed = (System.nanoTime() - startedAt) / 1_000_000
        "  $label -> $result, ${elapsed}ms"
    }

    private fun transports(caps: NetworkCapabilities): String {
        val list = buildList {
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) add("WIFI")
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) add("CELL")
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) add("VPN")
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) add("ETH")
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_BLUETOOTH)) add("BT")
        }
        return if (list.isEmpty()) "未知传输" else list.joinToString("+")
    }

    private fun restrictBackground(cm: ConnectivityManager): String = when (
        cm.restrictBackgroundStatus
    ) {
        ConnectivityManager.RESTRICT_BACKGROUND_STATUS_DISABLED -> "不受限"
        ConnectivityManager.RESTRICT_BACKGROUND_STATUS_WHITELISTED -> "白名单"
        ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED -> "被限制"
        else -> "未知"
    }

    private fun systemProxy(): String = runCatching {
        val selected = ProxySelector.getDefault()
            ?.select(URI("https://z-library.sk/"))
            ?.joinToString(", ") { proxy ->
                if (proxy.type() == Proxy.Type.DIRECT) {
                    "DIRECT"
                } else {
                    proxy.type().name + " " + proxy.address()
                }
            }
        selected?.takeIf { it.isNotBlank() } ?: "未设置"
    }.getOrDefault("读取失败")

    private fun yesNo(value: Boolean): String = if (value) "是" else "否"

    private companion object {
        const val TCP_TIMEOUT_MILLIS = 4_000
    }
}
