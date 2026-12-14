package io.github.minglaiyo.zlibx.core.network

import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InMemoryCookieJarTest {

    private val jar = InMemoryCookieJar(io.github.minglaiyo.zlibx.core.auth.SessionTestEnv.newManager())

    private fun cookie(
        name: String = "session",
        value: String = "abc",
        domain: String = "example.com",
        path: String = "/",
        secure: Boolean = false,
        expiresAt: Long? = null,
    ): Cookie {
        val builder = Cookie.Builder()
            .name(name)
            .value(value)
            .domain(domain)
            .path(path)
        if (secure) builder.secure()
        if (expiresAt != null) builder.expiresAt(expiresAt)
        return builder.build()
    }

    @Test
    fun `save then load returns the cookie for the same host`() {
        val url = "https://example.com/".toHttpUrl()
        jar.saveFromResponse(url, listOf(cookie(value = "abc")))

        val loaded = jar.loadForRequest(url)

        assertEquals(listOf("abc"), loaded.map { it.value })
    }

    @Test
    fun `cookies are isolated by host`() {
        jar.saveFromResponse(
            "https://example.com/".toHttpUrl(),
            listOf(cookie(value = "for-example")),
        )

        assertTrue(jar.loadForRequest("https://other.com/".toHttpUrl()).isEmpty())
        assertEquals(1, jar.loadForRequest("https://example.com/".toHttpUrl()).size)
    }

    @Test
    fun `a newer cookie with the same name domain and path replaces the old one`() {
        val url = "https://example.com/".toHttpUrl()
        jar.saveFromResponse(url, listOf(cookie(value = "old")))
        jar.saveFromResponse(url, listOf(cookie(value = "new")))

        assertEquals(listOf("new"), jar.loadForRequest(url).map { it.value })
    }

    @Test
    fun `expired persistent cookies are dropped`() {
        val url = "https://example.com/".toHttpUrl()
        jar.saveFromResponse(url, listOf(cookie(value = "stale", expiresAt = 1L)))

        assertTrue(jar.loadForRequest(url).isEmpty())
    }

    @Test
    fun `session cookies are kept within the process`() {
        val url = "https://example.com/".toHttpUrl()
        jar.saveFromResponse(url, listOf(cookie(value = "session-only")))

        assertEquals(listOf("session-only"), jar.loadForRequest(url).map { it.value })
    }

    @Test
    fun `path-scoped cookies only match under their path`() {
        jar.saveFromResponse(
            "https://example.com/".toHttpUrl(),
            listOf(cookie(name = "api-only", value = "v", path = "/api")),
        )

        assertEquals(1, jar.loadForRequest("https://example.com/api/books".toHttpUrl()).size)
        assertTrue(jar.loadForRequest("https://example.com/other".toHttpUrl()).isEmpty())
    }

    @Test
    fun `secure cookies are only sent over https`() {
        jar.saveFromResponse(
            "https://example.com/".toHttpUrl(),
            listOf(cookie(value = "s", secure = true)),
        )

        assertTrue(jar.loadForRequest("http://example.com/".toHttpUrl()).isEmpty())
        assertEquals(1, jar.loadForRequest("https://example.com/".toHttpUrl()).size)
    }

    @Test
    fun `clear removes everything`() {
        jar.saveFromResponse(
            "https://example.com/".toHttpUrl(),
            listOf(cookie(value = "abc")),
        )
        jar.clear()

        assertTrue(jar.loadForRequest("https://example.com/".toHttpUrl()).isEmpty())
    }

    @Test
    fun `session snapshot rides through even when jar holds foreign cookies`() {
        // 复刻设备故障现场：jar 只剩登录页/CDN 的外来 Cookie（进程重启后
        // remix 丢失），桥接层会拿这些覆盖应用拦截器的会话头。修复后 jar
        // 以会话快照为权威补发 remix_*。
        val env = io.github.minglaiyo.zlibx.core.auth.SessionTestEnv
        val base = "https://bookroom.lifestyle"
        val manager = env.newManager(base)
        val sessionJar = InMemoryCookieJar(manager)
        sessionJar.saveFromResponse(
            "$base/".toHttpUrl(),
            listOf(cookie(name = "cf_clearance", value = "wall", domain = "bookroom.lifestyle")),
        )
        kotlinx.coroutines.runBlocking {
            manager.update(io.github.minglaiyo.zlibx.core.auth.SessionSnapshot(userId = "42", userKey = "k9"))
        }

        val loaded = sessionJar.loadForRequest("$base/eapi/user/book/saved".toHttpUrl())

        assertEquals(
            listOf("42", "k9"),
            loaded.filter { it.name.startsWith("remix_") }.map { it.value },
        )
        assertEquals("wall", loaded.first { it.name == "cf_clearance" }.value)
    }

    @Test
    fun `stale remix cookies in jar are shadowed by snapshot`() {
        val env = io.github.minglaiyo.zlibx.core.auth.SessionTestEnv
        val base = "https://bookroom.lifestyle"
        val manager = env.newManager(base)
        val sessionJar = InMemoryCookieJar(manager)
        sessionJar.saveFromResponse(
            "$base/".toHttpUrl(),
            listOf(
                cookie(name = "remix_userid", value = "old"),
                cookie(name = "remix_userkey", value = "oldkey"),
            ),
        )
        kotlinx.coroutines.runBlocking {
            manager.update(io.github.minglaiyo.zlibx.core.auth.SessionSnapshot(userId = "42", userKey = "k9"))
        }

        val loaded = sessionJar.loadForRequest("$base/eapi/user/profile".toHttpUrl())

        assertEquals(
            listOf("42", "k9"),
            loaded.filter { it.name.startsWith("remix_") }.map { it.value },
        )
    }
}
