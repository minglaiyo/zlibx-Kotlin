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
 * - 5xx 走 [Backoff] 指数退避（默认带抖动），次数上限见
 *   [NetworkConstants.MAX_RETRIES]（不含首次请求）。
 * - 429 不做连续重试：最多再试一次（[NetworkConstants.MAX_RATE_LIMIT_RETRIES]），
 *   因为限流通常是按 IP/会话的较长时间窗，逐次重试只会放大请求量。
 *   带 `Retry-After` 时采用该值；若等待超过 [MAX_RATE_LIMIT_RETRY_WAIT_MILLIS]
 *   则直接返回 429，交给上层换线或用户稍后重试，不在调用线程同步长睡。
 * - 重试耗尽后返回最后一次的 429/5xx 响应，不抛异常，由上层
 *   ([NetworkErrorMapper]) 映射成可分类的 [io.github.minglaiyo.zlibx.core.common.AppError]。
 * - 超时/断连等异常不在此处理：OkHttp 自身处理连接级重试，异常由
 *   [NetworkClient] 映射；`retryable=true` 的错误由调用方决定是否再试。
 */
class RetryInterceptor constructor(
    private val sleeper: Sleeper = ThreadSleeper,
    private val maxRetries: Int = NetworkConstants.MAX_RETRIES,
    private val maxRateLimitRetries: Int = NetworkConstants.MAX_RATE_LIMIT_RETRIES,
    private val baseDelayMillis: Long = Backoff.DEFAULT_BASE_MILLIS,
    private val maxDelayMillis: Long = Backoff.DEFAULT_MAX_MILLIS,
    private val jitterFraction: Double = 0.2,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        // 只重试幂等 GET；POST/PUT 等不重试，避免重复提交。
        if (request.method != "GET") return chain.proceed(request)

        var serverAttempt = 0
        var rateLimitAttempts = 0
        while (true) {
            val response = chain.proceed(request)
            if (!shouldRetry(response)) return response
            if (response.code == 429) {
                if (rateLimitAttempts >= maxRateLimitRetries) return response
                val delayMillis = retryDelayMillis(response, 0)
                if (delayMillis > MAX_RATE_LIMIT_RETRY_WAIT_MILLIS) return response
                response.close()
                sleeper.sleep(delayMillis)
                rateLimitAttempts++
            } else {
                if (serverAttempt >= maxRetries) return response
                val delayMillis = retryDelayMillis(response, serverAttempt)
                response.close()
                sleeper.sleep(delayMillis)
                serverAttempt++
            }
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

    companion object {
        /** 429 同步重试的最长等待：超过就直接返回，避免把界面协程阻塞几十秒。 */
        const val MAX_RATE_LIMIT_RETRY_WAIT_MILLIS: Long = 5_000L
    }
}
