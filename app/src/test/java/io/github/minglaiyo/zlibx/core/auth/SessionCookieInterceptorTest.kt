package io.github.minglaiyo.zlibx.core.auth

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

/**
 * 会话 Cookie 拦截器的注入与探针行为：
 * - 有效会话 + 同域 → 注入 remix Cookie；
 * - 无会话/异域 → 不注入，但 /eapi/ 请求附探针头（判定现场）；
 * - 非 eapi 路径不附探针头（CDN 等匿名请求是常态）。
 */
class SessionCookieInterceptorTest {

    private lateinit var server: MockWebServer

    private class FakeSessionStore : SessionStore {
        val state = MutableStateFlow<SessionSnapshot?>(null)
        val accountsState = MutableStateFlow<List<SessionSnapshot>>(emptyList())
        override val session: Flow<SessionSnapshot?> = state
        override val accounts: Flow<List<SessionSnapshot>> = accountsState
        override suspend fun save(session: SessionSnapshot?) {
            state.value = session
        }
        override suspend fun saveAccounts(accounts: List<SessionSnapshot>) {
            accountsState.value = accounts
        }
    }

    private class FakeBaseUrlRepository : io.github.minglaiyo.zlibx.core.network.BaseUrlRepository {
        val state = MutableStateFlow("https://z-library.sk")
        override val baseUrl: Flow<String> = state
        override val pinned: Flow<Boolean> = MutableStateFlow(false)
        override suspend fun setBaseUrl(url: String) {
            state.value = url
        }
    }

    private lateinit var sessionManager: SessionManager
    private lateinit var fakeBase: FakeBaseUrlRepository

    private val client get() = OkHttpClient.Builder()
        .addInterceptor(SessionCookieInterceptor(sessionManager))
        .build()

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        fakeBase = FakeBaseUrlRepository()
        fakeBase.state.value = server.url("/").toString().trimEnd('/')
        sessionManager = SessionManager(FakeSessionStore(), fakeBase)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `valid session is injected for same-host request`() {
        kotlinx.coroutines.runBlocking { sessionManager.update(SessionSnapshot(userId = "12345", userKey = "abc")) }
        server.enqueue(MockResponse().setResponseCode(200))

        client.newCall(Request.Builder().url(server.url("/eapi/user/profile")).build())
            .execute().close()

        val recorded = server.takeRequest(5, TimeUnit.SECONDS)
        assertEquals("remix_userid=12345; remix_userkey=abc", recorded?.getHeader("Cookie"))
        assertTrue(
            recorded?.getHeader(SessionCookieInterceptor.HEADER_PROBE).orEmpty()
                .endsWith(";inject=1"),
        )
    }

    @Test
    fun `missing session adds probe header on eapi path`() {
        server.enqueue(MockResponse().setResponseCode(403))

        client.newCall(Request.Builder().url(server.url("/eapi/user/book/saved?page=1&limit=100")).build())
            .execute().close()

        val recorded = server.takeRequest(5, TimeUnit.SECONDS)
        assertNull(recorded?.getHeader("Cookie"))
        val probe = recorded?.getHeader(SessionCookieInterceptor.HEADER_PROBE)
        assertTrue(probe.orEmpty().startsWith("sess=none"))
        assertTrue(probe.orEmpty().contains("req="))
    }

    @Test
    fun `cross-host request gets no cookie but eapi still probed`() {
        // 独立构造「线路域 ≠ 请求域」的现场：baseUrl 指向别的镜像。
        val otherBase = FakeBaseUrlRepository()
        otherBase.state.value = "https://z-library.sk"
        val manager = SessionManager(FakeSessionStore(), otherBase)
        kotlinx.coroutines.runBlocking {
            manager.update(SessionSnapshot(userId = "99", userKey = "k"))
        }
        server.enqueue(MockResponse().setResponseCode(403))

        OkHttpClient.Builder().addInterceptor(SessionCookieInterceptor(manager)).build()
            .newCall(Request.Builder().url(server.url("/eapi/user/book/1/save")).build())
            .execute().close()

        val recorded = server.takeRequest(5, TimeUnit.SECONDS)
        assertNull(recorded?.getHeader("Cookie"))
        assertTrue(
            recorded?.getHeader(SessionCookieInterceptor.HEADER_PROBE).orEmpty()
                .contains("base=z-library.sk"),
        )
    }

    @Test
    fun `anonymous non-eapi path carries no probe header`() {
        server.enqueue(MockResponse().setResponseCode(200))

        client.newCall(Request.Builder().url(server.url("/covers/some.jpg")).build())
            .execute().close()

        val recorded = server.takeRequest(5, TimeUnit.SECONDS)
        assertNull(recorded?.getHeader("Cookie"))
        assertNull(recorded?.getHeader(SessionCookieInterceptor.HEADER_PROBE))
    }
}
