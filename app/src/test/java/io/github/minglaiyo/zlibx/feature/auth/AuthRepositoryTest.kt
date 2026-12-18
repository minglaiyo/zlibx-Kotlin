package io.github.minglaiyo.zlibx.feature.auth

import io.github.minglaiyo.zlibx.core.auth.SessionCookieInterceptor
import io.github.minglaiyo.zlibx.core.auth.SessionManager
import io.github.minglaiyo.zlibx.core.auth.SessionSnapshot
import io.github.minglaiyo.zlibx.core.auth.SessionStore
import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.core.network.BaseUrlRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 登录应答的会话提取（三来源优先级）、登录/兜底流程与会话 Cookie 注入。 */
class AuthRepositoryTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun base(): String = server.url("/").toString().removeSuffix("/")

    private class FakeSessionStore : SessionStore {
        val flow = MutableStateFlow<SessionSnapshot?>(null)
        val accountsFlow = MutableStateFlow<List<SessionSnapshot>>(emptyList())
        override val session = flow
        override val accounts = accountsFlow
        override suspend fun save(session: SessionSnapshot?) {
            flow.value = session
        }
        override suspend fun saveAccounts(accounts: List<SessionSnapshot>) {
            accountsFlow.value = accounts
        }
    }

    private class FakeBaseUrlRepository(private val base: String) : BaseUrlRepository {
        override val baseUrl = flowOf(base)
        override suspend fun setBaseUrl(url: String) {}
    }

    private fun build(): Triple<AuthRepository, FakeSessionStore, SessionManager> {
        val store = FakeSessionStore()
        val manager = SessionManager(store, FakeBaseUrlRepository(base()))
        return Triple(AuthRepository(OkHttpClient(), manager, FakeBaseUrlRepository(base())), store, manager)
    }

    // ---- SessionExtractor ----

    @Test
    fun `user object wins over set-cookie and root fields`() {
        val json = JSONObject(
            """{"remix_userid":"root","user":{"id":"obj","remixUserkey":"k-obj"}}""",
        )
        val learned = SessionExtractor.learn(json, listOf("remix_userkey=k-cookie; path=/"))
        assertEquals("obj", learned.userId)
        assertEquals("k-obj", learned.userKey)
    }

    @Test
    fun `set-cookie value splits on the first equals`() {
        val learned = SessionExtractor.learn(
            JSONObject(),
            listOf("remix_userkey=abc=def==; path=/; secure"),
        )
        assertEquals("abc=def==", learned.userKey)
    }

    @Test
    fun `empty cookie value is not a session`() {
        val learned = SessionExtractor.learn(
            JSONObject(),
            listOf("remix_userkey=; path=/"),
        )
        assertNull(learned.userKey)
    }

    @Test
    fun `snapshotFrom reads profile fields`() {
        val snapshot = SessionExtractor.snapshotFrom(
            JSONObject("""{"user":{"email":"a@b.c","name":"鲁迅迷","downloads_left":"9"}}"""),
            userId = "1",
            userKey = "k",
        )
        assertEquals("a@b.c", snapshot.email)
        assertEquals("鲁迅迷", snapshot.name)
        assertEquals(9, snapshot.downloadsLeft)
    }

    // ---- login flow ----

    @Test
    fun `eapi login with user object stores the session`() = runBlocking {
        val (repo, store, manager) = build()
        server.enqueue(
            MockResponse()
                .setHeader("Content-Type", "application/json")
                .setBody("""{"success":1,"user":{"id":"42","email":"a@b.c","name":"n"}}""")
                .addHeader("Set-Cookie", "remix_userkey=key42; path=/"),
        )
        val result = repo.login("a@b.c", "pw")
        val snapshot = (result as AppResult.Success).value
        assertEquals("42", snapshot.userId)
        assertEquals("key42", snapshot.userKey)
        assertEquals("a@b.c", snapshot.email)
        assertEquals("42", store.flow.value?.userId)
    }

    @Test
    fun `explicit business error is returned without rpc fallback`() = runBlocking {
        val (repo, _) = build()
        server.enqueue(
            MockResponse()
                .setHeader("Content-Type", "application/json")
                .setBody("""{"success":0,"error":"wrong email or password"}"""),
        )
        val result = repo.login("a@b.c", "bad")
        val error = (result as AppResult.Failure).error
        assertTrue(error is AppError.Auth)
        assertEquals("wrong email or password", (error as AppError.Auth).message)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `rpc fallback runs when eapi gives no usable error text`() = runBlocking {
        val (repo, _) = build()
        // eapi：无 JSON 正文（协议不匹配）→ 触发兜底。
        server.enqueue(MockResponse().setResponseCode(200).setBody("<html>wall</html>"))
        server.enqueue(
            MockResponse()
                .setHeader("Content-Type", "application/json")
                .setBody("""{"success":1,"user":{"id":"9"}}""")
                .addHeader("Set-Cookie", "remix_userkey=key9; path=/"),
        )
        val result = repo.login("a@b.c", "pw")
        val snapshot = (result as AppResult.Success).value
        assertEquals("9", snapshot.userId)
        assertEquals(2, server.requestCount)
        assertEquals("/eapi/user/login", server.takeRequest().path)
        assertEquals("/rpc.php", server.takeRequest().path)
    }

    @Test
    fun `login without user object fills profile`() = runBlocking {
        val (repo, store, manager) = build()
        server.enqueue(
            MockResponse()
                .setHeader("Content-Type", "application/json")
                .setBody("""{"success":1}""")
                .addHeader("Set-Cookie", "remix_userid=7; path=/")
                .addHeader("Set-Cookie", "remix_userkey=key7; path=/"),
        )
        server.enqueue(
            MockResponse()
                .setHeader("Content-Type", "application/json")
                .setBody("""{"success":1,"user":{"id":"7","email":"p@q.r","downloadsLeft":3}}"""),
        )
        val result = repo.login("p@q.r", "pw")
        val snapshot = (result as AppResult.Success).value
        assertEquals("7", snapshot.userId)
        assertEquals(3, snapshot.downloadsLeft)
        assertEquals("/eapi/user/login", server.takeRequest().path)
        val profilePath = server.takeRequest().path.orEmpty()
        assertTrue(profilePath.startsWith("/eapi/user/profile"))
        assertEquals("7", store.flow.value?.userId)
    }

    // ---- revalidate（会话复验） ----

    @Test
    fun `revalidate with no session is a no-op`() = runBlocking {
        val (repo, store, manager) = build()
        assertEquals(
            io.github.minglaiyo.zlibx.feature.auth.AuthRepository.Revalidation.NoSession,
            repo.revalidate(),
        )
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `revalidate refreshes quota when profile is ok`() = runBlocking {
        val (repo, store, manager) = build()
        manager.update(SessionSnapshot(userId = "5", userKey = "key5", downloadsLeft = null))
        server.enqueue(
            MockResponse()
                .setHeader("Content-Type", "application/json")
                .setBody("""{"success":1,"user":{"id":"5","email":"a@b.c","downloadsLeft":7}}"""),
        )
        val result = repo.revalidate()
        val refreshed = result
            as io.github.minglaiyo.zlibx.feature.auth.AuthRepository.Revalidation.Refreshed
        assertEquals(7, refreshed.snapshot.downloadsLeft)
        assertEquals(7, store.flow.value?.downloadsLeft)
        assertEquals("/eapi/user/profile", server.takeRequest().path)
    }

    @Test
    fun `revalidate clears session when server rejects`() = runBlocking {
        val (repo, store, manager) = build()
        manager.update(SessionSnapshot(userId = "5", userKey = "stale"))
        server.enqueue(MockResponse().setResponseCode(401).setBody("unauthorized"))
        val result = repo.revalidate()
        assertTrue(result is io.github.minglaiyo.zlibx.feature.auth.AuthRepository.Revalidation.Expired)
        assertNull(store.flow.value)
    }

    @Test
    fun `revalidate keeps session on transport failure`() = runBlocking {
        val (repo, store, manager) = build()
        manager.update(SessionSnapshot(userId = "5", userKey = "key5"))
        server.shutdown()
        val result = repo.revalidate()
        assertTrue(result is io.github.minglaiyo.zlibx.feature.auth.AuthRepository.Revalidation.Failed)
        assertEquals("5", store.flow.value?.userId)
    }

    @Test
    fun `importCookie without credentials fails and keeps session`() = runBlocking {
        val (repo, store, manager) = build()
        val result = repo.importCookie("nothing useful here")
        assertTrue(result is AppResult.Failure)
        assertNull(store.flow.value)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `importCookie parses the pair and completes via profile`() = runBlocking {
        val (repo, store, manager) = build()
        server.enqueue(
            MockResponse()
                .setHeader("Content-Type", "application/json")
                .setBody("""{"success":1,"user":{"id":"42","email":"c@d.e","downloadsLeft":9}}"""),
        )
        val result = repo.importCookie(
            "Other=1; remix_userid=42; remix_userkey=key42; theme=dark",
        )
        val snapshot = (result as AppResult.Success).value
        assertEquals("42", snapshot.userId)
        assertEquals("key42", snapshot.userKey)
        assertEquals("c@d.e", snapshot.email)
        assertEquals(9, snapshot.downloadsLeft)
        assertEquals("/eapi/user/profile", server.takeRequest().path)
    }

    @Test
    fun `importCookie with expired cookie clears the session`() = runBlocking {
        val (repo, store, manager) = build()
        server.enqueue(MockResponse().setResponseCode(401).setBody("unauthorized"))
        val result = repo.importCookie("remix_userid=5; remix_userkey=stale")
        assertTrue(result is AppResult.Failure)
        assertNull(store.flow.value)
    }

    // ---- SessionCookieInterceptor ----

    @Test
    fun `session cookie rides on same-host requests only`() = runBlocking {
        val store = FakeSessionStore()
        val manager = SessionManager(store, FakeBaseUrlRepository(base()))
        manager.update(SessionSnapshot(userId = "42", userKey = "key42"))
        val client = OkHttpClient.Builder()
            .addInterceptor(SessionCookieInterceptor(manager))
            .build()

        server.enqueue(MockResponse().setResponseCode(200))
        client.newCall(Request.Builder().url(base() + "/eapi/book/search").get().build())
            .execute().use { }
        assertEquals(
            "remix_userid=42; remix_userkey=key42",
            server.takeRequest().getHeader("Cookie"),
        )

        // 同域但显式带 Cookie 的请求：不覆盖调用方设置。
        server.enqueue(MockResponse().setResponseCode(200))
        client.newCall(
            Request.Builder().url(base() + "/eapi/user/profile")
                .header("Cookie", "other=1").get().build(),
        ).execute().use { }
        assertEquals("other=1", server.takeRequest().getHeader("Cookie"))
    }

    @Test
    fun `no-session marker skips cookie injection`() = runBlocking {
        val store = FakeSessionStore()
        val manager = SessionManager(store, FakeBaseUrlRepository(base()))
        manager.update(SessionSnapshot(userId = "42", userKey = "key42"))
        val client = OkHttpClient.Builder()
            .addInterceptor(SessionCookieInterceptor(manager))
            .build()

        server.enqueue(MockResponse().setResponseCode(200))
        client.newCall(
            Request.Builder().url(base() + "/eapi/info/languages")
                .header("X-Zlibx-No-Session", "1").get().build(),
        ).execute().use { }
        assertNull(server.takeRequest().getHeader("Cookie"))
    }
}
