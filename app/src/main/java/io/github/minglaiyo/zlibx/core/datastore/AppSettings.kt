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

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val wifiOnlyDownloads: Boolean = true,
    /** 书籍列表视图：true 网格，false 列表。全局记住用户选择。 */
    val bookGridMode: Boolean = true,
)
