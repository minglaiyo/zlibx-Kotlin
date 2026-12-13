package io.github.minglaiyo.zlibx.core.network

import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.dnsoverhttps.DnsOverHttps
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.ArrayList
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * 加密 DNS（DNS over HTTPS）+ 多源交叉验证。
 *
 * 背景（Flutter 原版 network_error.dart 对 DNS 失败的提示就是官方答案）：
 * 部分运营商对 Z-Library 域名族做 DNS 污染，系统解析全部失败而网络本身
 * 可达（浏览器自带 Secure DNS 所以打得开、App 却「域名解析失败」）。这里
 * 把原版「请把 DNS 改成 1.1.1.1 / 8.8.8.8」的建议自动化进 App：
 *
 * 1. DoH 阿里 dns.alidns.com（223.5.5.5 bootstrap，国内网络稳定可达）；
 * 2. DoH 腾讯 doh.pub（119.29.29.29 bootstrap，同上）；
 * 3. DoH 1.1.1.1（IP 直连；部分网络 443 被阻断，仅作补充）；
 * 4. DoH dns.google（8.8.8.8 bootstrap，海外/补充）；
 * 5. 系统 DNS 兜底（全部 DoH 不可用时保持原行为）。
 *
 * 实测（2026-12）两个新事实，催生了本版的两项加固：
 *
 * a) **国内公共 DoH 也会返回被污染的假 IP**：GFW 在国内递归解析器到境外
 *    权威服务器的路径上注入假应答，所以阿里/腾讯 DoH 对 z-library.sk
 *    返回 31.13.x（Facebook 段）、216.146.x、128.242.x 等假地址，且两个
 *    源给出的假 IP 互不相同（注入是随机的）。[isPoisonAddress] 把已知
 *    GFW 假 IP 段从每个源的结果里剔除。
 * b) **真 IP 稳定、假 IP 随机**：多个源都返回的地址（共识）几乎必然是真
 *    的。[lookup] 并发查询全部源（限时），先返回共识 IP，其次返回任何
 *    未被判为污染的 IP；全部为空才抛 UnknownHostException。
 *
 * 只解 DNS 污染；若封锁是 SNI/IP 级（连接被掐断），DoH 无能为力，需 VPN。
 * 查询仅含被解析的域名，不携带任何用户数据。
 */
