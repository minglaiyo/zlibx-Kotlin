package io.github.minglaiyo.zlibx.core.auth

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 会话的单例管家：热内存快照 + 「会话 Cookie 发给谁」的判定。
 *
 * - 快照在单例创建时从 [SessionStore] 一次性加载（DataStore 读一次，
 *   之后拦截器同步读 `@Volatile`，不做 IO）。
 * - Cookie 只发给**当前主镜像域名**（对齐 Flutter 版：会话 Cookie 只
 *   走自己的域，跨域 CDN 链接不带）。主镜像会随域名故障转移变化，
 *   这里订阅 baseUrl 流维护 `@Volatile` 当前 host；镜像族共享同一套
 *   账号体系，换域后 Cookie 照发（与 Flutter 版「Cookie 一直发给
 *   _base」行为一致）。
 */
@Singleton
class SessionManager @Inject constructor(
    private val sessionStore: SessionStore,
    private val baseUrlRepository: io.github.minglaiyo.zlibx.core.network.BaseUrlRepository,
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var snapshot: SessionSnapshot?

    @Volatile
    private var currentBaseHost: String? = null

    init {
        // 单例创建时阻塞读一次：拦截器在 OkHttp 线程上同步取值，不能等流。
        snapshot = runBlocking { sessionStore.session.first() }
        // 当前主镜像 host 同步预置一份（拦截器注入判定依赖它，不能有竞态窗口），
        // 之后订阅流跟随域名故障转移更新。
        currentBaseHost = runBlocking { baseUrlRepository.baseUrl.first() }
            ?.let { it.toHttpUrlOrNull()?.host }
        scope.launch {
            baseUrlRepository.baseUrl.collect { base ->
                currentBaseHost = base.toHttpUrlOrNull()?.host
            }
        }
    }

    /** 当前会话快照（未登录为 null）。 */
    fun current(): SessionSnapshot? = snapshot

    /** 会话状态流（UI 观察登录态）。 */
    val sessionFlow: Flow<SessionSnapshot?> = sessionStore.session

    /**
     * 给 [url] 所在请求组装 Cookie 头：会话有效且 url 与当前主镜像
     * 同域时返回 `remix_userid=..; remix_userkey=..`，否则 null。
     */
    fun cookieHeaderFor(url: HttpUrl): String? {
        val session = snapshot ?: return null
        if (!session.isValid) return null
        if (url.host != currentBaseHost) return null
        return "remix_userid=${session.userId}; remix_userkey=${session.userKey}"
    }

    /**
     * 探针：返回会话注入判定现场的单行摘要（不出敏感凭据）。
     * `sess=none|invalid|uid=后4位`、`base=当前线路域`、`req=请求域`。
     * 仅在 cookieHeaderFor 返回 null 时由拦截器附加，随 403 错误信息
     * 回显到 UI，用于区分「没登录」「凭据残缺」「域名不匹配」三种情况。
     */
    fun probeState(url: HttpUrl): String {
        val session = snapshot
        val sess = when {
            session == null -> "none"
            !session.isValid -> "invalid"
            else -> "uid=${session.userId.takeLast(4)}"
        }
        return "sess=$sess;base=${currentBaseHost ?: "?"};req=${url.host}"
    }

    /** 登录成功后写内存快照并落盘；传 null 即登出。 */
    suspend fun update(session: SessionSnapshot?) {
        snapshot = session?.takeIf { it.isValid }
        sessionStore.save(snapshot)
    }
}
