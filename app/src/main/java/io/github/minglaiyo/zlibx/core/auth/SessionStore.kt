package io.github.minglaiyo.zlibx.core.auth

import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import org.json.JSONObject

/**
 * 登录会话快照。`userId` / `userKey` 组成 Z-Library 的会话凭据对，
 * 以 `remix_userid` / `remix_userkey` Cookie 的形式随请求发送；
 * 其余字段只用于账号页展示。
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

/**
 * 会话凭据的持久化仓库（生产实现为 [EncryptedSessionStore]）。
 *
 * 多账号模型：[session] 是**当前登录**的会话；[accounts] 是本机
 * 保存的全部账号（含当前），供「切换账号」一键换登录。
 */
interface SessionStore {
    val session: Flow<SessionSnapshot?>

    /** [session] 传 null 即退出当前登录（不清空已保存账号列表）。 */
    suspend fun save(session: SessionSnapshot?)

    /** 已保存的全部账号（按最近使用在前排序）。 */
    val accounts: Flow<List<SessionSnapshot>>

    /** 整表覆盖保存账号列表。 */
    suspend fun saveAccounts(accounts: List<SessionSnapshot>)
}

/** 账号列表与 JSON 的互转（纯函数，便于单测；字段与 [SessionSnapshot] 一致）。 */
object AccountCodec {

    fun encode(accounts: List<SessionSnapshot>): String {
        val array = JSONArray()
        for (account in accounts) {
            array.put(
                JSONObject()
                    .put("userId", account.userId)
                    .put("userKey", account.userKey)
                    .put("email", account.email)
                    .put("name", account.name)
                    .put("downloadsLeft", account.downloadsLeft ?: -1),
            )
        }
        return array.toString()
    }

    fun decode(json: String): List<SessionSnapshot> = runCatching {
        val array = JSONArray(json)
        buildList {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val userId = obj.optString("userId")
                val userKey = obj.optString("userKey")
                val left = obj.optInt("downloadsLeft", -1)
                add(
                    SessionSnapshot(
                        userId = userId,
                        userKey = userKey,
                        email = obj.optString("email"),
                        name = obj.optString("name"),
                        downloadsLeft = left.takeIf { it >= 0 },
                    ),
                )
            }
        }.filter { it.isValid }
    }.getOrDefault(emptyList())
}
