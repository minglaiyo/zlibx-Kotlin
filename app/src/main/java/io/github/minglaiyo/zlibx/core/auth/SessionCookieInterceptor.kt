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
        val cookie = sessionManager.cookieHeaderFor(request.url)
        if (cookie == null) {
            // 探针：本该带会话的 eapi 请求没注入 Cookie 时，把注入判定的
            // 现场（有无会话/线路域/请求域）打到标记头里；服务端会忽略
            // 未知头，NetworkErrorMapper 在非 2xx 时读出来拼进错误信息，
            // 设备上就能直接看到「为什么没带上 Cookie」。
            val probe = if (request.url.encodedPath.startsWith("/eapi/")) {
                sessionManager.probeState(request.url)
            } else {
                null
            }
            val builder = request.newBuilder()
            if (probe != null) builder.header(HEADER_PROBE, probe)
            return chain.proceed(builder.build())
        }
        return chain.proceed(request.newBuilder().header("Cookie", cookie).build())
    }

    companion object {
        /** 请求自带此头时跳过会话注入（探测/测速不发凭据）。 */
        const val HEADER_NO_SESSION: String = "X-Zlibx-No-Session"

        /** 会话注入判定现场的探针头（仅在跳过注入时对 /eapi/ 请求附加）。 */
        const val HEADER_PROBE: String = "X-Zlibx-Sess-Probe"
    }
}
