package io.github.minglaiyo.zlibx.core.network

import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InMemoryCookieJarTest {

    private val jar = InMemoryCookieJar()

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
}
