package io.github.minglaiyo.zlibx.feature.search.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SLUM 解析单测。对照 Flutter 版 lib/core/slum.dart 的
 * parseSlumPage / sortSlumSites；样本按文档里的 card 结构手写。
 */
class SlumParsingTest {

    private val slumHtml = """
        <div class="card" id="annas-archive.org">
        <a class="card-title" href="https://annas-archive.org">Anna's Archive</a>
        <span class="status-badge up">UP</span>
        <div>Status: 200</div><div>Latency: 120</div>
        </div>
        <div class="card" id="annas-archive.gl">
        <a class="card-title" href="http://annas-archive.gl">Anna's Archive GL</a>
        <span class="status-badge protected">Protected</span>
        <strong>Protected Site</strong><span>DiamWall</span>
        <div>Status: 200</div><div>Latency: 300</div>
        </div>
        <div class="card" id="annas-archive.pk">
        <a class="card-title" href="https://annas-archive.pk">Anna's Archive PK</a>
        <span class="status-badge down">Down</span>
        <div>Status: 500</div><div>Latency: 0</div>
        </div>
    """.trimIndent()

    @Test
    fun `parses cards with status protection latency and http status`() {
        val sites = SlumParsing.parseSlumPage(slumHtml, MirrorService.ANNAS)
        assertEquals(3, sites.size)

        val first = sites[0]
        assertEquals("annas-archive.org", first.host)
        assertEquals("https://annas-archive.org", first.url)
        assertEquals(SlumStatus.UP, first.status)
        assertEquals(Protection.NONE, first.protection)
        assertEquals(200, first.httpStatus)
        assertEquals(120, first.latencyMs)

        val second = sites[1]
        assertEquals("annas-archive.gl", second.host)
        // http 镜像升成 https。
        assertEquals("https://annas-archive.gl", second.url)
        assertEquals(SlumStatus.PROTECTED, second.status)
        assertEquals(Protection.DIAMWALL, second.protection)
        assertEquals(300, second.latencyMs)

        assertEquals(SlumStatus.DOWN, sites[2].status)
        assertTrue(sites[2].isDown)
    }

    @Test
    fun `status falls back to the last timeline reading without a badge`() {
        val html = """
            <div class="card" id="example.org">
            <a class="card-title" href="https://example.org">Example</a>
            <div data-status="degraded"></div>
            <div data-status="up"></div>
            </div>
        """.trimIndent()
        val sites = SlumParsing.parseSlumPage(html, MirrorService.LIBGEN)
        assertEquals(1, sites.size)
        assertEquals(SlumStatus.UP, sites[0].status)
    }

    @Test
    fun `normalizeSlumUrl adds scheme and strips trailing slashes`() {
        assertEquals("https://example.org", SlumParsing.normalizeSlumUrl("example.org"))
        assertEquals("https://example.org/a", SlumParsing.normalizeSlumUrl("https://example.org/a///"))
        assertEquals("https://example.org", SlumParsing.normalizeSlumUrl("https://example.org/"))
    }

    @Test
    fun `sort puts down last then protection then status then latency`() {
        val sites = SlumParsing.parseSlumPage(slumHtml, MirrorService.ANNAS)
        val sorted = SlumParsing.sortSlumSites(sites)
        assertEquals(
            listOf("annas-archive.org", "annas-archive.gl", "annas-archive.pk"),
            sorted.map { it.host },
        )
    }

    @Test
    fun `sort orders by latency within the same protection and status`() {
        val fast = SlumSite(
            service = MirrorService.ANNAS,
            url = "https://fast.example.org",
            host = "fast.example.org",
            status = SlumStatus.UP,
            protection = Protection.NONE,
            latencyMs = 50,
        )
        val slow = fast.copy(url = "https://slow.example.org", host = "slow.example.org", latencyMs = 900)
        assertEquals(
            listOf("fast.example.org", "slow.example.org"),
            SlumParsing.sortSlumSites(listOf(slow, fast)).map { it.host },
        )
    }

    @Test
    fun `skipHosts drops exact host matches`() {
        val sites = SlumParsing.parseSlumPage(
            slumHtml,
            MirrorService.ANNAS,
            skipHosts = setOf("annas-archive.gl"),
        )
        assertEquals(
            listOf("annas-archive.org", "annas-archive.pk"),
            sites.map { it.host },
        )
    }
}
