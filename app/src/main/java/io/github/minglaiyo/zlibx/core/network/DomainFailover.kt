package io.github.minglaiyo.zlibx.core.network

import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.core.common.NetworkKind
import io.github.minglaiyo.zlibx.feature.search.data.MirrorProvider
import io.github.minglaiyo.zlibx.feature.search.domain.SearchSource
import kotlinx.coroutines.flow.first
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Z-Library 域名故障转移，照 Flutter 版的做法：
 *
 * - 候选线路 = 用户自定义线路在前 + open-slum.org 的 Z-Library 镜像
 *   （SLUM 顺序）其次 + 内置域名全表（kBuiltInDomains，含服务端
 *   advertise 的新域名）在后，按 host 去重（见 [LineCatalog]）。
 * - 可用性判定与 Flutter 选择线路弹窗的测速一致
 *   （[LineSpeedTest]：GET `/eapi/info/languages`，跟随重定向，2xx 算通）。
 * - 线路选择统一走 [LineSpeedTest]：并发探测、按速度选最快可用线路，
 *   不再「谁先通就用谁」；探测不带任何凭据（无 Cookie）。
 *
 * 与 Flutter 的差别只有触发时机：Flutter 是选线页/测速时选线，搜索
 * 本身不换线；这里在当前域名请求传输失败/5xx 时跑同一套选线再重放。
 */
@Singleton
class DomainFailover @Inject constructor(
    private val baseUrlRepository: BaseUrlRepository,
    private val mirrorProvider: MirrorProvider,
    private val lineSpeedTest: LineSpeedTest,
) {
    /**
     * 单测用便利构造（各 Repository 的次构造里 `enabled = false` 使用）：
     * 用 [networkClient] 的 OkHttpClient 现装一个 [LineSpeedTester]。
     */
    constructor(
        networkClient: NetworkClient,
        baseUrlRepository: BaseUrlRepository,
        mirrorProvider: MirrorProvider,
    ) : this(baseUrlRepository, mirrorProvider, LineSpeedTester(networkClient))

    /**
     * 是否启用故障转移。生产恒为 true；单测构造可传 false，让请求直连当前
     * 域名、保持既有的「超时/拒绝」契约断言不受探测影响。
     */
    var enabled: Boolean = true

    /** 候选覆盖（单测注入受控域名）；null 时按 自定义 + SLUM + 内置全表 合并。 */
    var mirrorsOverride: List<String>? = null

    /** 最近一次 429 换线失败（重放仍被限流）的时间与线路，避免连续请求反复测速。 */
    @Volatile
    private var rateLimitCooldownAtMillis: Long = 0L
    @Volatile
    private var rateLimitCooldownHost: String? = null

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
        // 刚因 429 换线仍失败：短时间内不再重复测速，避免每个请求都放大探测流量。
        if (isRateLimited(primary) && isRateLimitCooldownActive(current)) return primary

        val working = pickWorkingDomain(current)
        if (working == null) {
            if (isRateLimited(primary)) rememberRateLimitFailure(current)
            return primary
        }
        val retry = request(working)
        if (retry is AppResult.Success && working != current) {
            runCatching { baseUrlRepository.setBaseUrl(working) }
            clearRateLimitCooldown()
        } else if (isRateLimited(retry)) {
            rememberRateLimitFailure(current)
        }
        // 重放仍失败时，返回重放结果（更贴近用户当前可用的线路状态）。
        return retry
    }

    /** 该失败是否意味着「当前线路不可用」，值得换一个镜像重试。 */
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
            // 429 是单条线路限流：换条镜像/边缘往往即可恢复。
            NetworkKind.RATE_LIMITED,
            -> true
            // 4xx：请求本身/会话问题，换域名无意义，也可能把 credential 发给别家。
            NetworkKind.CLIENT,
            -> false
        }
    }

    private fun <T> isRateLimited(result: AppResult<T>): Boolean {
        val error = (result as? AppResult.Failure)?.error as? AppError.Network ?: return false
        return error.kind == NetworkKind.RATE_LIMITED
    }

    private fun isRateLimitCooldownActive(host: String): Boolean =
        rateLimitCooldownHost == host &&
            System.currentTimeMillis() - rateLimitCooldownAtMillis < RATE_LIMIT_COOLDOWN_MILLIS

    private fun rememberRateLimitFailure(host: String) {
        rateLimitCooldownHost = host
        rateLimitCooldownAtMillis = System.currentTimeMillis()
    }

    private fun clearRateLimitCooldown() {
        rateLimitCooldownHost = null
        rateLimitCooldownAtMillis = 0L
    }

    /**
     * 候选合并：自定义线路在前、SLUM 镜像其次、内置全表最后，按 host
     * 去重。当前域名已确认不可达时不再测它（[includeCurrent] = false）。
     */
    private suspend fun candidates(current: String, includeCurrent: Boolean): List<String> {
        val custom = runCatching { baseUrlRepository.customLines.first() }
            .getOrDefault(emptyList())
        val override = mirrorsOverride
        val listed = if (override != null) {
            // 单测注入：只用受控域名（自定义线路仍参与），不混入 41 个内置域名。
            override.map { normalizeCandidate(it) } + custom
        } else {
            val slum = runCatching { mirrorProvider.mirrors(SearchSource.ZLIBRARY) }
                .getOrDefault(emptyList())
            LineCatalog.merge(custom, slum)
        }
        val ordered = listed.distinct()
        if (!includeCurrent) return ordered.filter { it != current }
        // 当前线路排最前：它可用时第一轮就返回，避免无谓地把 50 条测完。
        return listOf(current) + ordered.filter { it != current }
    }

    /** 单测注入的候选可能是 `http://localhost:port`，只补 scheme 不做 https 强制。 */
    private fun normalizeCandidate(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "https://$trimmed"
        }
    }

    /**
     * 冷启动预热：当前线路可用就什么都不做，不可用（或不是最快）就切到
     * 测速最快的可用线路。
     *
     * 为什么不在搜索时才做：当前线路挂在坏 IP 上时，第一次搜索要先等满
     * connectTimeout 才触发故障转移，用户看到的是十几秒白屏。启动时在
     * 后台跑一遍测速，等用户输入完关键词，线路往往已经切到最快的那条。
     *
     * 失败静默：搜索路径上还有一次同样的故障转移兜底，启动预热不是必需。
     */
    suspend fun warmUp(): String? {
        if (!enabled) return null
        if (baseUrlRepository.pinned.first()) return null
        val current = baseUrlRepository.baseUrl.first()
        val candidates = candidates(current, includeCurrent = true)
        val best = lineSpeedTest.fastest(candidates)?.url ?: return null
        if (best != current) {
            runCatching { baseUrlRepository.setBaseUrl(best) }
        }
        return best
    }

    /**
     * 故障转移选线：并发探测候选（不含已确认失败的当前线路），按速度取
     * 最快可用线路（首个成功后再留短窗比较同一批里更快的，见
     * [LineSpeedTest.fastest]）。
     */
    private suspend fun pickWorkingDomain(current: String): String? {
        val candidates = candidates(current, includeCurrent = false)
        if (candidates.isEmpty()) return null
        return lineSpeedTest.fastest(candidates)?.url
    }

    companion object {
        /** 429 换线仍失败后的冷却：期间不再重复跑测速探测。 */
        const val RATE_LIMIT_COOLDOWN_MILLIS: Long = 15_000L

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
