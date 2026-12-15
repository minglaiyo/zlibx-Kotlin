package io.github.minglaiyo.zlibx.core.designsystem

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/**
 * 间距令牌（设计文档 §2.3 / §4.1）：统一 4dp 基准。
 * 页面左右边距通常 16dp；大屏通过 [AppTokens.ContentMaxWidth] 限制宽度。
 */
object AppSpacing {
    val Xs = 4.dp
    val Sm = 8.dp
    val Md = 12.dp
    val Lg = 16.dp
    val Xl = 20.dp
    val XxL = 24.dp
    val Huge = 32.dp
    /** 页面左右标准边距。 */
    val ScreenHorizontal = 16.dp
    /** 列表项垂直内边距。 */
    val RowVertical = 12.dp
}

/**
 * 圆角令牌（MD3 Expressive 阶梯）：整体比 MD3 基线放大一档。
 * extraSmall 供 chip 内嵌元素，small 供封面，medium 供容器，
 * large 供列表卡，extraLarge 供浮岛 / 大卡片。
 */
object AppRadius {
    val ExtraSmall = 8.dp
    val Small = 12.dp
    val Medium = 20.dp
    val Large = 28.dp
    val ExtraLarge = 36.dp
    val Full = 50
}

/** 内容尺寸令牌（文档 §4.1）：封面宽度约 56–68dp，比例约 0.68–0.72。 */
object AppSizes {
    /** 列表封面宽 60dp，高 88dp（比例 ≈0.68）。 */
    val CoverWidth = 60.dp
    val CoverHeight = 88.dp
    /** 网格封面高度按列宽自适应，最小列宽 112dp。 */
    val GridMinWidth = 112.dp
    /** 详情页大封面。 */
    val DetailCoverWidth = 168.dp
    val DetailCoverHeight = 244.dp
    /** 最小触控目标 48dp。 */
    val MinTouchTarget = 48.dp
    /** 大屏内容最大宽度，避免无限拉宽。 */
    val ContentMaxWidth = 600.dp
    /** 触发 NavigationRail 的窗口宽度下限。 */
    val RailBreakpointDp = 600
    /** 触发 PermanentDrawer 的窗口宽度下限。 */
    val DrawerBreakpointDp = 840
}

/** 应用统一 Shapes，注入 MaterialTheme（MD3 Expressive 大圆角阶梯）。 */
val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(AppRadius.ExtraSmall),
    small = RoundedCornerShape(AppRadius.Small),
    medium = RoundedCornerShape(AppRadius.Medium),
    large = RoundedCornerShape(AppRadius.Large),
    extraLarge = RoundedCornerShape(AppRadius.ExtraLarge),
)
