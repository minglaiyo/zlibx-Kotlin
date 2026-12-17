package io.github.minglaiyo.zlibx.core.errorreport

import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.AppErrorException
import io.github.minglaiyo.zlibx.core.common.AppErrors
import io.github.minglaiyo.zlibx.core.common.toDiagnosticText
import kotlinx.coroutines.CoroutineExceptionHandler
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 应用级错误报告入口。
 *
 * 覆盖三类来源：
 * 1. **崩溃**：通过 [installCrashHandler] 接管线程未捕获异常，同步落盘后
 *    再交还给系统默认处理器（系统仍会弹崩溃提示并结束进程）；
 * 2. **非致命错误**：[reportError] 接收统一分类的 [AppError]（网络、解析、
 *    账号、存储），[reportThrowable] 接收任意异常，如后台预热、下载失败；
 * 3. **协程异常**：[coroutineExceptionHandler] 给自建作用域兜底。
 *
 * 每次上报都会带上版本/设备环境、最近网络状态与内存中的操作轨迹，
 * 并在落盘前统一脱敏。上报自身的任何异常都被吞掉——报告系统不能
 * 成为新的崩溃源。
 */
class ErrorReporter(
    private val store: ErrorReportStore,
    private val breadcrumbs: BreadcrumbBuffer,
    private val environment: ErrorEnvironment,
    private val networkSummary: () -> String? = { null },
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val logger: (String) -> Unit = {},
) {

    private val crashHandlerInstalled = AtomicBoolean(false)
    private val handlingCrash = AtomicBoolean(false)

    /** 记录一条操作轨迹（导航、网络、下载等关键动作）。 */
    fun breadcrumb(category: String, message: String) {
        runCatching { breadcrumbs.add(category, message) }
    }

    fun listReports(): List<ErrorReport> = runCatching { store.all() }.getOrDefault(emptyList())

    fun reportCount(): Int = runCatching { store.count() }.getOrDefault(0)

    fun deleteReport(id: String) {
        runCatching { store.delete(id) }
    }

    fun clearReports() {
        runCatching { store.clear() }
    }

    /**
     * 上报任意异常。默认按异常类型自动归类；[ErrorCategory.CRASH] 用于
     * 未捕获异常（由 [installCrashHandler] 自动传入）。
     */
    fun reportThrowable(
        throwable: Throwable,
        source: String,
        category: ErrorCategory = categorize(throwable),
        severity: ErrorSeverity = ErrorSeverity.ERROR,
        extras: Map<String, String> = emptyMap(),
    ): ErrorReport? = runCatching {
        val now = clock()
        val message = ErrorSanitizer.sanitize(
            throwable.message?.takeIf { it.isNotBlank() } ?: throwable.javaClass.name,
            ErrorSanitizer.MAX_MESSAGE_LENGTH,
        )
        val stack = ErrorSanitizer.sanitize(
            throwable.stackTraceToString(),
            ErrorSanitizer.MAX_TEXT_LENGTH,
        )
        val report = buildReport(
            now = now,
            severity = severity,
            category = category,
            source = source,
            message = message,
            stackTrace = stack,
            fingerprint = ErrorFingerprint.compute(category, source, throwable, message),
            extras = extras,
        )
        val stored = store.record(report)
        logger("${stored.severity.name} ${stored.category.name} ${stored.source}: " +
            "${stored.message} (x${stored.occurrenceCount})")
        stored
    }.getOrNull()

    /** 上报统一分类的 [AppError]；[AppError.Cancelled] 是正常取消，不记录。 */
    fun reportError(
        error: AppError,
        source: String,
        extras: Map<String, String> = emptyMap(),
    ): ErrorReport? {
        val category = error.toErrorCategoryOrNull() ?: return null
        return runCatching {
            val now = clock()
            val diagnostic = error.toDiagnosticText()
            val message = ErrorSanitizer.sanitize(diagnostic, ErrorSanitizer.MAX_MESSAGE_LENGTH)
            val cause = when (error) {
                is AppError.Network -> error.cause
                is AppError.Auth -> error.cause
                is AppError.Parse -> error.cause
                is AppError.Storage -> error.cause
                is AppError.Unknown -> error.cause
                is AppError.Cancelled -> null
            }
            val stack = cause?.let {
                ErrorSanitizer.sanitize(it.stackTraceToString(), ErrorSanitizer.MAX_TEXT_LENGTH)
            } ?: "AppError: $diagnostic"
            val report = buildReport(
                now = now,
                severity = ErrorSeverity.ERROR,
                category = category,
                source = source,
                message = message,
                stackTrace = stack,
                fingerprint = ErrorFingerprint.compute(category, source, cause, diagnostic),
                extras = extras,
            )
            val stored = store.record(report)
            logger("${stored.severity.name} ${stored.category.name} ${stored.source}: " +
                "${stored.message} (x${stored.occurrenceCount})")
            stored
        }.getOrNull()
    }

    /** 上报一段明确的错误描述（无异常对象，例如业务校验失败或状态异常）。 */
    fun reportMessage(
        message: String,
        source: String,
        category: ErrorCategory = ErrorCategory.UNKNOWN,
        severity: ErrorSeverity = ErrorSeverity.ERROR,
        extras: Map<String, String> = emptyMap(),
    ): ErrorReport? = runCatching {
        val now = clock()
        val clean = ErrorSanitizer.sanitize(message, ErrorSanitizer.MAX_MESSAGE_LENGTH)
        val report = buildReport(
            now = now,
            severity = severity,
            category = category,
            source = source,
            message = clean,
            stackTrace = "",
            fingerprint = ErrorFingerprint.compute(category, source, null, message),
            extras = extras,
        )
        val stored = store.record(report)
        logger("${stored.severity.name} ${stored.category.name} ${stored.source}: " +
            "${stored.message} (x${stored.occurrenceCount})")
        stored
    }.getOrNull()

    /**
     * 安装全局未捕获异常处理器：崩溃时同步写入一条 FATAL 报告，再交还给
     * 安装前的处理器（保持系统原有的崩溃处理行为）。可重复调用，只生效一次。
     */
    fun installCrashHandler() {
        if (!crashHandlerInstalled.compareAndSet(false, true)) return
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            if (handlingCrash.compareAndSet(false, true)) {
                runCatching {
                    breadcrumbs.add("crash", "线程 ${thread.name} 抛出未捕获异常：${throwable.javaClass.name}")
                    reportThrowable(
                        throwable = throwable,
                        source = "uncaught:${thread.name}",
                        category = ErrorCategory.CRASH,
                        severity = ErrorSeverity.FATAL,
                        extras = mapOf("thread" to thread.name),
                    )
                }
            }
            if (previous != null) {
                previous.uncaughtException(thread, throwable)
            } else {
                throwable.printStackTrace()
            }
        }
    }

    /** 无所有者的协程作用域兜底：异常不再静默消失，而是进入错误报告。 */
    fun coroutineExceptionHandler(source: String): CoroutineExceptionHandler =
        CoroutineExceptionHandler { _, throwable ->
            reportThrowable(throwable, source = source)
        }

    private fun buildReport(
        now: Long,
        severity: ErrorSeverity,
        category: ErrorCategory,
        source: String,
        message: String,
        stackTrace: String,
        fingerprint: String,
        extras: Map<String, String>,
    ): ErrorReport = ErrorReport(
        id = UUID.randomUUID().toString(),
        timestamp = now,
        lastTimestamp = now,
        severity = severity,
        category = category,
        source = ErrorSanitizer.sanitize(source, 120),
        message = message,
        stackTrace = stackTrace,
        fingerprint = fingerprint,
        appVersion = environment.appVersion,
        versionCode = environment.versionCode,
        androidVersion = environment.androidVersion,
        device = environment.device,
        networkState = runCatching { networkSummary() }.getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?.let { ErrorSanitizer.sanitize(it, 200) },
        extras = ErrorSanitizer.sanitizeExtras(extras),
        breadcrumbs = breadcrumbs.snapshot(),
    )

    companion object {
        /**
         * 全局实例：供无法注入的调用点（Compose 导航监听、OkHttp 拦截器、
         * 线程级崩溃处理器）使用；由 Hilt 模块创建后注册，单测中为 null。
         */
        @Volatile
        var global: ErrorReporter? = null
            private set

        fun installGlobal(reporter: ErrorReporter) {
            global = reporter
        }

        internal fun categorize(throwable: Throwable): ErrorCategory = when (throwable) {
            is AppErrorException -> throwable.error.toErrorCategoryOrNull() ?: ErrorCategory.UNKNOWN
            else -> when (AppErrors.fromThrowable(throwable)) {
                is AppError.Network -> ErrorCategory.NETWORK
                is AppError.Parse -> ErrorCategory.PARSE
                is AppError.Auth -> ErrorCategory.AUTH
                is AppError.Storage -> ErrorCategory.STORAGE
                else -> ErrorCategory.UNKNOWN
            }
        }
    }
}
