package io.github.minglaiyo.zlibx.core.network

import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.core.common.NetworkKind
import io.github.minglaiyo.zlibx.feature.search.data.MirrorProvider
import io.github.minglaiyo.zlibx.feature.search.domain.SearchSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ClosedReceiveChannelException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Z-Library 域名故障转移，照 Flutter 版的做法：
 *
 * - 候选线路 = open-slum.org 的 Z-Library 镜像（SLUM 顺序）在前 +
 *   内置域名全表（kBuiltInDomains，含服务端 advertise 的新域名）在后，
 *   按 host 去重（domain_provider.dart 的 domainListProvider）。
 * - 可用性判定与 Flutter 选择线路弹窗的测速一致
 *   （speed_test_provider._checkDomain）：GET `/eapi/info/languages`，
 *   跟随重定向，**2xx 算通**。早期版本用根页面探测，会被 CF 挑战/307
 *   墙误判为不可达。
 * - 全部候选并发探测，通的里面选最快的切换并固化为当前域名。
 * - 探测不带任何凭据（无 Cookie），与 Flutter 一致。
 *
 * 与 Flutter 的差别只有触发时机：Flutter 是选线页/测速时选线，搜索
 * 本身不换线；这里在当前域名请求传输失败/5xx 时跑同一套选线再重放。
 */
