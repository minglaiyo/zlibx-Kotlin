package io.github.minglaiyo.zlibx.core.network

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.ConnectException
import java.util.concurrent.TimeUnit

class LoggingInterceptorTest {

    private class CapturingSink : LogSink {
        val lines = mutableListOf<String>()
        override fun log(message: String) {
            lines += message
        }
    }

    private lateinit var server: MockWebServer
    private val sink = CapturingSink()

    private val client = OkHttpClient.Builder()
        .addInterceptor(LoggingInterceptor(sink))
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
    fun `success line has method url status and duration`() {
        server.enqueue(MockResponse().setResponseCode(200).setBody("ok"))

        client.newCall(Request.Builder().url(server.url("/eapi/book/1/abc")).build())
            .execute().close()

        assertEquals(1, sink.lines.size)
        val line = sink.lines.single()
        assertTrue(line.startsWith("GET "))
        assertTrue(line.contains("/eapi/book/1/abc"))
        assertTrue(line.contains("200"))
        assertTrue(line.contains("ms"))
    }

    @Test
    fun `error status is logged the same way`() {
        server.enqueue(MockResponse().setResponseCode(404))

        client.newCall(Request.Builder().url(server.url("/missing")).build())
            .execute().close()

        assertTrue(sink.lines.single().contains("404"))
    }

    @Test
    fun `no Cookie Authorization or body ever appears in the log`() {
        server.enqueue(MockResponse().setResponseCode(200).setBody("ok"))

        val request = Request.Builder()
            .url(server.url("/search?q=book&t=TOKEN123"))
            .header("Cookie", "session=SECRET_COOKIE")
            .header("Authorization", "Bearer SECRET_TOKEN")
            .post("secret-body-123".toRequestBody("text/plain".toMediaType()))
            .build()
        client.newCall(request).execute().close()

        val joined = sink.lines.joinToString("\n")
        assertFalse(joined.contains("SECRET_COOKIE"))
        assertFalse(joined.contains("SECRET_TOKEN"))
        assertFalse(joined.contains("secret-body-123"))
        assertFalse(joined.contains("Bearer"))
        assertFalse(joined.contains("Cookie"))
        // 令牌类 query 参数被打码，普通参数保留。
        assertFalse(joined.contains("TOKEN123"))
        assertTrue(joined.contains("t=***"))
        assertTrue(joined.contains("q=book"))
    }

    @Test
    fun `failure line has method and url but only the exception class`() {
        val dead = MockWebServer()
        dead.start()
        val url = dead.url("/down?t=TOKEN123")
        dead.shutdown()

        assertThrows(ConnectException::class.java) {
            client.newCall(Request.Builder().url(url).build()).execute().close()
        }

        assertEquals(1, sink.lines.size)
        val line = sink.lines.single()
        assertTrue(line.startsWith("GET "))
        assertTrue(line.contains("/down"))
        assertTrue(line.contains("ConnectException"))
        assertFalse(line.contains("TOKEN123"))
        assertTrue(line.contains("t=***"))
    }

    @Test
    fun `sanitizeUrl strips userinfo and redacts token params`() {
        val url = okhttp3.HttpUrl.Companion.toHttpUrl(
            "https://user:pass@example.com/path?token=abc&key=def&q=book",
        )
        val sanitized = LoggingInterceptor.sanitizeUrl(url)

        assertFalse(sanitized.contains("user"))
        assertFalse(sanitized.contains("pass"))
        assertFalse(sanitized.contains("abc"))
        assertFalse(sanitized.contains("def"))
        assertTrue(sanitized.contains("token=***"))
        assertTrue(sanitized.contains("key=***"))
        assertTrue(sanitized.contains("q=book"))
    }
}
