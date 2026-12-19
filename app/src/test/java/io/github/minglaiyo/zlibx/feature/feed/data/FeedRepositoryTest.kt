package io.github.minglaiyo.zlibx.feature.feed.data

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
import java.net.URLDecoder

/**
 * 信息流数据层契约测试：热门快照→搜索回退、最新 date 搜索请求形态、
 * 分类页解析、两级抽样与页码窗口、随机批去重。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class FeedRepositoryTest {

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
    private lateinit var repo: FeedRepository
    private lateinit var randomRepo: RandomFeedRepository

    private fun booksJson(vararg ids: Long, totalPages: Int = 2) = """
        {"success":1,"books":[${ids.joinToString(",") { id ->
            """{"id":$id,"title":"Book $id","hash":"h$id","href":"/book/h$id/book-$id.html"}"""
        }}],"pagination":{"total_pages":$totalPages}}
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
        val baseUrlRepository = FakeBaseUrlRepository(server.url("/").toString())
        val networkClient = NetworkClient(okHttpClient, baseUrlRepository)
        repo = FeedRepository(networkClient)
        randomRepo = RandomFeedRepository(networkClient, FeedShownHistory())
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `popular initial prefers eapi snapshot when it has books`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(booksJson(1, 2, totalPages = 9)),
        )

        val result = repo.fetchPopularInitial()

        assertTrue(result is io.github.minglaiyo.zlibx.core.common.AppResult.Success)
        val page = (result as io.github.minglaiyo.zlibx.core.common.AppResult.Success).value
        assertEquals(listOf("1", "2"), page.books.map { it.id })
        assertEquals(9, page.totalPages)
        // 只打了一次请求：快照成功不回退搜索。
        assertEquals(1, server.requestCount)
        val path = server.takeRequest().path.orEmpty()
        assertTrue("snapshot path: $path", path.startsWith("/eapi/book/most-popular"))
    }

    @Test
    fun `popular initial falls back to popular-ordered search on success-0 snapshot`() = runTest {
        // 连字符拼法 success:0（社区镜像形态）→ 下划线拼法也 0 → 搜索回退。
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"success":0}"""))
        server.enqueue(MockResponse().setResponseCode(404).setBody("""{"success":0}"""))
        server.enqueue(MockResponse().setResponseCode(200).setBody(booksJson(7, totalPages = 4)))

        val result = repo.fetchPopularInitial()

        assertTrue(result is io.github.minglaiyo.zlibx.core.common.AppResult.Success)
        val page = (result as io.github.minglaiyo.zlibx.core.common.AppResult.Success).value
        assertEquals(listOf("7"), page.books.map { it.id })
        assertEquals(3, server.requestCount)
        // 先取掉两次快照探测，再验证搜索回退的请求体。
        server.takeRequest()
        server.takeRequest()
        val search = server.takeRequest()
        val body = search.body.readUtf8()
        assertTrue("order=popular in body: $body", body.contains("order=popular"))
    }

    @Test
    fun `recent page posts date-ordered search with page and limit`() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody(booksJson(3, totalPages = 7)))

        val result = repo.fetchRecentPage(2)

        assertTrue(result is io.github.minglaiyo.zlibx.core.common.AppResult.Success)
        val request = server.takeRequest()
        val body = request.body.readUtf8()
        assertTrue("path: ${request.path}", request.path.orEmpty().endsWith("/eapi/book/search"))
        assertTrue("date order: $body", body.contains("order=date"))
        assertTrue("page=2: $body", body.contains("page=2"))
        assertTrue("limit=50: $body", body.contains("limit=50"))
    }

    @Test
    fun `popular continuation page uses popular search`() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody(booksJson(5, totalPages = 6)))

        repo.fetchPopularPage(3)

        val body = server.takeRequest().body.readUtf8()
        assertTrue(body.contains("order=popular"))
        assertTrue(body.contains("page=3"))
    }

    @Test
    fun `recent cascade falls back to language-filtered date search and remembers it`() = runTest {
        // 候选 0（空词）与候选 1（应为 russian？不——按序是 chinese）都空，
        // 候选 2 也没有——注意候选序：空词 → chinese → russian → english。
        // 这里让空词失败、chinese 成功。
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"success":0,"error":"Search service temporary unavailable!"}"""))
        server.enqueue(MockResponse().setResponseCode(200).setBody(booksJson(9, totalPages = 10)))

        val result = repo.fetchRecentPage(1)
        assertTrue(result is io.github.minglaiyo.zlibx.core.common.AppResult.Success)
        assertEquals(2, server.requestCount)

        // 续页直接用记住的候选（chinese），不再重扫级联。
        server.takeRequest(); server.takeRequest() // 取掉第 1 页的两条
        server.enqueue(MockResponse().setResponseCode(200).setBody(booksJson(10, totalPages = 10)))
        repo.fetchRecentPage(2)
        assertEquals(3, server.requestCount)
        val body = server.takeRequest().body.readUtf8()
        assertTrue("chinese candidate on page 2: $body", body.contains("languages%5B%5D=chinese"))
        assertTrue(body.contains("page=2"))
    }

    @Test
    fun `random batch collapses same-book format twins before filling the batch`() = runTest {
        // 一页 50 条里 25 本书各有 epub/pdf 两条（实测形态）：去重在截取
        // 目标数之前做，一批是 25 本不同的书，而不是 50 条里一半重复。
        val cards = (1..25).joinToString("\n") { n ->
            val epubId = n * 2 - 1
            val pdfId = n * 2
            """<div class="book-item"><z-bookcard id="$epubId" href="/book/h$epubId/b.html" extension="epub">
                  <div slot="title">书 $n</div><div slot="author">作者 $n</div></z-bookcard></div>
                <div class="book-item"><z-bookcard id="$pdfId" href="/book/h$pdfId/b.html" extension="pdf">
                  <div slot="title">书 $n</div><div slot="author">作者 $n</div></z-bookcard></div>"""
        }
        server.enqueue(
            MockResponse().setResponseCode(200)
                .setBody("""<html><body><div id="searchResultBox">$cards</div></body></html>"""),
        )

        val result = randomRepo.fetchBatch(excludeIds = emptySet())

        assertTrue(result is AppResult.Success)
        val books = (result as AppResult.Success).value
        assertEquals((1..25).map { (it * 2 - 1).toString() }, books.map { it.id })
        // 页满 50 条就不再顺取下一页。
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `random batch falls back to one topic search page when category pages are empty`() = runTest {
        // 分类候选都回空页（线上验证墙/空壳形态）→ 搜索兜底出一页当一批书。
        repeat(RANDOM_FEED_MAX_CATEGORY_ATTEMPTS) {
            server.enqueue(
                MockResponse().setResponseCode(200)
                    .setBody("""<html><body><div id="searchResultBox"></div></body></html>"""),
            )
        }
        server.enqueue(
            MockResponse().setResponseCode(200)
                .setBody(booksJson(201, 202, 203, totalPages = 40)),
        )

        val result = randomRepo.fetchBatch(excludeIds = emptySet())

        assertTrue(result is AppResult.Success)
        val books = (result as AppResult.Success).value
        assertEquals(listOf("201", "202", "203"), books.map { it.id })
        assertEquals(RANDOM_FEED_MAX_CATEGORY_ATTEMPTS + 1, server.requestCount)

        repeat(RANDOM_FEED_MAX_CATEGORY_ATTEMPTS) {
            assertTrue(server.takeRequest().path!!.startsWith("/category/"))
        }
        val search = server.takeRequest()
        assertEquals("/eapi/book/search", search.path)
        assertEquals("android", search.getHeader("source"))
        val form = search.body.readUtf8().split('&').associate { pair ->
            URLDecoder.decode(pair.substringBefore('='), "UTF-8") to
                URLDecoder.decode(pair.substringAfter('=', ""), "UTF-8")
        }
        assertTrue("theme word from the pool: $form", form["message"] in RANDOM_TOPIC_WORDS)
        assertTrue(
            "page in the topic window: $form",
            (form["page"]?.toIntOrNull() ?: 0) in 1..RANDOM_TOPIC_PAGE_WINDOW,
        )
        // 一页 20 本（EapiSearchSource.PAGE_SIZE），实测约 2 秒出书。
        assertEquals("20", form["limit"])
    }

    @Test
    fun `random batch stays an empty success when categories and topic search are all empty`() = runTest {
        repeat(RANDOM_FEED_MAX_CATEGORY_ATTEMPTS) {
            server.enqueue(
                MockResponse().setResponseCode(200)
                    .setBody("""<html><body><div id="searchResultBox"></div></body></html>"""),
            )
        }
        repeat(RANDOM_FEED_TOPIC_ATTEMPTS) {
            server.enqueue(MockResponse().setResponseCode(200).setBody(booksJson(totalPages = 1)))
        }

        val result = randomRepo.fetchBatch(excludeIds = emptySet())

        assertTrue(result is AppResult.Success)
        assertTrue((result as AppResult.Success).value.isEmpty())
        assertEquals(
            RANDOM_FEED_MAX_CATEGORY_ATTEMPTS + RANDOM_FEED_TOPIC_ATTEMPTS,
            server.requestCount,
        )
    }

    @Test
    fun `random batch reports the category failure when the topic fallback fails too`() = runTest {
        // 分类请求直接失败（网络/500）→ 先试兜底；兜底也失败就上报原始
        // 失败，不把「站点坏了」静默成空流。
        server.enqueue(MockResponse().setResponseCode(500))
        repeat(RANDOM_FEED_TOPIC_ATTEMPTS) {
            server.enqueue(
                MockResponse().setResponseCode(200)
                    .setBody("""{"success":0,"error":"Search service temporary unavailable!"}"""),
            )
        }

        val result = randomRepo.fetchBatch(excludeIds = emptySet())

        assertTrue(result is AppResult.Failure)
        assertEquals(RANDOM_FEED_TOPIC_ATTEMPTS + 1, server.requestCount)
    }
}

/** 分类页解析与随机抽样（纯 JVM，无网络）。 */
@OptIn(ExperimentalCoroutinesApi::class)
class CategoryPageParsingTest {

