package io.github.minglaiyo.zlibx.core.designsystem

import android.app.Activity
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import io.github.minglaiyo.zlibx.core.datastore.ThemeMode

/*
 * 应用默认配色：阅读器式低饱和暖米白（背景 #FAF3E0、容器最亮 #FFF9E6、
 * 最高容器亚麻米白 #E3D9C6）+ 深暖灰文字（非纯黑），主色低饱和暖棕、
 * 次级暖灰、第三色橄榄灰，整体与米白底协调。深色为暖灰底呼应。
 * 支持 Android 12+ 动态取色，关闭时用这组默认配色。
 */
private val LightColors = lightColorScheme(
    primary = Color(0xFF8C6A3F),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFF0DFC0),
    onPrimaryContainer = Color(0xFF3D2E14),
    secondary = Color(0xFF6E6250),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE8DFC9),
    onSecondaryContainer = Color(0xFF2E2A20),
    tertiary = Color(0xFF6B7050),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFE2E4CC),
    onTertiaryContainer = Color(0xFF2A2E1C),
    background = Color(0xFFFAF3E0),
    onBackground = Color(0xFF3A352C),
    surface = Color(0xFFFAF3E0),
    onSurface = Color(0xFF3A352C),
    surfaceVariant = Color(0xFFEDE3CC),
    onSurfaceVariant = Color(0xFF5C5546),
    surfaceContainerLowest = Color(0xFFFFF9E6),
    surfaceContainerLow = Color(0xFFF7EFDB),
    surfaceContainer = Color(0xFFF2E8D0),
    surfaceContainerHigh = Color(0xFFEDE0C4),
    surfaceContainerHighest = Color(0xFFE3D9C6),
    outline = Color(0xFF9A8F76),
    outlineVariant = Color(0xFFD8CCAF),
    inverseSurface = Color(0xFF3A352C),
    inverseOnSurface = Color(0xFFFAF3E0),
    inversePrimary = Color(0xFFD9BC8A),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    scrim = Color(0xFF000000),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFD9BC8A),
    onPrimary = Color(0xFF3D2E14),
    primaryContainer = Color(0xFF5C4A2A),
    onPrimaryContainer = Color(0xFFF0DFC0),
    secondary = Color(0xFFCFC4AC),
    onSecondary = Color(0xFF35301F),
    secondaryContainer = Color(0xFF4A4433),
    onSecondaryContainer = Color(0xFFE8DFC9),
    tertiary = Color(0xFFC2C8A6),
    onTertiary = Color(0xFF2E331F),
    tertiaryContainer = Color(0xFF454A33),
    onTertiaryContainer = Color(0xFFE2E4CC),
    background = Color(0xFF1C1914),
    onBackground = Color(0xFFE8E0D0),
    surface = Color(0xFF1C1914),
    onSurface = Color(0xFFE8E0D0),
    surfaceVariant = Color(0xFF4A4433),
    onSurfaceVariant = Color(0xFFCFC4AC),
    surfaceContainerLowest = Color(0xFF161310),
    surfaceContainerLow = Color(0xFF24201A),
    surfaceContainer = Color(0xFF2A251E),
    surfaceContainerHigh = Color(0xFF35301F),
    surfaceContainerHighest = Color(0xFF403A2B),
    outline = Color(0xFF9A8F76),
    outlineVariant = Color(0xFF4A4433),
    inverseSurface = Color(0xFFE8E0D0),
    inverseOnSurface = Color(0xFF35301F),
    inversePrimary = Color(0xFF8C6A3F),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    scrim = Color(0xFF000000),
)

/**
 * 应用 Typography（设计文档 §2.2）：
 * 页面标题 28sp Bold / 分组标题 20sp SemiBold / 卡片标题 18sp SemiBold /
 * 正文 16sp Medium / 辅助说明 14sp Normal / 次要信息 12sp Normal。
 */
private val AppTypography = Typography(
    displayLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 48.sp, lineHeight = 56.sp, letterSpacing = 0.sp),
    displayMedium = TextStyle(fontWeight = FontWeight.Bold, fontSize = 40.sp, lineHeight = 48.sp, letterSpacing = 0.sp),
    displaySmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 34.sp, lineHeight = 42.sp, letterSpacing = 0.sp),
    headlineLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = 40.sp, letterSpacing = 0.sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 38.sp, letterSpacing = 0.sp),
    headlineSmall = TextStyle(fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 36.sp, letterSpacing = 0.sp),
    titleLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 28.sp, letterSpacing = 0.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 24.sp, letterSpacing = 0.sp),
    titleSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = 0.sp),
    bodyLarge = TextStyle(fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = 0.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.1.sp),
    bodySmall = TextStyle(fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.2.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.1.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.3.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.Normal, fontSize = 11.sp, lineHeight = 16.sp, letterSpacing = 0.3.sp),
)

