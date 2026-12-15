package io.github.minglaiyo.zlibx.core.network

import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.core.common.NetworkKind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * getHtml 的浏览器验证墙契约：挑战页**可能带 503 也可能带 200**（实测
 * 503 更常见），必须按响应体判定并求解 PoW 后重放，而不是按状态码
 * 直接把 503 当服务器错误丢弃——这是 v0.14.1 实机"关联书单加载失败：
 * 线路服务端错误 · HTTP 503"的根因回归。
 */
class GetHtmlChallengeTest {

    private class FakeBaseUrlRepository(initial: String) : BaseUrlRepository {
        private val state = MutableStateFlow(initial)
        override val baseUrl: Flow<String> = state
        override suspend fun setBaseUrl(url: String) {
            state.value = url
        }
    }

    private lateinit var server: MockWebServer
    private lateinit var client: NetworkClient

    /** 内存 CookieJar：验证求解 cookie 真正进了 jar 并随重放发出。 */
    private val jar = object : CookieJar {
        private val map = mutableMapOf<String, MutableMap<String, String>>()
        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            val bucket = map.getOrPut(url.host) { mutableMapOf() }
            cookies.forEach { bucket[it.name] = it.value }
        }
        override fun loadForRequest(url: HttpUrl): List<Cookie> =
            map[url.host]?.map { (name, value) ->
                Cookie.Builder().name(name).value(value).hostOnlyDomain(url.host).path("/").build()
            }.orEmpty()
    }

    /** 与真实挑战页同构的最小样本：可解的 token + 目标 0xB0/0x0B。 */
    private fun challengeHtml(token: String): String = """
        <!DOCTYPE html><html><head><title>Checking your browser ...</title></head><body>
        <script>const a0_0x2a54=['$token','c_token=','array'];
        let c=a0_0x4457('0x2');let n1=parseInt('0x'+c[0x0]);
        if((s[n1]===0xb0)&&(s[n1+0x1]===0xb)){document['cookie']=a0_0x4457('0x0')+c+i;}
        </script></body></html>
    """.trimIndent()

    /** 首字符 hex = 3（n1=3）的 40 位 token；sha1(token+i) 必有解。 */
    private fun solvableToken(): String = "3AEE2E61757763F23B9A13DA3D72051B59DD3AFC"

    private fun solveCookie(token: String): String {
        val n1 = token[0].toString().toInt(16)
        var i = 0
        while (true) {
            val d = java.security.MessageDigest.getInstance("SHA-1")
                .digest((token + i).toByteArray(Charsets.UTF_8))
            if (d[n1].toInt() and 0xFF == 0xb0 && d[n1 + 1].toInt() and 0xFF == 0x0b) {
                return "c_token=${token}${i}"
            }
            i++
        }
    }

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        client = NetworkClient(
            okHttpClient = OkHttpClient.Builder().cookieJar(jar).build(),
            baseUrlRepository = FakeBaseUrlRepository(server.url("/").toString().trimEnd('/')),
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `503 challenge page is solved and replayed`() = runTest {
        val token = solvableToken()
        val expectedCookie = solveCookie(token)
        var requests = 0
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                requests_cookies += request.getHeader("Cookie")
                val n = requests++
                return if (n == 0) {
                    MockResponse().setResponseCode(503)
                        .setHeader("Set-Cookie", "bsrv=abc; path=/")
                        .setBody(challengeHtml(token))
                } else {
                    MockResponse().setResponseCode(200)
                        .setBody("<html><body><div class='bookDetailsBox'>real page</div></body></html>")
                }
            }
        }
        val result = client.getHtml("/book/xxx/a.html")
        assertTrue(result is AppResult.Success)
        assertEquals(
            "<html><body><div class='bookDetailsBox'>real page</div></body></html>",
            (result as AppResult.Success).value,
        )
        assertEquals(2, requests)
        // 重放请求必须带上求解出的 c_token（浏览器 reload 的等价行为；
        // jar 里可能还有首响 set-cookie 的 bsrv，只需包含 c_token）
        val replayCookie = requests_cookies.getOrNull(1).orEmpty()
        assertTrue("replay cookie header: $replayCookie", replayCookie.contains(expectedCookie))
    }

    /** dispatcher 捕获的每个请求的 Cookie 头。 */
    private val requests_cookies = mutableListOf<String?>()

    @Test
    fun `200 challenge page is also solved`() = runTest {
        val token = solvableToken()
        var requests = 0
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val n = requests++
                return if (n == 0) {
                    MockResponse().setResponseCode(200).setBody(challengeHtml(token))
                } else {
                    MockResponse().setResponseCode(200).setBody("<html>real</html>")
                }
            }
        }
        val result = client.getHtml("/book/xxx/a.html")
        assertTrue(result is AppResult.Success)
        assertEquals(2, requests)
    }

    @Test
    fun `plain 503 without challenge body surfaces server error`() = runTest {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                MockResponse().setResponseCode(503).setBody("boom")
        }
        val result = client.getHtml("/book/xxx/a.html")
        assertTrue(result is AppResult.Failure)
        val error = (result as AppResult.Failure).error
        assertTrue(error is AppError.Network)
        assertEquals(NetworkKind.SERVER, (error as AppError.Network).kind)
    }

    @Test
    fun `unsolvable challenge falls back to wall error`() = runTest {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                MockResponse().setResponseCode(503)
                    .setBody(challengeHtml("ZZZZZZZZZZZZZZZZZZZZZZZZZZZZZZZZZZZZZZZZ")) // 非 hex 首字符
        }
        val result = client.getHtml("/book/xxx/a.html")
        assertTrue(result is AppResult.Failure)
        val error = (result as AppResult.Failure).error
        assertTrue(error is AppError.Network)
        assertEquals(NetworkKind.CLIENT, (error as AppError.Network).kind)
        assertEquals("browser check page", (error as AppError.Network).message)
    }

    @Test
    fun `challenge persists after solve returns wall error`() = runTest {
        val token = solvableToken()
        var requests = 0
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                requests_cookies += request.getHeader("Cookie")
                val n = requests++
                return if (n == 0) {
                    MockResponse().setResponseCode(503).setBody(challengeHtml(token))
                } else {
                    // 求解后服务端仍发挑战页（模拟墙未放行）
                    MockResponse().setResponseCode(503).setBody(challengeHtml(token))
                }
            }
        }
        val result = client.getHtml("/book/xxx/a.html")
        assertTrue(result is AppResult.Failure)
        val error = (result as AppResult.Failure).error
        assertTrue(error is AppError.Network)
        assertEquals("browser check page", (error as AppError.Network).message)
    }
}
