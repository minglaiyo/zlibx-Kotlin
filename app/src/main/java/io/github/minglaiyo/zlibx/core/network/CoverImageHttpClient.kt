package io.github.minglaiyo.zlibx.core.network

import okhttp3.CookieJar
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * 封面加载用的 OkHttpClient：从主客户端派生。
 *
 * Coil 默认自己建一个客户端，走系统 DNS——主客户端的 DoH 防污染对封面
 * 无效，运营商污染 Z-Library 域名族的网络下会出现「接口能通、封面全挂」。
 * 派生而不是另起一个：
 * - 共用 DoH、直连设置与连接池（封面与接口同主机时直接复用已建好的连接）；
 * - 去掉业务拦截器与 Cookie：封面 URL 不带会话，也不做 429/5xx 退避重试；
 * - 每主机并发放宽到 [MAX_REQUESTS_PER_HOST]：OkHttp 默认 5，一屏封面都
 *   来自同一主机会排队（Coil 走异步请求，这个上限对它生效）。
 */
object CoverImageHttpClient {

    const val MAX_REQUESTS: Int = 64
    const val MAX_REQUESTS_PER_HOST: Int = 16

    /** 封面多为小图；读超时比接口的 30s 短，卡住的连接早点让位。 */
    const val READ_TIMEOUT_MILLIS: Long = 15_000

    fun from(mainClient: OkHttpClient): OkHttpClient = mainClient.newBuilder().apply {
        interceptors().clear()
        networkInterceptors().clear()
        cookieJar(CookieJar.NO_COOKIES)
        dispatcher(
            Dispatcher().apply {
                maxRequests = MAX_REQUESTS
                maxRequestsPerHost = MAX_REQUESTS_PER_HOST
            },
        )
        connectTimeout(NetworkConstants.CONNECT_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)
        readTimeout(READ_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)
    }.build()
}
