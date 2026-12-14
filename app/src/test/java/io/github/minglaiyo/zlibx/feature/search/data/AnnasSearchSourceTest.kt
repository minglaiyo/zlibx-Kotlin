package io.github.minglaiyo.zlibx.feature.search.data

import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.core.common.AuthKind
import io.github.minglaiyo.zlibx.core.common.NetworkKind
import io.github.minglaiyo.zlibx.core.network.DiamWallInterceptor
import io.github.minglaiyo.zlibx.core.network.HeaderInterceptor
import io.github.minglaiyo.zlibx.core.network.LoggingInterceptor
import io.github.minglaiyo.zlibx.core.network.LogSink
import io.github.minglaiyo.zlibx.core.network.NetworkClient
import io.github.minglaiyo.zlibx.core.network.OkHttpClientFactory
import io.github.minglaiyo.zlibx.core.network.BaseUrlRepository
import io.github.minglaiyo.zlibx.feature.search.domain.SearchFilters
import io.github.minglaiyo.zlibx.feature.search.domain.SearchSource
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

/**
 * Anna 搜索契约测试：成功、空结果、超时、挑战页、非 Anna 站页面、
 * 镜像轮询。对照 Flutter 版 annas_archive_service.dart。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AnnasSearchSourceTest {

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

    private class FakeMirrorProvider(private val mirrors: List<String>) : MirrorProvider {
        override suspend fun mirrors(source: SearchSource): List<String> = mirrors
    }

    private lateinit var server1: MockWebServer
    private lateinit var server2: MockWebServer

    private val searchRows = """
        <div class="flex pt-3 pb-3 border-b">
        <a class="line-clamp-[3] js-vim-focus" href="/md5/aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa">三体</a>
        <a href="/search?q=author%3A%E5%88%98%E6%85%88%E6%AC%A3">刘慈欣</a>
        <a href="/search?q=publisher%3A%E9%87%8D%E5%BA%86%E5%87%BA%E7%89%88%E7%A4%BE">重庆出版社</a>
        <div class="text-gray-800">Chinese [zh] · EPUB · 3.12 MB</div>
        <a href="/md5/aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"><img src="https://covers.example.com/1.jpg"></a>
        </div>
        <div class="flex pt-3 pb-3 border-b">
        <a class="line-clamp-[3] js-vim-focus" href="/md5/bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb">Second Book</a>
        <a href="/search?q=author%3A...">Author B</a>
        <a href="/search?q=publisher%3A...">Publisher B</a>
        <div class="text-gray-800">English [en] · PDF · 2.06 MB</div>
        </div>
    """.trimIndent()

    private fun annaPage(body: String) =
        "<html><head><title>Anna's Archive</title></head><body>$body</body></html>"

    @Before
    fun setUp() {
        server1 = MockWebServer()
        server1.start()
        server2 = MockWebServer()
        server2.start()
    }

    @After
    fun tearDown() {
        server1.shutdown()
        server2.shutdown()
    }

    private fun createExternalClient(readTimeoutMillis: Long = 2_000): OkHttpClient =
        OkHttpClientFactory.create(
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

    private fun createSource(mirrors: List<String>, readTimeoutMillis: Long = 2_000): AnnasSearchSource {
        val externalClient = createExternalClient(readTimeoutMillis)
        val client = NetworkClient(
            externalClient,
            FakeBaseUrlRepository(server1.url("/").toString()),
        )
        return AnnasSearchSource(client, FakeMirrorProvider(mirrors), externalClient)
    }

    private fun mirrorUrl(server: MockWebServer): String =
        server.url("/").toString().trimEnd('/')

    @Test
    fun `success parses rows from the first mirror`() = runTest {
        server1.enqueue(MockResponse().setResponseCode(200).setBody(annaPage(searchRows)))

        val result = createSource(listOf(mirrorUrl(server1))).search("三体", 1, SearchFilters())

        assertTrue(result is AppResult.Success)
        val page = (result as AppResult.Success).value
        assertEquals(2, page.books.size)
        assertEquals("三体", page.books[0].title)
        assertEquals("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", page.books[0].id)
        assertEquals("刘慈欣", page.books[0].author)
        assertEquals("epub", page.books[0].format)
        assertEquals("https://covers.example.com/1.jpg", page.books[0].coverUrl)
        assertTrue(page.hasMore)
        assertEquals("/search?q=%E4%B8%89%E4%BD%93", server1.takeRequest(5, TimeUnit.SECONDS)?.path)
    }

    @Test
    fun `empty results on a real Anna page is a successful empty page`() = runTest {
        server1.enqueue(MockResponse().setResponseCode(200).setBody(annaPage("No results found")))

        val result = createSource(listOf(mirrorUrl(server1))).search("nothing", 1, SearchFilters())

        assertTrue(result is AppResult.Success)
        val page = (result as AppResult.Success).value
        assertTrue(page.books.isEmpty())
        assertFalse(page.hasMore)
    }

    @Test
    fun `non-Anna page falls through to the next mirror`() = runTest {
        server1.enqueue(
            MockResponse().setResponseCode(200)
                .setBody("<html><head><title>Google</title></head><body>hi</body></html>"),
        )
        server2.enqueue(MockResponse().setResponseCode(200).setBody(annaPage(searchRows)))

        val result = createSource(listOf(mirrorUrl(server1), mirrorUrl(server2))).search("三体", 1, SearchFilters())

        assertTrue(result is AppResult.Success)
        assertEquals(2, (result as AppResult.Success).value.books.size)
        assertEquals(1, server2.requestCount)
    }

    @Test
    fun `challenge page maps to CHALLENGE_REQUIRED when all mirrors fail`() = runTest {
        server1.enqueue(
            MockResponse().setResponseCode(200)
                .setBody("<html><head><title>Just a moment...</title></head><body></body></html>"),
        )

        val result = createSource(listOf(mirrorUrl(server1))).search("三体", 1, SearchFilters())

        assertTrue(result is AppResult.Failure)
        val error = (result as AppResult.Failure).error
        assertTrue(error is AppError.Auth)
        assertEquals(AuthKind.CHALLENGE_REQUIRED, (error as AppError.Auth).kind)
    }

    @Test
    fun `500 on the first mirror falls through to the next`() = runTest {
        server1.enqueue(MockResponse().setResponseCode(500))
        server2.enqueue(MockResponse().setResponseCode(200).setBody(annaPage(searchRows)))

        val result = createSource(listOf(mirrorUrl(server1), mirrorUrl(server2))).search("三体", 1, SearchFilters())

        assertTrue(result is AppResult.Success)
        assertEquals(2, (result as AppResult.Success).value.books.size)
    }

    @Test
    fun `timeout maps to TIMEOUT`() = runTest {
        server1.enqueue(
            MockResponse().setResponseCode(200).setBody(annaPage(searchRows))
                .setBodyDelay(2, TimeUnit.SECONDS),
        )

        val result = createSource(listOf(mirrorUrl(server1)), readTimeoutMillis = 200).search("三体", 1, SearchFilters())

        assertTrue(result is AppResult.Failure)
        val error = (result as AppResult.Failure).error
        assertTrue(error is AppError.Network)
        assertEquals(NetworkKind.TIMEOUT, (error as AppError.Network).kind)
    }
}
