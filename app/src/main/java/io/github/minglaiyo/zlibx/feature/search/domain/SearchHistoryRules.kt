package io.github.minglaiyo.zlibx.feature.search.domain

import java.util.Locale

/**
 * 搜索历史规则。照搬 Flutter 版
 * lib/screens/search/recent_searches_store.dart（Hive 键
 * `recent_search_keywords`）：
 *
 * - 上限 12 条；去首尾空白、空的不记；大小写不敏感去重（首次出现获胜）。
 * - 新搜到的词放最前；删除是精确匹配。
 */
object SearchHistoryRules {

    const val MAX_HISTORY: Int = 12

    fun normalize(history: List<String>): List<String> {
        val seen = LinkedHashSet<String>()
        val result = ArrayList<String>()
        for (raw in history) {
            val query = raw.trim()
            if (query.isEmpty()) continue
            if (seen.add(query.lowercase(Locale.ROOT))) result += query
            if (result.size >= MAX_HISTORY) break
        }
        return result
    }

    fun remembered(query: String, history: List<String>): List<String> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return normalize(history)
        return normalize(listOf(trimmed) + history)
    }

    fun without(keyword: String, history: List<String>): List<String> =
        history.filter { it != keyword }
}
