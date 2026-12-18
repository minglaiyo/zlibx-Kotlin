package io.github.minglaiyo.zlibx.feature.downloadhistory.data

/**
 * 云端下载历史的一条记录：账号维度的逐次下载日志（同一本书下载多次
 * 是多条独立记录）。对照 Flutter 版 HistoryScreen 用的 `Book`：
 *
 * - [id]/[title]/[hash]/[downloadedAt] 来自网站 `/users/downloads`
 *   页的 `tr.dstats-row`（hash 是 href 里的网页短 hash，详情页经
 *   Invalid hash 回退解析成真 eapi hash，与书单/个人页的书同形态）；
 * - [author]/[coverUrl]/[format]/[sizeText]/[sizeBytes]/[year] 是
 *   eapi `/eapi/user/book/downloaded` 元数据叠加（dstats 行本身没有）；
 * - [downloadedAt] 存 `yyyy-MM-dd HH:mm` 原样回放：站点渲染的时刻
 *   不带时区，解析→展示不做换算，不漂移（原版同语义）。
 */
data class DownloadRecord(
    val id: String,
    val title: String,
    val hash: String? = null,
    val downloadedAt: String? = null,
    val author: String? = null,
    val coverUrl: String? = null,
    val format: String? = null,
    val sizeText: String? = null,
    val sizeBytes: Long? = null,
    val year: Int? = null,
) {
    /** 去重键（原版同式）：同书多次下载靠时间戳区分。 */
    val dedupeKey: String get() = "$id|${downloadedAt.orEmpty()}|$title"
}

/** eapi 元数据叠加层的一本书（只取历史页读的字段）。 */
data class DownloadedMeta(
    val author: String? = null,
    val coverUrl: String? = null,
    val format: String? = null,
    val sizeText: String? = null,
    val sizeBytes: Long? = null,
    val year: Int? = null,
)

/** 把元数据叠到记录上：只补记录自己的空字段，dstats 字段不动。 */
fun DownloadRecord.withMeta(meta: DownloadedMeta?): DownloadRecord {
    if (meta == null) return this
    return copy(
        author = author ?: meta.author,
        coverUrl = coverUrl ?: meta.coverUrl,
        format = format ?: meta.format,
        sizeText = sizeText ?: meta.sizeText,
        sizeBytes = sizeBytes ?: meta.sizeBytes,
        year = year ?: meta.year,
    )
}
