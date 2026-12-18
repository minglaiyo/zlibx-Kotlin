package io.github.minglaiyo.zlibx.core.datastore

/** 主题模式。持久化的是 [key]，不是枚举序号，避免以后插入新值导致旧数据错位。 */
enum class ThemeMode(val key: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark"),
    ;

    companion object {
        fun fromKey(key: String?): ThemeMode = entries.firstOrNull { it.key == key } ?: SYSTEM
    }
}

/**
 * 页面转场风格（设置页可切换，实时生效）。
 *
 * 每种风格是整套「前进 + 返回 + 手势 seek」策略，而不是只改一条曲线：
 * - [INSTANT]：无动画直切，零转场开销；
 * - [SLIDE]：纯位移滑动（新页右滑入、返回右滑出），与系统返回手势一致；
 * - [FADE]：双向交叉淡化，无位移/缩放；
 * - [ZOOM]：返回时当前页缩小退场，上一页静置露出（无圆角裁剪）。
 */
enum class PageTransitionStyle(val key: String) {
    INSTANT("instant"),
    SLIDE("slide"),
    FADE("fade"),
    ZOOM("zoom"),
    ;

    companion object {
        /** 默认滑动：纯位移最省 GPU，且与预测性返回手势方向一致。 */
        val Default = SLIDE

        fun fromKey(key: String?): PageTransitionStyle =
            entries.firstOrNull { it.key == key } ?: Default
    }
}

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val wifiOnlyDownloads: Boolean = true,
    /** 书籍列表视图：true 网格，false 列表。全局记住用户选择。 */
    val bookGridMode: Boolean = true,
    /** 页面转场风格。 */
    val transitionStyle: PageTransitionStyle = PageTransitionStyle.Default,
)
