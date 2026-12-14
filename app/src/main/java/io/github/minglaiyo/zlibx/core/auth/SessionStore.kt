package io.github.minglaiyo.zlibx.core.auth

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject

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

/** 会话凭据的持久化仓库（与主题等设置同一个 DataStore，键不同）。 */
interface SessionStore {
    val session: Flow<SessionSnapshot?>

    /** [session] 传 null 即登出（清空凭据）。 */
    suspend fun save(session: SessionSnapshot?)
}

class DataStoreSessionStore @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) : SessionStore {

    override val session: Flow<SessionSnapshot?> = dataStore.data
        .catch { throwable ->
            if (throwable is IOException) emit(emptyPreferences()) else throw throwable
        }
        .map { prefs ->
            val userId = prefs[Keys.USER_ID] ?: return@map null
            val userKey = prefs[Keys.USER_KEY] ?: return@map null
            if (userId.isEmpty() || userKey.isEmpty()) {
                null
            } else {
                SessionSnapshot(
                    userId = userId,
                    userKey = userKey,
                    email = prefs[Keys.EMAIL].orEmpty(),
                    name = prefs[Keys.NAME].orEmpty(),
                    downloadsLeft = prefs[Keys.DOWNLOADS_LEFT]?.toIntOrNull(),
                )
            }
        }

    override suspend fun save(session: SessionSnapshot?) {
        dataStore.edit { prefs ->
            if (session == null || !session.isValid) {
                prefs.remove(Keys.USER_ID)
                prefs.remove(Keys.USER_KEY)
                prefs.remove(Keys.EMAIL)
                prefs.remove(Keys.NAME)
                prefs.remove(Keys.DOWNLOADS_LEFT)
            } else {
                prefs[Keys.USER_ID] = session.userId
                prefs[Keys.USER_KEY] = session.userKey
                prefs[Keys.EMAIL] = session.email
                prefs[Keys.NAME] = session.name
                session.downloadsLeft?.toString()?.let { prefs[Keys.DOWNLOADS_LEFT] = it }
            }
        }
    }

    private object Keys {
        val USER_ID = stringPreferencesKey("auth_remix_userid")
        val USER_KEY = stringPreferencesKey("auth_remix_userkey")
        val EMAIL = stringPreferencesKey("auth_email")
        val NAME = stringPreferencesKey("auth_name")
        val DOWNLOADS_LEFT = stringPreferencesKey("auth_downloads_left")
    }
}
