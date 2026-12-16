package io.github.minglaiyo.zlibx.core.errorreport

import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.NetworkKind
import kotlinx.coroutines.CoroutineExceptionHandler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.coroutines.EmptyCoroutineContext

class ErrorReporterTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val breadcrumbs = BreadcrumbBuffer(clock = { 500L })

    private fun reporter(networkSummary: () -> String? = { "WiFi / 已验证 / 不计费" }): ErrorReporter {
        val store = ErrorReportStore(
            directory = File(tempFolder.root, "reports"),
            clock = { 1_000L },
        )
        return ErrorReporter(
            store = store,
            breadcrumbs = breadcrumbs,
            environment = ErrorEnvironment(
                appVersion = "0.16.1",
                versionCode = 28,
                androidVersion = "Android 17 (API 37)",
                device = "Google Pixel 9",
            ),
            networkSummary = networkSummary,
            clock = { 1_000L },
        )
    }

    @Test
    fun `reportError records network error with diagnostics and sanitized extras`() {
        val reporter = reporter()
        reporter.breadcrumb("nav", "页面 search")

        val stored = reporter.reportError(
            error = AppError.Network(
                kind = NetworkKind.TIMEOUT,
                httpCode = 408,
                message = "请登录 reader@example.com token=SECRET",
            ),
            source = "network:/eapi/book/search",
            extras = mapOf(
                "bookId" to "42",
                "password" to "hunter2",
                "url" to "https://example.com/?t=TOKEN123",
            ),
        )

        assertNotNull(stored)
        assertEquals(ErrorCategory.NETWORK, stored!!.category)
        assertEquals(ErrorSeverity.ERROR, stored.severity)
        assertTrue(stored.message.contains("网络超时"))
        assertTrue(stored.message.contains("HTTP 408"))
        assertFalse(stored.message.contains("reader@example.com"))
        assertFalse(stored.message.contains("SECRET"))
        assertEquals("***", stored.extras["password"])
        assertEquals("42", stored.extras["bookId"])
        assertEquals("https://example.com/?t=***", stored.extras["url"])
        assertEquals("WiFi / 已验证 / 不计费", stored.networkState)
        assertEquals(listOf("nav"), stored.breadcrumbs.map { it.category })
        assertTrue(stored.fingerprint.isNotBlank())
    }

    @Test
    fun `cancelled error is not recorded`() {
        val reporter = reporter()
        val result = reporter.reportError(AppError.Cancelled(), source = "test")
        assertNull(result)
        assertEquals(0, reporter.reportCount())
    }

    @Test
    fun `reportThrowable records stack trace and extras with sensitive values masked`() {
        val reporter = reporter()
        breadcrumbs.clear()
        val failure = IllegalStateException("boom password=hunter2")
        val stored = reporter.reportThrowable(
            throwable = failure,
            source = "download:42",
            category = ErrorCategory.DOWNLOAD,
            extras = mapOf("cookie" to "remix_userkey=SECRET", "bookId" to "42"),
        )

        assertNotNull(stored)
        assertEquals(ErrorCategory.DOWNLOAD, stored!!.category)
        assertTrue(stored.stackTrace.contains("IllegalStateException"))
        assertFalse(stored.message.contains("hunter2"))
        assertEquals("***", stored.extras["cookie"])
        // 相同异常再次上报会按指纹合并。
        val again = reporter.reportThrowable(
            throwable = failure,
            source = "download:42",
            category = ErrorCategory.DOWNLOAD,
        )
        assertEquals(1, reporter.reportCount())
        assertEquals(2, again!!.occurrenceCount)
    }

    @Test
    fun `reportMessage creates fingerprint from normalized message`() {
        val reporter = reporter()
        reporter.reportMessage("book 123 failed", source = "ui", category = ErrorCategory.UI)
        reporter.reportMessage("book 456 failed", source = "ui", category = ErrorCategory.UI)
        assertEquals(1, reporter.reportCount())

        reporter.reportMessage("another failure", source = "ui", category = ErrorCategory.UI)
        assertEquals(2, reporter.reportCount())
    }

    @Test
    fun `coroutine exception handler records uncaught coroutine failure`() {
        val reporter = reporter()
        val handler: CoroutineExceptionHandler = reporter.coroutineExceptionHandler("worker")

        handler.handleException(EmptyCoroutineContext, IllegalArgumentException("async boom"))

        val stored = reporter.listReports().single()
        assertTrue(stored.message.contains("async boom"))
        assertEquals("worker", stored.source)
        assertTrue(stored.stackTrace.contains("IllegalArgumentException"))
    }

    @Test
    fun `crash handler records fatal report and delegates to previous handler`() {
        val reporter = reporter()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        var delegated: Throwable? = null
        Thread.setDefaultUncaughtExceptionHandler { _, throwable -> delegated = throwable }
        try {
            reporter.installCrashHandler()
            val crash = RuntimeException("crash boom")
            val thread = Thread("worker-thread")
            Thread.getDefaultUncaughtExceptionHandler()!!.uncaughtException(thread, crash)

            assertEquals(crash, delegated)
            val stored = reporter.listReports().single()
            assertEquals(ErrorSeverity.FATAL, stored.severity)
            assertEquals(ErrorCategory.CRASH, stored.category)
            assertEquals("uncaught:worker-thread", stored.source)
            assertTrue(stored.stackTrace.contains("RuntimeException"))
            assertEquals("worker-thread", stored.extras["thread"])
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(previous)
        }
    }

    @Test
    fun `delete and clear manage stored reports`() {
        val reporter = reporter()
        val first = reporter.reportMessage("first", source = "a")!!
        reporter.reportMessage("second", source = "b")
        assertEquals(2, reporter.reportCount())

        reporter.deleteReport(first.id)
        assertEquals(1, reporter.reportCount())

        reporter.clearReports()
        assertEquals(0, reporter.reportCount())
        assertTrue(reporter.listReports().isEmpty())
    }
}
