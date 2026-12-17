package io.github.minglaiyo.zlibx.core.errorreport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ErrorSanitizerTest {

    @Test
    fun `redacts cookie authorization and bearer tokens`() {
        val raw = "Cookie: remix_userkey=SECRET; session=abc\nAuthorization: Bearer TOKEN123\nx-api-key=KEY999"
        val out = ErrorSanitizer.sanitize(raw)

        assertFalse(out.contains("SECRET"))
        assertFalse(out.contains("TOKEN123"))
        assertFalse(out.contains("KEY999"))
        assertTrue(out.contains("Cookie: ***"))
        assertTrue(out.contains("Authorization: ***"))
    }

    @Test
    fun `redacts session params query tokens and url userinfo`() {
        val raw = "https://user:pass@example.com/eapi/book?t=TOKEN123&q=book&sessionid=SESS&remix_userkey=KEY"
        val out = ErrorSanitizer.sanitizeUrl(raw)

        assertFalse(out.contains("user:pass"))
        assertFalse(out.contains("TOKEN123"))
        assertFalse(out.contains("SESS"))
        assertFalse(out.contains("KEY"))
        assertTrue(out.contains("t=***"))
        assertTrue(out.contains("q=book"))
        assertTrue(out.contains("remix_userkey=***"))
        assertTrue(out.contains("https://***@example.com"))
    }

    @Test
    fun `redacts emails and json secrets`() {
        val raw = """{"password":"hunter2","email":"reader@example.com","title":"book"}"""
        val out = ErrorSanitizer.sanitize(raw)

        assertFalse(out.contains("hunter2"))
        assertFalse(out.contains("reader@example.com"))
        assertTrue(out.contains("\"password\":\"***\""))
        assertTrue(out.contains("\"email\":\"***\""))
        assertTrue(out.contains("book"))
    }

    @Test
    fun `keeps ordinary text and truncates long content`() {
        val raw = "网络超时 · HTTP 408 · 线路 bookroom.lifestyle"
        assertEquals(raw, ErrorSanitizer.sanitize(raw))

        val long = "x".repeat(100)
        val truncated = ErrorSanitizer.sanitize(long, maxLength = 20)
        assertTrue(truncated.startsWith("x".repeat(20)))
        assertTrue(truncated.contains("已截断"))
    }

    @Test
    fun `sanitizeExtras masks sensitive keys and sanitizes values`() {
        val out = ErrorSanitizer.sanitizeExtras(
            mapOf(
                "password" to "hunter2",
                "email" to "reader@example.com",
                "url" to "https://example.com/?token=abc",
                "bookId" to "42",
            ),
        )
        assertEquals("***", out["password"])
        assertEquals("***", out["email"])
        assertEquals("https://example.com/?token=***", out["url"])
        assertEquals("42", out["bookId"])
    }
}
