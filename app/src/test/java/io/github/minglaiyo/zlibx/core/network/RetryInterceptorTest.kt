package io.github.minglaiyo.zlibx.core.network

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class RetryInterceptorTest {

    private class RecordingSleeper : Sleeper {
        val delays = mutableListOf<Long>()
        override fun sleep(millis: Long) {
            delays += millis
        }
    }

    private lateinit var server: MockWebServer
    private val sleeper = RecordingSleeper()

    private val client = OkHttpClient.Builder()
        .addInterceptor(RetryInterceptor(sleeper, jitterFraction = 0.0))
        .build()

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun get(): okhttp3.Response = client.newCall(
        Request.Builder().url(server.url("/")).build(),
    ).execute()

    @Test
    fun `429 then 200 succeeds after one retry`() {
        server.enqueue(MockResponse().setResponseCode(429))
        server.enqueue(MockResponse().setResponseCode(200).setBody("ok"))

        get().use { assertEquals(200, it.code) }

        assertEquals(2, server.requestCount)
        assertEquals(listOf(1_000L), sleeper.delays)
    }

    @Test
    fun `500 twice then 200 succeeds with exponential delays`() {
        server.enqueue(MockResponse().setResponseCode(500))
        server.enqueue(MockResponse().setResponseCode(500))
        server.enqueue(MockResponse().setResponseCode(200).setBody("ok"))

        get().use { assertEquals(200, it.code) }

        assertEquals(3, server.requestCount)
        assertEquals(listOf(1_000L, 2_000L), sleeper.delays)
    }

    @Test
    fun `persistent 500 returns 500 after three retries`() {
        repeat(4) { server.enqueue(MockResponse().setResponseCode(500)) }

        get().use { assertEquals(500, it.code) }

        assertEquals(4, server.requestCount)
        assertEquals(listOf(1_000L, 2_000L, 4_000L), sleeper.delays)
    }

    @Test
    fun `persistent 429 returns 429 after one retry`() {
        repeat(2) { server.enqueue(MockResponse().setResponseCode(429)) }

        get().use { assertEquals(429, it.code) }

        // 限流最多重试一次：4 次尝试会放大限流并拖慢失败返回。
        assertEquals(2, server.requestCount)
        assertEquals(listOf(1_000L), sleeper.delays)
    }

    @Test
    fun `429 with Retry-After uses that delay`() {
        server.enqueue(MockResponse().setResponseCode(429).setHeader("Retry-After", "2"))
        server.enqueue(MockResponse().setResponseCode(200).setBody("ok"))

        get().use { assertEquals(200, it.code) }

        assertEquals(2, server.requestCount)
        assertEquals(listOf(2_000L), sleeper.delays)
    }

    @Test
    fun `429 with long Retry-After returns immediately without sleeping`() {
        repeat(2) { server.enqueue(MockResponse().setResponseCode(429).setHeader("Retry-After", "30")) }

        get().use { assertEquals(429, it.code) }

        // 不在调用线程同步睡 30s：把 429 交给上层换线 / 用户稍后重试。
        assertEquals(1, server.requestCount)
        assertEquals(emptyList<Long>(), sleeper.delays)
    }

    @Test
    fun `POST 500 is not retried`() {
        server.enqueue(MockResponse().setResponseCode(500))

        val request = Request.Builder()
            .url(server.url("/"))
            .post("body".toRequestBody("text/plain".toMediaType()))
            .build()
        client.newCall(request).execute().use { assertEquals(500, it.code) }

        assertEquals(1, server.requestCount)
        assertEquals(emptyList<Long>(), sleeper.delays)
    }

    @Test
    fun `404 is not retried`() {
        server.enqueue(MockResponse().setResponseCode(404))

        get().use { assertEquals(404, it.code) }

        assertEquals(1, server.requestCount)
        assertEquals(emptyList<Long>(), sleeper.delays)
    }
}
