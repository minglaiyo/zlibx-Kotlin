package io.github.minglaiyo.zlibx.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 语言名本地化：英文/代码 → 简洁中文名；未知原样返回。 */
class BookLanguagesTest {

    @Test
    fun `英文名映射中文`() {
        assertEquals("中文", BookLanguages.localized("Chinese"))
        assertEquals("英语", BookLanguages.localized("English"))
        assertEquals("俄语", BookLanguages.localized("Russian"))
    }

    @Test
    fun `代码与别名映射中文`() {
        assertEquals("中文", BookLanguages.localized("zh"))
        assertEquals("中文", BookLanguages.localized("zho"))
        assertEquals("繁体中文", BookLanguages.localized("zh-Hant"))
        assertEquals("瑞典语", BookLanguages.localized("Swedish"))
    }

    @Test
    fun `未知代码走 Locale 兜底`() {
        val display = BookLanguages.localized("sq")
        assertEquals("阿尔巴尼亚语", display)
    }

    @Test
    fun `认不出的原样返回`() {
        assertEquals("Klingonish", BookLanguages.localized("Klingonish"))
    }

    @Test
    fun `空白返回 null`() {
        assertNull(BookLanguages.localized(null))
        assertNull(BookLanguages.localized(""))
        assertNull(BookLanguages.localized("   "))
    }
}
