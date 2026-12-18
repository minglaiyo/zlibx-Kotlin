package io.github.minglaiyo.zlibx.core.common

/**
 * 服务端富文本（书籍简介、评论等）转纯文本。
 *
 * eAPI 的 `description` 经常带原始 HTML（真机 2026-12-18：
 * `内容简介······<br><p>当简·爱…</p><p>本书问世前…` 直接露标签）。
 * 规则：
 * - `<br>`、段落/块级标签（p、div、li、h1-h6、blockquote、tr）
 *   转换行，段落之间留一个空行；
 * - `<script>` / `<style>` 连内容一起删；
 * - 其余标签只剥壳留文字；
 * - HTML 实体解码（命名实体常用集 + 十进制/十六进制数字实体）；
 * - 行内多余空白收拢、连续空行最多留一个、首尾空白去掉。
 *
 * 只认 `<` 后跟字母或 `/字母` 的真标签，`a < b > c` 这类
 * 数学式文本不会被误删。纯文本输入原样返回（仅空白收拢），
 * 可安全对任何服务端文本调用。
 */
object HtmlText {

    private val SCRIPT_OR_STYLE = Regex(
        "(?is)<(script|style)\\b[^>]*>.*?</\\1\\s*>",
    )
    private val LINE_BREAK = Regex("(?i)<br\\s*/?>")
    private val BLOCK_CLOSE = Regex(
        "(?i)</(p|div|li|h[1-6]|blockquote|tr|ul|ol|table|section|article)\\s*>",
    )
    private val BLOCK_OPEN = Regex(
        "(?i)<(p|div|li|h[1-6]|blockquote|tr|ul|ol|table|section|article)\\b[^>]*>",
    )
    private val ANY_TAG = Regex("</?[a-zA-Z][a-zA-Z0-9]*(\\s[^>]*)?/?>")
    private val ENTITY = Regex("&(#x[0-9a-fA-F]+|#[0-9]+|[a-zA-Z][a-zA-Z0-9]+);")
    private val INLINE_SPACES = Regex("[ \\t\\u00A0\\u3000]+")
    private val BLANK_LINES = Regex("\\n{3,}")

    private val NAMED_ENTITIES = mapOf(
        "amp" to "&",
        "lt" to "<",
        "gt" to ">",
        "quot" to "\"",
        "apos" to "'",
        "nbsp" to " ",
        "ensp" to " ",
        "emsp" to " ",
        "thinsp" to " ",
        "hellip" to "…",
        "mdash" to "—",
        "ndash" to "–",
        "lsquo" to "‘",
        "rsquo" to "’",
        "ldquo" to "“",
        "rdquo" to "”",
        "laquo" to "«",
        "raquo" to "»",
        "middot" to "·",
        "bull" to "•",
        "copy" to "©",
        "reg" to "®",
        "trade" to "™",
        "deg" to "°",
        "plusmn" to "±",
        "times" to "×",
        "divide" to "÷",
        "frac12" to "½",
        "eacute" to "é",
        "egrave" to "è",
        "agrave" to "à",
        "ccedil" to "ç",
        "uuml" to "ü",
        "ouml" to "ö",
        "auml" to "ä",
        "szlig" to "ß",
    )

    /** HTML 富文本 → 纯文本；输入 null/空白/清洗后为空返回 null。 */
    fun toPlainText(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        var text = raw
        text = SCRIPT_OR_STYLE.replace(text, "")
        text = LINE_BREAK.replace(text, "\n")
        // 段落闭合补空行、块级开启补换行；首尾多余换行最后统一收。
        text = BLOCK_CLOSE.replace(text, "\n\n")
        text = BLOCK_OPEN.replace(text, "\n")
        text = ANY_TAG.replace(text, "")
        text = decodeEntities(text)
        // 逐行收行内空白与行尾空白，再收连续空行。
        text = text.replace("\r\n", "\n").replace('\r', '\n')
        text = text.lineSequence()
            .joinToString("\n") { line -> INLINE_SPACES.replace(line, " ").trim() }
        text = BLANK_LINES.replace(text, "\n\n").trim()
        return text.takeIf { it.isNotEmpty() }
    }

    private fun decodeEntities(text: String): String =
        ENTITY.replace(text) { match ->
            val body = match.groupValues[1]
            when {
                body.startsWith("#x", ignoreCase = true) ->
                    body.drop(2).toIntOrNull(16)?.let(::codePointToString)
                        ?: match.value
                body.startsWith("#") ->
                    body.drop(1).toIntOrNull()?.let(::codePointToString)
                        ?: match.value
                else -> NAMED_ENTITIES[body] ?: match.value
            }
        }

    private fun codePointToString(codePoint: Int): String? =
        if (codePoint in 1..0x10FFFF && codePoint !in 0xD800..0xDFFF) {
            String(Character.toChars(codePoint))
        } else {
            null
        }
}
