package io.github.minglaiyo.zlibx.core.network

import io.github.minglaiyo.zlibx.core.auth.SessionCookieInterceptor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.Call
import okhttp3.Callback
import okhttp3.CookieJar
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * [LineSpeedTest] 的实现：并发探测各候选线路的 `/eapi/info/languages`。
 *
 * 比旧实现快的三处：
 * 1. 并发 16（旧诊断页 6 / 故障转移 12），仍在 DoH 客户端配额（总 64、
 *    每主机 32）内，不会把 DNS 池打满；
 * 2. 探测客户端清空业务拦截器——不走 RetryInterceptor 的 429/5xx 退避
 *    重试（失败就是真失败，重试只会拖慢整轮测速），也不带任何 Cookie；
 * 3. 只等响应头、不读 body（读头即记时，完成后立刻 close），并支持协程
 *    取消传播（`call.cancel()`）：测速页提前结束或选线出结果后，剩余
 *    探测立刻停止，不会挂着连接空等超时。
 */
@Singleton
class LineSpeedTester @Inject constructor(
    networkClient: NetworkClient,
) : LineSpeedTest {

    /**
     * 专用探测客户端：复用主客户端的 DNS（DoH 防污染）、连接池、
     * 调度器与直连设置（NO_PROXY），只替换拦截器链与超时。
     */
    private val probeClient: OkHttpClient = networkClient.okHttpClient.newBuilder().apply {
        interceptors().clear()
        networkInterceptors().clear()
        followRedirects(true)
        followSslRedirects(true)
        cookieJar(CookieJar.NO_COOKIES)
        connectTimeout(PROBE_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)
        readTimeout(PROBE_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)
        writeTimeout(PROBE_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)
    }.build()

    /**
     * 取消探测专用作用域：`call.cancel()` 会立刻关闭底层 TLS socket
     * （close_notify 是网络写），协程取消往往发生在主线程，直接调用会
     * 触发 NetworkOnMainThreadException，统一丢到 IO 线程执行。
     */
    private val cancelScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun test(urls: List<String>): Flow<LineTestResult> = channelFlow {
        val semaphore = Semaphore(CONCURRENCY)
        coroutineScope {
            for (url in urls) {
                launch {
                    val result = semaphore.withPermit { probe(url) }
                    send(result)
                }
            }
        }
    }

    /** 探测单条线路：计时从请求发出到拿到响应头（或失败返回）。 */
    private suspend fun probe(url: String): LineTestResult {
        val startedAt = System.nanoTime()
        val code = try {
            awaitStatus("$url$HEALTH_PATH")
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        val elapsed = (System.nanoTime() - startedAt) / 1_000_000
        return LineTestResult(url = url, elapsedMillis = elapsed, httpCode = code)
    }

    /**
     * 发一次带取消传播的探测：协程取消时 cancel 掉 OkHttp 请求；只取
     * 状态码，不读 body。探测不带任何凭据（加 NO_SESSION 头，客户端本身
     * 也已是 NO_COOKIES）。
     */
    private suspend fun awaitStatus(url: String): Int? = suspendCancellableCoroutine { continuation ->
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", NetworkConstants.DEFAULT_USER_AGENT)
            .header("Accept", "application/json, text/html, */*;q=0.8")
            .header(SessionCookieInterceptor.HEADER_NO_SESSION, "1")
            .get()
            .build()
        val call = probeClient.newCall(request)
        // invokeOnCancellation 在取消协程的线程（常为主线程）执行，
        // call.cancel() 的 socket close 必须在 IO 线程做（见 cancelScope）。
        continuation.invokeOnCancellation {
            cancelScope.launch { runCatching { call.cancel() } }
        }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (continuation.isActive) continuation.resume(null)
            }

            override fun onResponse(call: Call, response: Response) {
                val code = response.code
                // 不读 body：响应头到达即算完成，立刻释放连接。
                runCatching { response.close() }
                if (continuation.isActive) continuation.resume(code)
            }
        })
    }

    companion object {
        /** 线路健康检查路径（与 Flutter speed_test_provider._checkDomain 同款）。 */
        const val HEALTH_PATH: String = "/eapi/info/languages"

        /** 单条线路探测超时：与 Flutter 测速一致（4 秒）。 */
        const val PROBE_TIMEOUT_MILLIS: Long = 4_000

        /**
         * 同时探测的候选数。DoH 客户端总配额 64、每主机 32，单次解析最多
         * 并发 4 个 DoH 源：16 × 4 = 64 刚好不排队；再高会像早期无限并发
         * 那样把 DNS 查询排到超时，反而整轮全红。
         */
        const val CONCURRENCY: Int = 16
    }
}
