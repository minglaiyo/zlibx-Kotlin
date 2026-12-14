package io.github.minglaiyo.zlibx.feature.search.data

import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.core.common.NetworkKind
import io.github.minglaiyo.zlibx.core.network.BaseUrlRepository
import io.github.minglaiyo.zlibx.feature.search.domain.SearchFilters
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

/**
 * eAPI 搜索契约测试：成功、空结果、超时、服务端拒绝、请求形态。
 * 对照 Flutter 版 vendor/olib_api_plugin 的 search 方法。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EapiSearchSourceTest {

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
    private lateinit var baseUrlRepository: FakeBaseUrlRepository

    private val successJson = """
        {"success":1,"books":[
          {"id":123,"title":"三体","author":"刘慈欣","publisher":"重庆出版社","year":2008,"language":"Chinese","extension":"epub","filesize":3145728,"cover":"https://covers.example.com/1.jpg","hash":"abcdef","href":"/book/abcdef/三体.html","description":"desc","interestScore":9.5},
          {"id":"456","title":"Second Book","author":["Author A","Author B"],"year":"2020","filesizeString":"2.06 MB"},
          {"id":789,"title":"No Hash Book","href":"/book/abcdef12/no-hash-book.html"}
        ],"pagination":{"total_pages":3}}
    """.trimIndent()

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        baseUrlRepository = FakeBaseUrlRepository(server.url("/").toString())
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun createSource(readTimeoutMillis: Long = 2_000): EapiSearchSource {
        val okHttpClient: OkHttpClient = OkHttpClientFactory.create(
            cookieJar = CookieJar.NO_COOKIES,
            headerInterceptor = HeaderInterceptor(),
            sessionCookieInterceptor = Interceptor { chain -> chain.proceed(chain.request()) },
            retryInterceptor = Interceptor { chain -> chain.proceed(chain.request()) },
            loggingInterceptor = LoggingInterceptor(NoopSink()),
            diamWallInterceptor = DiamWallInterceptor(),
            connectTimeoutMillis = 2_000,
            readTimeoutMillis = readTimeoutMillis,
            writeTimeoutMillis = 2_000,
        )
        return EapiSearchSource(NetworkClient(okHttpClient, baseUrlRepository))
    }

    @Test
    fun `success parses books pagination and derived fields`() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody(successJson))

        val result = createSource().search("三体", 1, SearchFilters())

        assertTrue(result is AppResult.Success)
        val page = (result as AppResult.Success).value
        assertEquals(3, page.books.size)
        assertEquals(1, page.page)
        assertEquals(3, page.totalPages)
        assertTrue(page.hasMore)

        val first = page.books[0]
        assertEquals("123", first.id)
        assertEquals("三体", first.title)
        assertEquals("刘慈欣", first.author)
        assertEquals("重庆出版社", first.publisher)
        assertEquals(2008, first.year)
        assertEquals("Chinese", first.language)
        assertEquals("epub", first.format)
        assertEquals("3.00 MB", first.sizeText)
        assertEquals(3_145_728L, first.sizeBytes)
        assertEquals("https://covers.example.com/1.jpg", first.coverUrl)
        assertEquals("abcdef", first.hash)
        assertEquals(9.5, first.interestScore!!, 0.001)

        val second = page.books[1]
        assertEquals("456", second.id)
        assertEquals("Author A, Author B", second.author)
        assertEquals("2.06 MB", second.sizeText)
        assertNull(second.hash)

        // 无 hash 时从 href `/book/{hash}/...` 派生。
        assertEquals("abcdef12", page.books[2].hash)
    }

    @Test
    fun `empty books is a successful empty page`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200)
                .setBody("""{"success":1,"books":[],"pagination":{"total_pages":1}}"""),
        )

        val result = createSource().search("nothing", 1, SearchFilters())

        assertTrue(result is AppResult.Success)
        val page = (result as AppResult.Success).value
        assertTrue(page.books.isEmpty())
        assertFalse(page.hasMore)
    }

    @Test
    fun `success 0 maps to CLIENT not Parse`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200)
                .setBody("""{"success":0,"error":"Access denied"}"""),
        )

        val result = createSource().search("三体", 1, SearchFilters())

        assertTrue(result is AppResult.Failure)
        val error = (result as AppResult.Failure).error
        assertTrue(error is AppError.Network)
        assertEquals(NetworkKind.CLIENT, (error as AppError.Network).kind)
        assertFalse(error.retryable)
    }

    @Test
    fun `timeout maps to TIMEOUT`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(successJson)
                .setBodyDelay(2, TimeUnit.SECONDS),
        )

        val result = createSource(readTimeoutMillis = 200).search("三体", 1, SearchFilters())

        assertTrue(result is AppResult.Failure)
        val error = (result as AppResult.Failure).error
        assertTrue(error is AppError.Network)
        assertEquals(NetworkKind.TIMEOUT, (error as AppError.Network).kind)
        assertTrue(error.retryable)
    }

    @Test
    fun `request is a form POST to eapi with the android source header`() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody(successJson))

        createSource().search("三体", 1, SearchFilters())

        val request = server.takeRequest(5, TimeUnit.SECONDS)
        assertEquals("POST", request?.method)
        assertEquals("/eapi/book/search", request?.path)
        assertEquals("android", request?.getHeader("source"))
        val body = request?.body?.readUtf8() ?: ""
        assertTrue(body.contains("message="))
        assertTrue(body.contains("page=1"))
        assertTrue(body.contains("limit=20"))
    }

    @Test
    fun `filters ride on the form with bracket list encoding`() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody(successJson))

        createSource().search(
            "三体",
            1,
            SearchFilters(
                language = "chinese",
                extension = "epub",
                order = "year",
                yearFrom = 2000,
                yearTo = 2020,
                exact = true,
            ),
        )

        val body = server.takeRequest(5, TimeUnit.SECONDS)?.body?.readUtf8() ?: ""
        // 列表字段必须是 PHP 括号重复项（裸 key 会被服务端静默丢弃，
        // Flutter 版 2026-11-12 设备实测的教训）。
        assertTrue(body.contains("languages%5B%5D=chinese") || body.contains("languages[]=chinese"))
        assertTrue(body.contains("extensions%5B%5D=epub") || body.contains("extensions[]=epub"))
        assertTrue(body.contains("order=year"))
        assertTrue(body.contains("yearFrom=2000"))
        assertTrue(body.contains("yearTo=2020"))
        assertTrue(body.contains("e=1"))
    }

    @Test
    fun `default filters send no filter fields`() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody(successJson))

        createSource().search("三体", 1, SearchFilters())

        val body = server.takeRequest(5, TimeUnit.SECONDS)?.body?.readUtf8() ?: ""
        assertFalse(body.contains("languages"))
        assertFalse(body.contains("extensions"))
        assertFalse(body.contains("order"))
        assertFalse(body.contains("yearFrom"))
        // 注意 "page=1" 里也含子串 e=1，必须整字段断言。
        assertFalse(body.contains("&e=1"))
    }
}
