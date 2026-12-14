package io.github.minglaiyo.zlibx.core.network

import okhttp3.CookieJar
import okhttp3.Dns
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * OkHttpClient 的唯一装配入口（生产与单测共用）。
 *
 * 拦截器顺序：Header（补默认头）→ Session（登录会话 Cookie，同域注入）→
 * Retry（429/5xx 退避重试）→ Logging（每次尝试都记一行）→
 * DiamWall（阶段 1 直通，后续阶段填挑战求解）。
 * 超时默认值与 Flutter 版 `createDio` 基线一致：connect 10s、read/write 30s。
 * [dns] 默认系统解析（单测/localhost 场景），生产传 [DohDns] 绕过 DNS 污染。
 */
object OkHttpClientFactory {

    fun create(
        cookieJar: CookieJar,
        headerInterceptor: Interceptor,
        sessionCookieInterceptor: Interceptor,
        retryInterceptor: Interceptor,
        loggingInterceptor: Interceptor,
        diamWallInterceptor: Interceptor,
        dns: Dns = Dns.SYSTEM,
        connectTimeoutMillis: Long = NetworkConstants.CONNECT_TIMEOUT_MILLIS,
        readTimeoutMillis: Long = NetworkConstants.READ_TIMEOUT_MILLIS,
        writeTimeoutMillis: Long = NetworkConstants.WRITE_TIMEOUT_MILLIS,
    ): OkHttpClient = OkHttpClient.Builder()
        .dns(dns)
        // 与 Flutter 版对齐：Dart 的 HttpClient 默认 DIRECT，不读 Android 的
        // WLAN HTTP 代理；OkHttp 默认走 ProxySelector.getDefault()。设备上残留
        // 一个失效的代理（如 127.0.0.1:7890 已退出）时，OkHttp 会把**所有**
        // 请求（含 DoH 的 bootstrap 连接）送进黑洞，而原版照常直连——这正是
        // 「原版能搜、Kotlin 版全灭」的一种典型差异。这里显式直连。
        .proxy(java.net.Proxy.NO_PROXY)
        .connectTimeout(connectTimeoutMillis, TimeUnit.MILLISECONDS)
        .readTimeout(readTimeoutMillis, TimeUnit.MILLISECONDS)
        .writeTimeout(writeTimeoutMillis, TimeUnit.MILLISECONDS)
        .cookieJar(cookieJar)
        .addInterceptor(headerInterceptor)
        .addInterceptor(sessionCookieInterceptor)
        .addInterceptor(retryInterceptor)
        .addInterceptor(loggingInterceptor)
        .addInterceptor(diamWallInterceptor)
        .build()
}
