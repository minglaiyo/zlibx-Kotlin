package io.github.minglaiyo.zlibx.core.download

import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.AppResult
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

/** `/eapi/book/{id}/{hash}/file` 链接解析的三态判定与拒绝原因。 */
class DownloadLinkResolverTest {

    private lateinit var server: MockWebServer
    private lateinit var resolver: DownloadLinkResolver

    @Before
    fun setUp() {
        server = MockWebServer()
        // 解析器强制 https 链接（生产语义）。服务端用仓库里的自签
        // keystore 提供证书（KeyManager），客户端 trust-all——自签
        // 测试证书即可。
        val keyStore = java.security.KeyStore.getInstance("PKCS12")
        javaClass.classLoader!!.getResourceAsStream("mock-server.p12").use {
            keyStore.load(it, "mockpassword".toCharArray())
        }
        val keyManagerFactory = javax.net.ssl.KeyManagerFactory.getInstance(
            javax.net.ssl.KeyManagerFactory.getDefaultAlgorithm(),
        ).apply { init(keyStore, "mockpassword".toCharArray()) }
        val trustAll = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {}
            override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {}
            override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
        }
        val ssl = SSLContext.getInstance("TLS")
        ssl.init(keyManagerFactory.keyManagers, arrayOf(trustAll), SecureRandom())
        server.useHttps(ssl.socketFactory, false)
        server.start()
        val client = OkHttpClient.Builder()
            .sslSocketFactory(ssl.socketFactory, trustAll)
            .hostnameVerifier { _, _ -> true }
            .build()
        resolver = DownloadLinkResolver(client)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun baseUrl(): String = server.url("/").toString().removeSuffix("/")

    @Test
    fun `json envelope with downloadLink resolves to that link`() {
        server.enqueue(
            MockResponse()
                .setHeader("Content-Type", "application/json")
                .setBody("""{"success":1,"downloadLink":"https://cdn.example.com/file.pdf"}"""),
        )
        val result = kotlinx.coroutines.runBlocking { resolver.resolve(baseUrl(), "123", "abc") }
        val link = (result as AppResult.Success).value as DownloadLinkResolver.Resolution.Link
        assertEquals("https://cdn.example.com/file.pdf", link.url)
    }

    @Test
    fun `relative link resolves against the base`() {
        server.enqueue(
            MockResponse()
                .setHeader("Content-Type", "application/json")
                .setBody("""{"success":1,"downloadLink":"/dl/123/file"}"""),
        )
        val result = kotlinx.coroutines.runBlocking { resolver.resolve(baseUrl(), "123", "abc") }
        val link = (result as AppResult.Success).value as DownloadLinkResolver.Resolution.Link
        assertEquals(baseUrl() + "/dl/123/file", link.url)
    }

    @Test
    fun `allowDownload false is a refusal with the server message`() {
        server.enqueue(
            MockResponse()
                .setHeader("Content-Type", "application/json")
                .setBody("""{"success":1,"file":{"allowDownload":"0"},"error":"Daily limit reached"}"""),
        )
        val result = kotlinx.coroutines.runBlocking { resolver.resolve(baseUrl(), "123", "abc") }
        val error = (result as AppResult.Failure).error as AppError.Network
        assertTrue(error.kind == io.github.minglaiyo.zlibx.core.common.NetworkKind.CLIENT)
        assertEquals("Daily limit reached", error.message)
    }

    @Test
    fun `error envelope is a refusal`() {
        server.enqueue(
            MockResponse()
                .setHeader("Content-Type", "application/json")
                .setBody("""{"success":0,"error":"Invalid hash"}"""),
        )
        val result = kotlinx.coroutines.runBlocking { resolver.resolve(baseUrl(), "123", "abc") }
        val error = (result as AppResult.Failure).error as AppError.Network
        assertEquals("Invalid hash", error.message)
    }

