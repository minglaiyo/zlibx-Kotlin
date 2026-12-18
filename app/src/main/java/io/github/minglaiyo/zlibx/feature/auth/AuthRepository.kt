package io.github.minglaiyo.zlibx.feature.auth

import io.github.minglaiyo.zlibx.core.auth.SessionManager
import io.github.minglaiyo.zlibx.core.auth.SessionSnapshot
import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.AuthKind
import io.github.minglaiyo.zlibx.core.common.NetworkKind
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.core.network.BaseUrlRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Z-Library 账号登录/登出。对齐 Flutter 版 `ZLibraryAuth.login`：
 *
 * - **`POST /eapi/user/login`**：email/password + 网站登录字段
 *   （`isModal` / `site_mode` / `action=login` / `isSingleLogin` /
 *   `redirectUrl` / `gg_json_mode`）——社区镜像的登录处理器只认这套
 *   网站字段；eapi 处理器忽略未知字段，两边都兼容。
 * - **会话凭据三来源**（优先级 user 对象 > Set-Cookie > 根字段，
 *   见 [SessionExtractor]）：登录应答的 `remix_userkey` 常常只出现在
 *   Set-Cookie 头里。
 * - **`/rpc.php` 兜底**：eapi 应答连可用错误文本都没有（协议不匹配）
 *   时再试网站登录 RPC；有明确错误文本（如密码错误）是业务拒绝，
 *   不兜底——重投只会加倍触发镜像的锁定。
 * - 应答没有 user 对象但学会了会话时，用 `/eapi/user/profile` 补齐
 *   用户资料；profile 失败则登录失败（防止把旧会话当新账号）。
 */
