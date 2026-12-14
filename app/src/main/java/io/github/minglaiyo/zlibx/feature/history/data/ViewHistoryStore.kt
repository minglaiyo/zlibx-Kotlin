package io.github.minglaiyo.zlibx.feature.history.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.minglaiyo.zlibx.feature.detail.domain.BookDetail
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 浏览历史条目。字段是搜索/详情行上真实存在的字段子集（能无损重建
 * 详情路由与列表卡片即可），`viewedAt` 为 epoch 毫秒。
 */
data class ViewHistoryItem(
    val id: String,
    val title: String,
    val author: String? = null,
    val cover: String? = null,
    val hash: String? = null,
    val extension: String? = null,
    val year: Int? = null,
    val language: String? = null,
    val interestScore: Double? = null,
    val viewedAt: Long,
)

/**
 * 浏览历史（本地实现）。对照 Flutter 版
 * lib/services/view_history_storage.dart（Hive `view_history` 盒）：
 *
 * - 每次打开详情页置顶一条，按 bookId 去重，超出 [MAX_ENTRIES] 淘汰最旧；
 * - 只在本机记录，不上传服务器；**全局共享不按账号**（换号不清除）；
 * - 任何失败都静默——浏览历史是锦上添花的功能，绝不能影响打开详情页。
 *
 * 存储：DataStore 单键 JSON 数组（整体读写保证原子性；200 条 × 约 300B
 * 在 Preferences 的单值上限内）。
 */
@Singleton
class ViewHistoryStore @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {

    /** 观察全部条目（最近浏览在前）。读失败按空表继续，与原版静默一致。 */
    val entries: Flow<List<ViewHistoryItem>> = dataStore.data
        .catch { throwable -> if (throwable is IOException) emit(emptyPreferences()) else throw throwable }
        .map { prefs -> decode(prefs[KEY_HISTORY]) ?: emptyList() }

    /** 记一次浏览：同 id 置顶去重，超上限淘汰最旧；失败静默。 */
    suspend fun add(book: BookDetail) {
        runCatching {
            dataStore.edit { prefs ->
                val current = decode(prefs[KEY_HISTORY]) ?: emptyList()
                val filtered = current.filterNot { it.id == book.id }
                val entry = ViewHistoryItem(
                    id = book.id,
                    title = book.title,
                    author = book.author,
                    cover = book.cover,
                    hash = book.hash,
                    extension = book.extension,
                    year = book.year,
                    language = book.language,
                    interestScore = book.ratingInterest,
                    viewedAt = System.currentTimeMillis(),
                )
                val updated = (listOf(entry) + filtered).take(MAX_ENTRIES)
                prefs[KEY_HISTORY] = encode(updated)
            }
        }
    }

    /** 清空全部浏览历史；失败静默。 */
    suspend fun clear() {
        runCatching { dataStore.edit { it.remove(KEY_HISTORY) } }
    }

    private fun encode(items: List<ViewHistoryItem>): String {
        val array = JSONArray()
        for (item in items) {
            val obj = JSONObject()
            obj.put("id", item.id)
            obj.put("title", item.title)
            obj.putOpt("author", item.author)
            obj.putOpt("cover", item.cover)
            obj.putOpt("hash", item.hash)
            obj.putOpt("extension", item.extension)
            if (item.year != null) obj.put("year", item.year)
            obj.putOpt("language", item.language)
            if (item.interestScore != null) obj.put("interestScore", item.interestScore)
            obj.put("viewedAt", item.viewedAt)
            array.put(obj)
        }
        return array.toString()
    }

    private fun decode(raw: String?): List<ViewHistoryItem>? {
        if (raw.isNullOrEmpty()) return null
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                val obj = array.optJSONObject(i) ?: return@mapNotNull null
                val id = obj.optString("id")
                if (id.isEmpty()) return@mapNotNull null
                ViewHistoryItem(
                    id = id,
                    title = obj.optString("title"),
                    author = obj.optString("author").takeIf { it.isNotEmpty() },
                    cover = obj.optString("cover").takeIf { it.isNotEmpty() },
                    hash = obj.optString("hash").takeIf { it.isNotEmpty() },
                    extension = obj.optString("extension").takeIf { it.isNotEmpty() },
                    year = if (obj.has("year")) obj.optInt("year") else null,
                    language = obj.optString("language").takeIf { it.isNotEmpty() },
                    interestScore = if (obj.has("interestScore")) obj.optDouble("interestScore") else null,
                    viewedAt = obj.optLong("viewedAt", 0L),
                )
            }
        }.getOrNull()
    }

    companion object {
        /** 上限与原版一致：足够一个月的浏览量，避免无限膨胀。 */
        const val MAX_ENTRIES: Int = 200

        private val KEY_HISTORY = stringPreferencesKey("view_history")
    }
}
