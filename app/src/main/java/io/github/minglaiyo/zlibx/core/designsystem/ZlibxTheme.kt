package io.github.minglaiyo.zlibx.core.designsystem

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import io.github.minglaiyo.zlibx.core.datastore.ThemeMode

/*
 * 完整 M3 静态配色（设计文档 §2.2）。Light / Dark 分别设计，不做简单反色。
 * 主色为克制的中性绿，仅用于主操作、选中态与少量强调；Surface 通过
 * surfaceContainer* 层级区分，而不是投影或渐变。
 */
private val LightColors = lightColorScheme(
    primary = Color(0xFF1F6F5C),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFB4F1DC),
    onPrimaryContainer = Color(0xFF00201A),
    secondary = Color(0xFF4B635B),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFCEDBD5),
    onSecondaryContainer = Color(0xFF0A1F1A),
    tertiary = Color(0xFF3F6372),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFC2E4F5),
    onTertiaryContainer = Color(0xFF001F2A),
    background = Color(0xFFFCFDF9),
    onBackground = Color(0xFF1A1C19),
    surface = Color(0xFFFCFDF9),
    onSurface = Color(0xFF1A1C19),
    surfaceVariant = Color(0xFFDCE5E0),
    onSurfaceVariant = Color(0xFF3F4945),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF6F8F4),
    surfaceContainer = Color(0xFFF0F3EE),
    surfaceContainerHigh = Color(0xFFEAEEE8),
    surfaceContainerHighest = Color(0xFFE4E8E2),
    outline = Color(0xFF6B7670),
    outlineVariant = Color(0xFFBAC4BE),
    inverseSurface = Color(0xFF2F322E),
    inverseOnSurface = Color(0xFFF0F3EE),
    inversePrimary = Color(0xFF84D8C0),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    scrim = Color(0xFF000000),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF84D8C0),
    onPrimary = Color(0xFF00382D),
    primaryContainer = Color(0xFF005143),
    onPrimaryContainer = Color(0xFFB4F1DC),
    secondary = Color(0xFFB3CCC1),
    onSecondary = Color(0xFF1E352D),
    secondaryContainer = Color(0xFF354C43),
    onSecondaryContainer = Color(0xFFCFE9DE),
    tertiary = Color(0xFFA6CCDC),
    onTertiary = Color(0xFF083444),
    tertiaryContainer = Color(0xFF254A5A),
    onTertiaryContainer = Color(0xFFC2E4F5),
    background = Color(0xFF131614),
    onBackground = Color(0xFFE2E6E0),
    surface = Color(0xFF131614),
    onSurface = Color(0xFFE2E6E0),
    surfaceVariant = Color(0xFF3F4945),
    onSurfaceVariant = Color(0xFFBEC9C3),
    surfaceContainerLowest = Color(0xFF0E110F),
    surfaceContainerLow = Color(0xFF1B1F1C),
    surfaceContainer = Color(0xFF1F2421),
    surfaceContainerHigh = Color(0xFF292E2B),
    surfaceContainerHighest = Color(0xFF343935),
    outline = Color(0xFF89948E),
    outlineVariant = Color(0xFF404A45),
    inverseSurface = Color(0xFFE2E6E0),
    inverseOnSurface = Color(0xFF2F322E),
    inversePrimary = Color(0xFF1F6F5C),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    scrim = Color(0xFF000000),
)

/**
 * 应用 Typography（MD3 Expressive 字阶）：display/headline 更大字重、字距收紧；
 * title 拉开层级；body/label 保持可读性只微调字重。系统默认 sans-serif。
 */
private val AppTypography = Typography(
    displayLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 60.sp, lineHeight = 64.sp, letterSpacing = (-0.5).sp),
    displayMedium = TextStyle(fontWeight = FontWeight.Bold, fontSize = 48.sp, lineHeight = 52.sp, letterSpacing = (-0.25).sp),
    displaySmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 38.sp, lineHeight = 44.sp, letterSpacing = 0.sp),
    headlineLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 34.sp, lineHeight = 40.sp, letterSpacing = (-0.25).sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 30.sp, lineHeight = 36.sp, letterSpacing = 0.sp),
    headlineSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 26.sp, lineHeight = 32.sp, letterSpacing = 0.sp),
    titleLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 28.sp, letterSpacing = 0.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = 0.1.sp),
    titleSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.1.sp),
    bodyLarge = TextStyle(fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = 0.25.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.25.sp),
    bodySmall = TextStyle(fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.4.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.1.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.5.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 11.sp, lineHeight = 16.sp, letterSpacing = 0.5.sp),
)

/**
 * 语义色（设计文档 §2.2 token）。成功/警告在 M3 ColorScheme 中无对应角色，
 * 这里基于色板语义色定义一组稳定值；其余直接映射到 M3 角色。
 */
object AppColors {
    val successLight = Color(0xFF1B6E3C)
    val successDark = Color(0xFF6DD58C)
    val warningLight = Color(0xFF8A5A00)
    val warningDark = Color(0xFFE8C15A)
}

/** 页面底层背景。 */
val ColorScheme.appBackground: Color get() = background
/** 主内容容器。 */
val ColorScheme.surfacePrimary: Color get() = surface
/** 对话框、菜单、浮层等抬升容器。 */
val ColorScheme.surfaceElevated: Color get() = surfaceContainerHigh
/** 标题与主要正文。 */
val ColorScheme.textPrimary: Color get() = onSurface
/** 作者、来源、辅助信息。 */
val ColorScheme.textSecondary: Color get() = onSurfaceVariant
/** 主操作、选中态。 */
val ColorScheme.accent: Color get() = primary
/** 依据当前配色（而非系统设置）判断明暗，保证用户手动切换主题时语义色一致。 */
private val ColorScheme.isLightScheme: Boolean get() = background.luminance() > 0.5f

/** 语义色：成功 / 警告 / 错误。 */
val ColorScheme.success: Color get() = if (isLightScheme) AppColors.successLight else AppColors.successDark
val ColorScheme.warning: Color get() = if (isLightScheme) AppColors.warningLight else AppColors.warningDark
val ColorScheme.errorState: Color get() = error

private fun Color.luminance(): Float =
    0.2126f * red + 0.7152f * green + 0.0722f * blue

@Composable
fun ZlibxTheme(
    themeMode: ThemeMode,
    dynamicColor: Boolean,
    content: @Composable () -> Unit,
) {
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val context = LocalContext.current
    val supportsDynamic = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val colorScheme = when {
        dynamicColor && supportsDynamic ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        darkTheme -> DarkColors
        else -> LightColors
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = AppTypography,
        shapes = AppShapes,
        // MD3 Expressive 物理动效方案：组件内部动画与
        // MaterialTheme.motionScheme 取的 spring token 统一走表现力曲线。
        motionScheme = MotionScheme.expressive(),
        content = content,
    )
}
