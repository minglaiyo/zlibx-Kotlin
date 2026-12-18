package io.github.minglaiyo.zlibx.feature.backup.data

import android.content.Context
import android.net.Uri
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.minglaiyo.zlibx.BuildConfig
import io.github.minglaiyo.zlibx.core.auth.MultiAccountStore
import io.github.minglaiyo.zlibx.core.auth.SessionSnapshot
import io.github.minglaiyo.zlibx.core.auth.SessionStore
import io.github.minglaiyo.zlibx.core.backup.BackupAccount
import io.github.minglaiyo.zlibx.core.backup.BackupArchiveException
import io.github.minglaiyo.zlibx.core.backup.BackupCrypto
import io.github.minglaiyo.zlibx.core.backup.BackupPreference
import io.github.minglaiyo.zlibx.core.backup.BackupPreferenceType
import io.github.minglaiyo.zlibx.core.backup.BackupSnapshot
import kotlinx.coroutines.flow.first
import java.io.IOException
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 备份的采集与恢复。
 *
 * 数据来源只有两处，与应用的存储结构一一对应：
 * 1. DataStore（`settings` 文件）：主题、线路、浏览历史、收藏镜像、
 *    下载历史缓存、屏蔽词、搜索记录——整体导出，新增键自动覆盖；
 * 2. EncryptedSharedPreferences（`zlibx_session`）：账号凭据。若
 *    [SessionStore] 同时实现了 [MultiAccountStore]（多账号分支），
 *    导出全部账号与当前账号；否则只导出当前会话。
 *
 * 恢复是**合并写**：备份里有的键覆盖本机同名键，本机多出的键保留；
 * 收藏/下载历史按账号键各自合并，所以同一台设备上登录过多个账号时，
 * 各账号的数据不会互相覆盖。
 */
