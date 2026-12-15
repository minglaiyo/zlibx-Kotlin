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

    /** 非 2xx 响应 → AppError。[errorBody] 是状态码非 2xx 时的响应体
     *  （截断后的原文）：eapi 的拒绝（403 + `{"success":0,"error":...}`）
     *  语义全在 body 里，状态码只有一半信息——把它解析出来挂在
     *  [AppError.Network.message] / [AppError.Auth.message] 上，UI 与
     *  诊断才有服务端原文可看。 */
    fun fromResponse(response: Response, errorBody: String? = null): AppError {
        val base = AppErrors.fromHttp(response.code)
        val serverMessage = serverErrorMessage(errorBody)
        // 探针：会话 Cookie 未注入时的判定现场（sess/base/req），
        // 与服务端原文一起回显，区分「没登录」「凭据残缺」「域名不匹配」。
        val probe = response.header(io.github.minglaiyo.zlibx.core.auth.SessionCookieInterceptor.HEADER_PROBE)
        val combined = listOfNotNull(serverMessage, probe?.let { "[$it]" })
            .joinToString(" ")
            .ifEmpty { return base }
        return when (base) {
            is AppError.Auth -> base.copy(message = combined)
            is AppError.Network -> base.copy(message = combined)
            else -> base
        }
    }

    /** JSON 错误体里剥 `error` / `message` 字段；非 JSON/空体返回 null。 */
    fun serverErrorMessage(body: String?): String? {
        val raw = body?.trim().takeUnless { it.isNullOrEmpty() } ?: return null
        val json = runCatching { org.json.JSONObject(raw) }.getOrNull() ?: return null
        return listOf("error", "message").firstNotNullOfOrNull { key ->
            (json.opt(key) as? String)?.takeIf { it.isNotBlank() }
        }
    }

    /** 传输异常 → AppError。 */
    fun fromThrowable(t: Throwable): AppError = AppErrors.fromThrowable(t)

    /** 解析阶段抛出的异常 → AppError.Parse（detail 不含响应原文，避免敏感内容外泄）。 */
    fun parseError(cause: Throwable? = null): AppError =
        AppError.Parse(detail = "response parse failed", cause = cause)

    /** HTTP 状态码 + 已读的响应体 → AppError（getHtml 的 503 挑战页路径用）。 */
    fun fromHttpStatus(code: Int, errorBody: String? = null): AppError {
        val base = AppErrors.fromHttp(code)
        val serverMessage = serverErrorMessage(errorBody)
        return when (base) {
            is AppError.Auth -> if (serverMessage != null) base.copy(message = serverMessage) else base
            is AppError.Network -> if (serverMessage != null) base.copy(message = serverMessage) else base
            else -> base
        }
    }

    /** 浏览器验证墙（PoW 求解失败或重放仍被墙）→ CLIENT 错，UI 给重试。 */
    fun wallError(): AppError =
        AppError.Network(
            io.github.minglaiyo.zlibx.core.common.NetworkKind.CLIENT,
            message = "browser check page",
        )
}
