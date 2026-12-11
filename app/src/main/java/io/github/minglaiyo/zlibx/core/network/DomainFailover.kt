package io.github.minglaiyo.zlibx.core.network

import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.core.common.NetworkKind
import io.github.minglaiyo.zlibx.feature.search.data.MirrorProvider
import io.github.minglaiyo.zlibx.feature.search.domain.SearchSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Z-Library 域名故障转移，照 Flutter 版的做法：
 *
 * - 候选线路 = open-slum.org 的 Z-Library 镜像（SLUM 顺序）在前 +
 *   内置域名全表（kBuiltInDomains）在后，按 host 去重
 *   （domain_provider.dart 的 domainListProvider）。
 * - 探测照 DomainProbe：GET 站点根路径、手动走重定向链（最多 3 跳）、
 *   DiamWall 307 是墙不跟随、同 URL 两次是环、跳到家族外 host 先用
 *   匿名 `GET /eapi/info/domains` 验证（success:1 且返回域名含家族
 *   host 才采纳）。终点状态 < 400 算通。
 * - 全部候选并发探测（mirror_speed_test.dart 的测速方式），通的里面
 *   选最快的切换并固化为当前域名（domainProvider.setDomain）。
 * - 探测不带任何凭据（无 Cookie），与 Flutter 一致。
 *
 * 与 Flutter 的差别只有触发时机：Flutter 是选线页/测速时选线，搜索
 * 本身不换线；这里在当前域名请求传输失败/5xx 时跑同一套选线再重放。
 * discovered_hosts 的持久化与冷启动复验没搬（选线页的事）。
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
    private suspend fun candidates(current: String): List<String> {
        mirrorsOverride?.let { override ->
            return override.map { normalizeCandidate(it) }
                .filter { it != current }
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
        return merged.filter { it != current }
    }

    private fun normalizeCandidate(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "https://$trimmed"
        }
    }

    /** 并发探测全部候选，通的里面选最快的（测速选线）。 */
    private suspend fun pickWorkingDomain(current: String): String? {
        val candidates = candidates(current)
        if (candidates.isEmpty()) return null
        return withContext(Dispatchers.IO) {
            candidates.map { candidate ->
                async {
                    val start = System.nanoTime()
                    val ok = probe(candidate)
                    val elapsedMillis = (System.nanoTime() - start) / 1_000_000
                    if (ok != null) ok to elapsedMillis else null
                }
            }.awaitAll()
                .filterNotNull()
                .minByOrNull { it.second }
                ?.first
        }
    }

    /**
     * DomainProbe.probe 的移植：GET 根路径手动走重定向链。
     * 返回可用的 baseUrl（采纳的重定向目标或候选本身），不通返回 null。
     */
    private suspend fun probe(candidate: String): String? {
        var current = "$candidate/"
        val visited = HashSet<String>()
        visited.add(urlKey(current))
        var hops = 0
        while (true) {
            val response = networkClient.probeGet(current) ?: return null
            val code = response.status
            if (code != 301 && code != 302 && code != 303 && code != 307 && code != 308) {
                return if (code < 400) candidate else null
            }
            // DiamWall 307 是墙，不是重定向：不跟随。
            if (isDiamWallResponse(code, response)) return null
            val location = response.header("location")
            if (location.isNullOrEmpty()) return null
            val next = current.toHttpUrlOrNull()?.resolve(location)?.toString()
                ?: return null
            val nextUrl = next.toHttpUrlOrNull() ?: return null
            if (nextUrl.scheme != "https" && !isLoopbackTestHost(nextUrl.host)) return null
            val key = urlKey(next)
            if (visited.contains(key)) return null // 重定向环
            if (hops >= MAX_HOPS) return null
            val currentHost = current.toHttpUrlOrNull()?.host?.lowercase()
            if (nextUrl.host.lowercase() != currentHost) {
                // 跳到别的 host：家族 host 直接跟；家族外先匿名验证，
                // 验证通过才采纳为当前域名。
                if (isZlibFamilyHost(nextUrl.host)) {
                    visited.add(key)
                    current = next
                    hops++
                    continue
                }
                val authority = authorityOf(next)
                return if (verifyRedirectTarget(authority)) {
                    "https://$authority"
                } else {
                    null
                }
            }
            visited.add(key)
            current = next
            hops++
        }
    }

    /** 家族外重定向目标的匿名验证（DomainProbe._verifyRedirectTarget）。 */
    private suspend fun verifyRedirectTarget(authority: String): Boolean {
        val response = networkClient.probeGet(
            "https://$authority/eapi/info/domains",
            headers = mapOf("source" to "android", "Accept" to "application/json"),
        ) ?: return false
        if (response.status >= 400 || response.body.isEmpty()) return false
        return try {
            val root = JSONObject(response.body)
            val success = root.opt("success")
            val ok = success == 1 || success == true || success == "1"
            if (!ok) return false
            val domains = root.optJSONArray("domains") ?: return false
            (0 until domains.length()).any { index ->
                domains.optString(index).let { it.isNotEmpty() && isZlibFamilyHost(it) }
            }
        } catch (e: Exception) {
            false
        }
    }

    private fun authorityOf(url: String): String {
        val parsed = url.toHttpUrlOrNull() ?: return url
        return if (parsed.port == 443) parsed.host else "${parsed.host}:${parsed.port}"
    }

    private fun urlKey(url: String): String {
        val parsed = url.toHttpUrlOrNull() ?: return url
        val path = parsed.encodedPath.ifEmpty { "/" }
        val query = parsed.encodedQuery?.let { "?$it" } ?: ""
        return "${parsed.scheme}://${parsed.host}:${parsed.port}$path$query"
    }

    /** 单测的 MockWebServer 是 http://localhost，生产候选恒为 https。 */
    private fun isLoopbackTestHost(host: String): Boolean =
        host == "localhost" || host == "127.0.0.1"

    companion object {
        /** DomainProbe.maxHops。 */
        const val MAX_HOPS: Int = 3

        /** zlib_error.dart 的 isDiamWallResponse：307 + Server 含 DiamWall 或 __diamwall cookie。 */
        fun isDiamWallResponse(status: Int, response: NetworkClient.ProbeResponse): Boolean {
            if (status != 307) return false
            val server = response.header("server") ?: ""
            if (server.lowercase().contains("diamwall")) return true
            val cookies = response.headers["set-cookie"] ?: emptyList()
            return cookies.any { it.trim().lowercase().startsWith("__diamwall=") }
        }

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
