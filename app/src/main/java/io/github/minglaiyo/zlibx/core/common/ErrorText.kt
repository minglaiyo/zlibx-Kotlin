package io.github.minglaiyo.zlibx.core.common

/**
 * 错误明文化（测试版约定）：任何失败态都必须把「错误类型 + 服务端原文 +
 * HTTP 状态码」直观显示出来，用户截图即可定位问题，不允许只剩一句
 * 笼统的"加载失败"。
 *
 * - [toDiagnosticText]：单一事实来源，把 [AppError] 展开成一行诊断文本；
 * - [userFacingText]：业务场景前缀 + 诊断（如"评论加载失败：网络超时"）。
 */
fun AppError.toDiagnosticText(): String = when (this) {
    is AppError.Network -> listOfNotNull(
        networkKindLabel(kind),
        message?.takeIf { it.isNotBlank() },
        httpCode?.let { "HTTP $it" },
    ).joinToString(" · ").ifEmpty { "未知网络错误" }

    is AppError.Auth -> listOfNotNull(
        authKindLabel(kind),
        message?.takeIf { it.isNotBlank() },
    ).joinToString(" · ")

    is AppError.Parse -> "响应解析失败" +
        (detail?.takeIf { it.isNotBlank() }?.let { "（$it）" } ?: "")

    is AppError.Storage -> storageKindLabel(kind) +
        (cause?.let { "（${it.javaClass.simpleName}）" } ?: "")

    is AppError.Cancelled -> "操作已取消"
    is AppError.Unknown -> "未知错误" +
        (cause?.let { "（${it.javaClass.simpleName}）" } ?: "")
}

/** 业务前缀 + 明文诊断。 */
fun AppError.userFacingText(fallback: String): String =
    "$fallback：${toDiagnosticText()}"

fun networkKindLabel(kind: NetworkKind): String = when (kind) {
    NetworkKind.TIMEOUT -> "网络超时"
    NetworkKind.NO_ROUTE -> "无法连接（DNS 污染或断网）"
    NetworkKind.IO -> "连接中断"
    NetworkKind.TLS -> "TLS 握手失败"
    NetworkKind.SERVER -> "线路服务端错误"
    NetworkKind.RATE_LIMITED -> "请求被限流"
    NetworkKind.CLIENT -> "站点拒绝"
    NetworkKind.UNEXPECTED -> "未知网络错误"
}

fun authKindLabel(kind: AuthKind): String = when (kind) {
    AuthKind.SESSION_EXPIRED -> "登录会话已过期"
    AuthKind.CHALLENGE_REQUIRED -> "需要通过站点验证"
    AuthKind.INVALID_CREDENTIALS -> "凭据无效"
    AuthKind.FORBIDDEN -> "访问被拒绝"
}

private fun storageKindLabel(kind: StorageKind): String = when (kind) {
    StorageKind.NO_SPACE -> "存储空间不足"
    StorageKind.PERMISSION_DENIED -> "没有存储权限"
    StorageKind.NAME_CONFLICT -> "文件名冲突"
    StorageKind.IO -> "存储读写失败"
}
