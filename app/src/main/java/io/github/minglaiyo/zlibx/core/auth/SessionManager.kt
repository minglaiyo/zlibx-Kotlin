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
        // 多账号兼容：老版本只有单个活动会话（accounts 为空）时，把当前
        // 会话种进账号列表，保证升级用户立即可用「切换账号」。
        // 必须与上面的加载同序（runBlocking 构造期完成）：若放 scope.launch，
        // 「查空→写入」之间用户的 update/switchTo 可能插入，种子会用旧快照
        // 覆盖掉整个账号列表（真实覆盖 bug，全量测试下必现抖动）。
        runBlocking {
            if (sessionStore.accounts.first().isEmpty()) {
                snapshot?.let { current -> sessionStore.saveAccounts(listOf(current)) }
            }
        }
    }

    /** 当前会话快照（未登录为 null）。 */
    fun current(): SessionSnapshot? = snapshot

    /** 会话状态流（UI 观察登录态）。 */
    val sessionFlow: Flow<SessionSnapshot?> = sessionStore.session

    /** 本机保存的全部账号（含当前登录，最近使用在前）。 */
    val accountsFlow: Flow<List<SessionSnapshot>> = sessionStore.accounts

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
     * `sess=none|invalid|uid=后4位`、`base=当前线路域`、`req=请求域`、
     * `inject=0|1`（拦截器是否实际注入了会话 Cookie）。随非 2xx 错误
     * 信息回显 UI：inject=1 而服务端仍说没收到 → 会话头被桥接层用
     * jar 的 Cookie 覆盖（已修：jar 会话感知）或域名/凭据问题。
     */
    fun probeState(url: HttpUrl, injected: Boolean = false): String {
        val session = snapshot
        val sess = when {
            session == null -> "none"
            !session.isValid -> "invalid"
            else -> "uid=${session.userId.takeLast(4)}"
        }
        return "sess=$sess;base=${currentBaseHost ?: "?"};req=${url.host};inject=${if (injected) 1 else 0}"
    }

    /**
     * 会话快照转成 CookieJar 可直接返回的 remix Cookie 对（当前线路同域
     * 且会话有效时非空）。CookieJar 是 OkHttp 桥接层发送 Cookie 的唯一
     * 通道：桥接层在 jar 非空时会**覆盖**应用拦截器手工设置的 Cookie 头
     * （okhttp 4.12 BridgeInterceptor 无判空），所以会话必须走 jar。
     */
    fun sessionCookiesFor(url: HttpUrl): List<okhttp3.Cookie>? {
        if (cookieHeaderFor(url) == null) return null
        val userId = snapshot?.userId.orEmpty()
        val userKey = snapshot?.userKey.orEmpty()
        val domain = url.host
        return listOf(
            okhttp3.Cookie.Builder()
                .name("remix_userid").value(userId)
                .domain(domain).hostOnlyDomain(domain).path("/").build(),
            okhttp3.Cookie.Builder()
                .name("remix_userkey").value(userKey)
                .domain(domain).hostOnlyDomain(domain).path("/").build(),
        )
    }

    /**
     * 登录/复验成功后写内存快照并落盘；传 null 即退出当前登录。
     * 传有效会话时把它 upsert 进账号列表并**置顶**（最近使用在前）。
     */
    suspend fun update(session: SessionSnapshot?) {
        snapshot = session?.takeIf { it.isValid }
        sessionStore.save(snapshot)
        if (snapshot != null) upsertAccount(snapshot ?: return)
    }

    /**
     * 切换到已保存的账号：凭据来自账号列表（不重新登录），写为当前
     * 会话并置顶。找不到或凭据无效返回 null（当前登录不动）。
     */
    suspend fun switchTo(userId: String): SessionSnapshot? {
        val target = sessionStore.accounts.first()
            .firstOrNull { it.userId == userId && it.isValid }
            ?: return null
        snapshot = target
        sessionStore.save(target)
        upsertAccount(target)
        return target
    }

    /**
     * 移除一个已保存账号；移除的是当前登录时自动退回未登录态
     * （UI 回到登录表单 + 剩余账号的快速切换行）。
     */
    suspend fun removeAccount(userId: String) {
        val remaining = sessionStore.accounts.first().filter { it.userId != userId }
        sessionStore.saveAccounts(remaining)
        if (snapshot?.userId == userId) {
            snapshot = null
            sessionStore.save(null)
        }
    }

    /** 退出当前登录：清空活动会话，已保存账号保留供一键切回。 */
    suspend fun logoutCurrent() {
        update(null)
    }

    /** 账号列表 upsert：同 userId 覆盖并置顶，其余保持原顺序。 */
    private suspend fun upsertAccount(account: SessionSnapshot) {
        val others = sessionStore.accounts.first().filter { it.userId != account.userId }
        sessionStore.saveAccounts(listOf(account) + others)
    }
}
