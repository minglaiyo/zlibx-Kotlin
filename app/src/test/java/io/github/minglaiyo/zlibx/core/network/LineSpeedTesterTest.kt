package io.github.minglaiyo.zlibx.core.network

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

/**
 * 线路测速契约：GET `/eapi/info/languages` 跟随重定向、2xx 算通、失败不
 * 重试（测速要快）；按耗时排序可用在前；fastest 选出可用线路后不为慢/
 * 死线路陪等。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LineSpeedTesterTest {

    private class FakeBaseUrlRepository : BaseUrlRepository {
        override val baseUrl: Flow<String> = MutableStateFlow(BaseUrls.DEFAULT)
        override suspend fun setBaseUrl(url: String) = Unit
    }

    private lateinit var healthy: MockWebServer
    private lateinit var failing: MockWebServer
    private lateinit var tester: LineSpeedTester

    @Before
    fun setUp() {
        healthy = MockWebServer().also { it.start() }
        failing = MockWebServer().also { it.start() }
        val client = NetworkClient(
            okHttpClient = OkHttpClient.Builder().build(),
            baseUrlRepository = FakeBaseUrlRepository(),
        )
        tester = LineSpeedTester(client)
    }

    @After
    fun tearDown() {
        healthy.shutdown()
        failing.shutdown()
    }

    private fun urlOf(server: MockWebServer): String = server.url("/").toString().trimEnd('/')

    @Test
    fun `sorting puts available first by latency and failures last`() {
        val results = listOf(
            LineTestResult("https://failed-slow", 3_000, 503),
            LineTestResult("https://slow-ok", 220, 200),
            LineTestResult("https://fast-ok", 45, 200),
            LineTestResult("https://no-response", 4_000, null),
        )

        assertEquals(
            listOf("https://fast-ok", "https://slow-ok", "https://failed-slow", "https://no-response"),
            LineTestResult.sortedBySpeed(results).map { it.url },
        )
    }

    @Test
    fun `only 2xx counts as available`() {
        assertTrue(LineTestResult("u", 10, 200).available)
        assertTrue(LineTestResult("u", 10, 204).available)
        assertEquals(10L, LineTestResult("u", 10, 200).latencyMillis)

        assertFalse(LineTestResult("u", 10, 302).available)
        assertFalse(LineTestResult("u", 10, 403).available)
        assertFalse(LineTestResult("u", 10, 503).available)
        assertFalse(LineTestResult("u", 10, null).available)
        assertNull(LineTestResult("u", 10, 503).latencyMillis)
    }

    @Test
    fun `test probes the health endpoint and classifies 2xx vs 503 without retrying`() = runTest {
        healthy.enqueue(MockResponse().setResponseCode(200).setBody("[]"))
        failing.enqueue(MockResponse().setResponseCode(503).setBody("unavailable"))

        val byUrl = tester.test(listOf(urlOf(healthy), urlOf(failing)))
            .toList()
            .associateBy { it.url }

        val ok = byUrl.getValue(urlOf(healthy))
        assertTrue(ok.available)
        assertEquals(200, ok.httpCode)
        assertNotNull(ok.latencyMillis)

        val bad = byUrl.getValue(urlOf(failing))
        assertFalse(bad.available)
        assertEquals(503, bad.httpCode)

        assertEquals("/eapi/info/languages", healthy.takeRequest(2, TimeUnit.SECONDS)?.path)
        assertEquals("/eapi/info/languages", failing.takeRequest(2, TimeUnit.SECONDS)?.path)
        // 503 不重试：失败线路只挨一次请求，整轮测速不被退避重试拖慢。
        assertEquals(1, healthy.requestCount)
        assertEquals(1, failing.requestCount)
    }

    @Test
    fun `probe follows redirects and checks the final status`() = runTest {
        healthy.enqueue(
            MockResponse().setResponseCode(302)
                .setHeader("Location", failing.url("/eapi/info/languages").toString()),
        )
        failing.enqueue(MockResponse().setResponseCode(200))

        val result = tester.test(listOf(urlOf(healthy))).toList().single()

        assertTrue(result.available)
        assertEquals(200, result.httpCode)
        assertEquals(1, failing.requestCount)
    }

    @Test
    fun `testAll sorts the faster line first`() = runTest {
        healthy.enqueue(MockResponse().setResponseCode(200))
        failing.enqueue(
            MockResponse().setResponseCode(200).setHeadersDelay(250, TimeUnit.MILLISECONDS),
        )

        val sorted = tester.testAll(listOf(urlOf(failing), urlOf(healthy)))

        assertEquals(listOf(urlOf(healthy), urlOf(failing)), sorted.map { it.url })
        assertTrue(sorted.all { it.available })
        assertTrue(sorted[1].elapsedMillis >= 200)
        assertTrue(sorted[0].elapsedMillis < sorted[1].elapsedMillis)
    }

    @Test
    fun `fastest returns null when every line fails`() = runTest {
        failing.enqueue(MockResponse().setResponseCode(503))

        assertNull(tester.fastest(listOf(urlOf(failing))))
        assertNull(tester.fastest(emptyList()))
    }

    @Test
    fun `fastest returns the working line without waiting for a hanging one`() = runTest {
        healthy.enqueue(MockResponse().setResponseCode(200))
        failing.enqueue(
            MockResponse().setResponseCode(200).setHeadersDelay(5, TimeUnit.SECONDS),
        )

        val startedAt = System.nanoTime()
        val best = tester.fastest(listOf(urlOf(failing), urlOf(healthy)), graceMillis = 100)
        val elapsedMillis = (System.nanoTime() - startedAt) / 1_000_000

        assertNotNull(best)
        assertEquals(urlOf(healthy), best!!.url)
        // 5 秒的慢线路被取消，不用陪等到超时。
        assertTrue("took ${elapsedMillis}ms", elapsedMillis < 3_000)
    }

    @Test
    fun `fastest prefers the quicker responder among working lines`() = runTest {
        healthy.enqueue(MockResponse().setResponseCode(200))
        failing.enqueue(
            MockResponse().setResponseCode(200).setHeadersDelay(250, TimeUnit.MILLISECONDS),
        )

        val best = tester.fastest(listOf(urlOf(failing), urlOf(healthy)), graceMillis = 100)

        assertNotNull(best)
        assertEquals(urlOf(healthy), best!!.url)
    }
}
