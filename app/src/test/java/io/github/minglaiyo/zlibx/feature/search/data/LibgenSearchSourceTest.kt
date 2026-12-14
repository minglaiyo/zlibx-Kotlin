package io.github.minglaiyo.zlibx.feature.search.data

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
 * LibGen 搜索契约测试：两种表布局、真空页、挑战页轮询、超时。
 * 对照 Flutter 版 lib/services/external_search.dart。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LibgenSearchSourceTest {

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

    private val liHtml = """
        <html><head><title>Library Genesis</title></head><body>
        <table id="tablelibgen">
        <tr><td><a href="series.php?id=1">三体</a></td><td>刘慈欣</td><td>科幻</td><td>2008</td><td>Chinese</td><td>302</td><td>3.12 MB</td><td>epub</td><td><a href="get.php?md5=aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa">GET</a></td></tr>
        <tr><td><a href="series.php?id=3">Second Book</a></td><td>Author B</td><td></td><td>2020</td><td>English</td><td>100</td><td>2.06 MB</td><td>pdf</td><td><a href="get.php?md5=bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb">GET</a></td></tr>
        </table>
        </body></html>
    """.trimIndent()

    private val legacyHtml = """
        <html><head><title>Library Genesis</title></head><body>
        <table class="c"><tbody>
        <tr><td>1</td><td>刘慈欣</td><td><a href="book.php?id=1&amp;md5=aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa">三体</a></td><td>重庆出版社</td><td>2008</td><td>302</td><td>Chinese</td><td>3.12 MB</td><td>epub</td><td><a href="get.php?md5=aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa">GET</a></td></tr>
        </tbody></table>
        </body></html>
    """.trimIndent()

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

    private fun createSource(mirrors: List<String>, readTimeoutMillis: Long = 2_000): LibgenSearchSource {
        val externalClient = createExternalClient(readTimeoutMillis)
        val client = NetworkClient(
            externalClient,
            FakeBaseUrlRepository(server1.url("/").toString()),
        )
        return LibgenSearchSource(client, FakeMirrorProvider(mirrors), externalClient)
    }

    private fun mirrorUrl(server: MockWebServer): String =
        server.url("/").toString().trimEnd('/')

    @Test
    fun `li layout success parses rows and requests index php`() = runTest {
        server1.enqueue(MockResponse().setResponseCode(200).setBody(liHtml))

        val result = createSource(listOf(mirrorUrl(server1))).search("三体", 1, SearchFilters())

        assertTrue(result is AppResult.Success)
        val page = (result as AppResult.Success).value
        assertEquals(2, page.books.size)
        assertEquals("三体", page.books[0].title)
        assertEquals("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", page.books[0].id)
        assertEquals(2008, page.books[0].year)
        assertEquals("epub", page.books[0].format)
        assertTrue(page.hasMore)
        val path = server1.takeRequest(5, TimeUnit.SECONDS)?.path
        assertEquals("/index.php?req=%E4%B8%89%E4%BD%93&res=100", path)
    }

    @Test
    fun `legacy layout success parses rows`() = runTest {
        server1.enqueue(MockResponse().setResponseCode(200).setBody(legacyHtml))

        val result = createSource(listOf(mirrorUrl(server1))).search("三体", 1, SearchFilters())

        assertTrue(result is AppResult.Success)
        val page = (result as AppResult.Success).value
        assertEquals(1, page.books.size)
        assertEquals("三体", page.books[0].title)
        assertEquals("重庆出版社", page.books[0].publisher)
        assertEquals("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", page.books[0].id)
    }

    @Test
    fun `empty results on a real LibGen page is a successful empty page`() = runTest {
        server1.enqueue(
            MockResponse().setResponseCode(200)
                .setBody("<html><head><title>Library Genesis</title></head><body>No books found</body></html>"),
        )

        val result = createSource(listOf(mirrorUrl(server1))).search("nothing", 1, SearchFilters())

        assertTrue(result is AppResult.Success)
        val page = (result as AppResult.Success).value
        assertTrue(page.books.isEmpty())
        assertFalse(page.hasMore)
    }

    @Test
    fun `challenge page falls through to the next mirror`() = runTest {
        server1.enqueue(
            MockResponse().setResponseCode(200)
                .setBody("<html><head><title>Checking your browser</title></head><body>checking your browser</body></html>"),
        )
        server2.enqueue(MockResponse().setResponseCode(200).setBody(liHtml))

        val result = createSource(listOf(mirrorUrl(server1), mirrorUrl(server2))).search("三体", 1, SearchFilters())

        assertTrue(result is AppResult.Success)
        assertEquals(2, (result as AppResult.Success).value.books.size)
        assertEquals(1, server2.requestCount)
    }

    @Test
    fun `timeout maps to TIMEOUT`() = runTest {
        server1.enqueue(
            MockResponse().setResponseCode(200).setBody(liHtml)
                .setBodyDelay(2, TimeUnit.SECONDS),
        )

        val result = createSource(listOf(mirrorUrl(server1)), readTimeoutMillis = 200).search("三体", 1, SearchFilters())

        assertTrue(result is AppResult.Failure)
        val error = (result as AppResult.Failure).error
        assertTrue(error is AppError.Network)
        assertEquals(NetworkKind.TIMEOUT, (error as AppError.Network).kind)
    }
}
