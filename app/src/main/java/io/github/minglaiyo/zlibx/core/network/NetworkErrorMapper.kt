package io.github.minglaiyo.zlibx.core.network

import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.AppErrors
import okhttp3.Response

/**
 * 网络错误映射的唯一入口：OkHttp/IO 异常与 HTTP 状态 → 现有 [AppError]。
 *
 * 规则（与 [AppErrors] 一致，这里只做网络层的集中调用点）：
 * - HTTP 状态：401/403 → Auth，408 → 超时，429 → 限流，5xx → 服务端，4xx → 客户端。
 * - 传输异常：SocketTimeout → 超时，UnknownHost → 无路由（无网络），SSL → TLS，
 *   其余 IOException → IO；调用方须先处理 CancellationException（直接向上抛）。
 * - 解析失败：[AppError.Parse]，不重试，原始异常只留在 cause 里，不抛给 UI。
 */
object NetworkErrorMapper {

    /** 非 2xx 响应 → AppError。 */
    fun fromResponse(response: Response): AppError = AppErrors.fromHttp(response.code)

    /** 传输异常 → AppError。 */
    fun fromThrowable(t: Throwable): AppError = AppErrors.fromThrowable(t)

    /** 解析阶段抛出的异常 → AppError.Parse（detail 不含响应原文，避免敏感内容外泄）。 */
    fun parseError(cause: Throwable? = null): AppError =
        AppError.Parse(detail = "response parse failed", cause = cause)
}
