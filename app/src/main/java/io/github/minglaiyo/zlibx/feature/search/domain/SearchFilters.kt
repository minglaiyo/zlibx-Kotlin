package io.github.minglaiyo.zlibx.feature.search.domain

/**
 * 高级搜索过滤器。对照 Flutter 版 lib/screens/search/search_filters.dart
 * 的 SearchFilters（general 模式子集）与
 * lib/constants/search_filters.dart 的选项表。
 *
 * - `language` / `extension` 是 API 原值（null = 不过滤，不发字段）。
 * - `order` 是 API 原值（null = 站点默认排序，不发字段）。
 * - `exact` 发表单字段 `e=1`（仅精确匹配标题）。
 * - 过滤器只对 Z-Library（eapi）源生效：Anna / LibGen 是 HTML 站点，
 *   现阶段不映射，UI 在非 eapi 源上禁用入口。
 */
data class SearchFilters(
    val language: String? = null,
    val extension: String? = null,
    val order: String? = null,
    val yearFrom: Int? = null,
    val yearTo: Int? = null,
    val exact: Boolean = false,
) {
    /** 筛选入口上的激活计数徽标。 */
    val activeCount: Int
        get() = listOfNotNull(
            language?.let { 1 },
            extension?.let { 1 },
            order?.let { 1 },
            yearFrom?.let { 1 },
            yearTo?.let { 1 },
            if (exact) 1 else null,
        ).sum()

    /** 全部为默认值时无需重搜。 */
    val isDefault: Boolean
        get() = this == SearchFilters()
}

/** 语言过滤选项（apiValue 即发给服务端的原值）。 */
data class LanguageOption(
    val apiValue: String?,
    val label: String,
)

/** 格式过滤选项。 */
data class ExtensionOption(
    val apiValue: String?,
    val label: String,
)

/** 排序选项（apiValue 即 `order` 字段原值）。 */
data class OrderOption(
    val apiValue: String?,
    val label: String,
)

/**
 * 过滤弹层选项表。语言取常用 15 个（原版 48 个里的高频子集，
 * 全量列表后续接 `/eapi/info/languages` 动态化）；排序对齐原版
 * searchOrders；格式对齐原版 searchExtensions。
 */
object SearchFilterOptions {

    val languages: List<LanguageOption> = listOf(
        LanguageOption(null, "所有语言"),
        LanguageOption("chinese", "简体中文"),
        LanguageOption("traditional chinese", "繁体中文"),
        LanguageOption("english", "英语"),
        LanguageOption("russian", "俄语"),
        LanguageOption("german", "德语"),
        LanguageOption("french", "法语"),
        LanguageOption("spanish", "西班牙语"),
        LanguageOption("italian", "意大利语"),
        LanguageOption("portuguese", "葡萄牙语"),
        LanguageOption("japanese", "日语"),
        LanguageOption("korean", "韩语"),
        LanguageOption("ukrainian", "乌克兰语"),
        LanguageOption("arabic", "阿拉伯语"),
        LanguageOption("hindi", "印地语"),
    )

    val extensions: List<ExtensionOption> = listOf(
        ExtensionOption(null, "所有格式"),
        ExtensionOption("pdf", "PDF"),
        ExtensionOption("epub", "EPUB"),
        ExtensionOption("mobi", "MOBI"),
        ExtensionOption("txt", "TXT"),
        ExtensionOption("azw", "AZW"),
        ExtensionOption("azw3", "AZW3"),
    )

    val orders: List<OrderOption> = listOf(
        OrderOption(null, "默认排序"),
        OrderOption("popular", "最流行"),
        OrderOption("bestmatch", "最佳匹配"),
        OrderOption("titleA", "书名 A–Z"),
        OrderOption("title", "书名 Z–A"),
        OrderOption("date", "上传日期"),
        OrderOption("year", "出版年份"),
        OrderOption("filesize", "文件大小 ↓"),
        OrderOption("filesizeA", "文件大小 ↑"),
    )
}
