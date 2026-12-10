package io.github.minglaiyo.zlibx.feature.search.domain

import java.util.Locale

/**
 * 屏蔽关键词规则。照搬 Flutter 版 lib/utils/blocked_keywords.dart：
 *
 * - 任一关键词以大小写不敏感子串形式出现在标题、作者或出版社里，
 *   该书即被隐藏；空/空白关键词永不匹配。
 * - 数据里没有译者字段（搜索结果与详情页都不带），译者屏蔽做不了。
 */
object BlockedKeywords {

    fun isBlocked(book: SearchBook, keywords: List<String>): Boolean {
        if (keywords.isEmpty()) return false
        val haystacks = listOfNotNull(
            book.title.takeIf { it.isNotEmpty() }?.lowercase(Locale.ROOT),
            book.author?.takeIf { it.isNotEmpty() }?.lowercase(Locale.ROOT),
            book.publisher?.takeIf { it.isNotEmpty() }?.lowercase(Locale.ROOT),
        )
        if (haystacks.isEmpty()) return false
        for (keyword in keywords) {
            val needle = keyword.trim().lowercase(Locale.ROOT)
            if (needle.isEmpty()) continue
            if (haystacks.any { it.contains(needle) }) return true
        }
        return false
    }

    fun filter(books: List<SearchBook>, keywords: List<String>): List<SearchBook> =
        if (keywords.isEmpty()) books else books.filterNot { isBlocked(it, keywords) }

    /** 存量规整：去首尾空白、去空、精确去重（保序）。 */
    fun normalize(keywords: List<String>): List<String> {
        val result = ArrayList<String>()
        for (raw in keywords) {
            val keyword = raw.trim()
            if (keyword.isEmpty() || result.contains(keyword)) continue
            result += keyword
        }
        return result
    }

    /** 新增：去空白后为空或已精确存在时不改动。 */
    fun withAdded(keyword: String, keywords: List<String>): List<String> {
        val trimmed = keyword.trim()
        if (trimmed.isEmpty() || keywords.contains(trimmed)) return keywords
        return keywords + trimmed
    }

    /** 删除：精确匹配。 */
    fun withRemoved(keyword: String, keywords: List<String>): List<String> =
        keywords.filter { it != keyword }
}