    @Test
    fun `206 answers endpoint-is-file`() {
        server.enqueue(
            MockResponse().setResponseCode(206).setBody("partial"),
        )
        val result = kotlinx.coroutines.runBlocking { resolver.resolve(baseUrl(), "123", "abc") }
        val resolution = (result as AppResult.Success).value
        assertEquals(baseUrl() + "/eapi/book/123/abc/file", (resolution as DownloadLinkResolver.Resolution.EndpointIsFile).url)
    }

    @Test
    fun `binary content type is endpoint-is-file`() {
        server.enqueue(
            MockResponse()
                .setHeader("Content-Type", "application/octet-stream")
                .setBody("PK" + 3.toChar() + 4.toChar() + "-fake"),
        )
        val result = kotlinx.coroutines.runBlocking { resolver.resolve(baseUrl(), "123", "abc") }
        val resolution = (result as AppResult.Success).value
        assertTrue(resolution is DownloadLinkResolver.Resolution.EndpointIsFile)
    }

    @Test
    fun `mislabelled json envelope still parses`() {
        server.enqueue(
            MockResponse()
                .setHeader("Content-Type", "text/html")
                .setBody("""{"success":1,"url":"https://cdn.example.com/x.epub"}"""),
        )
        val result = kotlinx.coroutines.runBlocking { resolver.resolve(baseUrl(), "123", "abc") }
        val link = (result as AppResult.Success).value as DownloadLinkResolver.Resolution.Link
        assertEquals("https://cdn.example.com/x.epub", link.url)
    }

    @Test
    fun `html without envelope is refused`() {
        server.enqueue(
            MockResponse()
                .setHeader("Content-Type", "text/html")
                .setBody("<html><body>Just a moment...</body></html>"),
        )
        val result = kotlinx.coroutines.runBlocking { resolver.resolve(baseUrl(), "123", "abc") }
        val error = (result as AppResult.Failure).error
        assertTrue(error is AppError.Network && error.message != null)
    }

    @Test
    fun `non https link is refused`() {
        server.enqueue(
            MockResponse()
                .setHeader("Content-Type", "application/json")
                .setBody("""{"success":1,"downloadLink":"http://cdn.example.com/file.pdf"}"""),
        )
        val result = kotlinx.coroutines.runBlocking { resolver.resolve(baseUrl(), "123", "abc") }
        assertTrue(result is AppResult.Failure)
    }

    @Test
    fun `protocol envelope scan needs an object with a protocol field`() {
        assertEquals(null, resolver.protocolEnvelope("plain text"))
        assertEquals(null, resolver.protocolEnvelope("[1,2,3]"))
        assertTrue(resolver.protocolEnvelope("""{"success":1}""") != null)
        assertEquals(null, resolver.protocolEnvelope("""{"other":1}"""))
    }

    @Test
    fun `403 with json body carries the server refusal`() {
        server.enqueue(
            MockResponse()
                .setResponseCode(403)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"success":0,"error":"Please login"}"""),
        )
        val result = kotlinx.coroutines.runBlocking { resolver.resolve(baseUrl(), "123", "abc") }
        val error = (result as AppResult.Failure).error as AppError.Network
        assertEquals(403, error.httpCode)
        assertTrue(error.message!!.contains("登录"))
    }

    @Test
    fun `403 with unknown server error keeps the server message`() {
        server.enqueue(
            MockResponse()
                .setResponseCode(403)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"success":0,"error":"Daily download limit reached"}"""),
        )
        val result = kotlinx.coroutines.runBlocking { resolver.resolve(baseUrl(), "123", "abc") }
        val error = (result as AppResult.Failure).error as AppError.Network
        assertEquals("Daily download limit reached", error.message)
    }

    @Test
    fun `403 with html body has no fabricated message`() {
        server.enqueue(
            MockResponse()
                .setResponseCode(403)
                .setHeader("Content-Type", "text/html")
                .setBody("<html><body>Just a moment...</body></html>"),
        )
        val result = kotlinx.coroutines.runBlocking { resolver.resolve(baseUrl(), "123", "abc") }
        val error = (result as AppResult.Failure).error as AppError.Network
        assertEquals(403, error.httpCode)
        assertEquals(null, error.message)
    }
}
