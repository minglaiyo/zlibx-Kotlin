package io.github.minglaiyo.zlibx.core.network

import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.core.common.NetworkKind
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import okhttp3.Cookie
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

/**
 * MockWebServer 契约测试：阶段 1 出口标准的 7 类样本——
 * 成功、超时、429、5xx、解析失败、换 baseUrl、日志不含 Cookie/令牌。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class NetworkClientTest {

    private class FakeBaseUrlRepository(initial: String) : BaseUrlRepository {
        private val state = MutableStateFlow(initial)
        override val baseUrl: Flow<String> = state
        override suspend fun setBaseUrl(url: String) {
            state.value = url
        }
    }

    private class CapturingSink : LogSink {
        val lines = mutableListOf<String>()
        override fun log(message: String) {
            lines += message
        }
    }

    private class RecordingSleeper : Sleeper {
        val delays = mutableListOf<Long>()
        override fun sleep(millis: Long) {
            delays += millis
        }
    }

    private lateinit var server1: MockWebServer
    private lateinit var server2: MockWebServer
    private lateinit var baseUrlRepository: FakeBaseUrlRepository
    private val sink = CapturingSink()
    private val sleeper = RecordingSleeper()

    @Before
    fun setUp() {
        server1 = MockWebServer()
        server1.start()
        server2 = MockWebServer()
        server2.start()
        baseUrlRepository = FakeBaseUrlRepository(server1.url("/").toString())
    }

    @After
    fun tearDown() {
        server1.shutdown()
        server2.shutdown()
    }

    private fun createClient(
        readTimeoutMillis: Long = 2_000,
        cookieJar: InMemoryCookieJar = InMemoryCookieJar(io.github.minglaiyo.zlibx.core.auth.SessionTestEnv.newManager()),
    ): NetworkClient {
        val okHttpClient: OkHttpClient = OkHttpClientFactory.create(
            cookieJar = cookieJar,
            headerInterceptor = HeaderInterceptor(),
            sessionCookieInterceptor = Interceptor { chain -> chain.proceed(chain.request()) },
            retryInterceptor = RetryInterceptor(sleeper, jitterFraction = 0.0),
            loggingInterceptor = LoggingInterceptor(sink),
            diamWallInterceptor = DiamWallInterceptor(),
            connectTimeoutMillis = 2_000,
            readTimeoutMillis = readTimeoutMillis,
            writeTimeoutMillis = 2_000,
        )
        return NetworkClient(okHttpClient, baseUrlRepository)
    }

    @Test
    fun `success returns the response body`() = runTest {
        server1.enqueue(MockResponse().setResponseCode(200).setBody("hello"))

        val result = createClient().getText("/greeting")

        assertTrue(result is AppResult.Success)
        assertEquals("hello", (result as AppResult.Success).value)
        assertEquals("/greeting", server1.takeRequest(5, TimeUnit.SECONDS)?.path)
    }

    @Test
    fun `parse runs off the caller thread`() = runTest {
        server1.enqueue(MockResponse().setResponseCode(200).setBody("ok"))
        var parseThread: Thread? = null

        val result = createClient().get(
            "/search",
            parse = {
                parseThread = Thread.currentThread()
                it.uppercase()
            },
        )

        assertEquals("OK", (result as AppResult.Success).value)
        assertNotNull(parseThread)
        assertNotSame(Thread.currentThread(), parseThread)
    }

    @Test
    fun `timeout maps to TIMEOUT and is retryable`() = runTest {
        server1.enqueue(
            MockResponse().setResponseCode(200).setBody("slow").setBodyDelay(2, TimeUnit.SECONDS),
        )

        val result = createClient(readTimeoutMillis = 200).getText("/slow")

        assertTrue(result is AppResult.Failure)
        val error = (result as AppResult.Failure).error
        assertTrue(error is AppError.Network)
        assertEquals(NetworkKind.TIMEOUT, (error as AppError.Network).kind)
        assertTrue(error.retryable)
    }

    @Test
    fun `persistent 429 maps to RATE_LIMITED after single retry`() = runTest {
        repeat(2) { server1.enqueue(MockResponse().setResponseCode(429)) }

        val result = createClient().getText("/limited")

        assertTrue(result is AppResult.Failure)
        val error = (result as AppResult.Failure).error
        assertTrue(error is AppError.Network)
        assertEquals(NetworkKind.RATE_LIMITED, (error as AppError.Network).kind)
        assertEquals(429, error.httpCode)
        assertTrue(error.retryable)
        assertEquals(2, server1.requestCount)
    }

    @Test
    fun `persistent 500 maps to SERVER after retries`() = runTest {
        repeat(4) { server1.enqueue(MockResponse().setResponseCode(500)) }

        val result = createClient().getText("/broken")

        assertTrue(result is AppResult.Failure)
        val error = (result as AppResult.Failure).error
        assertTrue(error is AppError.Network)
        assertEquals(NetworkKind.SERVER, (error as AppError.Network).kind)
        assertEquals(500, error.httpCode)
        assertTrue(error.retryable)
        assertEquals(4, server1.requestCount)
    }

    @Test
    fun `429 then 200 recovers through retry`() = runTest {
        server1.enqueue(MockResponse().setResponseCode(429))
        server1.enqueue(MockResponse().setResponseCode(200).setBody("recovered"))

        val result = createClient().getText("/flaky")

        assertTrue(result is AppResult.Success)
        assertEquals("recovered", (result as AppResult.Success).value)
        assertEquals(2, server1.requestCount)
    }

    @Test
    fun `parse failure maps to Parse and is not retryable`() = runTest {
        server1.enqueue(MockResponse().setResponseCode(200).setBody("not json"))

        val result = createClient().get("/data", parse = { body ->
            check(body.startsWith("{")) { "expected JSON object" }
            body
        })

        assertTrue(result is AppResult.Failure)
        val error = (result as AppResult.Failure).error
        assertTrue(error is AppError.Parse)
        assertFalse(error.retryable)
    }

    @Test
    fun `switching baseUrl retargets requests without code changes`() = runTest {
        val client = createClient()
        server1.enqueue(MockResponse().setResponseCode(200).setBody("one"))
        server2.enqueue(MockResponse().setResponseCode(200).setBody("two"))

        val first = client.getText("/a")
        assertEquals("one", (first as AppResult.Success).value)
        assertEquals("/a", server1.takeRequest(5, TimeUnit.SECONDS)?.path)

        baseUrlRepository.setBaseUrl(server2.url("/").toString())

        val second = client.getText("/b")
        assertEquals("two", (second as AppResult.Success).value)
        assertEquals("/b", server2.takeRequest(5, TimeUnit.SECONDS)?.path)
        assertEquals(1, server1.requestCount)
    }

    @Test
    fun `absolute urls bypass baseUrl`() = runTest {
        server2.enqueue(MockResponse().setResponseCode(200).setBody("direct"))

        val result = createClient().getText(server2.url("/direct").toString())

        assertEquals("direct", (result as AppResult.Success).value)
        assertEquals(0, server1.requestCount)
    }

    @Test
    fun `unreachable server maps to IO and is retryable`() = runTest {
        val dead = MockWebServer()
        dead.start()
        val deadUrl = dead.url("/").toString()
        dead.shutdown()

        val result = createClient().getText(deadUrl)

        assertTrue(result is AppResult.Failure)
        val error = (result as AppResult.Failure).error
        assertTrue(error is AppError.Network)
        assertEquals(NetworkKind.IO, (error as AppError.Network).kind)
        assertTrue(error.retryable)
    }

    @Test
    fun `404 maps to CLIENT and is not retryable`() = runTest {
        server1.enqueue(MockResponse().setResponseCode(404))

        val result = createClient().getText("/missing")

        assertTrue(result is AppResult.Failure)
        val error = (result as AppResult.Failure).error
        assertTrue(error is AppError.Network)
        assertEquals(NetworkKind.CLIENT, (error as AppError.Network).kind)
        assertEquals(404, error.httpCode)
        assertFalse(error.retryable)
    }

    @Test
    fun `logs contain no Cookie or token even when cookies flow`() = runTest {
        val jar = InMemoryCookieJar(io.github.minglaiyo.zlibx.core.auth.SessionTestEnv.newManager())
        jar.saveFromResponse(
            server1.url("/"),
            listOf(
                Cookie.Builder()
                    .name("session")
                    .value("SECRET_COOKIE")
                    .domain("localhost")
                    .path("/")
                    .build(),
            ),
        )
        server1.enqueue(
            MockResponse().setResponseCode(200)
                .setHeader("Set-Cookie", "other=SECRET_SET_COOKIE; Path=/")
                .setBody("ok"),
        )

        val result = createClient(cookieJar = jar)
            .getText(server1.url("/search?q=book&t=TOKEN123").toString())

        assertTrue(result is AppResult.Success)
        // Cookie 确实发出去了（不是没发所以日志才干净）。
        val recorded = server1.takeRequest(5, TimeUnit.SECONDS)
        assertTrue(recorded?.getHeader("Cookie")?.contains("SECRET_COOKIE") == true)
        val joined = sink.lines.joinToString("\n")
        assertFalse(joined.contains("SECRET_COOKIE"))
        assertFalse(joined.contains("SECRET_SET_COOKIE"))
        assertFalse(joined.contains("TOKEN123"))
        assertTrue(joined.contains("t=***"))
    }
}
