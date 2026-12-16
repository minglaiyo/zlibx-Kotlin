package io.github.minglaiyo.zlibx.core.errorreport

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 错误报告文本化：用于剪贴板复制、系统分享与网络诊断页的摘要。
 * 输出为纯文本，包含定位问题所需的全部上下文（版本、设备、轨迹、堆栈）。
 */
object ErrorReportFormatter {

    /** 单条报告的完整文本。 */
    fun format(report: ErrorReport): String = buildString {
        appendLine("=== zlibx 错误报告 ===")
        appendLine("类型: ${report.severity.label} / ${report.category.label}")
        appendLine("来源: ${report.source.ifBlank { "(未知)" }}")
        appendLine("摘要: ${report.message.ifBlank { "(无)" }}")
        appendLine("最近: ${formatTime(report.lastTimestamp)}")
        if (report.occurrenceCount > 1 || report.timestamp != report.lastTimestamp) {
            appendLine("首次: ${formatTime(report.timestamp)}（共出现 ${report.occurrenceCount} 次）")
        }
        appendLine(
            "环境: zlibx ${report.appVersion} (${report.versionCode}) | " +
                "${report.androidVersion} | ${report.device}",
        )
        report.networkState?.takeIf { it.isNotBlank() }?.let { appendLine("网络: $it") }
        if (report.extras.isNotEmpty()) {
            appendLine("附加信息:")
            report.extras.forEach { (key, value) -> appendLine("  $key = $value") }
        }
        if (report.breadcrumbs.isNotEmpty()) {
            appendLine("操作轨迹（最近 ${report.breadcrumbs.size} 条）:")
            report.breadcrumbs.takeLast(30).forEach { crumb ->
                appendLine("  ${formatTime(crumb.timestamp)} [${crumb.category}] ${crumb.message}")
            }
        }
        if (report.stackTrace.isNotBlank()) {
            appendLine("堆栈:")
            appendLine(report.stackTrace.trimEnd())
        }
        if (report.fingerprint.isNotBlank()) {
            appendLine("指纹: ${report.fingerprint.take(24)}")
        }
    }.trimEnd()

    /** 多条报告汇总文本（复制全部）。 */
    fun formatAll(reports: List<ErrorReport>): String {
        if (reports.isEmpty()) return ""
        val header = "zlibx 错误报告汇总（共 ${reports.size} 条，" +
            "首次时间 ${formatTime(reports.minOf { it.timestamp })}，" +
            "最近时间 ${formatTime(reports.maxOf { it.lastTimestamp })}）"
        val divider = "\n\n" + "-".repeat(48) + "\n\n"
        return header + divider + reports.joinToString(divider) { format(it) }
    }

    /** 诊断页用的简短摘要：只列最近几条的「时间 · 类型 · 来源 · 摘要」。 */
    fun formatSummary(reports: List<ErrorReport>, limit: Int = 5): String {
        if (reports.isEmpty()) return "  （无错误记录）"
        return reports.take(limit).joinToString("\n") { report ->
            val count = if (report.occurrenceCount > 1) " ×${report.occurrenceCount}" else ""
            "  ${formatTime(report.lastTimestamp)} [${report.category.label}] " +
                "${report.source.ifBlank { "?" }}$count: ${report.message.take(120)}"
        }
    }

    fun formatTime(millis: Long): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(millis))

    /** 列表卡片上的短时间。 */
    fun formatShortTime(millis: Long): String =
        SimpleDateFormat("MM-dd HH:mm", Locale.US).format(Date(millis))
}