@Singleton
class BackupRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dataStore: DataStore<Preferences>,
    private val sessionStore: SessionStore,
) {

    /** 当前本机数据的快照（不落盘、不加密）。 */
    suspend fun snapshot(): BackupSnapshot {
        val prefs = dataStore.data.first()
        val session = sessionStore.session.first()
        // 多账号分支会额外提供账号列表；单账号分支退化为「只有当前会话」。
        val saved = (sessionStore as? MultiAccountStore)?.savedAccounts?.first().orEmpty()
        val merged = AccountBackupRules.mergeForExport(saved, session)
        return BackupSnapshot(
            createdAt = System.currentTimeMillis(),
            appVersionName = BuildConfig.VERSION_NAME,
            appVersionCode = BuildConfig.VERSION_CODE,
            preferences = prefs.asMap().map { (key, value) -> key.toBackupPreference(value) },
            accounts = merged.map { it.toBackupAccount() },
            activeUserId = session?.takeIf { it.isValid }?.userId,
        )
    }

    /**
     * 导出：快照 → JSON → GZIP → AES-256-GCM → 写入 [uri]。
     *
     * @throws IOException 目标文件不可写。
     * @throws BackupArchiveException 理论上不会发生（导出不解析输入）。
     */
    suspend fun export(uri: Uri, password: CharArray): BackupSnapshot {
        val snapshot = snapshot()
        val plain = snapshot.toJson().toByteArray(Charsets.UTF_8)
        val container = BackupCrypto.encrypt(plain, password)
        val output = context.contentResolver.openOutputStream(uri, "w")
            ?: throw IOException("cannot open output stream for $uri")
        output.use { stream ->
            stream.write(container)
            stream.flush()
        }
        return snapshot
    }

    /**
     * 读取并解密备份文件，只解析不落库（供导入前的确认对话框）。
     *
     * @throws BackupArchiveException.WrongPasswordOrCorrupt 口令错误或文件损坏。
     * @throws BackupArchiveException.UnsupportedFormat 不是 zlibx 备份或版本不支持。
     * @throws IOException 文件不可读或超过大小上限。
     */
    suspend fun read(uri: Uri, password: CharArray): BackupSnapshot {
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IOException("cannot open input stream for $uri")
        val container = input.use { it.readAtMost(MAX_ARCHIVE_BYTES) }
        if (!BackupCrypto.looksLikeBackup(container)) {
            throw BackupArchiveException.UnsupportedFormat("not a zlibx backup file")
        }
        val plain = BackupCrypto.decrypt(container, password)
        return BackupSnapshot.parse(String(plain, Charsets.UTF_8))
    }

    /** 把快照合并写入本机（偏好项 + 账号凭据）。 */
    suspend fun restore(snapshot: BackupSnapshot) {
        dataStore.edit { prefs ->
            for (preference in snapshot.preferences) {
                prefs.write(preference)
            }
        }

        val sessions = snapshot.accounts.map { it.toSessionSnapshot() }
        // 多账号分支：整表写回账号列表；单账号分支没有这个能力，只恢复当前账号。
        (sessionStore as? MultiAccountStore)?.saveSavedAccounts(sessions)

        val active = snapshot.activeAccount?.toSessionSnapshot()
        if (active != null) {
            sessionStore.save(active)
        }
    }

    private fun SessionSnapshot.toBackupAccount(): BackupAccount = BackupAccount(
        userId = userId,
        userKey = userKey,
        email = email,
        name = name,
        downloadsLeft = downloadsLeft,
    )

    private fun BackupAccount.toSessionSnapshot(): SessionSnapshot = SessionSnapshot(
        userId = userId,
        userKey = userKey,
        email = email,
        name = name,
        downloadsLeft = downloadsLeft,
    )

    private fun Preferences.Key<*>.toBackupPreference(value: Any): BackupPreference =
        when (value) {
            is Boolean -> BackupPreference(name, BackupPreferenceType.BOOLEAN, value.toString())
            is Int -> BackupPreference(name, BackupPreferenceType.INT, value.toString())
            is Long -> BackupPreference(name, BackupPreferenceType.LONG, value.toString())
            is Float -> BackupPreference(name, BackupPreferenceType.FLOAT, value.toString())
            is Double -> BackupPreference(name, BackupPreferenceType.DOUBLE, value.toString())
            is Set<*> -> BackupPreference(
                key = name,
                type = BackupPreferenceType.STRING_SET,
                values = value.filterIsInstance<String>(),
            )

            else -> BackupPreference(name, BackupPreferenceType.STRING, value.toString())
        }

    private fun androidx.datastore.preferences.core.MutablePreferences.write(preference: BackupPreference) {
        val key = preference.key
        when (preference.type) {
            BackupPreferenceType.STRING -> this[stringPreferencesKey(key)] = preference.value.orEmpty()
            BackupPreferenceType.BOOLEAN -> this[booleanPreferencesKey(key)] =
                preference.value?.toBooleanStrictOrNull()
                    ?: throw BackupArchiveException.UnsupportedFormat("$key: boolean")

            BackupPreferenceType.INT -> this[intPreferencesKey(key)] =
                preference.value?.toIntOrNull()
                    ?: throw BackupArchiveException.UnsupportedFormat("$key: int")

            BackupPreferenceType.LONG -> this[longPreferencesKey(key)] =
                preference.value?.toLongOrNull()
                    ?: throw BackupArchiveException.UnsupportedFormat("$key: long")

            BackupPreferenceType.FLOAT -> this[floatPreferencesKey(key)] =
                preference.value?.toFloatOrNull()
                    ?: throw BackupArchiveException.UnsupportedFormat("$key: float")

            BackupPreferenceType.DOUBLE -> this[doublePreferencesKey(key)] =
                preference.value?.toDoubleOrNull()
                    ?: throw BackupArchiveException.UnsupportedFormat("$key: double")

            BackupPreferenceType.STRING_SET -> this[stringSetPreferencesKey(key)] =
                preference.values.orEmpty().toSet()
        }
    }

    private fun InputStream.readAtMost(limit: Int): ByteArray {
        val buffer = java.io.ByteArrayOutputStream()
        val chunk = ByteArray(16 * 1024)
        while (true) {
            val read = read(chunk)
            if (read < 0) break
            buffer.write(chunk, 0, read)
            if (buffer.size() > limit) {
                throw IOException("backup file exceeds $limit bytes")
            }
        }
        return buffer.toByteArray()
    }

    private companion object {
        /** 备份文件上限：正常备份 < 1 MiB，32 MiB 足够兜住异常输入。 */
        const val MAX_ARCHIVE_BYTES: Int = 32 * 1024 * 1024
    }
}
