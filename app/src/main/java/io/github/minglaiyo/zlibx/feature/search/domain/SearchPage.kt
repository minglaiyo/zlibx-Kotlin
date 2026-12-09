package io.github.minglaiyo.zlibx.feature.search.domain

/**
 * 一页搜索结果。
 *
 * `totalPages` 的语义按源不同：
 * - eAPI：服务端 `pagination.total_pages`（缺失时按 Flutter 默认为 1）。
 * - Anna/LibGen：服务端不给总页数，按 Flutter 的 ExternalSearchNotifier
 *   用“末页是否为空”推断：有结果时 `totalPages = page + 1`（还能再翻
 *   一页），空页时 `totalPages = page`（没有更多）。
 */
data class SearchPage(
    val books: List<SearchBook>,
    val page: Int,
    val totalPages: Int,
    val source: SearchSource,
) {
    val hasMore: Boolean get() = page < totalPages
}
