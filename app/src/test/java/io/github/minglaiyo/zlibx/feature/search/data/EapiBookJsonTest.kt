package io.github.minglaiyo.zlibx.feature.search.data

import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.core.common.NetworkKind
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * eAPI JSON 解析回归。重点覆盖真机 2026-12-14 发现的问题：
 * eAPI 对缺失字符串字段返回**字面量 `"null"` 字符串**，不能渲染成
 * 「null」一行。
 */
class EapiBookJsonTest {

    // ---- 搜索行 ----

    @Test
    fun `null literal strings become null fields`() {
        val book = EapiBookJson.parseBook(
            JSONObject(
                """
                {
                  "id": 5833054,
                  "title": "鲁迅全集",
                  "author": "鲁迅",
                  "publisher": "null",
                  "language": "null",
                  "extension": "pdf",
                  "cover": "null",
                  "description": "null",
                  "filesizeString": "16.3MB"
                }
                """.trimIndent(),
            ),
        )
        assertEquals("鲁迅", book.author)
        assertNull(book.publisher)
        assertNull(book.language)
        assertNull(book.coverUrl)
        assertNull(book.description)
        assertEquals("pdf", book.format)
        assertEquals("16.3MB", book.sizeText)
    }

    @Test
    fun `author array still joins and empty strings stay null`() {
        val book = EapiBookJson.parseBook(
            JSONObject("""{"id":1,"title":"t","author":["A","B"],"publisher":""}"""),
        )
        assertEquals("A, B", book.author)
        assertNull(book.publisher)
    }

    @Test
    fun `search rows do not parse the html description`() {
        // 列表 UI 不读简介，转纯文本却占整页解析开销的大头（见 EapiBookJson.parseBook）。
        val book = EapiBookJson.parseBook(
            JSONObject("""{"id":1,"title":"t","description":"内容简介<br><p>第一段</p>"}"""),
        )
        assertEquals("t", book.title)
        assertNull(book.description)
    }

    // ---- 详情响应 ----

    @Test
    fun `detail response with book object parses metadata`() {
        val result = EapiBookJson.parseDetailResponse(
            """
            {"success":1,"book":{
              "id": 5833054,
              "title": "鲁迅全集",
              "hash": "abcdef1234",
              "author": "鲁迅",
              "publisher": "null",
              "year": "2015",
              "pages": "2000",
              "extension": "pdf",
              "filesize": 17100000,
              "isbn13": "9787020008728",
              "ratingInterest": 57.0,
              "categories": ["文学", "全集"]
            }}
            """.trimIndent(),
        )
        val detail = (result as AppResult.Success).value
        assertEquals("5833054", detail.id)
        assertEquals("abcdef1234", detail.hash)
        assertEquals("鲁迅", detail.author)
        assertNull(detail.publisher)
        assertEquals(2015, detail.year)
        assertEquals(2000, detail.pages)
        assertEquals("pdf", detail.extension)
        assertEquals(17100000L, detail.filesizeBytes)
        assertEquals("9787020008728", detail.isbn13)
        assertEquals(57.0, detail.ratingInterest!!, 0.001)
        assertEquals(listOf("文学", "全集"), detail.categories)
    }

    @Test
    fun `detail failure without success maps to client error`() {
        val result = EapiBookJson.parseDetailResponse("""{"success":0,"error":"Access denied"}""")
        val error = (result as AppResult.Failure).error
        assertTrue(error is AppError.Network && error.kind == NetworkKind.CLIENT)
    }

    @Test
    fun `detail response with top-level book fields parses too`() {
        val result = EapiBookJson.parseDetailResponse("""{"success":1,"title":"t","id":9}""")
        val detail = (result as AppResult.Success).value
        assertEquals("9", detail.id)
    }

    // ---- categories：eAPI 的 {id: 名称} 映射形态（旧实现按数组读永远为空）----

    @Test
    fun `detail categories as id-name object parse to names and ids`() {
        val body = """
            {"success":1,"book":{"id":"1","title":"T","hash":"h",
             "categories":{"307":"History - World history","11":"Crime, Thrillers & Mystery"}}}
        """.trimIndent()
        val detail = EapiBookJson.parseDetailResponse(body).getOrNull()!!
        // 按数字 id 升序输出。
        assertEquals(
            listOf("Crime, Thrillers & Mystery", "History - World history"),
            detail.categories,
        )
        assertEquals(listOf(11, 307), detail.categoryIds)
    }

    @Test
    fun `detail categories as dart-map text parse too`() {
        val body = """
            {"success":1,"book":{"id":"1","title":"T","hash":"h",
             "categories":"{307: History - World history}"}}
        """.trimIndent()
        val detail = EapiBookJson.parseDetailResponse(body).getOrNull()!!
        assertEquals(listOf("History - World history"), detail.categories)
        assertEquals(listOf(307), detail.categoryIds)
    }

    @Test
    fun `plain category name without id parses with null id`() {
        val body = """
            {"success":1,"book":{"id":"1","title":"T","hash":"h",
             "categories":"Fiction - Horror"}}
        """.trimIndent()
        val detail = EapiBookJson.parseDetailResponse(body).getOrNull()!!
        assertEquals(listOf("Fiction - Horror"), detail.categories)
        assertEquals(listOf<Int?>(null), detail.categoryIds)
    }

    @Test
    fun `article href derives hash and detail parses doi`() {
        val row = EapiBookJson.parseBook(
            JSONObject(
                """{"id":42,"title":"Paper","href":"/article/abc123/paper.html",
                    "identifier":"10.1234/example","content_type":"article"}""",
            ),
        )
        assertEquals("abc123", row.hash)
        assertEquals("10.1234/example", row.doi)
        val detail = EapiBookJson.parseDetailResponse(
            """{"success":1,"article":{"id":42,"title":"Paper","hash":"abc123",
                "identifier":"10.1234/example","content_type":"article",
                "extension":"pdf"}}""",
        ).getOrNull()!!
        assertEquals("10.1234/example", detail.doi)
        assertTrue(detail.isArticle)
    }

    @Test
    fun `category names keep commas and drop entries when brace text missing`() {
        val body = """
            {"success":1,"book":{"id":"1","title":"T","hash":"h",
             "categories":"{11: Crime, Thrillers & Mystery, 307: History - World history}"}}
        """.trimIndent()
        val detail = EapiBookJson.parseDetailResponse(body).getOrNull()!!
        assertEquals(
            listOf("Crime, Thrillers & Mystery", "History - World history"),
            detail.categories,
        )
    }
}
