package io.github.minglaiyo.zlibx.feature.detail.data

import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.core.network.BaseUrlRepository
import io.github.minglaiyo.zlibx.core.network.DiamWallInterceptor
import io.github.minglaiyo.zlibx.core.network.HeaderInterceptor
import io.github.minglaiyo.zlibx.core.network.LoggingInterceptor
import io.github.minglaiyo.zlibx.core.network.LogSink
import io.github.minglaiyo.zlibx.core.network.NetworkClient
import io.github.minglaiyo.zlibx.core.network.OkHttpClientFactory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import okhttp3.CookieJar
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

/**
 * 相似书籍契约测试：直连成功、404 兜底按标题搜并剔除本书
 * （对照 Flutter 版 zlibrary_search.dart similar）。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SimilarBooksSourceTest {

    private class FakeBaseUrlRepository(initial: String) : BaseUrlRepository {
        private val state = MutableStateFlow(initial)
        override val baseUrl: Flow<String> = state
        override suspend fun setBaseUrl(url: String) {
            state.value = url
        }
    }

    private class NoopSink : LogSink {
        override fun log(message: String) = Unit
    }

    private lateinit var server: MockWebServer
    private lateinit var source: SimilarBooksSource

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val baseUrlRepository = FakeBaseUrlRepository(server.url("/").toString())
        val okHttpClient: OkHttpClient = OkHttpClientFactory.create(
            cookieJar = CookieJar.NO_COOKIES,
            headerInterceptor = HeaderInterceptor(),
            sessionCookieInterceptor = Interceptor { chain -> chain.proceed(chain.request()) },
            retryInterceptor = Interceptor { chain -> chain.proceed(chain.request()) },
            loggingInterceptor = LoggingInterceptor(NoopSink()),
            diamWallInterceptor = DiamWallInterceptor(),
            connectTimeoutMillis = 2_000,
            readTimeoutMillis = 2_000,
            writeTimeoutMillis = 2_000,
        )
        source = SimilarBooksSource(NetworkClient(okHttpClient, baseUrlRepository))
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `direct success parses the similar list`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {"success":1,"books":[
                  {"id":999,"title":"Ball Lightning","hash":"zzzzzz","extension":"epub"}
                ]}
                """.trimIndent(),
            ),
        )

        val result = source.fetch("123", "abcdef", "三体")

        assertTrue(result is AppResult.Success)
        val books = (result as AppResult.Success).value
        assertEquals(1, books.size)
        assertEquals("Ball Lightning", books[0].title)

        val request = server.takeRequest(5, TimeUnit.SECONDS)
        assertEquals("/eapi/book/123/abcdef/similar", request?.path)
    }

    @Test
    fun `404 falls back to a title search excluding the book itself`() = runTest {
        server.enqueue(MockResponse().setResponseCode(404).setBody("not found"))
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {"success":1,"books":[
                  {"id":123,"title":"三体","hash":"abcdef"},
                  {"id":999,"title":"三体 II","hash":"bbbbbb"}
                ]}
                """.trimIndent(),
            ),
        )

        val result = source.fetch("123", "abcdef", "三体")

        assertTrue(result is AppResult.Success)
        val books = (result as AppResult.Success).value
        assertEquals(1, books.size)
        assertEquals("999", books[0].id)
        // 本书必须被剔除（原版 where b.id != bookId）。
        assertTrue(books.none { it.id == "123" })

        val similar = server.takeRequest(5, TimeUnit.SECONDS)
        assertEquals("/eapi/book/123/abcdef/similar", similar?.path)
        val fallback = server.takeRequest(5, TimeUnit.SECONDS)
        assertEquals("POST", fallback?.method)
        assertEquals("/eapi/book/search", fallback?.path)
        assertEquals("android", fallback?.getHeader("source"))
        val body = fallback?.body?.readUtf8() ?: ""
        assertTrue(body.contains("message="))
        assertTrue(body.contains("limit=20"))
    }

    @Test
    fun `non-404 failure propagates without fallback`() = runTest {
        server.enqueue(MockResponse().setResponseCode(500).setBody("boom"))

        val result = source.fetch("123", "abcdef", "三体")

        assertTrue(result is AppResult.Failure)
        assertEquals(0, server.requestCount - 1)
    }
}
