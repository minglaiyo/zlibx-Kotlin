package io.github.minglaiyo.zlibx.core.network

import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.dnsoverhttps.DnsOverHttps
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

/**
 * 加密 DNS（DNS over HTTPS），按源顺序尝试、全失败回退系统 DNS。
 *
 * 背景（Flutter 原版 network_error.dart 对 DNS 失败的提示就是官方答案）：
 * 部分运营商对 Z-Library 域名族做 DNS 污染，系统解析全部失败而网络本身
 * 可达（浏览器自带 Secure DNS 所以打得开、App 却「域名解析失败」）。这里
 * 把原版「请把 DNS 改成 1.1.1.1 / 8.8.8.8」的建议自动化进 App：
 *
 * 1. DoH 1.1.1.1（IP 直连，证书含 IP SAN，不需要任何前置解析）；
 * 2. DoH dns.google（8.8.8.8 bootstrap 直连，绕过对 dns.google 本身的污染）；
 * 3. 系统 DNS 兜底（DoH 被整体封端口/网络时仍保持原行为）。
 *
 * 只解 DNS 污染；若封锁是 SNI/IP 级（连接被掐断），DoH 无能为力，需 VPN。
 * 查询仅含被解析的域名，不携带任何用户数据。
 */
class DohDns(
    /** 按优先级排列的 DNS 源；某个源抛异常或返回空则换下一个。 */
    val sources: List<Dns>,
) : Dns {

    override fun lookup(hostname: String): List<InetAddress> {
        for (dns in sources) {
            try {
                val addresses = dns.lookup(hostname)
                if (addresses.isNotEmpty()) return addresses
            } catch (_: Exception) {
                // 该源不可用（污染/超时/网络异常），换下一个。
            }
        }
        throw UnknownHostException("all DNS sources failed for $hostname")
    }

    companion object {

        /** 默认源链：DoH 1.1.1.1 → DoH dns.google(8.8.8.8) → 系统 DNS。 */
        fun createDefault(): DohDns {
            // DoH 查询专用客户端：干净（无业务拦截器/无 Cookie）、短超时，
            // DNS 慢就尽快换源，不拖累正常请求。
            val dohClient = OkHttpClient.Builder()
                .connectTimeout(3, TimeUnit.SECONDS)
                .readTimeout(4, TimeUnit.SECONDS)
                .writeTimeout(4, TimeUnit.SECONDS)
                .build()
            val cloudflare = DnsOverHttps.Builder()
                .client(dohClient)
                // IP 直连端点，不需要 bootstrap 解析。
                .url("https://1.1.1.1/dns-query".toHttpUrl())
                // 只查 A 记录：Android 蜂窝网络的 IPv6-only 由 464xlat/CLAT
                // 合成 IPv4，避免 AAAA-only 结果在不支持 IPv6 的 Wi-Fi 下失败。
                .includeIPv6(false)
                .build()
            val google = DnsOverHttps.Builder()
                .client(dohClient)
                .url("https://dns.google/dns-query".toHttpUrl())
                // dns.google 自身可能被污染：用 8.8.8.8/8.8.4.4 直连解析它。
                .bootstrapDnsHosts(
                    InetAddress.getByName("8.8.8.8"),
                    InetAddress.getByName("8.8.4.4"),
                )
                .includeIPv6(false)
                .build()
            return DohDns(listOf(cloudflare, google, Dns.SYSTEM))
        }
    }
}
