package io.github.minglaiyo.zlibx.core.errorreport

/**
 * 内存级操作轨迹环形缓冲区：记录崩溃/错误发生前的关键动作
 * （页面切换、网络请求结果、下载状态变化等），随错误报告一起落盘。
 *
 * 线程安全；只保留最近 [maxSize] 条，写入前统一脱敏与截断。
 */
class BreadcrumbBuffer(
    private val maxSize: Int = DEFAULT_MAX_SIZE,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {

    private val items = ArrayDeque<ErrorBreadcrumb>()

    fun add(category: String, message: String) {
        val cleanMessage = ErrorSanitizer.sanitize(message, ErrorSanitizer.MAX_BREADCRUMB_LENGTH)
        if (cleanMessage.isBlank()) return
        val cleanCategory = ErrorSanitizer.sanitize(category, 24).ifBlank { "event" }
        synchronized(items) {
            items.addLast(
                ErrorBreadcrumb(
                    timestamp = clock(),
                    category = cleanCategory,
                    message = cleanMessage,
                ),
            )
            while (items.size > maxSize) {
                items.removeFirst()
            }
        }
    }

    fun snapshot(): List<ErrorBreadcrumb> = synchronized(items) { items.toList() }

    fun clear() {
        synchronized(items) { items.clear() }
    }

    companion object {
        const val DEFAULT_MAX_SIZE: Int = 60
    }
}
