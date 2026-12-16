package io.github.minglaiyo.zlibx.core.errorreport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ErrorReportStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private var now = 1_000_000L

    private fun store(
        maxReports: Int = 80,
        maxAgeMillis: Long = ErrorReportStore.DEFAULT_MAX_AGE_MILLIS,
        mergeWindowMillis: Long = ErrorReportStore.DEFAULT_MERGE_WINDOW_MILLIS,
    ) = ErrorReportStore(
        directory = File(tempFolder.root, "reports"),
        maxReports = maxReports,
        maxAgeMillis = maxAgeMillis,
        mergeWindowMillis = mergeWindowMillis,
        clock = { now },
    )

    private fun report(
        id: String = "id-1",
        fingerprint: String = "fp-1",
        timestamp: Long = now,
        message: String = "网络超时",
        extras: Map<String, String> = mapOf("k" to "v"),
        breadcrumbs: List<ErrorBreadcrumb> = listOf(
            ErrorBreadcrumb(timestamp, "nav", "页面 search"),
        ),
    ) = ErrorReport(
        id = id,
        timestamp = timestamp,
        lastTimestamp = timestamp,
        severity = ErrorSeverity.FATAL,
        category = ErrorCategory.CRASH,
        source = "uncaught:main",
        message = message,
        stackTrace = "java.lang.IllegalStateException: boom\n\tat a.b.C.d(C.kt:1)",
        fingerprint = fingerprint,
        appVersion = "0.16.1",
        versionCode = 28,
        androidVersion = "Android 17 (API 37)",
        device = "Google Pixel 9",
        networkState = "WiFi / 已验证 / 不计费",
        extras = extras,
        breadcrumbs = breadcrumbs,
    )

    @Test
    fun `round trips all fields through json`() {
        val store = store()
        val original = report()
        store.record(original)

        val loaded = store.all().single()
        assertEquals(original.id, loaded.id)
        assertEquals(original.timestamp, loaded.timestamp)
        assertEquals(original.lastTimestamp, loaded.lastTimestamp)
        assertEquals(1, loaded.occurrenceCount)
        assertEquals(ErrorSeverity.FATAL, loaded.severity)
        assertEquals(ErrorCategory.CRASH, loaded.category)
        assertEquals(original.source, loaded.source)
        assertEquals(original.message, loaded.message)
        assertEquals(original.stackTrace, loaded.stackTrace)
        assertEquals(original.fingerprint, loaded.fingerprint)
        assertEquals(original.appVersion, loaded.appVersion)
        assertEquals(original.versionCode, loaded.versionCode)
        assertEquals(original.androidVersion, loaded.androidVersion)
        assertEquals(original.device, loaded.device)
        assertEquals(original.networkState, loaded.networkState)
        assertEquals(original.extras, loaded.extras)
        assertEquals(original.breadcrumbs, loaded.breadcrumbs)
    }

    @Test
    fun `merges same fingerprint within window and counts occurrences`() {
        val store = store()
        val first = store.record(report(id = "a", fingerprint = "same", timestamp = now))
        now += 10_000
        val second = store.record(report(id = "b", fingerprint = "same", timestamp = now))

        assertEquals("a", first.id)
        assertEquals("a", second.id)
        assertEquals(2, second.occurrenceCount)
        assertEquals(1_000_000L, second.timestamp)
        assertEquals(1_010_000L, second.lastTimestamp)
        assertEquals(1, store.count())
        assertEquals(2, store.all().single().occurrenceCount)
    }

    @Test
    fun `does not merge after merge window or across fingerprints`() {
        val store = store(mergeWindowMillis = 60_000)
        store.record(report(id = "a", fingerprint = "same", timestamp = now))
        now += 60_001
        store.record(report(id = "b", fingerprint = "same", timestamp = now))
        store.record(report(id = "c", fingerprint = "other", timestamp = now))

        assertEquals(3, store.count())
        assertEquals(1, store.all().single { it.id == "a" }.occurrenceCount)
        assertEquals(1, store.all().single { it.id == "b" }.occurrenceCount)
    }

    @Test
    fun `prunes beyond max reports keeping newest`() {
        val store = store(maxReports = 3)
        repeat(5) { index ->
            now += 1_000
            store.record(report(id = "r$index", fingerprint = "fp$index", timestamp = now))
        }

        val ids = store.all().map { it.id }
        assertEquals(listOf("r4", "r3", "r2"), ids)
        assertEquals(3, store.count())
    }

    @Test
    fun `prunes expired reports by age`() {
        val store = store(maxAgeMillis = 10_000)
        store.record(report(id = "old", fingerprint = "fp-old", timestamp = now))
        now += 5_000
        store.record(report(id = "new", fingerprint = "fp-new", timestamp = now))
        now += 6_000
        // 下一次写入触发清理：old 距 now 已 11s，超过 10s 上限。
        store.record(report(id = "newest", fingerprint = "fp-newest", timestamp = now))

        val ids = store.all().map { it.id }
        assertEquals(listOf("newest", "new"), ids)
    }

    @Test
    fun `ignores corrupted files and sorts by last time descending`() {
        val directory = File(tempFolder.root, "reports")
        directory.mkdirs()
        File(directory, "broken.json").writeText("{not-json")

        val store = store()
        store.record(report(id = "older", fingerprint = "fp-1", timestamp = 1000))
        now = 2000
        store.record(report(id = "newer", fingerprint = "fp-2", timestamp = 2000))

        val reports = store.all()
        assertEquals(2, reports.size)
        assertEquals(listOf("newer", "older"), reports.map { it.id })
        assertNotNull(reports.firstOrNull())
    }

    @Test
    fun `deletes single report and clears all`() {
        val store = store()
        store.record(report(id = "a", fingerprint = "fp-a"))
        store.record(report(id = "b", fingerprint = "fp-b"))
        assertEquals(2, store.count())

        assertTrue(store.delete("a"))
        assertEquals(1, store.count())
        assertEquals("b", store.all().single().id)

        store.clear()
        assertEquals(0, store.count())
        assertTrue(store.all().isEmpty())
    }
}