    private val pageHtml = """
        <html><body>
        <div id="searchResultBox">
          <div class="book-item"><z-bookcard id="11" href="/book/h11/some-book.html" year="2020" extension="EPUB">
            <div slot="title">十一号书</div><div slot="author">作者甲</div>
            <img data-src="/i/11.jpg"></z-bookcard></div>
          <div class="book-item"><z-bookcard id="12" href="/book/h12/another.html">
            <div slot="title">十二号书</div><img src="/i/12.jpg"></z-bookcard></div>
          <div class="book-item" hidden><z-bookcard id="13" href="/book/h13/fit.html"><div slot="title">模板卡</div></z-bookcard></div>
          <div class="book-item"><div class="counter">0</div><z-bookcard id="14" href="/book/h14/x.html"><div slot="title">无计数</div></z-bookcard></div>
        </div>
        <script>pagerOptions = { pagesTotal: 42 };</script>
        </body></html>
    """.trimIndent()

    @Test
    fun `parses cards and inline total pages`() {
        val page = parseCategoryPage(pageHtml)
        assertEquals(2, page.books.size)
        assertEquals(42, page.totalPages)
        val first = page.books[0]
        assertEquals("11", first.id)
        assertEquals("十一号书", first.title)
        assertEquals("作者甲", first.author)
        assertEquals(2020, first.year)
        assertEquals("epub", first.format)
        assertEquals("h11", first.hash)
    }

