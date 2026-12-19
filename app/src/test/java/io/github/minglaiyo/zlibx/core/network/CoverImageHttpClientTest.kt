package io.github.minglaiyo.zlibx.core.network

import io.github.minglaiyo.zlibx.core.auth.SessionTestEnv
import okhttp3.CookieJar
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 封面客户端契约：从主客户端派生——去掉会话与业务拦截器，保留 DoH、
 * 连接池与直连，并用自己的调度器放宽每主机并发。
 */
class CoverImageHttpClientTest {

    private fun mainClient(): OkHttpClient = OkHttpClientFactory.create(
        cookieJar = InMemoryCookieJar(SessionTestEnv.newManager()),
        headerInterceptor = HeaderInterceptor(),
        sessionCookieInterceptor = Interceptor { chain -> chain.proceed(chain.request()) },
        retryInterceptor = RetryInterceptor(Sleeper { }),
        loggingInterceptor = LoggingInterceptor(LogSink { }),
        diamWallInterceptor = DiamWallInterceptor(),
    )

    @Test
    fun `cover client drops interceptors and cookies but keeps dns pool and proxy`() {
        val main = mainClient()

        val cover = CoverImageHttpClient.from(main)

        assertTrue(main.interceptors.isNotEmpty())
        assertTrue(cover.interceptors.isEmpty())
        assertSame(CookieJar.NO_COOKIES, cover.cookieJar)
        assertSame(main.dns, cover.dns)
        assertSame(main.connectionPool, cover.connectionPool)
        assertSame(main.proxy, cover.proxy)
        assertEquals(main.connectTimeoutMillis, cover.connectTimeoutMillis)
        assertEquals(CoverImageHttpClient.READ_TIMEOUT_MILLIS.toInt(), cover.readTimeoutMillis)
    }

    @Test
    fun `cover client raises per-host concurrency on its own dispatcher`() {
        val main = mainClient()

        val cover = CoverImageHttpClient.from(main)

        assertNotSame(main.dispatcher, cover.dispatcher)
        assertEquals(CoverImageHttpClient.MAX_REQUESTS, cover.dispatcher.maxRequests)
        assertEquals(CoverImageHttpClient.MAX_REQUESTS_PER_HOST, cover.dispatcher.maxRequestsPerHost)
        // 主客户端（同步请求，不受调度器配额限制）保持默认。
        assertEquals(5, main.dispatcher.maxRequestsPerHost)
    }
}
