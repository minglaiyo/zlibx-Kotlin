package io.github.minglaiyo.zlibx.core.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** CoverUrl 档位换算契约（对照 Flutter 版 cover_cache.dart 的注释）。 */
class CoverUrlTest {

    @Test
    fun `bucket rounds up to the nearest known tier`() {
        assertEquals(100, CoverUrl.bucket(1))
        assertEquals(100, CoverUrl.bucket(100))
        assertEquals(200, CoverUrl.bucket(150))
        assertEquals(300, CoverUrl.bucket(250))
        assertEquals(800, CoverUrl.bucket(801))
    }

    @Test
    fun `rewrites the covers directory to the target tier`() {
        assertEquals(
            "https://cdn.example.com/covers800/abc.jpg",
            CoverUrl.atWidth("https://cdn.example.com/covers100/abc.jpg", 800),
        )
        assertEquals(
            "https://cdn.example.com/covers300/abc.jpg",
            CoverUrl.atWidth("https://cdn.example.com/covers123/abc.jpg", 300),
        )
    }

    @Test
    fun `non-covers urls pass through untouched`() {
        val url = "https://anna.example.org/cover.jpg"
        assertEquals(url, CoverUrl.atWidth(url, 800))
    }

    @Test
    fun `cover-not-exists placeholder maps to null`() {
        assertNull(CoverUrl.atWidth("https://cdn.example.com/img/cover-not-exists.png", 400))
        assertNull(CoverUrl.atWidth(null, 400))
        assertNull(CoverUrl.atWidth("", 400))
    }
}
