package io.github.minglaiyo.zlibx.feature.favorites.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 收藏书 id 的本地镜像，**按账号隔离**（对照原版 Hive 键
 * `favorite_books_<accountId>`）：心形状态读本地镜像（即时），写乐观
 * 更新后再打服务端；服务端列表拉回时并入镜像。
 *
 * - 未登录（userId 为空）没有镜像，心形切换直接提示需要登录；
 * - 键名随账号，换账号读写互不干扰；账号切换**不清除**对方的数据。
 */
@Singleton
class FavoritesLocalStore @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {

    /** 某账号的收藏 id 集（读失败按空集，心形宁缺勿错）。 */
    fun idsFor(userId: String): Flow<Set<String>> = dataStore.data
        .catch { throwable -> if (throwable is IOException) emit(emptyPreferences()) else throw throwable }
        .map { prefs -> decode(prefs[keyFor(userId)]) }

    /** 乐观写入：加入一个 id（保持插入序，重加无害）。 */
    suspend fun add(userId: String, bookId: String) {
        runCatching {
            dataStore.edit { prefs ->
                val ids = decode(prefs[keyFor(userId)]).toMutableList()
                if (ids.none { it == bookId }) ids += bookId
                prefs[keyFor(userId)] = JSONArray(ids).toString()
            }
        }
    }

    /** 乐观写入：移除一个 id。 */
    suspend fun remove(userId: String, bookId: String) {
        runCatching {
            dataStore.edit { prefs ->
                val ids = decode(prefs[keyFor(userId)]).filterNot { it == bookId }
                prefs[keyFor(userId)] = JSONArray(ids).toString()
            }
        }
    }

    /** 服务端列表回填：把一批 id 并入镜像（不删除镜像里多出的项——
     *  乐观写可能比服务端刷新更快，先到先得）。 */
    suspend fun mergeAll(userId: String, bookIds: Collection<String>) {
        if (bookIds.isEmpty()) return
        runCatching {
            dataStore.edit { prefs ->
                val ids = decode(prefs[keyFor(userId)]).toMutableList()
                for (id in bookIds) if (ids.none { it == id }) ids += id
                prefs[keyFor(userId)] = JSONArray(ids).toString()
            }
        }
    }

    private fun keyFor(userId: String) = stringPreferencesKey("favorite_books_$userId")

    private fun decode(raw: String?): Set<String> {
        if (raw.isNullOrEmpty()) return emptySet()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { i -> array.optString(i).takeIf { it.isNotEmpty() } }
        }.getOrElse { emptySet() }.toSet()
    }

    private fun emptyPreferences(): Preferences =
        androidx.datastore.preferences.core.emptyPreferences()
}
