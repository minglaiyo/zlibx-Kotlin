package io.github.minglaiyo.zlibx.core.network

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

class HeaderInterceptorTest {

    private lateinit var server: MockWebServer

    private val client = OkHttpClient.Builder()
        .addInterceptor(HeaderInterceptor())
        .build()

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `desktop Chrome UA is added`() {
        server.enqueue(MockResponse().setResponseCode(200))

        client.newCall(Request.Builder().url(server.url("/")).build()).execute().close()

        val recorded = server.takeRequest(5, TimeUnit.SECONDS)
        assertEquals(NetworkConstants.DEFAULT_USER_AGENT, recorded?.getHeader("User-Agent"))
    }

    @Test
    fun `default Accept header is added`() {
        server.enqueue(MockResponse().setResponseCode(200))

        client.newCall(Request.Builder().url(server.url("/")).build()).execute().close()

        val recorded = server.takeRequest(5, TimeUnit.SECONDS)
        assertEquals("application/json, text/html, */*;q=0.8", recorded?.getHeader("Accept"))
    }

    @Test
    fun `a caller-provided User-Agent is not overridden`() {
        server.enqueue(MockResponse().setResponseCode(200))

        val request = Request.Builder()
            .url(server.url("/"))
            .header("User-Agent", "CustomAgent/1.0")
            .build()
        client.newCall(request).execute().close()

        val recorded = server.takeRequest(5, TimeUnit.SECONDS)
        assertEquals("CustomAgent/1.0", recorded?.getHeader("User-Agent"))
    }

    @Test
    fun `a caller-provided Accept is not overridden`() {
        server.enqueue(MockResponse().setResponseCode(200))

        val request = Request.Builder()
            .url(server.url("/"))
            .header("Accept", "text/plain")
            .build()
        client.newCall(request).execute().close()

        val recorded = server.takeRequest(5, TimeUnit.SECONDS)
        assertEquals("text/plain", recorded?.getHeader("Accept"))
    }
}
