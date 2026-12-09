package io.github.minglaiyo.zlibx.core.network

import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import javax.inject.Inject

/**
 * 内存 CookieJar。
 *
 * 接口保持干净：阶段 4 会换成加密持久化实现，调用方只依赖 [CookieJar]。
 * Cookie 绝不进日志（见 [LoggingInterceptor]）；过期 Cookie 在读/写时丢弃。
 */
class InMemoryCookieJar @Inject constructor() : CookieJar {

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
        synchronized(lock) {
            pruneExpiredLocked(now)
            return store.values.flatten().filter { cookie ->
                (!cookie.persistent || cookie.expiresAt > now) && cookie.matches(url)
            }
        }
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