@Singleton
class DomainFailover @Inject constructor(
    private val networkClient: NetworkClient,
    private val baseUrlRepository: BaseUrlRepository,
    private val mirrorProvider: MirrorProvider,
) {
    /**
     * 是否启用故障转移。生产恒为 true；单测构造可传 false，让请求直连当前
     * 域名、保持既有的「超时/拒绝」契约断言不受探测影响。
     */
    var enabled: Boolean = true

    /** 候选覆盖（单测注入受控域名）；null 时按 SLUM + 内置全表合并。 */
    var mirrorsOverride: List<String>? = null

    /**
     * 对一次 eAPI 请求做故障转移。
     *
     * [request] 接收 `baseUrlOverride`（https://host），返回原始响应文本的结果。
     * 函数负责挑选域名、判断失败类型、切换与重放。
     */
    suspend fun <T> run(request: suspend (baseUrlOverride: String) -> AppResult<T>): AppResult<T> {
        val current = baseUrlRepository.baseUrl.first()
        val primary = request(current)
        if (!enabled || !isDomainFailure(primary)) return primary
        // 用户手动固定的线路不自动换（Flutter 版自定义线路语义）。
        if (baseUrlRepository.pinned.first()) return primary

        val working = pickWorkingDomain(current) ?: return primary
        val retry = request(working)
        if (retry is AppResult.Success && working != current) {
            runCatching { baseUrlRepository.setBaseUrl(working) }
        }
        // 重放仍失败时，返回重放结果（更贴近用户当前可用的线路状态）。
        return retry
    }

    /** 该失败是否意味着「域名不可达」，值得换一个镜像重试。 */
    private fun <T> isDomainFailure(result: AppResult<T>): Boolean {
        if (result !is AppResult.Failure) return false
        val error = result.error
        if (error !is AppError.Network) return false
        return when (error.kind) {
            NetworkKind.NO_ROUTE,
            NetworkKind.IO,
            NetworkKind.TIMEOUT,
            NetworkKind.TLS,
            NetworkKind.SERVER,
            NetworkKind.UNEXPECTED,
            -> true
            // 4xx：请求本身/会话问题，换域名无意义，也可能把 credential 发给别家。
            NetworkKind.CLIENT,
            NetworkKind.RATE_LIMITED,
            -> false
        }
    }

    /**
     * 候选合并（domainListProvider）：SLUM 镜像在前、内置全表在后，
     * 按 host 小写去重。当前域名已确认不可达，不再测它。
     */
    private suspend fun candidates(current: String, includeCurrent: Boolean): List<String> {
        mirrorsOverride?.let { override ->
            return override.map { normalizeCandidate(it) }
                .filter { includeCurrent || it != current }
                .distinct()
        }
        val slum = runCatching { mirrorProvider.mirrors(SearchSource.ZLIBRARY) }
            .getOrDefault(emptyList())
        val seen = HashSet<String>()
        val merged = ArrayList<String>()
        for (url in slum + BaseUrls.ZLIBRARY_MIRRORS.map { "https://$it" }) {
            val candidate = normalizeCandidate(url)
            val host = candidate.toHttpUrlOrNull()?.host?.lowercase() ?: continue
            if (seen.add(host)) merged.add(candidate)
        }
        if (!includeCurrent) return merged.filter { it != current }
        // 当前线路排最前：它可用时第一轮就返回，避免无谓地把 50 条测完。
        return listOf(current) + merged.filter { it != current }
    }

    private fun normalizeCandidate(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "https://$trimmed"
        }
    }

    /**
     * 冷启动预热：当前线路可用就什么都不做，不可用就切到候选里第一个能通的。
     *
     * 为什么不在搜索时才做：当前线路挂在坏 IP 上时，第一次搜索要先等满
     * connectTimeout 才触发故障转移，用户看到的是十几秒白屏。启动时在
     * 后台跑一遍，等用户输入完关键词，线路往往已经切好了。
     *
     * 失败静默：搜索路径上还有一次同样的故障转移兜底，启动预热不是必需。
     */
    suspend fun warmUp(): String? {
        if (!enabled) return null
        if (baseUrlRepository.pinned.first()) return null
        val current = baseUrlRepository.baseUrl.first()
        val working = pickWorkingDomain(current, includeCurrent = true) ?: return null
        if (working != current) {
            runCatching { baseUrlRepository.setBaseUrl(working) }
        }
        return working
    }

    /**
     * 并发探测候选，**第一个通的立刻返回**（不再等全部测完再挑最快）。
     *
     * 原实现无限并发：50 个候选同时发出，每个请求的 DNS 又要查五个源，
     * 瞬间打满 DoH 的每主机并发配额，结果所有探测一起卡到超时——找不出
     * 任何可用线路。现在限并发，并且谁先成功就用谁，其余取消。
     *
     * [includeCurrent] 为 true 时把当前线路放在最前面：它可用就第一时间
     * 返回，不会为了「找最快」把整轮探测跑完。
     */
    private suspend fun pickWorkingDomain(
        current: String,
        includeCurrent: Boolean = false,
    ): String? {
        val candidates = candidates(current, includeCurrent)
        if (candidates.isEmpty()) return null
        return withContext(Dispatchers.IO) {
            val limit = Semaphore(PROBE_CONCURRENCY)
            val results = Channel<String>(Channel.UNLIMITED)
            val remaining = AtomicInteger(candidates.size)
            val jobs = candidates.map { candidate ->
                launch {
                    try {
                        limit.withPermit {
                            if (probe(candidate) != null) results.send(candidate)
                        }
                    } finally {
                        // 无论成功、失败还是被取消都要计数，否则最后一个
                        // 探测异常退出时 channel 不关闭，选线会一直挂着。
                        if (remaining.decrementAndGet() == 0) results.close()
                    }
                }
            }
            val winner = try {
                results.receive()
            } catch (_: ClosedReceiveChannelException) {
                null
            }
            jobs.forEach { it.cancel() }
            results.close()
            winner
        }
    }

    /**
     * 线路可用性判定，与 Flutter `speed_test_provider._checkDomain`（选择
     * 线路弹窗的测速）完全一致：GET `/eapi/info/languages`、客户端自动
     * 跟随重定向、**2xx 算通**。
     *
     * 这比根页面探测准：根页面经常被 CF 挑战/307 墙住（DomainProbe 会判
     * 成 wall/failed），而 eAPI 端点才是搜索真正要走的路径。原版 48 条
     * 线路全部用这个判据测速，用户在设备上能选中可用线路，说明它就是
     * 该网络下"能用"的判据。
     */
    private suspend fun probe(candidate: String): String? {
        val response = networkClient.probeGet(
            "$candidate$HEALTH_PATH",
            followRedirects = true,
            timeoutMillis = PROBE_TIMEOUT_MILLIS,
        ) ?: return null
        return if (response.status in 200..299) candidate else null
    }

    companion object {
        /** 线路健康检查路径（Flutter speed_test_provider._checkDomain 同款）。 */
        const val HEALTH_PATH: String = "/eapi/info/languages"

        /** 单条候选的探测超时：比搜索请求短，避免整轮选线拖太久。 */
        const val PROBE_TIMEOUT_MILLIS: Long = 4_000

        /** 同时探测的候选数；太高会把 DNS 与连接池一起打爆。 */
        private const val PROBE_CONCURRENCY = 12

        /** host_utils.dart 的家族后缀白名单（singlelogin.* 故意不在内）。 */
        private val ZLIB_FAMILY_SUFFIXES = setOf(
            "z-library.sk",
            "z-library.im",
            "z-library.mn",
            "z-lib.fm",
            "z-lib.gd",
            "bookroom.lifestyle",
        )

        fun isZlibFamilyHost(rawHost: String): Boolean {
            val host = rawHost.trim().lowercase()
            if (host.isEmpty() || host.contains(':') || host.contains('/')) return false
            val labels = host.split('.')
            if (labels.size < 2 || labels.any { it.isEmpty() }) return false
            return ZLIB_FAMILY_SUFFIXES.any { suffix ->
                host == suffix || host.endsWith(".$suffix")
            }
        }
    }
}
