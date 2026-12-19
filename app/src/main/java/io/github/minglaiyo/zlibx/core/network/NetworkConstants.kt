package io.github.minglaiyo.zlibx.core.network

/**
 * 网络层常量。超时与 UA 与 Flutter 版 `createDio` 的基线一致：
 * connect 10s、send/receive 30s、桌面 Chrome UA（部分镜像与源拒绝裸 Dart/OkHttp 客户端）。
 */
object NetworkConstants {

    /** 与 Flutter 版 kDefaultUserAgent 相同的桌面 Chrome UA。 */
    const val DEFAULT_USER_AGENT: String =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) " +
            "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/125.0 " +
            "Safari/537.36"

    /**
     * 建连超时。原版 `createDio` 是 10s，但这里降到 5s：同一域名常解析出
     * 多个 Cloudflare 地址，其中一个在当前网络被阻断时，10s 会让用户对着
     * 一个死 IP 干等；5s 仍高于国内到 Cloudflare 的正常建连时间（实测
     * 1.5～3s）。
     */
    const val CONNECT_TIMEOUT_MILLIS: Long = 5_000
    const val READ_TIMEOUT_MILLIS: Long = 30_000
    const val WRITE_TIMEOUT_MILLIS: Long = 30_000

    /** 下载时 receive 不限时（阶段 3 用），这里只定义常量，不改默认客户端。 */
    const val NO_READ_TIMEOUT_MILLIS: Long = 0

    /** 5xx 的最大重试次数（不含首次请求）。 */
    const val MAX_RETRIES: Int = 3

    /** 429 限流的最大重试次数：限流窗口通常较长，重试太多次只会放大请求量。 */
    const val MAX_RATE_LIMIT_RETRIES: Int = 1
}
