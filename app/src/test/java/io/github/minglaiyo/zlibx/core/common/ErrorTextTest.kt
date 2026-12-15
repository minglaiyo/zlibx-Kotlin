package io.github.minglaiyo.zlibx.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 明文诊断文案：任何失败都必须展开成「类型 · 原文 · HTTP 码」。 */
class ErrorTextTest {

    @Test
    fun `network error includes kind message and code`() {
        val text = AppError.Network(NetworkKind.SERVER, httpCode = 503, message = "too busy")
            .toDiagnosticText()
        assertEquals("线路服务端错误 · too busy · HTTP 503", text)
    }

    @Test
    fun `network error without message still shows kind and code`() {
        val text = AppError.Network(NetworkKind.TIMEOUT).toDiagnosticText()
        assertEquals("网络超时", text)
    }

    @Test
    fun `auth error keeps server message`() {
        val text = AppError.Auth(AuthKind.SESSION_EXPIRED, message = "Please login")
            .userFacingText("评论加载失败")
        assertEquals("评论加载失败：登录会话已过期 · Please login", text)
    }

    @Test
    fun `parse error surfaces detail`() {
        val text = AppError.Parse(detail = "bad json").toDiagnosticText()
        assertEquals("响应解析失败（bad json）", text)
    }

    @Test
    fun `userFacingText prefixes business context`() {
        val text = AppError.Network(NetworkKind.NO_ROUTE, httpCode = null).userFacingText("关联书单加载失败")
        assertTrue(text.startsWith("关联书单加载失败："))
        assertTrue(text.contains("无法连接"))
    }

    @Test
    fun `cancelled and storage labels are readable`() {
        assertEquals("操作已取消", AppError.Cancelled().toDiagnosticText())
        assertEquals("存储空间不足", AppError.Storage(StorageKind.NO_SPACE).toDiagnosticText())
    }
}
