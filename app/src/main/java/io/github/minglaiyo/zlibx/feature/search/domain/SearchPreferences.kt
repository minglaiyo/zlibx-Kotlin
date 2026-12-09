package io.github.minglaiyo.zlibx.feature.search.domain

import kotlinx.coroutines.flow.Flow

/**
 * 搜索历史与屏蔽关键词的持久化接口。实现在 data 层（DataStore），
 * 本阶段不用数据库（不用 Hive/Room）。
 */
interface SearchPreferences {
    val recentSearches: Flow<List<String>>
    val blockedKeywords: Flow<List<String>>

    suspend fun rememberSearch(query: String)
    suspend fun removeSearch(keyword: String)
    suspend fun clearSearches()

    suspend fun addBlockedKeyword(keyword: String)
    suspend fun removeBlockedKeyword(keyword: String)
}
