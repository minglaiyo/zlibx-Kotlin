package io.github.minglaiyo.zlibx.core.common

import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/**
 * 全应用统一的错误类型。
 *
 * 设计约束：
 * 1. 网络错误必须区分「HTTP 状态码」与「业务语义」，不能一律当 IOException；
 * 2. 每个错误都要能回答一个问题：这次失败值不值得自动重试；
 * 3. UI 只消费这里定义的分类，不解析异常字符串。
 */
sealed interface AppError {

    /** 该错误是否允许自动重试。非幂等操作（登录、创建下载任务）仍需自行限制。 */
    val retryable: Boolean

    data class Network(
        val kind: NetworkKind,
        val httpCode: Int? = null,
        val cause: Throwable? = null,
        /**
         * 服务端给出的原因（下载额度用尽、需要登录等）。可空：大多数
         * 错误只有传输层语义；UI 优先显示它，缺省再按 kind 出通用文案。
         */
        val message: String? = null,
    ) : AppError {
        override val retryable: Boolean get() = kind.retryable
    }

    data class Parse(
        val detail: String? = null,
        val cause: Throwable? = null,
    ) : AppError {
        override val retryable: Boolean = false
    }

    data class Auth(
        val kind: AuthKind,
        val cause: Throwable? = null,
        /**
         * 服务端给出的拒绝原因（如 "wrong email or password"）。可空：
         * UI 优先显示它，缺省再按 kind 出通用文案。
         */
        val message: String? = null,
    ) : AppError {
        override val retryable: Boolean get() = kind.retryable
    }

    data class Storage(
        val kind: StorageKind,
        val cause: Throwable? = null,
    ) : AppError {
        override val retryable: Boolean get() = kind.retryable
    }

    data class Cancelled(val cause: Throwable? = null) : AppError {
        override val retryable: Boolean = false
    }

    data class Unknown(val cause: Throwable? = null) : AppError {
        override val retryable: Boolean = false
    }
}

enum class NetworkKind(val retryable: Boolean) {
    TIMEOUT(true),
    NO_ROUTE(true),
    IO(true),
    TLS(false),
    SERVER(true),
    RATE_LIMITED(true),

    /** 4xx：请求本身有问题，重试没有意义。 */
    CLIENT(false),
    UNEXPECTED(false),
}

enum class AuthKind(val retryable: Boolean) {
    SESSION_EXPIRED(false),
    CHALLENGE_REQUIRED(false),
    INVALID_CREDENTIALS(false),
    FORBIDDEN(false),
}

enum class StorageKind(val retryable: Boolean) {
    NO_SPACE(false),
    PERMISSION_DENIED(false),
    NAME_CONFLICT(true),
    IO(false),
}

/** 已分类错误的载体，便于在 Repository 内部统一抛出与捕获。 */
class AppErrorException(val error: AppError) : Exception(error.toString(), error.causeOrNull())

private fun AppError.causeOrNull(): Throwable?
    = when (this) {
        is AppError.Network -> cause
        is AppError.Parse -> cause
        is AppError.Auth -> cause
        is AppError.Storage -> cause
        is AppError.Cancelled -> cause
        is AppError.Unknown -> cause
    }

object AppErrors {

    /** HTTP 状态码到错误分类的唯一入口，避免各客户端各写一套 when。 */
    fun fromHttp(code: Int): AppError = when (code) {
        401 -> AppError.Auth(AuthKind.SESSION_EXPIRED)
        403 -> AppError.Auth(AuthKind.FORBIDDEN)
        408 -> AppError.Network(NetworkKind.TIMEOUT, code)
        429 -> AppError.Network(NetworkKind.RATE_LIMITED, code)
        in 500..599 -> AppError.Network(NetworkKind.SERVER, code)
        in 400..499 -> AppError.Network(NetworkKind.CLIENT, code)
        else -> AppError.Network(NetworkKind.UNEXPECTED, code)
    }

    /** 异常到错误分类的唯一入口。调用方应先判断 CancellationException 并直接向上抛。 */
    fun fromThrowable(t: Throwable): AppError = when (t) {
        is AppErrorException -> t.error
        is SocketTimeoutException -> AppError.Network(NetworkKind.TIMEOUT, cause = t)
        is UnknownHostException -> AppError.Network(NetworkKind.NO_ROUTE, cause = t)
        is SSLException -> AppError.Network(NetworkKind.TLS, cause = t)
        is IOException -> AppError.Network(NetworkKind.IO, cause = t)
        else -> AppError.Unknown(t)
    }
}
