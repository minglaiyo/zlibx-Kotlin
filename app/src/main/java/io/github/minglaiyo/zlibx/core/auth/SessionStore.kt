package io.github.minglaiyo.zlibx.core.auth

import kotlinx.coroutines.flow.Flow

/**
 * 登录会话快照。`userId` / `userKey` 组成 Z-Library 的会话凭据对，
 * 以 `remix_userid` / `remix_userkey` Cookie 的形式随请求发送；
 * 其余字段只用于设置页展示。
 */
data class SessionSnapshot(
    val userId: String,
    val userKey: String,
    val email: String = "",
    val name: String = "",
    /** 剩余下载额度；null 表示服务端没给（未知）。 */
    val downloadsLeft: Int? = null,
) {
    val isValid: Boolean get() = userId.isNotEmpty() && userKey.isNotEmpty()
}

/** 会话凭据的持久化仓库（生产实现为 [EncryptedSessionStore]）。 */
interface SessionStore {
    val session: Flow<SessionSnapshot?>

    /** [session] 传 null 即登出（清空凭据）。 */
    suspend fun save(session: SessionSnapshot?)
}
