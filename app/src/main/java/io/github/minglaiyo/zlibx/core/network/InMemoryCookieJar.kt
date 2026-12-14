package io.github.minglaiyo.zlibx.core.network

import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import javax.inject.Inject

/**
 * 内存 CookieJar，**会话感知**。
 *
 * 接口保持干净：调用方只依赖 [CookieJar]。Cookie 绝不进日志（见
 * [LoggingInterceptor]）；过期 Cookie 在读/写时丢弃。
 *
 * 为什么 jar 必须感知会话：OkHttp 桥接层（BridgeInterceptor）在
 * `loadForRequest` 非空时会无条件用 jar 的 Cookie **覆盖**应用拦截器
 * 手工设置的 Cookie 头（okhttp 4.12 无判空）。jar 只存内存，进程重启
 * 后 remix Cookie 丢失，而 cf_clearance 等其它 Cookie 一出现，会话头
 * 就被整体顶掉——设备上表现为服务端 "Please login"。因此 remix
 * 会话在这里以 [SessionManager] 快照为权威注入（同名 jar Cookie 让位）。
 */
class InMemoryCookieJar @Inject constructor(
    private val sessionManager: io.github.minglaiyo.zlibx.core.auth.SessionManager,
) : CookieJar {

    private val lock = Any()

    /** 按 host 分桶；同一个 Cookie（name + domain + path）后来者覆盖先者。 */
    private val store: MutableMap<String, MutableList<Cookie>> = mutableMapOf()

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (cookies.isEmpty()) return
        val now = System.currentTimeMillis()
        synchronized(lock) {
            val bucket = store.getOrPut(url.host) { mutableListOf() }
            for (cookie in cookies) {
                bucket.removeAll {
                    it.name == cookie.name &&
                        it.domain == cookie.domain &&
                        it.path == cookie.path
                }
                // 已过期的持久化 Cookie 直接丢弃；会话 Cookie（persistent=false）保留。
                if (cookie.persistent && cookie.expiresAt <= now) continue
                bucket.add(cookie)
            }
            if (bucket.isEmpty()) store.remove(url.host)
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val now = System.currentTimeMillis()
        val base = synchronized(lock) {
            pruneExpiredLocked(now)
            store.values.flatten().filter { cookie ->
                (!cookie.persistent || cookie.expiresAt > now) && cookie.matches(url)
            }
        }
        // 会话快照是权威：remix_* 一律取快照（jar 里的同名旧值让位），
        // 避免桥接层覆盖掉会话后服务端 "Please login"。
        val sessionCookies = sessionManager.sessionCookiesFor(url)
        if (sessionCookies == null) return base
        val sessionNames = setOf("remix_userid", "remix_userkey")
        return base.filter { it.name !in sessionNames } + sessionCookies
    }

    /** 清空全部 Cookie（退出登录/切账号时用）。 */
    fun clear() {
        synchronized(lock) { store.clear() }
    }

    private fun pruneExpiredLocked(now: Long) {
        val iterator = store.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            entry.value.removeAll { it.persistent && it.expiresAt <= now }
            if (entry.value.isEmpty()) iterator.remove()
        }
    }
}
