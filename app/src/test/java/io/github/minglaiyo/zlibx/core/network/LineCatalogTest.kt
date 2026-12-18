package io.github.minglaiyo.zlibx.core.network

import org.junit.Assert.assertEquals
import org.junit.Test

/** 候选合并顺序与去重：自定义在前、SLUM 其次、内置最后，按 host 去重。 */
class LineCatalogTest {

    @Test
    fun `custom comes first then slum then builtin with host dedupe`() {
        val merged = LineCatalog.merge(
            custom = listOf("https://my-mirror.example", "https://z-library.sk"),
            slum = listOf("https://z-library.sk", "https://z-lib.sk"),
            builtIn = listOf("z-lib.sk", "bookroom.lifestyle"),
        )

        assertEquals(
            listOf(
                "https://my-mirror.example",
                "https://z-library.sk",
                "https://z-lib.sk",
                "https://bookroom.lifestyle",
            ),
            merged,
        )
    }

    @Test
    fun `merge normalizes bare hosts and drops invalid entries`() {
        assertEquals(
            listOf("https://a.example"),
            LineCatalog.merge(
                custom = listOf("a.example", "http://insecure.example", "not a url", "https://"),
                slum = emptyList(),
                builtIn = emptyList(),
            ),
        )
    }

    @Test
    fun `default builtin catalog keeps every unique mirror`() {
        val merged = LineCatalog.merge(emptyList(), emptyList())

        assertEquals(BaseUrls.ZLIBRARY_MIRRORS.size, merged.size)
        assertEquals("https://z-library.sk", merged.first())
        assertEquals("https://bookroom.lifestyle", merged[9])
    }
}
