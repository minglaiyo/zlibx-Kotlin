package io.github.minglaiyo.zlibx.core.ui

/**
 * Z-Library 封面 URL 的宽度档位换算。对照 Flutter 版
 * lib/utils/cover_cache.dart 的 coverUrlAtWidth / coverBucket：
 *
 * 封面 CDN（s3proxy-*-covers.cdn-zlib.sk）按路径里的宽度分桶动态
 * 出图：搜索/详情给的是 `/covers100/...`（100px 宽缩略图），
 * `/covers200/`、`/covers300/` … `/covers800/` 依此类推。直接解码
 * covers100 会糊；按展示宽度把 URL 换到最近的不小于它的档位，
 * 同一档位的 URL 还能在磁盘缓存里互相命中。
 *
 * 不是 covers 链接（Anna / LibGen 封面、本地路径）原样返回；
 * 「无封面」占位图（/img/cover-not-exists.png）返回 null，调用方
 * 落到格式占位格——它加载成功也只是灰图，会伪装成真封面。
 */
object CoverUrl {

    private val COVERS_DIR = Regex("/covers\\d+/")

    /** 实测过会返回真图的档位（100x150 … 800x1200）。 */
    private val BUCKETS = intArrayOf(100, 200, 300, 400, 500, 600, 800)

    fun atWidth(url: String?, width: Int): String? {
        if (url.isNullOrBlank() || url.contains("cover-not-exists")) return null
        if (!COVERS_DIR.containsMatchIn(url)) return url
        val w = bucket(width.coerceIn(100, 800))
        return COVERS_DIR.replaceFirst(url, "/covers$w/")
    }

    /** 显示像素宽度向上对齐到最近的档位。 */
    fun bucket(px: Int): Int = BUCKETS.firstOrNull { it >= px } ?: BUCKETS.last()
}
