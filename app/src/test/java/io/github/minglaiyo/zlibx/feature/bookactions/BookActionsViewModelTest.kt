package io.github.minglaiyo.zlibx.feature.bookactions

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.viewModelScope
import io.github.minglaiyo.zlibx.R
import io.github.minglaiyo.zlibx.core.auth.SessionManager
import io.github.minglaiyo.zlibx.core.auth.SessionSnapshot
import io.github.minglaiyo.zlibx.core.auth.SessionTestEnv
import io.github.minglaiyo.zlibx.core.network.DiamWallInterceptor
import io.github.minglaiyo.zlibx.core.network.HeaderInterceptor
import io.github.minglaiyo.zlibx.core.network.LogSink
import io.github.minglaiyo.zlibx.core.network.LoggingInterceptor
import io.github.minglaiyo.zlibx.core.network.NetworkClient
import io.github.minglaiyo.zlibx.core.network.OkHttpClientFactory
import io.github.minglaiyo.zlibx.feature.favorites.data.FavoritesLocalStore
import io.github.minglaiyo.zlibx.feature.favorites.data.FavoritesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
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
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * 长按书籍「收藏」契约：未登录只提示不发请求；登录后乐观写本地镜像 +
 * 打 /save、/unsave；服务端失败回滚镜像并提示原因。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class BookActionsViewModelTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private object NoopSink : LogSink {
        override fun log(message: String) = Unit
    }

    private lateinit var server: MockWebServer
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var localStore: FavoritesLocalStore
    private lateinit var sessionStore: SessionTestEnv.MemSessionStore
    private lateinit var baseUrl: SessionTestEnv.MemBaseUrl
    private lateinit var networkClient: NetworkClient
    private lateinit var viewModel: BookActionsViewModel

    private val session = SessionSnapshot(userId = "u1", userKey = "k1")

    @Before
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        server = MockWebServer()
        server.start()
        val okHttpClient: OkHttpClient = OkHttpClientFactory.create(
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
        baseUrl = SessionTestEnv.MemBaseUrl(server.url("/").toString())
        networkClient = NetworkClient(okHttpClient, baseUrl)
        dataStore = PreferenceDataStoreFactory.create(
            scope = CoroutineScope(Dispatchers.IO + Job()),
            produceFile = { File(temporaryFolder.root, "favorites.preferences_pb") },
        )
        localStore = FavoritesLocalStore(dataStore)
        sessionStore = SessionTestEnv.MemSessionStore()
    }

    @After
    fun tearDown() {
        if (::viewModel.isInitialized) viewModel.viewModelScope.cancel()
        server.shutdown()
        Dispatchers.resetMain()
    }

    /** SessionManager 构造时只拍一次快照，登录态必须在建 VM 前写入。 */
    private fun createViewModel(loggedIn: Boolean = true): BookActionsViewModel {
        sessionStore.state.value = if (loggedIn) session else null
        return BookActionsViewModel(
            favoritesRepository = FavoritesRepository(networkClient),
            favoritesLocalStore = localStore,
            sessionManager = SessionManager(sessionStore, baseUrl),
        )
    }

    /** 收藏/取消走真 IO，等一条提示再断言，不依赖测试调度器的虚拟时间。 */
    private suspend fun awaitMessage(target: BookActionsViewModel): BookActionMessage =
        withTimeout(5_000) { target.message.filterNotNull().first() }

    @Test
    fun `favorite without login only reports the hint`() = runBlocking {
        viewModel = createViewModel(loggedIn = false)
        viewModel.toggleFavorite("42")

        assertEquals(R.string.detail_favorite_need_login, awaitMessage(viewModel).res)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `favorite saves locally and posts once`() = runBlocking {
        viewModel = createViewModel()
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"success":1}"""))

        viewModel.toggleFavorite("42")

        assertEquals(R.string.detail_favorite_added, awaitMessage(viewModel).res)
        assertEquals(1, server.requestCount)
        assertEquals("/eapi/user/book/42/save", server.takeRequest().path)
        assertTrue("42" in localStore.idsFor("u1").first())
    }

    @Test
    fun `unfavorite removes locally and posts unsave once`() = runBlocking {
        viewModel = createViewModel()
        localStore.add("u1", "42")
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"success":1}"""))

        viewModel.toggleFavorite("42")

        assertEquals(R.string.detail_favorite_removed, awaitMessage(viewModel).res)
        assertEquals(1, server.requestCount)
        assertEquals("/eapi/user/book/42/unsave", server.takeRequest().path)
        assertFalse("42" in localStore.idsFor("u1").first())
    }

    @Test
    fun `server failure rolls the local mirror back`() = runBlocking {
        viewModel = createViewModel()
        server.enqueue(
            MockResponse().setResponseCode(200).setBody("""{"success":0,"error":"nope"}"""),
        )

        viewModel.toggleFavorite("42")

        val message = awaitMessage(viewModel)
        assertEquals(R.string.detail_favorite_failed, message.res)
        assertEquals("nope", message.serverMessage)
        assertFalse("42" in localStore.idsFor("u1").first())
    }
}
