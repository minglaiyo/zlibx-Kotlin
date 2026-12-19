package io.github.minglaiyo.zlibx.feature.feed.ui

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import io.github.minglaiyo.zlibx.core.auth.SessionManager
import io.github.minglaiyo.zlibx.core.cache.ContentCache
import io.github.minglaiyo.zlibx.core.cache.JsonDiskCache
import io.github.minglaiyo.zlibx.core.auth.SessionSnapshot
import io.github.minglaiyo.zlibx.core.auth.SessionStore
import io.github.minglaiyo.zlibx.core.network.BaseUrlRepository
import io.github.minglaiyo.zlibx.core.network.DiamWallInterceptor
import io.github.minglaiyo.zlibx.core.network.HeaderInterceptor
import io.github.minglaiyo.zlibx.core.network.LoggingInterceptor
import io.github.minglaiyo.zlibx.core.network.LogSink
import io.github.minglaiyo.zlibx.core.network.NetworkClient
import io.github.minglaiyo.zlibx.core.network.OkHttpClientFactory
import io.github.minglaiyo.zlibx.feature.favorites.data.FavoritesLocalStore
import io.github.minglaiyo.zlibx.feature.feed.data.FeedRepository
import io.github.minglaiyo.zlibx.feature.feed.data.FeedShownHistory
import io.github.minglaiyo.zlibx.feature.feed.data.RandomFeedRepository
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import okhttp3.CookieJar
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * 信息流页去重的接线：首屏只留每本书一条，续页/续批只追加没展示过的
 * 书（同一本书的另一个格式/版本条目算展示过）。MockWebServer + 真仓库，
 * 不依赖真网络。
 *
 * 用 runBlocking 而不是 runTest：请求是 MockWebServer 上的真 IO，虚拟
 * 时间驱动不了。Main 设成 Unconfined，ViewModel 的协程在网络返回后原地
 * 续跑，测试线程只用 `first { 条件 }` 等状态。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class FeedViewModelTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private class FakeBaseUrlRepository(initial: String) : BaseUrlRepository {
        private val state = MutableStateFlow(initial)
        override val baseUrl: Flow<String> = state
        override suspend fun setBaseUrl(url: String) {
            state.value = url
        }
    }

    /** 未登录的会话存储：SessionManager 构造时要同步读一次，给空会话即可。 */
    private class FakeSessionStore : SessionStore {
        private val sessionState = MutableStateFlow<SessionSnapshot?>(null)
        private val accountsState = MutableStateFlow<List<SessionSnapshot>>(emptyList())
        override val session: Flow<SessionSnapshot?> = sessionState
        override val accounts: Flow<List<SessionSnapshot>> = accountsState
        override suspend fun save(session: SessionSnapshot?) {
            sessionState.value = session
        }

        override suspend fun saveAccounts(accounts: List<SessionSnapshot>) {
            accountsState.value = accounts
        }
    }

    private object NoopSink : LogSink {
        override fun log(message: String) = Unit
    }

    private data class Row(val id: Int, val title: String, val author: String, val format: String = "epub")

    private lateinit var server: MockWebServer
    private lateinit var okHttpClient: OkHttpClient
    private val created = mutableListOf<FeedViewModel>()

    @Before
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        server = MockWebServer()
        server.start()
        okHttpClient = OkHttpClientFactory.create(
            cookieJar = CookieJar.NO_COOKIES,
            headerInterceptor = HeaderInterceptor(),
            sessionCookieInterceptor = Interceptor { chain -> chain.proceed(chain.request()) },
            retryInterceptor = Interceptor { chain -> chain.proceed(chain.request()) },
            loggingInterceptor = LoggingInterceptor(NoopSink),
            diamWallInterceptor = DiamWallInterceptor(),
            connectTimeoutMillis = 2_000,
            readTimeoutMillis = 2_000,
            writeTimeoutMillis = 2_000,
        )
    }

    @After
    fun tearDown() {
        created.forEach { it.viewModelScope.cancel() }
        server.shutdown()
        Dispatchers.resetMain()
    }

    @Test
    fun `popular first page keeps one entry per book`() = runBlocking {
        // 热门快照第 1 页：1 与 2 是同一本书的两个条目（实测形态）。
        enqueueSearch(jsonPage(Row(1, "Thinking, Fast and Slow", "Daniel Kahneman"), Row(2, "Thinking, Fast and Slow", "Daniel Kahneman", "pdf"), Row(3, "别的书", "某人")))
        val viewModel = createViewModel(FeedType.POPULAR)

        val state = withTimeout(TIMEOUT_MILLIS) { viewModel.uiState.first { !it.loading } }

        assertEquals(listOf("1", "3"), state.books.map { it.id })
        assertTrue(state.hasMore)
    }

    @Test
    fun `popular load more skips books already shown even under another id`() = runBlocking {
        enqueueSearch(jsonPage(Row(1, "Thinking, Fast and Slow", "Daniel Kahneman"), Row(3, "别的书", "某人")))
        val viewModel = createViewModel(FeedType.POPULAR)
        withTimeout(TIMEOUT_MILLIS) { viewModel.uiState.first { !it.loading } }

        // 热门续页从搜索第 1 页起：4 是首屏那本书的另一个格式，1 是同 id，只有 5 是新书。
        enqueueSearch(jsonPage(Row(4, "Thinking, fast and slow", "Daniel Kahneman", "pdf"), Row(1, "Thinking, Fast and Slow", "Daniel Kahneman"), Row(5, "新书", "作者")))
        viewModel.loadMore()

        val state = withTimeout(TIMEOUT_MILLIS) { viewModel.uiState.first { !it.loadingMore } }
        assertEquals(listOf("1", "3", "5"), state.books.map { it.id })
        assertTrue(state.hasMore)
    }

    @Test
    fun `recent pages collapse same-book format twins on first page and load more`() = runBlocking {
        enqueueSearch(jsonPage(Row(11, "当代英雄-莱蒙托夫", "【俄罗斯】莱蒙托夫", "mobi"), Row(12, "当代英雄-莱蒙托夫", "【俄罗斯】莱蒙托夫", "pdf"), Row(13, "竹内好的悖论", "孙歌")))
        val viewModel = createViewModel(FeedType.RECENT)
        val first = withTimeout(TIMEOUT_MILLIS) { viewModel.uiState.first { !it.loading } }
        assertEquals(listOf("11", "13"), first.books.map { it.id })

        // 第 2 页：14 是 13 的另一个格式，15 是新书。
        enqueueSearch(jsonPage(Row(14, "竹内好的悖论", "孙歌", "mobi"), Row(15, "新书", "作者")))
        viewModel.loadMore()

        val more = withTimeout(TIMEOUT_MILLIS) { viewModel.uiState.first { !it.loadingMore } }
        assertEquals(listOf("11", "13", "15"), more.books.map { it.id })
    }

    @Test
    fun `refresh replaces the list with the deduped new batch`() = runBlocking {
        enqueueSearch(jsonPage(Row(1, "旧书", "作者"), Row(2, "旧书", "作者", "pdf")))
        val viewModel = createViewModel(FeedType.POPULAR)
        withTimeout(TIMEOUT_MILLIS) { viewModel.uiState.first { !it.loading } }

        enqueueSearch(jsonPage(Row(3, "新书", "作者"), Row(4, "新书", "作者", "pdf")))
        viewModel.refresh()

        val state = withTimeout(TIMEOUT_MILLIS) { viewModel.uiState.first { !it.refreshing && it.books.any { b -> b.id == "3" } } }
        assertEquals(listOf("3"), state.books.map { it.id })
    }

    @Test
    fun `repeated id on the first page is collapsed`() = runBlocking {
        // 同 id 两条都进列表会是 Lazy 网格的重复 key（崩溃）。
        enqueueSearch(jsonPage(Row(1, "甲", "作者"), Row(1, "甲", "作者"), Row(2, "乙", "作者")))
        val viewModel = createViewModel(FeedType.POPULAR)

        val state = withTimeout(TIMEOUT_MILLIS) { viewModel.uiState.first { !it.loading } }

        assertEquals(listOf("1", "2"), state.books.map { it.id })
    }

    @Test
    fun `random feed keeps one entry per book within a batch and across batches`() = runBlocking {
        // 首批：21 与 22 是同一本书的 epub/pdf；去重后 10 本，够「还有下一批」的阈值。
        val firstBatch = listOf(Row(21, "书甲", "作者甲"), Row(22, "书甲", "作者甲", "pdf")) +
            (23..31).map { Row(it, "书$it", "作者$it") }
        val secondBatch = listOf(Row(41, "书甲", "作者甲", "mobi"), Row(42, "新书一", "作者"), Row(43, "新书二", "作者"))
        serveCategoryBatches(listOf(firstBatch, secondBatch))
        val viewModel = createViewModel(FeedType.RANDOM)
        val first = withTimeout(TIMEOUT_MILLIS) { viewModel.uiState.first { !it.loading } }
        assertEquals(listOf("21") + (23..31).map(Int::toString), first.books.map { it.id })
        assertTrue(first.hasMore)

        viewModel.loadMore()

        val more = withTimeout(TIMEOUT_MILLIS) { viewModel.uiState.first { !it.loadingMore } }
        // 41 是已展示的「书甲」的第三个格式：不追加。
        assertEquals(first.books.map { it.id } + listOf("42", "43"), more.books.map { it.id })
        assertTrue(more.hasMore)
    }

    private fun createViewModel(type: FeedType): FeedViewModel {
        val baseUrlRepository = FakeBaseUrlRepository(server.url("/").toString())
        val networkClient = NetworkClient(okHttpClient, baseUrlRepository)
        val viewModel = FeedViewModel(
            savedStateHandle = SavedStateHandle(mapOf(FeedViewModel.ARG_TYPE to type.routeKey)),
            feedRepository = FeedRepository(networkClient),
            randomFeedRepository = RandomFeedRepository(networkClient, FeedShownHistory()),
            shownHistory = FeedShownHistory(),
            favoritesLocalStore = FavoritesLocalStore(createDataStore()),
            sessionManager = SessionManager(FakeSessionStore(), baseUrlRepository),
            // 每例独立缓存目录：第一页缓存不能跨用例串话（会少打请求）。
            contentCache = ContentCache(
                JsonDiskCache(File(temporaryFolder.root, "cache-${System.nanoTime()}")),
            ),
        )
        created += viewModel
        return viewModel
    }

    private fun createDataStore(): DataStore<Preferences> = PreferenceDataStoreFactory.create(
        scope = CoroutineScope(Dispatchers.IO + Job()),
        produceFile = { File(temporaryFolder.root, "favorites-${System.nanoTime()}.preferences_pb") },
    )

    private fun enqueueSearch(body: String) {
        server.enqueue(MockResponse().setResponseCode(200).setBody(body))
    }

    private fun jsonPage(vararg rows: Row): String {
        val books = rows.joinToString(",") { row ->
            """{"id":${row.id},"title":"${row.title}","author":"${row.author}",""" +
                """"extension":"${row.format}","hash":"h${row.id}","href":"/book/h${row.id}/b.html"}"""
        }
        return """{"success":1,"books":[$books],"pagination":{"total_pages":9}}"""
    }

    /**
     * 随机流按批出分类页：每个分类的探针页（page=1）取下一批的书，补页
     * 一律给空页（不足 50 本时仓库会顺取下一页）。页里写 pagesTotal=1，
     * 同分类再抽中也只会要 page=1。
     */
    private fun serveCategoryBatches(batches: List<List<Row>>) {
        val pending = ArrayDeque(batches.map { rows -> categoryHtml(*rows.toTypedArray()) })
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val page = request.path.orEmpty().substringAfter("page=").toIntOrNull()
                val body = if (page == 1 && pending.isNotEmpty()) pending.removeFirst() else categoryHtml()
                return MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "text/html; charset=utf-8")
                    .setBody(body)
            }
        }
    }

    private fun categoryHtml(vararg rows: Row): String = """
        <html><body><div id="searchResultBox">
        ${rows.joinToString("\n") { row ->
            """<div class="book-item"><z-bookcard id="${row.id}" href="/book/h${row.id}/b.html" extension="${row.format}">
              <div slot="title">${row.title}</div><div slot="author">${row.author}</div></z-bookcard></div>"""
        }}
        </div><script>pagerOptions = { pagesTotal: 1 };</script></body></html>
    """.trimIndent()

    private companion object {
        const val TIMEOUT_MILLIS: Long = 10_000
    }
}
