package io.github.minglaiyo.zlibx.feature.auth

import io.github.minglaiyo.zlibx.core.auth.SessionSnapshot
import org.json.JSONObject

/**
 * 登录/资料应答中的会话凭据提取。对齐 Flutter 版 `_learnSession` 的
 * 三来源、低优先级先来、非空才覆盖：
 *
 * 1. 根字段 `remix_userid` / `remix_userkey`（部分应答放在顶层）；
 * 2. Set-Cookie 头（`remix_userkey` 常只在这里出现）；按**第一个** `=`
 *    分名值——值可含 `=`（base64 padding）；空值不算会话；
 * 3. user 对象（`user` / `data` / `profile` 里第一个 Map）的字段。
 */
internal object SessionExtractor {

    private val USER_KEYS = listOf("user", "data", "profile")

    /** 提取结果；字段可空（来源缺失时不贡献）。 */
    data class Learned(
        val userId: String?,
        val userKey: String?,
    ) {
        val snapshot: SessionSnapshot?
            get() = userId?.takeIf { it.isNotEmpty() }?.let { id ->
                userKey?.takeIf { it.isNotEmpty() }?.let { key ->
                    SessionSnapshot(userId = id, userKey = key)
                }
            }
    }

    fun learn(json: JSONObject, setCookieHeaders: List<String>): Learned {
        var userId: String? = null
        var userKey: String? = null

        // 1. 根字段。
        json.optString("remix_userid", "").takeIf { it.isNotEmpty() }?.let { userId = it }
        (json.optString("remix_userkey", "").takeIf { it.isNotEmpty() }
            ?: json.optString("remix_user_key", "").takeIf { it.isNotEmpty() })?.let { userKey = it }

        // 2. Set-Cookie。
        for (header in setCookieHeaders) {
            for (part in header.split(";")) {
                val trimmed = part.trim()
                val eq = trimmed.indexOf('=')
                if (eq <= 0) continue
                val name = trimmed.substring(0, eq)
                val value = trimmed.substring(eq + 1)
                if (value.isEmpty()) continue
                if (name == "remix_userid") userId = value
                if (name == "remix_userkey" || name == "remix_user_key") userKey = value
            }
        }

        // 3. user 对象（优先级最高）。
        val user = userJson(json)
        if (user != null) {
            user.optString("id", "").takeIf { it.isNotEmpty() }?.let { userId = it }
            user.optString("remixUserkey", "").takeIf { it.isNotEmpty() }?.let { userKey = it }
            user.optString("remix_userkey", "").takeIf { it.isNotEmpty() }?.let { userKey = it }
            user.optString("remix_user_key", "").takeIf { it.isNotEmpty() }?.let { userKey = it }
        }
        return Learned(userId, userKey)
    }

    /** user 对象：`user` / `data` / `profile` 键下第一个 Map。 */
    fun userJson(json: JSONObject): JSONObject? {
        for (key in USER_KEYS) {
            val value = json.optJSONObject(key)
            if (value != null) return value
        }
        return null
    }

    /**
     * 会话凭据 + 资料合成快照（profile 场景：凭据来自刚学会的会话对，
     * 资料来自 user 对象）。
     */
    fun snapshotFrom(json: JSONObject, userId: String, userKey: String): SessionSnapshot {
        val user = userJson(json)
        return SessionSnapshot(
            userId = userId,
            userKey = userKey,
            email = user?.optString("email", "").orEmpty(),
            name = user?.let { it.optString("name", "").ifEmpty { it.optString("username", "") } }.orEmpty(),
            downloadsLeft = user?.opt("downloadsLeft")?.let { value ->
                when (value) {
                    is Number -> value.toInt()
                    else -> value.toString().trim().takeIf { it.isNotEmpty() }?.toIntOrNull()
                }
            } ?: user?.opt("downloads_left")?.let { value ->
                when (value) {
                    is Number -> value.toInt()
                    else -> value.toString().trim().takeIf { it.isNotEmpty() }?.toIntOrNull()
                }
            },
        )
    }
}
