package io.github.minglaiyo.zlibx.core.network

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/**
 * DiamWall 插槽在阶段 1 是直通：请求与响应原样通过，不改头、不改体、不拦截。
 * 挑战检测与求解在后续阶段填进来时，本测试要随之改成挑战样本。
 */
class DiamWallInterceptorTest {

    private lateinit var server: MockWebServer

    private val client = OkHttpClient.Builder()
        .addInterceptor(DiamWallInterceptor())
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
    fun `request and response pass through unchanged`() {
        server.enqueue(MockResponse().setResponseCode(200).setBody("hello"))

        val request = Request.Builder()
            .url(server.url("/eapi/book/1/abc"))
            .header("X-Custom", "keep-me")
            .build()
        val response = client.newCall(request).execute()

        response.use {
            assertEquals(200, it.code)
            assertEquals("hello", it.body?.string())
        }
        val recorded = server.takeRequest(5, java.util.concurrent.TimeUnit.SECONDS)
        assertEquals("/eapi/book/1/abc", recorded?.path)
        assertEquals("keep-me", recorded?.getHeader("X-Custom"))
    }

    @Test
    fun `error responses also pass through`() {
        server.enqueue(MockResponse().setResponseCode(503).setBody("challenge page"))

        val response = client.newCall(
            Request.Builder().url(server.url("/")).build(),
        ).execute()

        response.use {
            assertEquals(503, it.code)
            assertEquals("challenge page", it.body?.string())
        }
    }
}
