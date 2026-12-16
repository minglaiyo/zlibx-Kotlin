package io.github.minglaiyo.zlibx.core.network

import android.util.Log
import io.github.minglaiyo.zlibx.core.errorreport.ErrorReporter
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.Response
import javax.inject.Inject

/** 日志输出口。生产走 [AndroidLogSink]，单测注入捕获实现。 */
fun interface LogSink {
    fun log(message: String)
}

object AndroidLogSink : LogSink {
    private const val TAG = "ZlibxNet"

    override fun log(message: String) {
        Log.d(TAG, message)
    }
}

/**
 * 日志拦截器：只记方法 / URL / 状态码 / 耗时。
 *
 * 绝不记的内容：请求头（Cookie、Authorization）、请求体、响应体。
 * URL 里疑似令牌的 query 参数（t、token、key、session 等）与 userinfo 一律打码，
 * 避免令牌随 URL 出现在日志里。
 */
class LoggingInterceptor @Inject constructor(
    private val sink: LogSink,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val startNanos = System.nanoTime()
        val response = try {
            chain.proceed(request)
        } catch (e: Exception) {
            val elapsedMillis = (System.nanoTime() - startNanos) / 1_000_000
            // 失败行只记异常类名，不记异常消息（消息里可能带 URL）。
            val line = "${request.method} ${sanitizeUrl(request.url)} -> " +
                "failed after ${elapsedMillis}ms: ${e.javaClass.simpleName}"
            sink.log(line)
            ErrorReporter.global?.breadcrumb("net", line)
            throw e
        }
        val elapsedMillis = (System.nanoTime() - startNanos) / 1_000_000
        val line = "${request.method} ${sanitizeUrl(request.url)} -> " +
            "${response.code} in ${elapsedMillis}ms"
        sink.log(line)
        ErrorReporter.global?.breadcrumb("net", line)
        return response
    }

    companion object {

        /** 令牌类 query 参数名（小写比较），值一律打码。 */
        private val SENSITIVE_QUERY_PARAMS = setOf(
            "t",
            "token",
            "access_token",
            "refresh_token",
            "key",
            "api_key",
            "apikey",
            "session",
            "sessionid",
            "auth",
        )

        /** 去掉 userinfo、打码令牌类 query 参数；其余部分原样保留。 */
        fun sanitizeUrl(url: HttpUrl): String {
            val builder = url.newBuilder()
            if (url.username.isNotEmpty()) builder.username("***")
            if (url.password.isNotEmpty()) builder.password("***")
            for (name in url.queryParameterNames) {
                if (name.lowercase() in SENSITIVE_QUERY_PARAMS) {
                    builder.setQueryParameter(name, "***")
                }
            }
            return builder.build().toString()
        }
    }
}
