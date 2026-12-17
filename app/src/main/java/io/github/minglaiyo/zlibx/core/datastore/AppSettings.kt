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
 * 配色生成风格（种子色展开成整套 ColorScheme 的方式）。
 * 这里只存自有枚举与 [key]，不直接依赖 material-kolor 的 PaletteStyle，
 * 映射在主题层完成，数据层保持无 UI 依赖。
 */
enum class PaletteStyleOption(val key: String) {
    TONAL_SPOT("tonal_spot"),
    NEUTRAL("neutral"),
    VIBRANT("vibrant"),
    EXPRESSIVE("expressive"),
    RAINBOW("rainbow"),
    FRUIT_SALAD("fruit_salad"),
    MONOCHROME("monochrome"),
    FIDELITY("fidelity"),
    CONTENT("content"),
    ;

    companion object {
        fun fromKey(key: String?): PaletteStyleOption =
            entries.firstOrNull { it.key == key } ?: TONAL_SPOT
    }
}

/**
 * 对比度档位。[value] 是传给配色生成器的对比度参数，取值区间 -1..1：
 * 0 为标准对比度，正值逐步拉开前景/背景的明度差。
 */
enum class ContrastLevel(val key: String, val value: Double) {
    DEFAULT("default", 0.0),
    MEDIUM("medium", 0.5),
    HIGH("high", 1.0),
    ;

    companion object {
        fun fromKey(key: String?): ContrastLevel =
            entries.firstOrNull { it.key == key } ?: DEFAULT
    }
}

/**
 * 预置种子色。[argb] 是不透明 ARGB 值（0xAARRGGBB），主题层用它生成整套配色；
 * 存 Long 而不是 Compose 的 Color，数据层不引入 UI 依赖。
 * 默认灰粉与原手写配色的主色一致，关动态取色时观感延续原设计。
 */
enum class SeedPreset(val key: String, val argb: Long) {
    GRAY_PINK("gray_pink", 0xFF8C5A66),
    TEAL("teal", 0xFF0F766E),
    INDIGO("indigo", 0xFF3F51B5),
    AMBER("amber", 0xFF9A6B1F),
    FOREST("forest", 0xFF3E7C4F),
    PLUM("plum", 0xFF7B4B94),
    SLATE("slate", 0xFF4A6FA5),
    TERRACOTTA("terracotta", 0xFFB4552D),
    ;

    companion object {
        fun fromKey(key: String?): SeedPreset =
            entries.firstOrNull { it.key == key } ?: GRAY_PINK
    }
}

/**
 * 界面密度档位。[factor] 只缩放 dp 密度（间距与组件尺寸），不动字号缩放：
 * 系数越小，同样屏幕里塞下的内容越多。
 */
enum class UiDensity(val key: String, val factor: Float) {
    COMPACT("compact", 0.9f),
    STANDARD("standard", 1.0f),
    COMFORTABLE("comfortable", 1.1f),
    ;

    companion object {
        fun fromKey(key: String?): UiDensity =
            entries.firstOrNull { it.key == key } ?: STANDARD
    }
}

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val wifiOnlyDownloads: Boolean = true,
    val paletteStyle: PaletteStyleOption = PaletteStyleOption.TONAL_SPOT,
    val contrastLevel: ContrastLevel = ContrastLevel.DEFAULT,
    val seedPreset: SeedPreset = SeedPreset.GRAY_PINK,
    val uiDensity: UiDensity = UiDensity.STANDARD,
)
