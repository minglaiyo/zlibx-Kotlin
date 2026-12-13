package io.github.minglaiyo.zlibx.core.common

import kotlinx.coroutines.delay

/**
 * 瞬时故障自动重试。真机 2026-12-14 的结论：蜂窝网络对 Cloudflare
 * 边缘的阻断是**间歇性**的——同一分钟内同一条线路先 0/50 全灭、
 * 重试几次又能通。这种「多试几次就好」不该让用户手点重试按钮。
 *
 * 只重试 [AppError.retryable] 为 true 的错误（超时/连接失败/5xx/限流）；
 * 4xx、解析失败、鉴权墙一律原样返回——请求本身有问题，重试没有意义。
 * 指数退避（1s → 2s → 封顶 4s），等待期间可被协程取消。
 */
object TransientRetry {

    /**
     * 执行 [block]，失败且可重试时再试最多 [extraAttempts] 次。
     * [block] 收到当前是第几次尝试（0 起）。
     */
    suspend fun <T> run(
        extraAttempts: Int = 1,
        firstDelayMillis: Long = 1_000,
        maxDelayMillis: Long = 4_000,
        block: suspend (attempt: Int) -> AppResult<T>,
    ): AppResult<T> {
        var result = block(0)
        var delayMillis = firstDelayMillis
        var attempt = 1
        while (attempt <= extraAttempts &&
            result is AppResult.Failure &&
            result.error.retryable
        ) {
            delay(delayMillis)
            delayMillis = (delayMillis * 2).coerceAtMost(maxDelayMillis)
            result = block(attempt)
            attempt++
        }
        return result
    }
}
