package io.github.minglaiyo.zlibx.core.errorreport

import java.io.File

/**
 * 错误报告本地存储：`filesDir/error-reports/<id>.json`，一条报告一个文件。
 *
 * - 写入采用「临时文件 → 原子替换」，崩溃半途写坏也不会破坏已有报告；
 * - 同一指纹在 [mergeWindowMillis] 内重复出现时合并为一条，累加
 *   occurrenceCount 并刷新 lastTimestamp；
 * - 超出 [maxReports] 或早于 [maxAgeMillis] 的旧报告自动清理；
 * - 损坏/无法解析的文件直接跳过，不影响其它报告读取。
 */
class ErrorReportStore(
    private val directory: File,
    private val maxReports: Int = DEFAULT_MAX_REPORTS,
    private val maxAgeMillis: Long = DEFAULT_MAX_AGE_MILLIS,
    private val mergeWindowMillis: Long = DEFAULT_MERGE_WINDOW_MILLIS,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {

    private val lock = Any()

    /** 写入一条报告（或按指纹合并），返回最终落盘的记录。 */
    fun record(report: ErrorReport): ErrorReport = synchronized(lock) {
        ensureDirectory()
        val now = clock()
        val existing = if (report.fingerprint.isNotEmpty()) {
            allUnlocked().firstOrNull { candidate ->
                candidate.fingerprint == report.fingerprint &&
                    now - candidate.lastTimestamp in 0 until mergeWindowMillis
            }
        } else {
            null
        }
        val stored = if (existing != null) {
            existing.copy(
                lastTimestamp = now,
                occurrenceCount = existing.occurrenceCount + report.occurrenceCount,
                message = report.message.ifBlank { existing.message },
                stackTrace = report.stackTrace.takeIf { it.length > existing.stackTrace.length }
                    ?: existing.stackTrace,
                extras = existing.extras + report.extras,
                breadcrumbs = report.breadcrumbs.ifEmpty { existing.breadcrumbs },
                networkState = report.networkState ?: existing.networkState,
            )
        } else {
            report
        }
        writeUnlocked(stored)
        pruneUnlocked(now)
        stored
    }

    /** 全部报告，按最近发生时间倒序。 */
    fun all(): List<ErrorReport> = synchronized(lock) {
        allUnlocked().sortedByDescending { it.lastTimestamp }
    }

    fun count(): Int = synchronized(lock) { reportFiles().size }

    fun delete(id: String): Boolean = synchronized(lock) {
        val target = File(directory, "$id.json")
        if (target.exists()) target.delete() else false
    }

    fun clear() = synchronized(lock) {
        directory.listFiles()?.forEach { file ->
            if (file.isFile) file.delete()
        }
        Unit
    }

    private fun allUnlocked(): List<ErrorReport> {
        if (!directory.exists()) return emptyList()
        return reportFiles().mapNotNull { file ->
            runCatching { ErrorReportJson.decode(file.readText()) }.getOrNull()
        }
    }

    private fun reportFiles(): List<File> {
        if (!directory.exists()) return emptyList()
        return directory.listFiles()?.filter { file ->
            file.isFile && file.name.endsWith(".json")
        }.orEmpty()
    }

    private fun writeUnlocked(report: ErrorReport) {
        ensureDirectory()
        val target = File(directory, "${report.id}.json")
        val temp = File(directory, "${report.id}.json.tmp")
        val json = ErrorReportJson.encode(report)
        runCatching {
            temp.writeText(json)
            if (target.exists()) target.delete()
            if (!temp.renameTo(target)) {
                target.writeText(json)
                temp.delete()
            }
        }
    }

    private fun pruneUnlocked(now: Long) {
        val reports = allUnlocked()
        val expired = reports.filter { now - it.lastTimestamp > maxAgeMillis }
        expired.forEach { runCatching { File(directory, "${it.id}.json").delete() } }
        val remaining = reports
            .filter { now - it.lastTimestamp <= maxAgeMillis }
            .sortedByDescending { it.lastTimestamp }
        remaining.drop(maxReports).forEach { report ->
            runCatching { File(directory, "${report.id}.json").delete() }
        }
    }

    private fun ensureDirectory() {
        if (!directory.exists()) directory.mkdirs()
    }

    companion object {
        const val DEFAULT_MAX_REPORTS: Int = 80
        const val DEFAULT_MAX_AGE_MILLIS: Long = 30L * 24 * 60 * 60 * 1_000
        const val DEFAULT_MERGE_WINDOW_MILLIS: Long = 60_000L
    }
}
