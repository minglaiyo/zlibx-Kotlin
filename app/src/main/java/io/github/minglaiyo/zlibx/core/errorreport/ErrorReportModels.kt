package io.github.minglaiyo.zlibx.core.errorreport

import io.github.minglaiyo.zlibx.core.common.AppError

/**
 * 错误严重级别：
 * - [FATAL]：未捕获异常导致的进程崩溃；
 * - [ERROR]：功能失败但进程仍存活（网络、解析、下载失败等）；
 * - [WARNING]：值得留意但不影响主流程的异常。
 */
enum class ErrorSeverity(val label: String) {
    FATAL("崩溃"),
    ERROR("错误"),
    WARNING("警告");

    companion object {
        fun fromName(name: String?): ErrorSeverity =
            entries.firstOrNull { it.name == name } ?: ERROR
    }
}

/** 错误分类，用于列表筛选、统计与指纹分组。 */
enum class ErrorCategory(val label: String) {
    CRASH("崩溃"),
    NETWORK("网络"),
    AUTH("账号"),
    PARSE("解析"),
    STORAGE("存储"),
    DOWNLOAD("下载"),
    UI("界面"),
    UNKNOWN("未知");

    companion object {
        fun fromName(name: String?): ErrorCategory =
            entries.firstOrNull { it.name == name } ?: UNKNOWN
    }
}

/** 崩溃/错误发生前的操作轨迹：导航、网络请求、下载等关键动作。 */
data class ErrorBreadcrumb(
    val timestamp: Long,
    val category: String,
    val message: String,
)

/**
 * 一条持久化的错误报告。
 *
 * 相同指纹（[fingerprint]）的错误在合并窗口内会合并成同一条，
 * 通过 [occurrenceCount] 与 [lastTimestamp] 记录重复次数与最近发生时间，
 * 避免循环失败把本地存储刷满。
 */
data class ErrorReport(
    val id: String,
    val timestamp: Long,
    val lastTimestamp: Long = timestamp,
    val occurrenceCount: Int = 1,
    val severity: ErrorSeverity = ErrorSeverity.ERROR,
    val category: ErrorCategory = ErrorCategory.UNKNOWN,
    val source: String = "",
    val message: String = "",
    val stackTrace: String = "",
    val fingerprint: String = "",
    val appVersion: String = "",
    val versionCode: Int = 0,
    val androidVersion: String = "",
    val device: String = "",
    val networkState: String? = null,
    val extras: Map<String, String> = emptyMap(),
    val breadcrumbs: List<ErrorBreadcrumb> = emptyList(),
)

/** 应用与设备环境信息，随每条报告一起保存，导出时无需再查设备。 */
data class ErrorEnvironment(
    val appVersion: String,
    val versionCode: Int,
    val androidVersion: String,
    val device: String,
)

/** [AppError] 到错误分类的映射；取消类错误不进入报告。 */
fun AppError.toErrorCategoryOrNull(): ErrorCategory? = when (this) {
    is AppError.Network -> ErrorCategory.NETWORK
    is AppError.Auth -> ErrorCategory.AUTH
    is AppError.Parse -> ErrorCategory.PARSE
    is AppError.Storage -> ErrorCategory.STORAGE
    is AppError.Unknown -> ErrorCategory.UNKNOWN
    is AppError.Cancelled -> null
}
