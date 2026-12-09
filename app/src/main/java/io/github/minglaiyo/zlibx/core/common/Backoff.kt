package io.github.minglaiyo.zlibx.core.common

/**
 * 指数退避的纯函数实现，便于单测；随机抖动由调用方注入，避免测试不确定。
 */
object Backoff {

    const val DEFAULT_BASE_MILLIS: Long = 1_000
    const val DEFAULT_MAX_MILLIS: Long = 60_000

    /**
     * @param attempt 第几次重试，从 0 开始
     * @param jitterFraction 抖动比例，0.0 表示不抖动；实际结果会落在 [delay*(1-j), delay] 区间
     * @param random 返回 [0,1) 的随机源
     */
    fun delayMillis(
        attempt: Int,
        baseMillis: Long = DEFAULT_BASE_MILLIS,
        maxMillis: Long = DEFAULT_MAX_MILLIS,
        jitterFraction: Double = 0.2,
        random: () -> Double = { Math.random() },
    ): Long {
        require(jitterFraction in 0.0..1.0) { "jitterFraction must be in 0..1" }
        val capped = if (attempt <= 0) {
            baseMillis
        } else {
            val multiplied = baseMillis.toDouble() * Math.pow(2.0, attempt.toDouble().coerceAtMost(30.0))
            multiplied.coerceAtMost(maxMillis.toDouble()).toLong()
        }
        val normalized = capped.coerceAtMost(maxMillis)
        if (jitterFraction == 0.0) return normalized
        val factor = 1.0 - jitterFraction * random().coerceIn(0.0, 0.999_999)
        return (normalized * factor).toLong().coerceAtLeast(1L)
    }
}
