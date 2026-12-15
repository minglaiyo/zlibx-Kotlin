package io.github.minglaiyo.zlibx.feature.booklist.data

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

/**
 * 我的书单数据层契约测试：列表页请求形态与解析、create/edit 的
 * text/plain JSON body 与空体 2xx 成功、delete/public/favorite 端点、
 * 服务端 error 原文透传。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class BooklistsRepositoryTest {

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
    private lateinit var repo: BooklistsPageRepository

    private val listPageHtml = """
        <html><body>
        <z-booklist id="4088695" href="/booklist/4088695/62a0c2/001.html" topic="001" quantity="4" private favorite></z-booklist>
        <z-booklist id="4088696" href="/booklist/4088696/abcd/002.html" topic="002" quantity="1"></z-booklist>
        <script>var pagerOptions = {pagesTotal: 2};</script>
        </body></html>
    """.trimIndent()

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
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
        repo = BooklistsPageRepository(
            NetworkClient(okHttpClient, FakeBaseUrlRepository(server.url("/").toString())),
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `fetch mine page builds searchQuery and page params and parses cards`() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody(listPageHtml))

        val result = repo.fetchPage(BooklistsSection.MINE, query = "数学", page = 2)

        assertTrue(result is AppResult.Success)
        val page = (result as AppResult.Success).value
        assertEquals(listOf("4088695", "4088696"), page.lists.map { it.id })
        assertEquals(2, page.totalPages)
        val request = server.takeRequest()
        val path = request.path.orEmpty()
        assertTrue("path: $path", path.startsWith("/booklists/my"))
        assertTrue("query encoded: $path", path.contains("searchQuery=") && path.contains("page=2"))
        assertEquals("text/html", request.getHeader("Accept"))
    }

    @Test
    fun `fetch public page appends popular order`() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody(listPageHtml))

        val result = repo.fetchPage(BooklistsSection.PUBLIC, page = 1, order = "popular")

        assertTrue(result is AppResult.Success)
        val path = server.takeRequest().path.orEmpty()
        assertTrue("path: $path", path.startsWith("/booklists?") && path.contains("order=popular"))
    }

    @Test
    fun `create posts text plain json and treats empty 2xx as success`() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody(""))

        val result = repo.create(title = "新书单", description = "", isPrivate = true)

        assertTrue(result is AppResult.Success)
        assertNull((result as AppResult.Success).value)
        val request = server.takeRequest()
        assertEquals("/papi/booklist/create", request.path)
        val body = request.body.readUtf8()
        assertTrue("body: $body", body.contains("\"title\":\"新书单\"") && body.contains("\"private\":true"))
        assertTrue(
            "content-type: ${request.getHeader("Content-Type")}",
            request.getHeader("Content-Type").orEmpty().startsWith("text/plain"),
        )
    }

    @Test
    fun `create parses readlist json answer into card`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200)
                .setBody("""{"success":1,"readlist":{"id":"4090055","title":"收藏夹"}}"""),
        )

        val result = repo.create(title = "收藏夹")

        assertTrue(result is AppResult.Success)
        val card = (result as AppResult.Success).value
        assertEquals("4090055", card?.id)
        assertEquals("收藏夹", card?.name)
    }

    @Test
    fun `create fails with server error text on success 0`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody("""{"success":0,"error":"title exists"}"""),
        )

        val result = repo.create(title = "重复")

        assertTrue(result is AppResult.Failure)
        val error = (result as AppResult.Failure).error
        assertTrue("error: $error", error.toString().contains("title exists"))
    }

    @Test
    fun `create rejects empty title locally`() = runTest {
        val result = repo.create(title = "   ")
        assertTrue(result is AppResult.Failure)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `edit posts to papi edit endpoint`() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody(""))

        val result = repo.edit(id = "4088695", title = "改名", description = "d", isPrivate = false)

        assertTrue(result is AppResult.Success)
        val request = server.takeRequest()
        assertEquals("/papi/booklist/4088695/edit", request.path)
        assertTrue(request.body.readUtf8().contains("\"title\":\"改名\""))
    }

    @Test
    fun `delete uses papi delete endpoint and accepts empty 2xx`() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody(""))

        val result = repo.delete("4088695")

        assertTrue(result is AppResult.Success)
        assertEquals("/papi/booklist/4088695/delete", server.takeRequest().path)
    }

    @Test
    fun `toggle public hits papi public endpoint`() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"success":1}"""))

        val result = repo.togglePublic("4088695")

        assertTrue(result is AppResult.Success)
        assertEquals("/papi/booklist/4088695/public", server.takeRequest().path)
    }

    @Test
    fun `favorite posts empty json object`() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody(""))

        val result = repo.favorite("4088695")

        assertTrue(result is AppResult.Success)
        val request = server.takeRequest()
        assertEquals("/papi/booklist/4088695/favorite/add", request.path)
        assertEquals("POST", request.method)
        assertEquals("{}", request.body.readUtf8())
    }

    @Test
    fun `unfavorite uses delete method`() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody(""))

        val result = repo.unfavorite("4088695")

        assertTrue(result is AppResult.Success)
        val request = server.takeRequest()
        assertEquals("/papi/booklist/4088695/favorite/remove", request.path)
        assertEquals("DELETE", request.method)
    }

    @Test
    fun `list page failure surfaces as failure`() = runTest {
        server.enqueue(MockResponse().setResponseCode(500).setBody("oops"))

        val result = repo.fetchPage(BooklistsSection.MINE)

        assertTrue(result is AppResult.Failure)
    }

    private fun assertNull(value: Any?) {
        org.junit.Assert.assertNull(value)
    }
}
