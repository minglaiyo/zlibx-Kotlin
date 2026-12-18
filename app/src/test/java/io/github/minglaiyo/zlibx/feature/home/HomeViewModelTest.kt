package io.github.minglaiyo.zlibx.feature.home

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.viewModelScope
import io.github.minglaiyo.zlibx.core.auth.SessionManager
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
import io.github.minglaiyo.zlibx.feature.feed.data.FeedShownHistory
import io.github.minglaiyo.zlibx.feature.feed.data.RandomFeedRepository
import io.github.minglaiyo.zlibx.feature.update.UpdateChecker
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
 * 首页推荐流去重的接线：每批只留每本书一条，上滑只追加没展示过的书
 * （同一本书的另一个格式/版本条目算展示过），整批都展示过就重抽。
 * MockWebServer + 真仓库，不依赖真网络。
 *
 * 用 runBlocking 而不是 runTest：请求是 MockWebServer 上的真 IO，虚拟
 * 时间驱动不了。Main 设成 Unconfined，ViewModel 的协程在网络返回后原地
 * 续跑，测试线程只用 `first { 条件 }` 等状态。构造时的自动更新检查
 * 关掉（[UpdateChecker.enabled]）：真请求晚于测试返回会抛未捕获异常。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {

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
    private val created = mutableListOf<HomeViewModel>()

    @Before
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        UpdateChecker.enabled = false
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
        UpdateChecker.enabled = true
        Dispatchers.resetMain()
    }

    @Test
    fun `first batch keeps one entry per book`() = runBlocking {
        serveCategoryBatches(listOf(firstBatch()))
        val viewModel = createViewModel()

        val state = withTimeout(TIMEOUT_MILLIS) { viewModel.uiState.first { !it.loading } }

        assertEquals(FIRST_BATCH_IDS, state.books.map { it.id })
        assertTrue(state.hasMore)
    }

    @Test
    fun `load more skips books already shown even under another id`() = runBlocking {
        // 第 2 批：41 是首批「书甲」的第三个格式（id 不同），只有 42 是新书。
        serveCategoryBatches(
            listOf(
                firstBatch(),
                listOf(Row(41, "书甲", "作者甲", "mobi"), Row(42, "新书一", "作者")),
            ),
        )
        val viewModel = createViewModel()
        withTimeout(TIMEOUT_MILLIS) { viewModel.uiState.first { !it.loading } }

        viewModel.loadMore()

        val state = withTimeout(TIMEOUT_MILLIS) { viewModel.uiState.first { !it.loadingMore } }
        assertEquals(FIRST_BATCH_IDS + listOf("42"), state.books.map { it.id })
        assertTrue(state.hasMore)
    }

    @Test
    fun `a batch made only of already shown books is resampled`() = runBlocking {
        // 第 2 批全是已展示的书换个格式、换个 id（41 对应 21，42 对应 23；
        // id 级去重会放行）；第 3 批才有新书。
        serveCategoryBatches(
            listOf(
                firstBatch(),
                listOf(Row(41, "书甲", "作者甲", "mobi"), Row(42, "书23", "作者23", "pdf")),
                listOf(Row(61, "新书二", "作者")),
            ),
        )
        val viewModel = createViewModel()
        withTimeout(TIMEOUT_MILLIS) { viewModel.uiState.first { !it.loading } }

        viewModel.loadMore()

        val state = withTimeout(TIMEOUT_MILLIS) { viewModel.uiState.first { !it.loadingMore } }
        assertEquals(FIRST_BATCH_IDS + listOf("61"), state.books.map { it.id })
        assertTrue(state.hasMore)
    }

    private fun createViewModel(): HomeViewModel {
        val baseUrlRepository = FakeBaseUrlRepository(server.url("/").toString())
        val networkClient = NetworkClient(okHttpClient, baseUrlRepository)
        val viewModel = HomeViewModel(
            randomFeedRepository = RandomFeedRepository(networkClient, FeedShownHistory()),
            shownHistory = FeedShownHistory(),
            favoritesLocalStore = FavoritesLocalStore(createDataStore()),
            sessionManager = SessionManager(FakeSessionStore(), baseUrlRepository),
        )
        created += viewModel
        return viewModel
    }

    private fun createDataStore(): DataStore<Preferences> = PreferenceDataStoreFactory.create(
        scope = CoroutineScope(Dispatchers.IO + Job()),
        produceFile = { File(temporaryFolder.root, "favorites-${System.nanoTime()}.preferences_pb") },
    )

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

        /** 21 与 22 是同一本书的 epub/pdf；去重后 10 本。 */
        fun firstBatch(): List<Row> =
            listOf(Row(21, "书甲", "作者甲"), Row(22, "书甲", "作者甲", "pdf")) +
                (23..31).map { Row(it, "书$it", "作者$it") }

        val FIRST_BATCH_IDS: List<String> = listOf("21") + (23..31).map(Int::toString)
    }
}
