package io.github.minglaiyo.zlibx.core.designsystem

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/**
 * 间距令牌（设计文档 §2.3）：页面左右边距 20dp、卡片之间 12dp、
 * 分组之间 24dp、卡片内部 16dp、图标与文字 12dp。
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
    val ScreenHorizontal = 20.dp
    /** 列表项垂直内边距。 */
    val RowVertical = 12.dp
    /** 卡片内部统一内边距。 */
    val CardPadding = 16.dp
    /** 卡片之间的统一间距。 */
    val CardSpacing = 12.dp
    /** 分组之间的统一间距。 */
    val GroupSpacing = 24.dp
    /** 图标与文字之间的统一间距。 */
    val IconText = 12.dp
}

/**
 * 圆角令牌（设计文档 §2.3）：
 * 大型信息卡片 24dp、普通卡片 18dp、搜索框 28dp、按钮 16dp、
 * Chip 胶囊形、图书封面 10dp。
 */
object AppRadius {
    val ExtraSmall = 8.dp
    /** 图书封面与小型元素。 */
    val Small = 10.dp
    /** 普通卡片。 */
    val Medium = 18.dp
    /** 大型信息卡片。 */
    val Large = 24.dp
    /** 搜索框 / 大容器。 */
    val ExtraLarge = 28.dp
    /** 按钮。 */
    val Button = 16.dp
    /** 百分比圆角（胶囊形）。 */
    const val PillPercent = 50
}

/** 内容尺寸令牌（文档 §4.1）：封面宽度约 56–68dp，比例约 0.68–0.72。 */
object AppSizes {
    /** 列表封面宽 60dp，高 88dp（比例 ≈0.68）。 */
    val CoverWidth = 60.dp
    val CoverHeight = 88.dp
    /** 网格最小列宽 104dp（设计文档 §4.3）。 */
    val GridMinWidth = 104.dp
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
    /** 悬浮胶囊底栏高度。 */
    val FloatingNavHeight = 64.dp
    /** 悬浮胶囊底栏距系统导航栏 inset 的间距。 */
    val FloatingNavBottomMargin = 12.dp
    /**
     * 顶层页可滚动内容需预留的底部避让：胶囊高 + 底部间距 + 16dp
     * 呼吸距。内容区本身已扣掉系统导航栏 inset（Scaffold
     * contentWindowInsets 含 Bottom），故此处不含 inset。
     */
    val FloatingNavContentClearance = FloatingNavHeight + FloatingNavBottomMargin + 16.dp
}

/**
 * 悬浮底栏底部避让（由 ZlibxApp 下发）：手机模式为
 * [AppSizes.FloatingNavContentClearance]，Rail 宽屏模式为 0。
 * 仅四个顶层页的可滚动内容消费，二级页不受影响。
 */
val LocalFloatingNavBottomPadding = compositionLocalOf { 0.dp }

/** 应用统一 Shapes，注入 MaterialTheme（克制圆角阶梯）。 */
val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(AppRadius.ExtraSmall),
    small = RoundedCornerShape(AppRadius.Small),
    medium = RoundedCornerShape(AppRadius.Medium),
    large = RoundedCornerShape(AppRadius.Large),
    extraLarge = RoundedCornerShape(AppRadius.ExtraLarge),
)
