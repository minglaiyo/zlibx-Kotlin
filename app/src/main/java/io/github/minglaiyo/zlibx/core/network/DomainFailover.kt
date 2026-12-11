package io.github.minglaiyo.zlibx.core.network

import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.core.common.NetworkKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Z-Library 主镜像的域名故障转移（对齐 Flutter 版 domain_provider.dart +
 * domain_probe.dart 的「当前线路 + 内置候选域名 + 探测」行为）。
 *
 * 背景：原生版阶段 1 只认死一个域名（bookroom.lifestyle）。该域名在某些
 * 网络下不可达时，搜索直接报「网络不可用」，而原版有 40+ 候选域名并可换线。
 * 这里让每次 eAPI 请求在当前域名失败（传输错误 / 5xx）时，并发探测候选域名，
 * 找到可达的就切换过去，并用它重放本次请求。
 *
 * 判定边界（避免误切换）：
 * - 传输类失败（NO_ROUTE / IO / TIMEOUT / TLS）与 5xx → 该域名不可用，换。
 * - HTTP 4xx（CLIENT / Auth）和业务 success:0（如缺 source 头）→ 域名是通的，
 *   只是这次请求被拒，**不换域名**，原样返回让上层显示正确错误。
 * - 探测本身不带任何凭据，只发 source: android 的匿名 GET，与 Flutter 一致。
 */
@Singleton
class DomainFailover @Inject constructor(
    private val networkClient: NetworkClient,
    private val baseUrlRepository: BaseUrlRepository,
) {
    /**
     * 是否启用故障转移。生产恒为 true；单测构造可传 false，让请求直连当前
     * 域名、保持既有的「超时/拒绝」契约断言不受探测影响。
     */
    var enabled: Boolean = true

    /** 候选域名，生产用内置列表；单测可覆盖为受控域名以避免走真实网络。 */
    var mirrors: List<String> = BaseUrls.ZLIBRARY_MIRRORS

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

        // 当前域名不可用：按「候选（跳过当前）」顺序探测，取第一个可达的。
        // mirrors 是裸 host（与 Flutter kBuiltInDomains 一致），探测/重放/
        // 固化都需要完整 https URL，这里统一补 scheme；单测注入的完整
        // URL 原样保留。
        val candidates = (listOf(current) + mirrors.map {
            if (it.startsWith("http://") || it.startsWith("https://")) it else "https://$it"
        })
            .distinct()
            .take(BaseUrls.MAX_PROBE_DOMAINS)
        val working = findFirstReachable(candidates) ?: return primary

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
     * 并发探测候选域名的可达性，返回按候选顺序第一个可达的 host。
     * 探测只发匿名 `GET /eapi/info/domains`（不携带会话 Cookie），
     * 与原版 DomainProbe._verifyRedirectTarget 的凭据边界一致。
     */
    private suspend fun findFirstReachable(candidates: List<String>): String? = withContext(Dispatchers.IO) {
        val probes = candidates.map { host ->
            async { host to isReachable(host) }
        }
        // 按候选顺序收集：优先采用更靠前（更可信）的镜像，即使它响应稍慢。
        for (probe in probes) {
            val (host, reachable) = probe.await()
            if (reachable) return@withContext host
        }
        null
    }

    private suspend fun isReachable(baseUrl: String): Boolean {
        val result = networkClient.get(
            urlOrPath = "/eapi/info/domains",
            parse = { it },
            headers = mapOf("source" to "android", "Accept" to "application/json"),
            baseUrlOverride = baseUrl,
        )
        if (result !is AppResult.Success) return false
        return try {
            val root = JSONObject(result.value)
            when (val success = root.opt("success")) {
                is Number -> success.toInt() == 1
                is Boolean -> success
                is String -> success == "1" || success.equals("true", ignoreCase = true)
                else -> false
            }
        } catch (_: Exception) {
            false
        }
    }
}
