package io.github.minglaiyo.zlibx.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HtmlTextTest {

    @Test
    fun `detail description html becomes paragraphs`() {
        // 真机样本形状：<br><p>…</p><p>…</p>
        val raw = "内容简介······<br><p>当简·爱和罗切斯特跨越身份地位的差异，" +
            "一个疯女人出现了。</p><p>本书问世前，大多数读者对伯莎不太重视。</p>"
        assertEquals(
            "内容简介······\n\n当简·爱和罗切斯特跨越身份地位的差异，" +
                "一个疯女人出现了。\n\n本书问世前，大多数读者对伯莎不太重视。",
            HtmlText.toPlainText(raw),
        )
    }

    @Test
    fun `inline tags stripped and entities decoded`() {
        assertEquals(
            "A & B <C> \"D\" E F…",
            HtmlText.toPlainText(
                "<b>A</b> &amp; <i>B</i> &lt;C&gt; &quot;D&quot;&nbsp;E&#32;F&hellip;",
            ),
        )
    }

    @Test
    fun `numeric entities and unknown entities`() {
        assertEquals("中文 &unknown;", HtmlText.toPlainText("&#20013;&#x6587; &unknown;"))
    }

    @Test
    fun `script and style removed with content`() {
        assertEquals(
            "正文",
            HtmlText.toPlainText("<script>alert(1)</script>正文<style>.a{}</style>"),
        )
    }

    @Test
    fun `plain text with angle brackets untouched`() {
        assertEquals("a < b > c", HtmlText.toPlainText("a < b > c"))
    }

    @Test
    fun `blank lines and spaces collapsed`() {
        assertEquals(
            "第一行\n\n第二行",
            HtmlText.toPlainText("  第一行  <br><br><br>   第二行  "),
        )
    }

    @Test
    fun `null blank and tags-only become null`() {
        assertNull(HtmlText.toPlainText(null))
        assertNull(HtmlText.toPlainText("   "))
        assertNull(HtmlText.toPlainText("<p></p><br>"))
    }
}
