package io.github.minglaiyo.zlibx.feature.reader.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 阅读器 URL 改写与信任判定（对照 Flutter host_utils.dart）。 */
class ReaderUrlTest {

    @Test
    fun `reader domain from line`() {
        assertEquals("reader.z-library.sk", ReaderViewModel.readerDomainFor("z-library.sk"))
        assertEquals("reader.z-lib.fm", ReaderViewModel.readerDomainFor("z-lib.fm"))
        // 语言前缀线路：reader 顶掉前缀
        assertEquals("reader.z-library.sk", ReaderViewModel.readerDomainFor("zh.z-library.sk"))
    }

    @Test
    fun `rewrite reader url to current line`() {
        val url = "https://reader.z-library.sk/read/abc"
        assertEquals(
            "https://reader.bookroom.lifestyle/read/abc",
            ReaderViewModel.rewriteReaderUrl(url, "bookroom.lifestyle"),
        )
    }

    @Test
    fun `cdn reader normalized`() {
        val url = "https://cdn.reader.z-library.sk/read/abc"
        val out = ReaderViewModel.rewriteReaderUrl(url, "bookroom.lifestyle")
        assertTrue(out.startsWith("https://reader.bookroom.lifestyle/"))
    }

    @Test
    fun `trusted reader url`() {
        assertTrue(ReaderViewModel.isTrustedReaderUrl("https://reader.bookroom.lifestyle/x", "bookroom.lifestyle"))
        assertTrue(ReaderViewModel.isTrustedReaderUrl("https://bookroom.lifestyle/x", "bookroom.lifestyle"))
        assertFalse(ReaderViewModel.isTrustedReaderUrl("http://reader.bookroom.lifestyle/x", "bookroom.lifestyle"))
        assertFalse(ReaderViewModel.isTrustedReaderUrl("https://evil.com/x", "bookroom.lifestyle"))
        assertFalse(ReaderViewModel.isTrustedReaderUrl(
            "https://user@reader.bookroom.lifestyle/x", "bookroom.lifestyle",
        ))
    }
}
