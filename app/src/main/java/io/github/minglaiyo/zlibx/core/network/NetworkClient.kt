package io.github.minglaiyo.zlibx.core.network

import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.core.errorreport.ErrorReporter
import io.github.minglaiyo.zlibx.core.errorreport.ErrorSanitizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

/**
 * 网络地基的调用入口（阶段 2/3 的 Repository 都经这里发请求）。
 *
 * - `url` 可传相对路径（`/eapi/...`，按当前 baseUrl 解析）或绝对 URL
 *   （Anna/LibGen 等非主镜像源）。换 baseUrl 不改代码：每次请求都读
 *   [BaseUrlRepository] 的当前值。
 * - 失败一律返回 [AppResult.Failure]，不向 UI 抛原始异常与堆栈；取消照常向上抛。
 * - 响应体在方法内读完并关闭，调用方不用管 Response 生命周期。
 * - [headers] 是本次请求的附加头（调用方显式设置的头优先于拦截器的
 *   默认头）；[client] 允许本次请求换一个 OkHttpClient（Anna/LibGen
 *   用无 Cookie、不重试的外部客户端），不传则用注入的主客户端。
 */
class NetworkClient @Inject constructor(
    val okHttpClient: OkHttpClient,
    // 公开给 DomainFailover 共用同一仓库：故障转移读到的当前域名必须与
    // 请求实际解析用的 baseUrl 是同一个来源，不能各读一份。
    val baseUrlRepository: BaseUrlRepository,
) {

    /**
     * 把相对路径解析成绝对 URL；绝对 URL 原样返回。
     *
     * [baseUrlOverride] 非空时用它代替仓库里的当前 baseUrl——域名故障转移
     * 探测/重试需要对指定镜像发同一次请求，而不是反复改写全局 baseUrl。
     */
    suspend fun resolve(urlOrPath: String, baseUrlOverride: String? = null): HttpUrl {
        if (urlOrPath.startsWith("http://") || urlOrPath.startsWith("https://")) {
            return urlOrPath.toHttpUrlOrNull()
                ?: throw IllegalArgumentException("invalid absolute URL")
        }
        val baseRaw = baseUrlOverride ?: baseUrlRepository.baseUrl.first()
        val base = baseRaw.toHttpUrlOrNull()
            ?: throw IllegalArgumentException("cannot resolve path against baseUrl")
        return base.resolve(urlOrPath)
            ?: throw IllegalArgumentException("cannot resolve path against baseUrl")
    }

    /** GET 文本并用 [parse] 转换；解析抛异常 → AppError.Parse。 */
    suspend fun <T> get(
        urlOrPath: String,
        parse: (String) -> T,
        headers: Map<String, String> = emptyMap(),
        client: OkHttpClient? = null,
        baseUrlOverride: String? = null,
    ): AppResult<T> {
        val url = try {
            resolve(urlOrPath, baseUrlOverride)
        } catch (e: IllegalArgumentException) {
            return fail(NetworkErrorMapper.parseError(e), target = urlOrPath)
        }
        val request = Request.Builder().url(url).applyHeaders(headers).get().build()
        return executeWithBody(request, client, parse)
    }

    /** GET 文本原文。 */
    suspend fun getText(
        urlOrPath: String,
        headers: Map<String, String> = emptyMap(),
        client: OkHttpClient? = null,
    ): AppResult<String> = get(urlOrPath, { it }, headers, client)

    /**
     * GET 网页 HTML，带浏览器验证墙（Z-Library 自有 PoW 墙）的自动求解：
     *
     * - 挑战页可能带 200 也可能带 503（实测 503 更常见）——所以这里
     *   **按响应体判定**挑战页而不是按状态码：先读完整 body，命中挑战页
     *   就用 [ChallengeWall] 离线解出 `c_token` cookie，注入主客户端的
     *   CookieJar（host-only，与浏览器行为一致）后重放；
     * - 求解后重放仍是挑战页 → 返回 CLIENT 失败（message =
     *   "browser check page"，与 Flutter 版 wall 错误语一致），UI 给重试
     *   而不是误报空数据；重放也不触发域名故障转移（每条线路都有墙，换线无意义）。
     * - 非 HTML 路径（eAPI/papi JSON 端点）不受墙影响，不要走这里。
     */
    suspend fun getHtml(
        urlOrPath: String,
        headers: Map<String, String> = emptyMap(),
        baseUrlOverride: String? = null,
    ): AppResult<String> {
        val url = try {
            resolve(urlOrPath, baseUrlOverride)
        } catch (e: IllegalArgumentException) {
            return fail(NetworkErrorMapper.parseError(e), target = urlOrPath)
        }
        val request = Request.Builder().url(url).applyHeaders(headers).get().build()
        var solved = false
        // 上限 3 次：首响 + 求解重放，以及兜底的一次重试（求解后立刻访问
        // 有小概率仍命中旧会话），超过即按墙失败返回。
        repeat(GET_HTML_MAX_ATTEMPTS) {
            when (val result = fetchHtmlBody(request)) {
                is AppResult.Failure -> return result
                is AppResult.Success -> {
                    val (code, body) = result.value
                    if (!ChallengeWall.isChallengeHtml(body)) {
                        return if (code in 200..299) {
                            AppResult.Success(body)
                        } else {
                            fail(NetworkErrorMapper.fromHttpStatus(code, body), request = request)
                        }
                    }
                    if (solved) return fail(NetworkErrorMapper.wallError(), request = request)
                    val cookie = ChallengeWall.solve(body)
                        ?: return fail(NetworkErrorMapper.wallError(), request = request)
                    okHttpClient.cookieJar.saveFromResponse(
                        url,
                        listOf(
                            okhttp3.Cookie.Builder()
                                .name(cookie.first)
                                .value(cookie.second)
                                .hostOnlyDomain(url.host)
                                .path("/")
                                .build(),
                        ),
                    )
                    solved = true
                }
            }
        }
        return fail(NetworkErrorMapper.wallError(), request = request)
    }

    /**
     * 发请求并读完整个 body（不区分状态码）：getHtml 需要 503 的挑战页
     * body 才能求解，而 [execute] 对非 2xx 只留 16KB 错误体不外传。
     */
    private suspend fun fetchHtmlBody(request: Request): AppResult<Pair<Int, String>> {
        return try {
            withContext(Dispatchers.IO) {
                okHttpClient.newCall(request).execute().use { response ->
                    val body = try {
                        response.body?.string() ?: ""
                    } catch (e: IOException) {
                        ""
                    }
                    response.code to body
                }
            }.let { AppResult.Success(it) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            fail(NetworkErrorMapper.fromThrowable(e), request = request)
        }
    }

    /** POST application/x-www-form-urlencoded 并用 [parse] 转换响应文本。
     *
     * 字段编码对照 Flutter 版 `_encodeForm`（zlibrary_api.dart）：
     * 空值不发；[Iterable] 值按 PHP 括号列表发成重复的 `key[]` 项
     * （裸重复 key 会被服务端静默丢弃），其余值发成单个 `key` 项。
     */
    suspend fun <T> postForm(
        urlOrPath: String,
        fields: Map<String, Any?>,
        parse: (String) -> T,
        headers: Map<String, String> = emptyMap(),
        client: OkHttpClient? = null,
        baseUrlOverride: String? = null,
    ): AppResult<T> {
        val url = try {
            resolve(urlOrPath, baseUrlOverride)
        } catch (e: IllegalArgumentException) {
            return fail(NetworkErrorMapper.parseError(e), target = urlOrPath)
        }
        val body = FormBody.Builder().apply {
            for ((key, value) in fields) {
                when (value) {
                    null -> Unit
                    is Iterable<*> -> for (item in value) {
                        if (item != null) add("$key[]", item.toString())
                    }
                    else -> add(key, value.toString())
                }
            }
        }.build()
        val request = Request.Builder().url(url).applyHeaders(headers).post(body).build()
        return executeWithBody(request, client, parse)
    }

    /**
     * POST 原始字符串 body（Content-Type 可指定）并用 [parse] 转换响应。
     * 供 papi 评论接口使用（`/papi/comments/add` 发 JSON、like 发空体）。
     */
    suspend fun <T> postRaw(
        urlOrPath: String,
        body: String,
        contentType: String = "application/json; charset=utf-8",
        parse: (String) -> T,
        headers: Map<String, String> = emptyMap(),
        client: OkHttpClient? = null,
    ): AppResult<T> {
        val url = try {
            resolve(urlOrPath)
        } catch (e: IllegalArgumentException) {
            return fail(NetworkErrorMapper.parseError(e), target = urlOrPath)
        }
        val requestBody = body.toByteArray(Charsets.UTF_8)
            .toRequestBody(contentType.toMediaTypeOrNull())
        val request = Request.Builder().url(url).applyHeaders(headers)
            .post(requestBody).build()
        return executeWithBody(request, client, parse)
    }

    /** DELETE 请求并用 [parse] 转换响应（papi 评论删除）。 */
    suspend fun <T> delete(
        urlOrPath: String,
        parse: (String) -> T,
        headers: Map<String, String> = emptyMap(),
        client: OkHttpClient? = null,
    ): AppResult<T> {
        val url = try {
            resolve(urlOrPath)
        } catch (e: IllegalArgumentException) {
            return fail(NetworkErrorMapper.parseError(e), target = urlOrPath)
        }
        val request = Request.Builder().url(url).applyHeaders(headers).delete().build()
        return executeWithBody(request, client, parse)
    }

    /**
     * 域名探测用的原始 GET（对照 Flutter DomainProbe / speed_test_provider）：
     * 默认不跟随重定向、不带 Cookie（探测不发任何凭据）、8 秒超时。返回
     * 状态码、响应头与正文；传输失败返回 null。
     *
     * [followRedirects] = true 时交给 OkHttp 自动跟随（最多 20 跳），用于
     * 与 Flutter `_checkDomain`（HttpClient 默认跟随）一致的线路测速。
     */
    suspend fun probeGet(
        url: String,
        headers: Map<String, String> = emptyMap(),
        followRedirects: Boolean = false,
        timeoutMillis: Long = PROBE_TIMEOUT_MILLIS,
    ): ProbeResponse? {
        val probeClient = okHttpClient.newBuilder()
            .followRedirects(followRedirects)
            .followSslRedirects(followRedirects)
            .cookieJar(okhttp3.CookieJar.NO_COOKIES)
            .connectTimeout(timeoutMillis, java.util.concurrent.TimeUnit.MILLISECONDS)
            .readTimeout(timeoutMillis, java.util.concurrent.TimeUnit.MILLISECONDS)
            .writeTimeout(timeoutMillis, java.util.concurrent.TimeUnit.MILLISECONDS)
            .build()
        val request = Request.Builder().url(url).applyHeaders(headers)
            // 探测不发凭据：让会话 Cookie 拦截器跳过本请求。
            .header(io.github.minglaiyo.zlibx.core.auth.SessionCookieInterceptor.HEADER_NO_SESSION, "1")
            .get().build()
        return try {
            withContext(Dispatchers.IO) {
                probeClient.newCall(request).execute().use { response ->
                    ProbeResponse(
                        status = response.code,
                        headers = response.headers.toMultimap()
                            .mapKeys { it.key.lowercase() },
                        body = try {
                            response.body?.string() ?: ""
                        } catch (e: IOException) {
                            ""
                        },
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    data class ProbeResponse(
        val status: Int,
        val headers: Map<String, List<String>>,
        val body: String,
    ) {
        fun header(name: String): String? = headers[name.lowercase()]?.firstOrNull()
    }

    private fun Request.Builder.applyHeaders(headers: Map<String, String>): Request.Builder {
        headers.forEach { (name, value) -> header(name, value) }
        return this
    }

    private suspend fun <T> executeWithBody(
        request: Request,
        client: OkHttpClient?,
        parse: (String) -> T,
    ): AppResult<T> {
        val responseResult = execute(request, client)
        return when (responseResult) {
            is AppResult.Failure -> responseResult
            is AppResult.Success -> responseResult.value.use { response ->
                val body = try {
                    response.body?.string() ?: ""
                } catch (e: IOException) {
                    return fail(NetworkErrorMapper.fromThrowable(e), request = request)
                } catch (e: CancellationException) {
                    throw e
                }
                try {
                    AppResult.Success(parse(body))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    fail(NetworkErrorMapper.parseError(e), request = request)
                }
            }
        }
    }

    private suspend fun execute(request: Request, client: OkHttpClient? = null): AppResult<Response> {
        return try {
            val response = withContext(Dispatchers.IO) {
                (client ?: okHttpClient).newCall(request).execute()
            }
            if (!response.isSuccessful) {
                // 读一段错误体（上限 16KB）再关：eapi 的拒绝语义在 body 里，
                // 状态码只有一半信息（403 "Please login" vs "Invalid
                // credentials" 是完全不同的两个问题）。
                val errorBody = runCatching { response.peekBody(MAX_ERROR_BODY_BYTES).string() }
                    .getOrNull()
                val error = NetworkErrorMapper.fromResponse(response, errorBody)
                response.close()
                fail(error, request = request)
            } else {
                AppResult.Success(response)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            fail(NetworkErrorMapper.fromThrowable(e), request = request)
        }
    }

    /**
     * 统一构造失败结果并上报错误报告：所有网络/解析失败都经过这里，
     * 保证非致命错误不漏报；错误报告自身失败不影响请求返回。
     */
    private suspend fun fail(
        error: AppError,
        request: Request? = null,
        target: String? = null,
    ): AppResult.Failure {
        val path = request?.url?.encodedPath
        val source = when {
            request != null && path != null -> "network:${request.method} $path"
            target != null -> "network:${ErrorSanitizer.sanitizeUrl(target).substringBefore('?')}"
            else -> "network"
        }
        val extras = buildMap {
            if (request != null) {
                put("method", request.method)
                put("url", ErrorSanitizer.sanitizeUrl(request.url.toString()))
            } else if (target != null) {
                put("target", ErrorSanitizer.sanitizeUrl(target))
            }
            if (error is AppError.Network) {
                put("networkKind", error.kind.name)
                error.httpCode?.let { put("httpCode", it.toString()) }
            }
        }
        // 上报可能读写磁盘，切到 IO 线程，避免失败路径卡住调用方（主线程）。
        withContext(Dispatchers.IO) {
            ErrorReporter.global?.reportError(error = error, source = source, extras = extras)
        }
        return AppResult.Failure(error)
    }

    companion object {
        /** 探测超时，与 Flutter DomainProbe.requestTimeout 一致（8 秒）。 */
        const val PROBE_TIMEOUT_MILLIS: Long = 8_000

        /** 非 2xx 错误体的读取上限（字节）。 */
        const val MAX_ERROR_BODY_BYTES: Long = 16 * 1_024

        /** getHtml 的请求上限：首响 + 求解重放 + 兜底一次。 */
        const val GET_HTML_MAX_ATTEMPTS: Int = 3
    }
}