@Singleton
class AuthRepository @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val sessionManager: SessionManager,
    private val baseUrlRepository: BaseUrlRepository,
) {

    /** 登录并持久化会话。成功返回会话快照（含剩余下载额度，可能为 null）。 */
    suspend fun login(email: String, password: String): AppResult<SessionSnapshot> =
        withContext(Dispatchers.IO) {
            val base = baseUrlRepository.baseUrl.first()
            val fields = linkedMapOf<String, Any?>(
                "email" to email,
                "password" to password,
                "isModal" to "true",
                "site_mode" to "books",
                "action" to "login",
                "isSingleLogin" to "1",
                "redirectUrl" to "",
                "gg_json_mode" to "1",
            )
            when (val eapi = attempt(base, "/eapi/user/login", fields)) {
                is AppResult.Success -> eapi
                is AppResult.Failure -> {
                    // 结构化业务拒绝（明确的错误文本，如密码错误）：同一
                    // 凭据 rpc.php 也会拒，直接把原因带回，不兜底——
                    // 重投只会加倍触发镜像的锁定。其余（协议不匹配、
                    // 无错误文本）才试网站登录 RPC。
                    val err = eapi.error
                    if (err is AppError.Auth && err.kind == AuthKind.INVALID_CREDENTIALS) {
                        eapi
                    } else {
                        attempt(base, "/rpc.php", fields)
                    }
                }
            }
        }

    /** 登出：移除当前账号（凭据不再保留），清空内存快照与持久化登录态。 */
    suspend fun logout() {
        val userId = sessionManager.current()?.userId
        sessionManager.logoutCurrent()
        if (userId != null) sessionManager.removeAccount(userId)
    }

    /**
     * Cookie 导入登录（对照 Flutter 版 cookie_import.dart）：用户把
     * 浏览器里复制的 Cookie（`remix_userid=...; remix_userkey=...`，
     * 或整段请求头/多行文本）粘进来，解析出会话对直接落会话——
     * 适合只有网页登录、不想在应用里输密码的场景。
     *
     * - 文本里找不到两个凭据 → Parse 失败，不动现有登录态；
     * - 解析成功 → 先落会话，再走 [revalidate] 拉 profile：凭据被
     *   服务端拒绝（已过期）则清空并报错，网络失败则保留会话
     *   （Cookie 本身已存上，额度下次复验再补）。
     */
    suspend fun importCookie(raw: String): AppResult<SessionSnapshot> = withContext(Dispatchers.IO) {
        val userId = Regex("remix_userid\\s*=\\s*\"?(\\d+)\"?").find(raw)?.groupValues?.get(1)
        val userKey = Regex("remix_userkey\\s*=\\s*\"?([A-Za-z0-9%+._-]+)\"?")
            .find(raw)?.groupValues?.get(1)
        if (userId == null || userKey == null) {
            return@withContext AppResult.Failure(
                AppError.Auth(
                    AuthKind.INVALID_CREDENTIALS,
                    message = "没有找到 remix_userid / remix_userkey，请从浏览器复制完整的 Z-Library Cookie",
                ),
            )
        }
        sessionManager.update(SessionSnapshot(userId = userId, userKey = userKey))
        when (val re = revalidate()) {
            is Revalidation.Refreshed -> AppResult.Success(re.snapshot)
            is Revalidation.Expired -> AppResult.Failure(
                AppError.Auth(AuthKind.SESSION_EXPIRED, message = "导入的 Cookie 已失效，请重新在浏览器登录后复制"),
            )
            // profile 拉不到（断网/墙）不算导入失败：会话已落库。
            else -> AppResult.Success(SessionSnapshot(userId = userId, userKey = userKey))
        }
    }

    /**
     * 会话复验（对齐 Flutter 版 loginWithToken 的 reverify 流程）：用
     * 存储凭据对 `/eapi/user/profile` 复核。
     *
     * - 复验成功 → 刷新资料与剩余额度（额度以服务端响应为准）；
     * - 服务端明确拒绝（401/403 或拒绝性错误文本）→ 凭据已失效，
     *   清空会话（登录态回到未登录）；
     * - 传输失败（断网/超时/墙页）→ 保留会话原样，等下次复验。
     */
    suspend fun revalidate(): Revalidation = withContext(Dispatchers.IO) {
        val session = sessionManager.current() ?: return@withContext Revalidation.NoSession
        when (val profile = fetchProfile(baseUrlRepository.baseUrl.first(), session.userId, session.userKey)) {
            is AppResult.Success -> {
                sessionManager.update(profile.value)
                Revalidation.Refreshed(profile.value)
            }
            is AppResult.Failure -> {
                val err = profile.error
                val rejected = err is AppError.Auth ||
                    (err is AppError.Network && (err.httpCode == 401 || err.httpCode == 403))
                if (rejected) {
                    sessionManager.update(null)
                    Revalidation.Expired
                } else {
                    Revalidation.Failed(err)
                }
            }
        }
    }

    /** 会话复验结果。 */
    sealed interface Revalidation {
        /** 未登录，无事可做。 */
        data object NoSession : Revalidation

        /** 凭据有效，资料/额度已刷新。 */
        data class Refreshed(val snapshot: SessionSnapshot) : Revalidation

        /** 服务端明确拒绝，会话已清空，需要用户重新登录。 */
        data object Expired : Revalidation

        /** 网络/墙问题，会话保留原样。 */
        data class Failed(val error: AppError) : Revalidation
    }

    private suspend fun attempt(
        base: String,
        path: String,
        fields: Map<String, Any?>,
    ): AppResult<SessionSnapshot> {
        val url = (base + path)
        val request = Request.Builder()
            .url(url)
            .header("source", "android")
            .post(FormBody.Builder().apply {
                for ((key, value) in fields) {
                    if (value != null) add(key, value.toString())
                }
            }.build())
            .build()
        val response = try {
            okHttpClient.newCall(request).execute()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: java.io.IOException) {
            return AppResult.Failure(AppError.Network(NetworkKind.IO, cause = e))
        }
        response.use { resp ->
            val body = try {
                resp.body?.string().orEmpty()
            } catch (e: java.io.IOException) {
                return AppResult.Failure(AppError.Network(NetworkKind.IO, cause = e))
            }
            val json = body.trimStart().takeIf { it.startsWith("{") }
                ?.let { runCatching { JSONObject(it) }.getOrNull() }
            if (json == null) {
                // 墙页/HTML/空体：协议不匹配，交给 rpc 兜底或报传输错误。
                return AppResult.Failure(AppError.Parse("auth answer is not JSON"))
            }
            // rpc.php 的表单校验错误放在 validationError 字段。
            val validationError = json.optString("validationError", "")
                .takeIf { it.isNotEmpty() && it != "null" }
            if (validationError != null) {
                return AppResult.Failure(
                    AppError.Auth(AuthKind.INVALID_CREDENTIALS, message = validationError),
                )
            }
            if (!isSuccess(json)) {
                val errorText = jsonErrorMessage(json)
                return if (errorText != null) {
                    AppResult.Failure(AppError.Auth(AuthKind.INVALID_CREDENTIALS, message = errorText))
                } else {
                    AppResult.Failure(AppError.Network(NetworkKind.CLIENT, httpCode = resp.code))
                }
            }
            val setCookies = resp.headers("Set-Cookie")
            val learned = SessionExtractor.learn(json, setCookies)
            val userId = learned.userId
            val userKey = learned.userKey
            if (userId.isNullOrEmpty() || userKey.isNullOrEmpty()) {
                return AppResult.Failure(
                    AppError.Auth(AuthKind.SESSION_EXPIRED, message = "登录成功但服务端未返回会话凭据"),
                )
            }
            val userJson = SessionExtractor.userJson(json)
            val snapshot: SessionSnapshot = if (userJson != null) {
                SessionExtractor.snapshotFrom(json, userId, userKey)
            } else {
                // 没有 user 对象：用刚学到的会话拉 profile 补齐资料。
                when (val profile = fetchProfile(base, userId, userKey)) {
                    is AppResult.Success -> profile.value
                    is AppResult.Failure -> return AppResult.Failure(
                        AppError.Auth(
                            AuthKind.SESSION_EXPIRED,
                            message = profile.error.let { err ->
                                (err as? AppError.Auth)?.message ?: "登录成功但获取账号资料失败"
                            },
                        ),
                    )
                }
            }
            sessionManager.update(snapshot)
            return AppResult.Success(snapshot)
        }
    }

    private suspend fun fetchProfile(
        base: String,
        userId: String,
        userKey: String,
    ): AppResult<SessionSnapshot> {
        val request = Request.Builder()
            .url(base + PROFILE_PATH)
            .header("source", "android")
            .header("Cookie", "remix_userid=$userId; remix_userkey=$userKey")
            .get()
            .build()
        return try {
            okHttpClient.newCall(request).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                val json = body.trimStart().takeIf { it.startsWith("{") }
                    ?.let { runCatching { JSONObject(it) }.getOrNull() }
                if (resp.isSuccessful && json != null && isSuccess(json)) {
                    val user = SessionExtractor.userJson(json)
                    if (user != null) {
                        AppResult.Success(
                            SessionExtractor.snapshotFrom(json, userId, userKey),
                        )
                    } else {
                        AppResult.Failure(AppError.Parse("profile has no user object"))
                    }
                } else {
                    AppResult.Failure(
                        AppError.Network(NetworkKind.CLIENT, httpCode = resp.code),
                    )
                }
            }
        } catch (e: java.io.IOException) {
            AppResult.Failure(AppError.Network(NetworkKind.IO, cause = e))
        }
    }

    /** eapi 成功：`success: 1`（有时是 `true`）；缺省按成功处理。 */
    private fun isSuccess(json: JSONObject): Boolean {
        val success = json.opt("success") ?: return true
        return when {
            success is Boolean -> success
            success is Number -> success.toInt() != 0
            else -> success.toString() == "1" || success.toString().equals("true", true)
        }
    }

    private fun jsonErrorMessage(json: JSONObject): String? =
        sequenceOf("error", "message")
            .map { json.optString(it, "").takeUnless { v -> v.isEmpty() || v == "null" } }
            .filterNotNull()
            .firstOrNull()

    companion object {
        private const val PROFILE_PATH = "/eapi/user/profile"
    }
}
