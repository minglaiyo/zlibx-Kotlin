package io.github.minglaiyo.zlibx.core.errorreport

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ErrorReportFormatterTest {

    private val report = ErrorReport(
        id = "id-1",
        timestamp = 1_700_000_000_000,
        lastTimestamp = 1_700_000_060_000,
        occurrenceCount = 3,
        severity = ErrorSeverity.ERROR,
        category = ErrorCategory.NETWORK,
        source = "network:/eapi/book/search",
        message = "网络超时 · HTTP 408",
        stackTrace = "java.net.SocketTimeoutException: timeout\n\tat okhttp3.Call.execute(Call.kt:1)",
        fingerprint = "abcdef1234567890abcdef1234567890",
        appVersion = "0.16.1",
        versionCode = 28,
        androidVersion = "Android 17 (API 37)",
        device = "Google Pixel 9",
        networkState = "WiFi / 已验证 / 不计费",
        extras = mapOf("httpCode" to "408"),
        breadcrumbs = listOf(
            ErrorBreadcrumb(1_700_000_050_000, "nav", "页面 search"),
            ErrorBreadcrumb(1_700_000_055_000, "net", "POST /eapi/book/search -> 408"),
        ),
    )

    @Test
    fun `format includes environment stack extras breadcrumbs and occurrence count`() {
        val text = ErrorReportFormatter.format(report)

        assertTrue(text.contains("zlibx 错误报告"))
        assertTrue(text.contains("错误 / 网络"))
        assertTrue(text.contains("network:/eapi/book/search"))
        assertTrue(text.contains("网络超时 · HTTP 408"))
        assertTrue(text.contains("共出现 3 次"))
        assertTrue(text.contains("0.16.1 (28)"))
        assertTrue(text.contains("Google Pixel 9"))
        assertTrue(text.contains("httpCode = 408"))
        assertTrue(text.contains("[nav] 页面 search"))
        assertTrue(text.contains("SocketTimeoutException"))
        assertTrue(text.contains(report.fingerprint.take(24)))
    }

    @Test
    fun `formatAll joins reports with header`() {
        val second = report.copy(id = "id-2", message = "另一个错误")
        val text = ErrorReportFormatter.formatAll(listOf(report, second))

        assertTrue(text.contains("共 2 条"))
        assertTrue(text.contains("网络超时 · HTTP 408"))
        assertTrue(text.contains("另一个错误"))
        assertTrue(text.contains("-".repeat(10)))
    }

    @Test
    fun `formatSummary handles empty list and limits entries`() {
        assertTrue(ErrorReportFormatter.formatSummary(emptyList()).contains("无错误记录"))

        val reports = (1..8).map { index ->
            report.copy(id = "id-$index", source = "src-$index", message = "msg-$index")
        }
        val summary = ErrorReportFormatter.formatSummary(reports, limit = 3)
        assertTrue(summary.contains("src-1"))
        assertTrue(summary.contains("src-3"))
        assertFalse(summary.contains("src-4"))
    }
}
