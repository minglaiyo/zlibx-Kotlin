package io.github.minglaiyo.zlibx.feature.search.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.minglaiyo.zlibx.feature.search.domain.BlockedKeywords
import io.github.minglaiyo.zlibx.feature.search.domain.SearchHistoryRules
import io.github.minglaiyo.zlibx.feature.search.domain.SearchPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONException
import java.io.IOException

/**
 * 历史与屏蔽关键词的 DataStore 实现，复用阶段 0 的 settings 文件
 * （与主题等设置同一个 DataStore<Preferences>，只是键不同）。
 *
 * 列表以 JSONArray 字符串存一个键——Preferences 没有字符串列表类型；
 * 读到损坏的 JSON 时按空表处理，不让设置/搜索页崩溃。
 */
class DataStoreSearchPreferences constructor(
    private val dataStore: DataStore<Preferences>,
) : SearchPreferences {

    override val recentSearches: Flow<List<String>> = dataStore.data
        .catch { throwable ->
            if (throwable is IOException) emit(emptyPreferences()) else throw throwable
        }
        .map { prefs -> SearchHistoryRules.normalize(decodeList(prefs[Keys.RECENT_SEARCHES])) }

    override val blockedKeywords: Flow<List<String>> = dataStore.data
        .catch { throwable ->
            if (throwable is IOException) emit(emptyPreferences()) else throw throwable
        }
        .map { prefs -> BlockedKeywords.normalize(decodeList(prefs[Keys.BLOCKED_KEYWORDS])) }

    override suspend fun rememberSearch(query: String) {
        dataStore.edit { prefs ->
            val current = decodeList(prefs[Keys.RECENT_SEARCHES])
            prefs[Keys.RECENT_SEARCHES] =
                encodeList(SearchHistoryRules.remembered(query, current))
        }
    }

    override suspend fun removeSearch(keyword: String) {
        dataStore.edit { prefs ->
            val current = decodeList(prefs[Keys.RECENT_SEARCHES])
            prefs[Keys.RECENT_SEARCHES] =
                encodeList(SearchHistoryRules.without(keyword, current))
        }
    }

    override suspend fun clearSearches() {
        dataStore.edit { prefs -> prefs.remove(Keys.RECENT_SEARCHES) }
    }

    override suspend fun addBlockedKeyword(keyword: String) {
        dataStore.edit { prefs ->
            val current = decodeList(prefs[Keys.BLOCKED_KEYWORDS])
            prefs[Keys.BLOCKED_KEYWORDS] =
                encodeList(BlockedKeywords.withAdded(keyword, current))
        }
    }

    override suspend fun removeBlockedKeyword(keyword: String) {
        dataStore.edit { prefs ->
            val current = decodeList(prefs[Keys.BLOCKED_KEYWORDS])
            prefs[Keys.BLOCKED_KEYWORDS] =
                encodeList(BlockedKeywords.withRemoved(keyword, current))
        }
    }

    private fun decodeList(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val array = JSONArray(raw)
            List(array.length()) { index -> array.optString(index) }
        } catch (e: JSONException) {
            emptyList()
        }
    }

    private fun encodeList(values: List<String>): String {
        val array = JSONArray()
        values.forEach { array.put(it) }
        return array.toString()
    }

    private object Keys {
        val RECENT_SEARCHES = stringPreferencesKey("recent_searches")
        val BLOCKED_KEYWORDS = stringPreferencesKey("blocked_keywords")
    }
}
