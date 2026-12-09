package io.github.minglaiyo.zlibx.core.network

import okhttp3.Interceptor
import okhttp3.Response
import javax.inject.Inject

/**
 * 默认请求头拦截器：补桌面 Chrome UA（与 Flutter 版 kDefaultUserAgent 一致）与 Accept。
 * 请求自带的头优先，不覆盖调用方显式设置的头。
 */
class HeaderInterceptor @Inject constructor() : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val builder = request.newBuilder()
        if (request.header("User-Agent") == null) {
            builder.header("User-Agent", NetworkConstants.DEFAULT_USER_AGENT)
        }
        if (request.header("Accept") == null) {
            builder.header("Accept", "application/json, text/html, */*;q=0.8")
        }
        return chain.proceed(builder.build())
    }
}
