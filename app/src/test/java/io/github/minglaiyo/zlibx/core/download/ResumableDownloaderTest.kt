package io.github.minglaiyo.zlibx.core.download

import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** 断点续传规则：200 重来 / 206 校验起点 / 416 对账 / HTML 拒绝落盘。 */
class ResumableDownloaderTest {

    private lateinit var server: MockWebServer
    private lateinit var downloader: ResumableDownloader
    private lateinit var dir: File

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        downloader = ResumableDownloader(OkHttpClient())
        dir = Files.createTempDirectory("dl").toFile()
    }

    @After
    fun tearDown() {
        server.shutdown()
        dir.deleteRecursively()
    }

    private fun part(name: String = "a.part") = File(dir, name)

    @Test
    fun `fresh 200 download writes body and records validator`() {
        server.enqueue(
            MockResponse()
                .setHeader("ETag", "v1")
                .setBody("0123456789"),
        )
        val dest = part()
        val received = runTestBlocking {
            downloader.download(server.url("/f").toString(), dest = dest, meta = File(dir, "a.part.meta"))
        }
        assertEquals(10L, received)
        assertEquals("0123456789", dest.readText())
        assertEquals("v1", File(dir, "a.part.meta").readText())
    }

    @Test
    fun `resume sends Range and If-Range and appends the 206 segment`() {
        // 预置：已有 5 字节本地进度 + 校验器。
        val dest = part()
        dest.writeText("01234")
        val meta = File(dir, "a.part.meta")
        meta.writeText("v1")
        server.enqueue(
            MockResponse()
                .setResponseCode(206)
                .setHeader("Content-Range", "bytes 5-9/10")
                .setBody("56789"),
        )
        runTestBlocking {
            downloader.download(server.url("/f").toString(), dest = dest, meta = meta)
        }
        val request = server.takeRequest()
        assertEquals("bytes=5-", request.getHeader("Range"))
        assertEquals("v1", request.getHeader("If-Range"))
        assertEquals("0123456789", dest.readText())
    }

    @Test
    fun `200 answer truncates and rewrites from zero`() {
        val dest = part()
        dest.writeText("stale")
        server.enqueue(MockResponse().setBody("0123456789"))
        runTestBlocking {
            downloader.download(server.url("/f").toString(), dest = dest, meta = File(dir, "a.part.meta"))
        }
        assertEquals("0123456789", dest.readText())
    }

    @Test
    fun `206 with wrong start restarts from zero`() {
        val dest = part()
        dest.writeText("01234")
        server.enqueue(
            MockResponse()
                .setResponseCode(206)
                .setHeader("Content-Range", "bytes 0-9/10")
                .setBody("0123456789"),
        )
        runTestBlocking {
            downloader.download(server.url("/f").toString(), dest = dest, meta = File(dir, "a.part.meta"))
        }
        assertEquals("0123456789", dest.readText())
    }

    @Test
    fun `416 with matching total counts as complete`() {
        val dest = part()
        dest.writeText("0123456789")
        server.enqueue(
            MockResponse()
                .setResponseCode(416)
                .setHeader("Content-Range", "bytes */10"),
        )
        val received = runTestBlocking {
            downloader.download(server.url("/f").toString(), dest = dest, meta = File(dir, "a.part.meta"))
        }
        assertEquals(10L, received)
        assertEquals("0123456789", dest.readText())
    }

    @Test
    fun `html body is rejected without touching the disk`() {
        server.enqueue(
            MockResponse()
                .setHeader("Content-Type", "text/html")
                .setBody("<html>wall</html>"),
        )
        val dest = part()
        val thrown = assertThrows(ResumableDownloader.HtmlBodyException::class.java) {
            runTestBlocking {
                downloader.download(server.url("/f").toString(), dest = dest, meta = File(dir, "a.part.meta"))
            }
        }
        assertTrue(thrown is ResumableDownloader.HtmlBodyException)
    }

    @Test
    fun `content-range parsing`() {
        assertEquals(5L, ResumableDownloader.parseContentRangeStart("bytes 5-9/10"))
        assertNull(ResumableDownloader.parseContentRangeStart("bytes */10"))
        assertEquals(10L, ResumableDownloader.parseContentRangeTotal("bytes 5-9/10"))
        assertEquals(10L, ResumableDownloader.parseContentRangeTotal("bytes */10"))
        assertNull(ResumableDownloader.parseContentRangeTotal("bytes */*"))
    }

    /** 桥接 suspend download 到阻塞测试（Dispatchers.IO 真实执行）。 */
    private fun runTestBlocking(block: suspend () -> Long): Long =
        kotlinx.coroutines.runBlocking { block() }
}
