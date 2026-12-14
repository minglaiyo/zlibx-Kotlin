package io.github.minglaiyo.zlibx.feature.favorites.data

import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.core.common.NetworkKind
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

/**
 * 收藏接口契约测试：列表解析、save/unsave 成功判定（success 缺失
 * = true）、请求形态（GET + source 头 + 路径）。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class FavoritesRepositoryTest {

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
    private lateinit var repository: FavoritesRepository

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
        repository = FavoritesRepository(NetworkClient(okHttpClient, baseUrlRepository))
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `savedPage parses books and sends eapi GET with page and limit`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {"success":1,"books":[
                  {"id":123,"title":"三体","author":"刘慈欣","extension":"epub","filesize":1024,"hash":"abcdef","href":"/book/abcdef/三体.html"},
                  {"id":456,"title":"Second","filesizeString":"2.06 MB"}
                ]}
                """.trimIndent(),
            ),
        )

        val result = repository.savedPage(2)

        assertTrue(result is AppResult.Success)
        val books = (result as AppResult.Success).value
        assertEquals(2, books.size)
        assertEquals("三体", books[0].title)
        assertEquals("2.06 MB", books[1].sizeText)

        val request = server.takeRequest(5, java.util.concurrent.TimeUnit.SECONDS)
        assertEquals("GET", request?.method)
        assertEquals("/eapi/user/book/saved?page=2&limit=100", request?.path)
        assertEquals("android", request?.getHeader("source"))
    }

    @Test
    fun `savedPage success 0 with error message maps to CLIENT`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200)
                .setBody("""{"success":0,"error":"Access denied"}"""),
        )

        val result = repository.savedPage(1)

        assertTrue(result is AppResult.Failure)
        val error = (result as AppResult.Failure).error
        assertTrue(error is AppError.Network)
        assertEquals(NetworkKind.CLIENT, (error as AppError.Network).kind)
        assertEquals("Access denied", (error as AppError.Network).message)
    }

    @Test
    fun `save hits save path and tolerates success-only body`() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"success":1}"""))

        val result = repository.save("123")

        assertTrue(result is AppResult.Success)
        val request = server.takeRequest(5, java.util.concurrent.TimeUnit.SECONDS)
        assertEquals("/eapi/user/book/123/save", request?.path)
        assertEquals("GET", request?.method)
    }

    @Test
    fun `unsave hits unsave path and treats missing success as true`() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"ok":true}"""))

        val result = repository.unsave("456")

        // 原版 _isSuccess：success 缺失 = true。
        assertTrue(result is AppResult.Success)
        val request = server.takeRequest(5, java.util.concurrent.TimeUnit.SECONDS)
        assertEquals("/eapi/user/book/456/unsave", request?.path)
    }

    @Test
    fun `toggle with empty body fails like the original`() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody(""))

        val result = repository.save("789")

        assertTrue(result is AppResult.Failure)
    }

    @Test
    fun `toggle with success 0 fails with server message`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200)
                .setBody("""{"success":0,"error":"please login"}"""),
        )

        val result = repository.unsave("789")

        assertTrue(result is AppResult.Failure)
        val error = (result as AppResult.Failure).error
        assertEquals("please login", (error as AppError.Network).message)
    }

    @Test
    fun `http 403 keeps the server error body as the probe message`() = runTest {
        // 服务端对未登录/会话被拒都答 403 + JSON（沙箱 2026-12-14 实测），
        // 错误体必须透传出来才能区分「Please login」与「Invalid credentials」。
        server.enqueue(
            MockResponse().setResponseCode(403)
                .setBody("""{"success":0,"error":"Please login"}"""),
        )

        val result = repository.savedPage(1)

        assertTrue(result is AppResult.Failure)
        val error = (result as AppResult.Failure).error
        assertTrue(error is AppError.Auth)
        assertEquals("Please login", (error as AppError.Auth).message)
    }

    @Test
    fun `http 403 invalid credentials surfaces the exact server words`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(403)
                .setBody("""{"success":0,"error":"Invalid credentials"}"""),
        )

        val result = repository.save("123")

        assertTrue(result is AppResult.Failure)
        val error = (result as AppResult.Failure).error
        assertEquals("Invalid credentials", (error as AppError.Auth).message)
    }
}
