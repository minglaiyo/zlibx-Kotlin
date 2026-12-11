package io.github.minglaiyo.zlibx.core.network

import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.core.common.NetworkKind
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

/**
 * 域名故障转移契约：当前域名不可达时探测候选域名、切换并重放请求；
 * 4xx / 业务拒绝 / 关闭开关时不切换。对照 Flutter 版 domain_probe /
 * domain_provider。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DomainFailoverTest {

    private class FakeBaseUrlRepository(initial: String) : BaseUrlRepository {
        val state = MutableStateFlow(initial)
        override val baseUrl: Flow<String> = state
        override suspend fun setBaseUrl(url: String) {
            state.value = url
        }
    }

    private lateinit var primary: MockWebServer
    private lateinit var mirror: MockWebServer
    private lateinit var repo: FakeBaseUrlRepository
    private lateinit var failover: DomainFailover

    @Before
    fun setUp() {
        primary = MockWebServer().also { it.start() }
        mirror = MockWebServer().also { it.start() }
        repo = FakeBaseUrlRepository(primary.url("/").toString())
        val client = NetworkClient(
            okHttpClient = OkHttpClient.Builder()
                .connectTimeout(1, TimeUnit.SECONDS)
                .readTimeout(1, TimeUnit.SECONDS)
                .build(),
            baseUrlRepository = repo,
        )
        failover = DomainFailover(client, repo).also {
            it.mirrors = listOf(mirror.url("/").toString())
        }
    }

    @After
    fun tearDown() {
        primary.shutdown()
        mirror.shutdown()
    }

    @Test
    fun `primary success is returned without probing`() = runTest {
        var calls = 0
        val result = failover.run { AppResult.Success("ok").also { calls++ } }
        assertTrue(result is AppResult.Success)
        assertEquals(1, calls)
        assertEquals(primary.url("/").toString(), repo.state.value)
        assertEquals(0, mirror.requestCount)
    }

    @Test
    fun `transport failure probes candidates switches and replays`() = runTest {
        // 探测 GET /eapi/info/domains 打到可用镜像 → success:1 认定可达。
        mirror.enqueue(MockResponse().setBody("""{"success":1}"""))

        var attempt = 0
        val result = failover.run { baseUrl ->
            attempt++
            if (baseUrl == primary.url("/").toString() && attempt == 1) {
                AppResult.Failure<String>(
                    AppError.Network(NetworkKind.TIMEOUT, cause = SocketTimeoutException()),
                )
            } else {
                AppResult.Success("replayed@$baseUrl")
            }
        }

        assertTrue(result is AppResult.Success)
        assertEquals("replayed@${mirror.url("/").toString()}", (result as AppResult.Success).value)
        // 成功镜像被固化为当前域名。
        assertEquals(mirror.url("/").toString(), repo.state.value)
        assertEquals(1, mirror.requestCount)
    }

    @Test
    fun `all candidates unreachable returns primary failure`() = runTest {
        mirror.enqueue(MockResponse().setResponseCode(503))

        val result = failover.run { baseUrl ->
            if (baseUrl == primary.url("/").toString()) {
                AppResult.Failure<String>(AppError.Network(NetworkKind.NO_ROUTE))
            } else {
                AppResult.Success("should not happen")
            }
        }

        assertTrue(result is AppResult.Failure)
        assertEquals(NetworkKind.NO_ROUTE, ((result as AppResult.Failure).error as AppError.Network).kind)
    }

    @Test
    fun `client error is not switched`() = runTest {
        val failure = AppResult.Failure<String>(AppError.Network(NetworkKind.CLIENT, httpCode = 400))
        var calls = 0
        val result = failover.run { calls++; failure }
        assertTrue(result is AppResult.Failure)
        assertEquals(1, calls)
        assertEquals(0, mirror.requestCount)
    }

    @Test
    fun `enabled false disables failover`() = runTest {
        failover.enabled = false
        val failure = AppResult.Failure<String>(AppError.Network(NetworkKind.TIMEOUT))
        var calls = 0
        val result = failover.run { calls++; failure }
        assertTrue(result is AppResult.Failure)
        assertEquals(1, calls)
        assertEquals(0, mirror.requestCount)
    }
}
