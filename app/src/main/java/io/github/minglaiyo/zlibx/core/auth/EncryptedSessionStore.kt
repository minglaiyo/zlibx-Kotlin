package io.github.minglaiyo.zlibx.core.auth

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 会话凭据的**加密**持久化：`remix_userkey` 是账号主凭据，明文落盘
 * 等同于把密码放在磁盘上。EncryptedSharedPreferences 用 Android
 * Keystore 的 AES256-GCM 主密钥加密键值（阶段 4 出口标准）。
 *
 * 读取在单例创建路径上同步完成一次（SessionManager 需要热快照），
 * 之后写走内存流 + 异步落盘。
 */
@Singleton
class EncryptedSessionStore @Inject constructor(
    @ApplicationContext private val context: Context,
) : SessionStore, MultiAccountStore {

    private val prefs: SharedPreferences by lazy {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            "zlibx_session",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    private val state: MutableStateFlow<SessionSnapshot?> by lazy {
        MutableStateFlow(load())
    }

    override val session: Flow<SessionSnapshot?> get() = state

    private val accountsState: MutableStateFlow<List<SessionSnapshot>> by lazy {
        MutableStateFlow(loadAccounts())
    }

    override val savedAccounts: Flow<List<SessionSnapshot>> get() = accountsState

    override suspend fun saveSavedAccounts(accounts: List<SessionSnapshot>) {
        val valid = accounts.filter { it.isValid }.distinctBy { it.userId }
        accountsState.value = valid
        prefs.edit().putString(Keys.KEY_ACCOUNTS, encodeAccounts(valid)).apply()
    }

    override suspend fun save(session: SessionSnapshot?) {
        state.value = session
        if (session != null && session.isValid) {
            val merged = (accountsState.value.filterNot { it.userId == session.userId } + session)
            accountsState.value = merged
            prefs.edit().putString(Keys.KEY_ACCOUNTS, encodeAccounts(merged)).apply()
        }
        prefs.edit().apply {
            if (session == null || !session.isValid) {
                remove(Keys.KEY_USER_ID).remove(Keys.KEY_USER_KEY)
                    .remove(Keys.KEY_EMAIL).remove(Keys.KEY_NAME).remove(Keys.KEY_DOWNLOADS_LEFT)
            } else {
                putString(Keys.KEY_USER_ID, session.userId)
                putString(Keys.KEY_USER_KEY, session.userKey)
                putString(Keys.KEY_EMAIL, session.email)
                putString(Keys.KEY_NAME, session.name)
                putString(Keys.KEY_DOWNLOADS_LEFT, session.downloadsLeft?.toString())
            }
        }.apply()
    }

    private fun load(): SessionSnapshot? {
        val userId = prefs.getString(Keys.KEY_USER_ID, null) ?: return null
        val userKey = prefs.getString(Keys.KEY_USER_KEY, null) ?: return null
        if (userId.isEmpty() || userKey.isEmpty()) return null
        return SessionSnapshot(
            userId = userId,
            userKey = userKey,
            email = prefs.getString(Keys.KEY_EMAIL, null).orEmpty(),
            name = prefs.getString(Keys.KEY_NAME, null).orEmpty(),
            downloadsLeft = prefs.getString(Keys.KEY_DOWNLOADS_LEFT, null)?.toIntOrNull(),
        )
    }

    private fun loadAccounts(): List<SessionSnapshot> {
        val raw = prefs.getString(Keys.KEY_ACCOUNTS, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val o = array.getJSONObject(i)
                    val snapshot = SessionSnapshot(
                        userId = o.optString("userId"),
                        userKey = o.optString("userKey"),
                        email = o.optString("email"),
                        name = o.optString("name"),
                        downloadsLeft = if (o.has("downloadsLeft") && !o.isNull("downloadsLeft")) {
                            o.optInt("downloadsLeft")
                        } else {
                            null
                        },
                    )
                    if (snapshot.isValid) add(snapshot)
                }
            }.distinctBy { it.userId }
        }.getOrDefault(emptyList())
    }

    private fun encodeAccounts(accounts: List<SessionSnapshot>): String {
        val array = JSONArray()
        for (account in accounts) {
            array.put(
                JSONObject()
                    .put("userId", account.userId)
                    .put("userKey", account.userKey)
                    .put("email", account.email)
                    .put("name", account.name)
                    .put("downloadsLeft", account.downloadsLeft ?: JSONObject.NULL),
            )
        }
        return array.toString()
    }

    private object Keys {
        const val KEY_USER_ID = "remix_userid"
        const val KEY_USER_KEY = "remix_userkey"
        const val KEY_EMAIL = "email"
        const val KEY_NAME = "name"
        const val KEY_DOWNLOADS_LEFT = "downloads_left"
        const val KEY_ACCOUNTS = "saved_accounts"
    }
}