class DohDns(
    /** 按优先级排列的 DNS 源；并发查询，限时汇总。 */
    val sources: List<Dns>,
) : Dns {

    /**
     * 解析结果缓存。搜索、探测、下载会对同一批域名反复解析；没有缓存时
     * 一次线路探测（几十个域名 × 五个源）会把 DoH 的每主机并发配额打满，
     * 后到的查询全部排到超时——表现为「明明单个域名能解析，整体却全失败」。
     */
    private val cache = java.util.concurrent.ConcurrentHashMap<String, CacheEntry>()

    private class CacheEntry(
        val addresses: List<InetAddress>,
        val expiresAtMillis: Long,
    )

    override fun lookup(hostname: String): List<InetAddress> {
        val nowMillis = System.currentTimeMillis()
        cache[hostname]?.let { entry ->
            if (entry.expiresAtMillis > nowMillis) return entry.addresses
            cache.remove(hostname, entry)
        }
        val resolved = resolve(hostname)
        cache[hostname] = CacheEntry(resolved, nowMillis + CACHE_TTL_MILLIS)
        return resolved
    }

    private fun resolve(hostname: String): List<InetAddress> {
        if (sources.size == 1) {
            // 单源（单测/自定义）：直接取，仍过滤污染段。
            val addresses = try {
                sources.single().lookup(hostname)
            } catch (_: Exception) {
                emptyList()
            }.filter { !isPoisonAddress(it) }
            if (addresses.isEmpty()) throw UnknownHostException("no usable address for $hostname")
            return addresses
        }
        val deadline = System.nanoTime() + LOOKUP_BUDGET_NANOS
        val futures = ArrayList<Future<List<InetAddress>>>(sources.size)
        for (dns in sources) {
            futures.add(
                DNS_POOL.submit<List<InetAddress>> {
                    try {
                        dns.lookup(hostname)
                    } catch (_: Exception) {
                        emptyList()
                    }
                },
            )
        }
        // 「先到先得」：轮询已完成的源，拿到第一个干净答案后只再等
        // CONSENSUS_WINDOW 收集共识，然后立刻返回。原实现按 sources 顺序
        // 逐个 future.get()，最慢的源会把预算吃光——阿里 30ms 就返回的
        // 结果，也要等 Google 的 2.5s 超时才能用。
        val perSource = ArrayList<List<InetAddress>>(sources.size)
        val pending = ArrayList(futures)
        var firstCleanAt = 0L
        while (pending.isNotEmpty()) {
            if (System.nanoTime() >= deadline) break
            val iterator = pending.iterator()
            while (iterator.hasNext()) {
                val future = iterator.next()
                if (!future.isDone) continue
                perSource.add(
                    try {
                        future.get()
                    } catch (_: Exception) {
                        emptyList()
                    },
                )
                iterator.remove()
            }
            val hasClean = perSource.any { list -> list.any { !isPoisonAddress(it) } }
            if (hasClean && firstCleanAt == 0L) firstCleanAt = System.nanoTime()
            if (firstCleanAt != 0L && System.nanoTime() - firstCleanAt >= CONSENSUS_WINDOW_NANOS) {
                break
            }
            try {
                Thread.sleep(POLL_INTERVAL_MILLIS)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                break
            }
        }
        pending.forEach { it.cancel(true) }
        // 逐源剔除污染段。
        val clean = perSource.map { list -> list.filter { !isPoisonAddress(it) } }
        // 共识统计：跨源去重后计数（同一源内的多条记录只算一次）。
        val votes = HashMap<String, AtomicInteger>()
        for (list in clean) {
            for (key in list.map { it.hostAddress }.toSet()) {
                votes.getOrPut(key) { AtomicInteger() }.incrementAndGet()
            }
        }
        val consensus = clean.flatten()
            .filter { (votes[it.hostAddress]?.get() ?: 0) >= 2 }
            .distinct()
        if (consensus.isNotEmpty()) return orderByReachability(consensus)
        val anyClean = clean.flatten().distinct()
        if (anyClean.isNotEmpty()) return orderByReachability(anyClean)
        // 最后一层兜底：DoH 全灭（运营商阻断 DoH、或设备本身只能走运营商
        // 递归解析器）时，再给系统解析一次**不受 2.5s 预算限制**的机会。系统
        // 源虽然也在 sources 里，但慢于此预算就会被丢弃。宁可返回一个可能被
        // 污染的地址（连接层还有机会失败一次），也不要直接 NO_ROUTE 让上层
        // 放弃——Flutter 原版从来只有系统 DNS 这一条路。
        // 仅当链路里确实含系统源（生产默认链）时才兜底：自定义/单测的源链
        // 不应在"全部失败"之外偷偷引入系统解析。
        val system = if (sources.any { it === Dns.SYSTEM }) {
            try {
                Dns.SYSTEM.lookup(hostname)
            } catch (_: Exception) {
                emptyList()
            }
        } else {
            emptyList()
        }
        if (system.isNotEmpty()) return orderByReachability(system)
        throw UnknownHostException("no usable address for $hostname (all sources failed or poisoned)")
    }

    /**
     * 同一域名常解析出多个 Cloudflare anycast 地址，其中个别在当前网络被
     * 阻断（实测 bookroom.lifestyle 的 172.67.214.220 连不上、104.21.16.166
     * 正常）。OkHttp 按返回顺序逐个连接，坏 IP 排前面就要白等满
     * connectTimeout 才轮到下一个——搜索表现为 10s 超时。
     *
     * 这里对前两个地址并行做 443 可达性预筛，能连的排前面。**只排序不删除**：
     * 预筛失败可能只是瞬时抖动，删掉反而会让本来能连的地址丢失。
     */
    private fun orderByReachability(addresses: List<InetAddress>): List<InetAddress> {
        if (addresses.size < 2) return addresses
        val probed = addresses.take(REACHABILITY_PROBE_LIMIT)
        // 并行探测：串行两个地址要 800ms，批量解析时会把 2.5s 的 DNS 预算
        // 直接顶穿（0.5.2 就是这样把 10/50 打成 0/50 的）。并行后总耗时
        // 只是一个探测超时。
        val futures = probed.associateWith { address ->
            REACHABILITY_POOL.submit<Long> { reachabilityMillis(address) }
        }
        val latencies = futures.mapValues { (_, future) ->
            try {
                future.get(REACHABILITY_TIMEOUT_MILLIS + 150, TimeUnit.MILLISECONDS)
            } catch (_: Exception) {
                future.cancel(true)
                Long.MAX_VALUE
            }
        }
        return addresses.sortedBy { latencies[it] ?: Long.MAX_VALUE / 2 }
    }

    /** 到 address:443 的 TCP 连通耗时；失败返回 Long.MAX_VALUE。 */
    private fun reachabilityMillis(address: InetAddress): Long {
        val startedAt = System.nanoTime()
        return try {
            java.net.Socket().use { socket ->
                socket.connect(
                    java.net.InetSocketAddress(address, 443),
                    REACHABILITY_TIMEOUT_MILLIS.toInt(),
                )
            }
            (System.nanoTime() - startedAt) / 1_000_000
        } catch (_: Exception) {
            Long.MAX_VALUE
        }
    }

    companion object {

        /**
         * 单次查询的总时间预算：全部源并发跑，超时的源直接放弃。
         * DNS 慢就尽快用已有结果，不拖累正常请求。
         */
        private val LOOKUP_BUDGET_NANOS: Long = TimeUnit.MILLISECONDS.toNanos(3_500)

        /** 拿到第一个干净答案后，继续等其它源做共识的时间窗。 */
        private val CONSENSUS_WINDOW_NANOS: Long = TimeUnit.MILLISECONDS.toNanos(300)

        /** 等待已完成的源的轮询间隔。 */
        private const val POLL_INTERVAL_MILLIS: Long = 40

        /** 解析结果缓存时长（域名 IP 变动远没有这么频繁）。 */
        private const val CACHE_TTL_MILLIS: Long = 5 * 60 * 1000

        /** 并发查询线程上限；固定池防止几十个域名同时解析时线程爆掉。 */
        private const val DNS_POOL_SIZE = 24

        /** 可达性探测独立线程池：不能和 DNS 池共用，否则解析线程等探测会死锁。 */
        private const val REACHABILITY_POOL_SIZE = 8

        /** 最多对几个地址做 443 可达性预筛（按 DNS 返回顺序取前几个）。 */
        private const val REACHABILITY_PROBE_LIMIT = 2

        /** 单个地址的可达性探测超时：短到不拖慢首屏，长到能区分「通/不通」。 */
        private const val REACHABILITY_TIMEOUT_MILLIS = 300L

        /** 并发查询线程池（守护线程，进程级共享）。 */
        private val DNS_POOL = java.util.concurrent.Executors.newFixedThreadPool(DNS_POOL_SIZE) { runnable ->
            Thread(runnable, "doh-dns").apply { isDaemon = true }
        }

        /** 可达性预筛线程池，与 DNS 池隔离。 */
        private val REACHABILITY_POOL = java.util.concurrent.Executors
            .newFixedThreadPool(REACHABILITY_POOL_SIZE) { runnable ->
                Thread(runnable, "dns-reachability").apply { isDaemon = true }
            }

        /**
         * 已知 GFW DNS 污染假 IP 段（2026-12 实测 + 长期公开记录的高频池）。
         * 命中即丢弃——假 IP 是随机注入的，连接它们只有超时/TLS 失败。
         */
        private val POISON_RANGES = listOf(
            "31.13.64.0/18",      // Facebook 段（z-library.sk 实测假 IP 31.13.68.169）
            "104.244.40.0/21",    // Twitter 段（workers.dev 实测假 IP 104.244.46.185）
            "128.242.0.0/16",     // 1lib.sk / article.sk 实测假 IP
            "216.146.0.0/16",     // 腾讯 DoH 对多个被污染域名的假 IP
            "45.148.10.0/24",     // article.sk 腾讯假 IP
            "23.225.141.0/24",    // articles.sk 阿里假 IP
            "69.63.176.0/20",     // Facebook 老段
        )

        /** 地址是否落在已知污染假 IP 段内。 */
        fun isPoisonAddress(address: InetAddress): Boolean {
            if (address is java.net.Inet6Address) return false
            val bytes = address.address
            if (bytes.size != 4) return false
            val value = ((bytes[0].toInt() and 0xFF) shl 24) or
                ((bytes[1].toInt() and 0xFF) shl 16) or
                ((bytes[2].toInt() and 0xFF) shl 8) or
                (bytes[3].toInt() and 0xFF)
            return POISON_RANGES.any { inCidr(value, it) }
        }

        private fun inCidr(value: Int, cidr: String): Boolean {
            val parts = cidr.split("/")
            val network = inetToValue(InetAddress.getByName(parts[0]))
            val prefix = parts[1].toInt()
            if (prefix <= 0) return true
            val mask = (-1 shl (32 - prefix))
            return (value and mask) == (network and mask)
        }

        private fun inetToValue(address: InetAddress): Int {
            val bytes = address.address
            return ((bytes[0].toInt() and 0xFF) shl 24) or
                ((bytes[1].toInt() and 0xFF) shl 16) or
                ((bytes[2].toInt() and 0xFF) shl 8) or
                (bytes[3].toInt() and 0xFF)
        }

        /** 默认源链：DoH 阿里 → DoH 腾讯 → DoH 1.1.1.1 → DoH dns.google → 系统。 */
        fun createDefault(): DohDns {
            // DoH 查询专用客户端：干净（无业务拦截器/无 Cookie）、短超时，
            // DNS 慢就尽快换源，不拖累正常请求。
            //
            // dispatcher/连接池必须放大：DoH 的所有请求都打到同一台主机
            // （dns.alidns.com 等），OkHttp 默认每主机只放 5 个并发，其余排队
            // 到连接超时。线路探测一次要解析几十个域名，默认配额会让后到的
            // 查询全部失败——这正是「单个域名能解析、整页却全红」的成因。
            val dohClient = OkHttpClient.Builder()
                .dispatcher(
                    okhttp3.Dispatcher().apply {
                        maxRequests = 64
                        maxRequestsPerHost = 32
                    },
                )
                .connectionPool(okhttp3.ConnectionPool(24, 5, TimeUnit.MINUTES))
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
