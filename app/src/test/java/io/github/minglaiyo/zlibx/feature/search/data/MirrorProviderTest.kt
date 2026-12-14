package io.github.minglaiyo.zlibx.feature.search.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import io.github.minglaiyo.zlibx.core.network.BaseUrlRepository
import io.github.minglaiyo.zlibx.core.network.DiamWallInterceptor
import io.github.minglaiyo.zlibx.core.network.HeaderInterceptor
import io.github.minglaiyo.zlibx.core.network.LoggingInterceptor
import io.github.minglaiyo.zlibx.core.network.LogSink
import io.github.minglaiyo.zlibx.core.network.NetworkClient
import io.github.minglaiyo.zlibx.core.network.OkHttpClientFactory
import io.github.minglaiyo.zlibx.feature.search.domain.SearchSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import okhttp3.CookieJar
import okhttp3.Interceptor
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
import java.util.concurrent.TimeUnit

/**
 * 镜像提供方契约测试：SLUM 成功、持久化兜底、内置兜底、Anna 跳过规则。
 * 对照 Flutter 版 lib/services/slum_catalogue.dart。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MirrorProviderTest {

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

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private lateinit var server: MockWebServer

    private val annasHtml = """
        <div class="card" id="annas-archive.org">
        <a class="card-title" href="https://annas-archive.org">Anna's Archive</a>
        <span class="status-badge up">UP</span>
        <div>Status: 200</div><div>Latency: 120</div>
        </div>
        <div class="card" id="annas-archive.gl">
        <a class="card-title" href="http://annas-archive.gl">Anna's Archive GL</a>
        <span class="status-badge protected">Protected</span>
        <strong>Protected Site</strong><span>DiamWall</span>
        <div>Status: 200</div><div>Latency: 300</div>
        </div>
        <div class="card" id="annas-archive.pk">
        <a class="card-title" href="https://annas-archive.pk">Anna's Archive PK</a>
        <span class="status-badge down">Down</span>
        <div>Status: 500</div><div>Latency: 0</div>
        </div>
    """.trimIndent()

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun TestScope.createDataStore(): DataStore<Preferences> {
        val file = File(temporaryFolder.root, "settings-${System.nanoTime()}.preferences_pb")
        return PreferenceDataStoreFactory.create(
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler) + Job()),
            produceFile = { file },
        )
    }

    private fun createProvider(dataStore: DataStore<Preferences>): SlumMirrorProvider {
        val okHttpClient = OkHttpClientFactory.create(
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
        val networkClient = NetworkClient(
            okHttpClient,
            FakeBaseUrlRepository(server.url("/").toString()),
        )
        return SlumMirrorProvider(
            networkClient = networkClient,
            dataStore = dataStore,
            slumBaseUrl = server.url("/").toString().trimEnd('/'),
            cacheTtlMillis = 0L,
        )
    }

    @Test
    fun `SLUM success returns sorted reachable mirrors`() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody(annasHtml))
        val provider = createProvider(createDataStore())

        val mirrors = provider.mirrors(SearchSource.ANNA)

        assertEquals(
            listOf("https://annas-archive.org", "https://annas-archive.gl"),
            mirrors,
        )
        assertEquals("/annas.html", server.takeRequest(5, TimeUnit.SECONDS)?.path)
    }

    @Test
    fun `SLUM failure falls back to persisted mirrors`() = runTest {
        val dataStore = createDataStore()
        val provider = createProvider(dataStore)
        server.enqueue(MockResponse().setResponseCode(200).setBody(annasHtml))
        val first = provider.mirrors(SearchSource.ANNA)
        assertEquals(2, first.size)

        server.enqueue(MockResponse().setResponseCode(500))
        val second = provider.mirrors(SearchSource.ANNA)

        assertEquals(first, second)
    }

    @Test
    fun `SLUM failure without cache falls back to built-ins`() = runTest {
        server.enqueue(MockResponse().setResponseCode(500))
        val provider = createProvider(createDataStore())

        val mirrors = provider.mirrors(SearchSource.ANNA)

        assertEquals(BuiltInMirrors.ANNA, mirrors)
    }

    @Test
    fun `Anna skips annas dl and software hosts`() = runTest {
        val htmlWithSkipped = annasHtml + """
            <div class="card" id="annas.dl1">
            <a class="card-title" href="https://annas.dl1">Anna DL1</a>
            <span class="status-badge up">UP</span>
            <div>Status: 200</div><div>Latency: 10</div>
            </div>
            <div class="card" id="software.annas-archive.gl">
            <a class="card-title" href="https://software.annas-archive.gl">Software</a>
            <span class="status-badge up">UP</span>
            <div>Status: 200</div><div>Latency: 10</div>
            </div>
        """.trimIndent()
        server.enqueue(MockResponse().setResponseCode(200).setBody(htmlWithSkipped))
        val provider = createProvider(createDataStore())

        val mirrors = provider.mirrors(SearchSource.ANNA)

        assertFalse(mirrors.any { it.contains("annas.dl") })
        assertFalse(mirrors.any { it.contains("software") })
        assertEquals(
            listOf("https://annas-archive.org", "https://annas-archive.gl"),
            mirrors,
        )
    }

    @Test
    fun `isSkippedAnnaHost matches dl prefix and software hosts`() {
        assertTrue(SlumMirrorProvider.isSkippedAnnaHost("annas.dl1"))
        assertTrue(SlumMirrorProvider.isSkippedAnnaHost("annas.dl99"))
        assertTrue(SlumMirrorProvider.isSkippedAnnaHost("software.annas-archive.gl"))
        assertFalse(SlumMirrorProvider.isSkippedAnnaHost("annas-archive.org"))
        assertFalse(SlumMirrorProvider.isSkippedAnnaHost("annas-archive.gl"))
    }

    @Test
    fun `LibGen page is fetched from libgen html`() = runTest {
        val libgenHtml = """
            <div class="card" id="libgen.is">
            <a class="card-title" href="https://libgen.is">LibGen</a>
            <span class="status-badge up">UP</span>
            <div>Status: 200</div><div>Latency: 80</div>
            </div>
        """.trimIndent()
        server.enqueue(MockResponse().setResponseCode(200).setBody(libgenHtml))
        val provider = createProvider(createDataStore())

        val mirrors = provider.mirrors(SearchSource.LIBGEN)

        assertEquals(listOf("https://libgen.is"), mirrors)
        assertEquals("/libgen.html", server.takeRequest(5, TimeUnit.SECONDS)?.path)
    }
}
