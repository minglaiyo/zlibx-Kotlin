package io.github.minglaiyo.zlibx.core.network

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ClosedSendChannelException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch

/**
 * 一条线路的测速结果。
 *
 * [elapsedMillis] 是这次探测从发出到拿到响应头的耗时（失败也有，诊断页要
 * 展示失败耗时）；只有 HTTP 2xx 才算可用——与 Flutter 版选择线路弹窗的
 * 判据 `speed_test_provider._checkDomain` 一致（GET `/eapi/info/languages`、
 * 跟随重定向、2xx 算通）。
 */
data class LineTestResult(
    val url: String,
    val elapsedMillis: Long,
    val httpCode: Int? = null,
) {
    val available: Boolean get() = httpCode != null && httpCode in 200..299

    /** 可用时的速度（毫秒）；不可用为 null。 */
    val latencyMillis: Long? get() = if (available) elapsedMillis else null

    companion object {
        /** 按速度排序：可用在前（耗时升序），不可用在后（保持原相对顺序）。 */
        fun sortedBySpeed(results: List<LineTestResult>): List<LineTestResult> =
            results.sortedWith(
                compareBy<LineTestResult> { !it.available }
                    .thenBy { it.latencyMillis ?: Long.MAX_VALUE },
            )
    }
}

/**
 * 线路测速：并发探测候选线路、2xx 算通、按耗时排序。
 *
 * 供三处共用同一套判据与实现：线路页（全量测速 + 渐进排序）、
 * 冷启动预热 / 故障转移（[fastest] 快速选最快可用）、网络诊断（全量报告）。
 */
interface LineSpeedTest {

    /**
     * 并发的测速 [urls]：每完成一条立刻按完成顺序发出结果，供 UI 渐进更新
     * 并自动按速度重排；收集方取消时剩余探测一并取消。
     */
    fun test(urls: List<String>): Flow<LineTestResult>

    /** 测完全部并按速度排序：可用在前（耗时升序），不可用在后。 */
    suspend fun testAll(urls: List<String>): List<LineTestResult> =
        LineTestResult.sortedBySpeed(test(urls).toList())

    /**
     * 快速选线：等到首个可用结果，再多等 [graceMillis] 收集同一批里更快
     * 的结果，返回最快的一条并取消剩余探测；没有可用返回 null。
     *
     * 冷启动预热与故障转移用它代替「等全部测完」：全量测速最坏要等一串
     * 超时的死线路，而最快的那批在首个成功后的 [graceMillis] 内基本都
     * 回来了，既按速度选优又不用把整轮拖完。
     */
    suspend fun fastest(
        urls: List<String>,
        graceMillis: Long = GRACE_WINDOW_MILLIS,
    ): LineTestResult? {
        if (urls.isEmpty()) return null
        return coroutineScope {
            val results = Channel<LineTestResult>(Channel.UNLIMITED)
            val producer = launch {
                try {
                    test(urls).collect { results.send(it) }
                } catch (_: ClosedSendChannelException) {
                    // 比较窗口已结束，剩余结果不再需要。
                } catch (e: CancellationException) {
                    throw e
                } finally {
                    results.close()
                }
            }
            var best: LineTestResult? = null
            var windowCloser: Job? = null
            try {
                while (true) {
                    val result = results.receiveCatching().getOrNull() ?: break
                    if (!result.available) continue
                    val currentBest = best
                    if (currentBest == null || result.elapsedMillis < currentBest.elapsedMillis) {
                        best = result
                    }
                    if (windowCloser == null) {
                        windowCloser = launch {
                            delay(graceMillis)
                            results.close()
                        }
                    }
                }
            } finally {
                windowCloser?.cancel()
                producer.cancel()
                results.close()
            }
            best
        }
    }

    companion object {
        /** 首个可用结果出现后，再等多久收集更快的结果（毫秒）。 */
        const val GRACE_WINDOW_MILLIS: Long = 300L
    }
}