    @Test
    fun `total pages null when no inline pager`() {
        val page = parseCategoryPage("""<html><body><z-bookcard id="1" href="/book/h1/t.html"><div slot="title">X</div></z-bookcard></body></html>""")
        assertEquals(1, page.books.size)
        assertEquals(null, page.totalPages)
    }

    @Test
    fun `two-level category sampling stays in the table`() {
        val random = kotlin.random.Random(7)
        repeat(500) {
            val id = pickRandomCategoryId(random)
            assertTrue("id $id in table", BOOK_CATEGORY_PARENTS.containsKey(id))
        }
    }

    @Test
    fun `two-level sampling hits every top-level category over time`() {
        val random = kotlin.random.Random(1)
        val hitTops = mutableSetOf<Int>()
        repeat(2_000) {
            val id = pickRandomCategoryId(random)
            BOOK_CATEGORY_PARENTS[id]?.let { hitTops.add(it) } ?: hitTops.add(id)
        }
        // 2000 次两级抽样应覆盖全部 39 个门类（每个门类等概率 ≈ 51 次）。
        assertEquals(39, hitTops.size)
    }

    @Test
    fun `random page stays within window`() {
        val random = kotlin.random.Random(3)
        repeat(300) {
            val page = pickRandomPage(random, 5_000)
            assertTrue("page $page in window", page in 1..RANDOM_FEED_PAGE_WINDOW)
        }
        // 小分类：窗口收敛到总页数。
        repeat(100) {
            assertTrue(pickRandomPage(random, 3) in 1..3)
        }
    }

    @Test
    fun `topic fallback draws words from the pool and pages from the window`() {
        val random = kotlin.random.Random(11)
        repeat(500) {
            assertTrue(pickRandomTopic(random) in RANDOM_TOPIC_WORDS)
            assertTrue(pickRandomTopicPage(random) in 1..RANDOM_TOPIC_PAGE_WINDOW)
        }
        repeat(200) { assertTrue(pickRandomTopicPage(random, 2) in 1..2) }
        assertEquals(
            "no duplicate theme words",
            RANDOM_TOPIC_WORDS.size,
            RANDOM_TOPIC_WORDS.toSet().size,
        )
    }

    @Test
    fun `shown history dedupes and rings out old entries`() {
        val history = FeedShownHistory()
        history.recordShown(listOf("a", "b"))
        history.recordShown(listOf("b", "c"))
        assertEquals(setOf("a", "b", "c"), history.readSnapshot())
        repeat(FeedShownHistory.MAX_ENTRIES) { history.recordShown(listOf("x$it")) }
        assertTrue("a evicted", "a" !in history.readSnapshot())
        assertTrue("size capped", history.readSnapshot().size <= FeedShownHistory.MAX_ENTRIES)
    }
}
