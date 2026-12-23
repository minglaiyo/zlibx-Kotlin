package io.github.minglaiyo.zlibx.feature.search.domain

import io.github.minglaiyo.zlibx.core.common.BookLanguages
import java.util.Locale

/**
 * 三源统一的搜索结果行。字段对照 Flutter 版 `Book` /
 * `DisplayBook` / `ArchiveBook` / LibGen `BookData`，只取三源搜索行
 * 上真实存在的字段，不发明：
 *
 * - `id`：eAPI 是数字 id（转成字符串）；Anna 是 md5；LibGen 是 md5，
 *   无 md5 时退到 edition id，再退到标题（与 LibgenProvider 一致）。
 * - `hash`：只有 eAPI 行有（6 位短 hash，或从 href `/book/{hash}/...`
 *   派生）；Anna/LibGen 行没有，详情页另取。
 * - `coverUrl`：LibGen 搜索行恒为 null（封面要到 ads.php 另取，
 *   阶段 3 的事）；Anna 行有缩略图时带上。
 * - `year` / `language` / `sizeText`：Anna 行没有（搜索行 info 是
 *   自由文本，不硬拆）；LibGen 行从 info 的固定位序拆出（见
 *   LibgenParsing.toSearchBook）。
 */
data class SearchBook(
    val id: String,
    val title: String,
    val author: String? = null,
    val publisher: String? = null,
    val year: Int? = null,
    val language: String? = null,
    val format: String? = null,
    val sizeText: String? = null,
    val sizeBytes: Long? = null,
    val coverUrl: String? = null,
    val hash: String? = null,
    val detailLink: String? = null,
    /** 搜索行不解析简介（三源都是 null）：简介只走详情页的 `BookDetail.description`。 */
    val description: String? = null,
    val interestScore: Double? = null,
    /** 文章结果的 DOI（eAPI `identifier` 字段）；图书行为 null。 */
    val doi: String? = null,
    val source: SearchSource,
) {
    /** 副行：年份 · 语言 · 格式（大写）· 大小，只拼非空项。 */
    val metaLine: String
        // 语言转简洁中文名（"Chinese" → 中文），年份/格式/大小原样。
        get() = listOfNotNull(
            year?.toString(),
            BookLanguages.localized(language),
            format?.takeIf { it.isNotBlank() }?.uppercase(Locale.ROOT),
            sizeText?.takeIf { it.isNotBlank() },
        ).joinToString(" · ")
}
