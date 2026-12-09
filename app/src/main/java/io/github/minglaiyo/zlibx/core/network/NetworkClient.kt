package io.github.minglaiyo.zlibx.core.network

import io.github.minglaiyo.zlibx.core.common.AppResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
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
 */
class NetworkClient @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val baseUrlRepository: BaseUrlRepository,
) {

    /** 把相对路径按当前 baseUrl 解析成绝对 URL；绝对 URL 原样返回。 */
    suspend fun resolve(urlOrPath: String): HttpUrl {
        if (urlOrPath.startsWith("http://") || urlOrPath.startsWith("https://")) {
            return urlOrPath.toHttpUrlOrNull()
                ?: throw IllegalArgumentException("invalid absolute URL")
        }
        val base = baseUrlRepository.baseUrl.first().toHttpUrl()
        return base.resolve(urlOrPath)
            ?: throw IllegalArgumentException("cannot resolve path against baseUrl")
    }

    /** GET 文本并用 [parse] 转换；解析抛异常 → AppError.Parse。 */
    suspend fun <T> get(urlOrPath: String, parse: (String) -> T): AppResult<T> {
        val url = try {
            resolve(urlOrPath)
        } catch (e: IllegalArgumentException) {
            return AppResult.Failure(NetworkErrorMapper.parseError(e))
        }
        val request = Request.Builder().url(url).get().build()
        val responseResult = execute(request)
        return when (responseResult) {
            is AppResult.Failure -> responseResult
            is AppResult.Success -> responseResult.value.use { response ->
                val body = try {
                    response.body?.string() ?: ""
                } catch (e: IOException) {
                    return AppResult.Failure(NetworkErrorMapper.fromThrowable(e))
                } catch (e: CancellationException) {
                    throw e
                }
                try {
                    AppResult.Success(parse(body))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppResult.Failure(NetworkErrorMapper.parseError(e))
                }
            }
        }
    }

    /** GET 文本原文。 */
    suspend fun getText(urlOrPath: String): AppResult<String> = get(urlOrPath) { it }

    private suspend fun execute(request: Request): AppResult<Response> {
        return try {
            val response = withContext(Dispatchers.IO) {
                okHttpClient.newCall(request).execute()
            }
            if (!response.isSuccessful) {
                val error = NetworkErrorMapper.fromResponse(response)
                response.close()
                AppResult.Failure(error)
            } else {
                AppResult.Success(response)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppResult.Failure(NetworkErrorMapper.fromThrowable(e))
        }
    }
}
