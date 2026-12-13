package io.github.minglaiyo.zlibx.core.network

import okhttp3.CookieJar
import okhttp3.Dns
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * OkHttpClient 的唯一装配入口（生产与单测共用）。
 *
 * 拦截器顺序：Header（补默认头）→ Retry（429/5xx 退避重试）→
 * Logging（每次尝试都记一行）→ DiamWall（阶段 1 直通，后续阶段填挑战求解）。
 * 超时默认值与 Flutter 版 `createDio` 基线一致：connect 10s、read/write 30s。
 * [dns] 默认系统解析（单测/localhost 场景），生产传 [DohDns] 绕过 DNS 污染。
 */
object OkHttpClientFactory {

    fun create(
        cookieJar: CookieJar,
        headerInterceptor: Interceptor,
        retryInterceptor: Interceptor,
        loggingInterceptor: Interceptor,
        diamWallInterceptor: Interceptor,
        dns: Dns = Dns.SYSTEM,
        connectTimeoutMillis: Long = NetworkConstants.CONNECT_TIMEOUT_MILLIS,
        readTimeoutMillis: Long = NetworkConstants.READ_TIMEOUT_MILLIS,
        writeTimeoutMillis: Long = NetworkConstants.WRITE_TIMEOUT_MILLIS,
    ): OkHttpClient = OkHttpClient.Builder()
        .dns(dns)
        .connectTimeout(connectTimeoutMillis, TimeUnit.MILLISECONDS)
        .readTimeout(readTimeoutMillis, TimeUnit.MILLISECONDS)
        .writeTimeout(writeTimeoutMillis, TimeUnit.MILLISECONDS)
        .cookieJar(cookieJar)
        .addInterceptor(headerInterceptor)
        .addInterceptor(retryInterceptor)
        .addInterceptor(loggingInterceptor)
        .addInterceptor(diamWallInterceptor)
        .build()
}
