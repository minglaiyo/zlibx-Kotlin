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
 * 1. DoH 阿里 dns.alidns.com（223.5.5.5 bootstrap，国内网络稳定可达，
 *    实测对域名族解析无污染）；
 * 2. DoH 腾讯 doh.pub（119.29.29.29 bootstrap，同上）；
 * 3. DoH 1.1.1.1（IP 直连；部分网络 443 被阻断，仅作补充）；
 * 4. DoH dns.google（8.8.8.8 bootstrap，海外/补充）；
 * 5. 系统 DNS 兜底（全部 DoH 不可用时保持原行为）。
 *
 * 实测（2026-12）：阿里/腾讯 DoH 解析 bookroom.lifestyle 得到真实
 * Cloudflare CDN IP（104.21.16.166 / 172.67.214.220），该 IP 直连
 * eAPI 搜索返回 success:1——封锁只在 DNS 层，DoH 覆盖即恢复可用。
 * 而 1.1.1.1 的 DoH 端点在污染网络下往往整体不可达（首版仅用 CF/G
 * 失败的原因），故国内源必须放最前。DoH 生效后 SLUM 目录
 * （open-slum.org）也能在污染网络下拉取，为故障转移补上最新镜像。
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

        /** 默认源链：DoH 阿里 → DoH 腾讯 → DoH 1.1.1.1 → DoH dns.google → 系统。 */
        fun createDefault(): DohDns {
            // DoH 查询专用客户端：干净（无业务拦截器/无 Cookie）、短超时，
            // DNS 慢就尽快换源，不拖累正常请求。
            val dohClient = OkHttpClient.Builder()
                .connectTimeout(3, TimeUnit.SECONDS)
                .readTimeout(4, TimeUnit.SECONDS)
                .writeTimeout(4, TimeUnit.SECONDS)
                .build()

            fun doh(url: String, vararg bootstrap: String): DnsOverHttps =
                DnsOverHttps.Builder()
                    .client(dohClient)
                    .url(url.toHttpUrl())
                    .bootstrapDnsHosts(bootstrap.map { InetAddress.getByName(it) })
                    // 只查 A 记录：Android 蜂窝网络的 IPv6-only 由 464xlat/CLAT
                    // 合成 IPv4，避免 AAAA-only 结果在不支持 IPv6 的 Wi-Fi 下失败。
                    .includeIPv6(false)
                    .build()

            val alidns = doh(
                "https://dns.alidns.com/dns-query",
                "223.5.5.5", "223.6.6.6",
            )
            val tencent = doh(
                "https://doh.pub/dns-query",
                "119.29.29.29",
            )
            val cloudflare = doh("https://1.1.1.1/dns-query")
            val google = doh(
                "https://dns.google/dns-query",
                "8.8.8.8", "8.8.4.4",
            )
            return DohDns(listOf(alidns, tencent, cloudflare, google, Dns.SYSTEM))
        }
    }
}
