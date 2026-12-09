package io.github.minglaiyo.zlibx.core.network

import io.github.minglaiyo.zlibx.core.common.Backoff
import okhttp3.Interceptor
import okhttp3.Response

/**
 * 重试拦截器：只重试幂等 GET 请求的 429 与 5xx。
 *
 * 注意：构造器不用 `@Inject`（重试次数/延迟是原始类型，Hilt 无法提供），
 * 由 [NetworkModule.provideRetryInterceptor] 组装；单测直接构造。
 *
 * - 退避用现有 [Backoff]（指数退避），默认带抖动；次数上限见
 *   [NetworkConstants.MAX_RETRIES]（不含首次请求）。
 * - 429 且带 `Retry-After`（秒）时优先采用该值（封顶 [maxDelayMillis]）。
 * - 重试耗尽后返回最后一次的 429/5xx 响应，不抛异常，由上层
 *   ([NetworkErrorMapper]) 映射成可分类的 [io.github.minglaiyo.zlibx.core.common.AppError]。
 * - 超时/断连等异常不在此处理：OkHttp 自身处理连接级重试，异常由
 *   [NetworkClient] 映射；`retryable=true` 的错误由调用方决定是否再试。
 */
class RetryInterceptor constructor(
    private val sleeper: Sleeper = ThreadSleeper,
    private val maxRetries: Int = NetworkConstants.MAX_RETRIES,
    private val baseDelayMillis: Long = Backoff.DEFAULT_BASE_MILLIS,
    private val maxDelayMillis: Long = Backoff.DEFAULT_MAX_MILLIS,
    private val jitterFraction: Double = 0.2,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        // 只重试幂等 GET；POST/PUT 等不重试，避免重复提交。
        if (request.method != "GET") return chain.proceed(request)

        var attempt = 0
        while (true) {
            val response = chain.proceed(request)
            if (!shouldRetry(response)) return response
            if (attempt >= maxRetries) return response
            val delayMillis = retryDelayMillis(response, attempt)
            response.close()
            sleeper.sleep(delayMillis)
            attempt++
        }
    }

    private fun shouldRetry(response: Response): Boolean =
        response.code == 429 || response.code in 500..599

    private fun retryDelayMillis(response: Response, attempt: Int): Long {
        if (response.code == 429) {
            response.header("Retry-After")?.toLongOrNull()?.let { seconds ->
                return (seconds * 1_000).coerceAtMost(maxDelayMillis).coerceAtLeast(0L)
            }
        }
        return Backoff.delayMillis(
            attempt = attempt,
            baseMillis = baseDelayMillis,
            maxMillis = maxDelayMillis,
            jitterFraction = jitterFraction,
        )
    }
}
