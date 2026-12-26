package io.github.minglaiyo.zlibx.feature.detail.domain

/**
 * 一本书的详情。对照 Flutter 版
 * vendor/olib_api_plugin/lib/src/book.dart（Book.fromJson）——
 * `GET /eapi/book/{id}/{hash}` 返回的 `book` 对象（部分端点把字段
 * 放顶层，两种都接）。搜索行只够画列表卡片；下载链接解析、
 * 「其他版本」、读在线都依赖这里的完整字段。
 *
 * - `hash`：详情/下载请求的真 hash。搜索行带的可能是 URL 短 hash
 *   （href `/book/{hash}/{slug}.html` 第一段），与服务端 hash 不同；
 *   真值以本响应里的 `hash` / `hashId` 为准。
 * - 字段可空性与 eAPI 实际返回对齐：缺失即 null，不造默认值。
 */
data class BookDetail(
    val id: String,
    val title: String,
    val hash: String? = null,
    val href: String? = null,
    val author: String? = null,
    val cover: String? = null,
    val description: String? = null,
    val publisher: String? = null,
    val year: Int? = null,
    val language: String? = null,
    // 站点分类：名称列表（API 返回英文名，如 "History - World history"）。
    // eAPI 的 `categories` 是 {id: 名称} 映射（对照原版 zlibx
    // book_info_section.dart 的注释），categoryIds 与 categories 平行
    // 对齐（无 id 的为 null），供中文本地化与「点标签进分类浏览」。
    val categories: List<String> = emptyList(),
    val categoryIds: List<Int?> = emptyList(),
    val pages: Int? = null,
    val series: String? = null,
    val volume: String? = null,
    val edition: String? = null,
    val extension: String? = null,
    val filesizeBytes: Long? = null,
    val filesizeString: String? = null,
    val isbn10: String? = null,
    val isbn13: String? = null,
    val ipfsCid: String? = null,
    val ratingInterest: Double? = null,
    val ratingQuality: Double? = null,
    val readOnlineUrl: String? = null,
    /** 文章详情的 DOI（eAPI `identifier`）；图书为 null。 */
    val doi: String? = null,
    /** eAPI `content_type`（"article" 为文章）；缺失按图书。 */
    val contentType: String? = null,
) {
    val isArticle: Boolean get() = contentType == "article" || doi != null
}