/**
 * Emphasized 字阶：M3 的 Typography 固定 15 档、无法加档，这里另备一组
 * 与 [AppTypography] 同字号/行高/字距、字重整体升一档的副本
 * （Normal→Medium、Medium→SemiBold、SemiBold→Bold、Bold→ExtraBold），
 * 供需要更强层级的标题与强调文本取用。
 *
 * 用法：`Text(style = LocalEmphasizedTypography.current.titleLarge)`，
 * 或直接引用 [AppTypographyEmphasized]。普通文本仍走
 * `MaterialTheme.typography`，不要整页替换成强调档。
 */
data class EmphasizedTypography(
    val displayLarge: TextStyle,
    val displayMedium: TextStyle,
    val displaySmall: TextStyle,
    val headlineLarge: TextStyle,
    val headlineMedium: TextStyle,
    val headlineSmall: TextStyle,
    val titleLarge: TextStyle,
    val titleMedium: TextStyle,
    val titleSmall: TextStyle,
    val bodyLarge: TextStyle,
    val bodyMedium: TextStyle,
    val bodySmall: TextStyle,
    val labelLarge: TextStyle,
    val labelMedium: TextStyle,
    val labelSmall: TextStyle,
)

/** [AppTypography] 的强调副本，15 档齐全，字号与行高与原档一致。 */
val AppTypographyEmphasized = EmphasizedTypography(
    displayLarge = AppTypography.displayLarge.copy(fontWeight = FontWeight.ExtraBold),
    displayMedium = AppTypography.displayMedium.copy(fontWeight = FontWeight.ExtraBold),
    displaySmall = AppTypography.displaySmall.copy(fontWeight = FontWeight.Bold),
    headlineLarge = AppTypography.headlineLarge.copy(fontWeight = FontWeight.ExtraBold),
    headlineMedium = AppTypography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold),
    headlineSmall = AppTypography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
    titleLarge = AppTypography.titleLarge.copy(fontWeight = FontWeight.Bold),
    titleMedium = AppTypography.titleMedium.copy(fontWeight = FontWeight.Bold),
    titleSmall = AppTypography.titleSmall.copy(fontWeight = FontWeight.Bold),
    bodyLarge = AppTypography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
    bodyMedium = AppTypography.bodyMedium.copy(fontWeight = FontWeight.Medium),
    bodySmall = AppTypography.bodySmall.copy(fontWeight = FontWeight.Medium),
    labelLarge = AppTypography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
    labelMedium = AppTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
    labelSmall = AppTypography.labelSmall.copy(fontWeight = FontWeight.Medium),
)

/** 强调字阶的 CompositionLocal，由 [ZlibxTheme] 注入，默认即 [AppTypographyEmphasized]。 */
val LocalEmphasizedTypography = staticCompositionLocalOf { AppTypographyEmphasized }

/**
 * 语义色（设计文档 §2.1 token）。成功/警告在 M3 ColorScheme 中无对应角色，
 * 这里基于色板语义色定义一组稳定值；其余直接映射到 M3 角色。
 */
object AppColors {
    val successLight = Color(0xFF2E6B47)
    val successDark = Color(0xFF7DD6A0)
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

    // 动态取色开且系统支持时优先系统壁纸配色；否则用暖米白默认配色。
    val colorScheme = when {
        dynamicColor && supportsDynamic ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        darkTheme -> DarkColors
        else -> LightColors
    }

    // 状态栏/导航栏图标明暗跟随 App 内切换的主题，而不是系统主题。
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val lightIcons = colorScheme.background.luminance() <= 0.5f
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !lightIcons
                isAppearanceLightNavigationBars = !lightIcons
            }
        }
    }

    // 不覆盖 LocalDensity：density 与 fontScale 均跟随系统，
    // 文字大小由系统字体大小设置决定。
    CompositionLocalProvider(
        LocalEmphasizedTypography provides AppTypographyEmphasized,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = AppShapes,
            // MD3 Expressive 动效方案：带弹性的空间/效果弹簧，配合浮动岛底栏等组件。
            motionScheme = MotionScheme.expressive(),
            content = content,
        )
    }
}
