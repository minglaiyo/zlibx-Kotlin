package io.github.minglaiyo.zlibx.core.auth

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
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

    private val accountsState: MutableStateFlow<List<SessionSnapshot>> by lazy {
        MutableStateFlow(loadAccounts())
    }

    override val session: Flow<SessionSnapshot?> get() = state

    override val accounts: Flow<List<SessionSnapshot>> get() = accountsState

    override suspend fun save(session: SessionSnapshot?) {
        state.value = session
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

    override suspend fun saveAccounts(accounts: List<SessionSnapshot>) {
        accountsState.value = accounts
        prefs.edit().putString(Keys.KEY_ACCOUNTS, AccountCodec.encode(accounts)).apply()
    }

    // 备份层的多账号探测接口：直接映射到已有的账号列表实现。
    override val savedAccounts: Flow<List<SessionSnapshot>> get() = accounts

    override suspend fun saveSavedAccounts(accounts: List<SessionSnapshot>) = saveAccounts(accounts)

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

    private fun loadAccounts(): List<SessionSnapshot> =
        prefs.getString(Keys.KEY_ACCOUNTS, null)?.let { AccountCodec.decode(it) }.orEmpty()

    private object Keys {
        const val KEY_USER_ID = "remix_userid"
        const val KEY_USER_KEY = "remix_userkey"
        const val KEY_EMAIL = "email"
        const val KEY_NAME = "name"
        const val KEY_DOWNLOADS_LEFT = "downloads_left"
        const val KEY_ACCOUNTS = "accounts_json"
    }
}
