package io.github.minglaiyo.zlibx.core.auth

import okhttp3.Interceptor
import okhttp3.Response
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 会话 Cookie 拦截器：登录后把 `remix_userid` / `remix_userkey` 发给
 * 当前主镜像（判定在 [SessionManager.cookieHeaderFor]，跨域 CDN 请求
 * 与探测请求不带）。
 *
 * 探测等「不许带凭据」的请求在构建时加 `X-Zlibx-No-Session: 1` 头，
 * 这里识别后剥掉该标记头并直通。
 */
@Singleton
class SessionCookieInterceptor @Inject constructor(
    private val sessionManager: SessionManager,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (request.header(HEADER_NO_SESSION) != null) {
            return chain.proceed(request.newBuilder().removeHeader(HEADER_NO_SESSION).build())
        }
        if (request.header("Cookie") != null) {
            // 调用方显式设置的 Cookie 优先（如登录请求、手动会话重放）。
            return chain.proceed(request)
        }
        val cookie = sessionManager.cookieHeaderFor(request.url) ?: return chain.proceed(request)
        return chain.proceed(request.newBuilder().header("Cookie", cookie).build())
    }

    companion object {
        /** 请求自带此头时跳过会话注入（探测/测速不发凭据）。 */
        const val HEADER_NO_SESSION: String = "X-Zlibx-No-Session"
    }
}
