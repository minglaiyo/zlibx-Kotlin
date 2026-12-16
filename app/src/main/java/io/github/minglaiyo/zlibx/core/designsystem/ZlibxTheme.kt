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
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import io.github.minglaiyo.zlibx.core.datastore.ThemeMode

/*
 * 应用默认配色（设计文档 §2.1）：柔和灰粉色主色、中性灰紫色次级色、
 * 暖白背景与轻微粉色表面；低对比度边框，遵循 Material 3 错误色体系。
 * 支持 Android 12+ 动态取色，关闭时回退到这组默认配色。
 */
private val LightColors = lightColorScheme(
    primary = Color(0xFF8C5A66),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFD9E1),
    onPrimaryContainer = Color(0xFF3B0717),
    secondary = Color(0xFF6E5A73),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFEDDCEC),
    onSecondaryContainer = Color(0xFF26152B),
    tertiary = Color(0xFF7A5A62),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFD9E0),
    onTertiaryContainer = Color(0xFF2E141B),
    background = Color(0xFFFFF8F8),
    onBackground = Color(0xFF22191B),
    surface = Color(0xFFFFF8F8),
    onSurface = Color(0xFF22191B),
    surfaceVariant = Color(0xFFF0DDE2),
    onSurfaceVariant = Color(0xFF534347),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFDF2F4),
    surfaceContainer = Color(0xFFF9ECEF),
    surfaceContainerHigh = Color(0xFFF3E4E7),
    surfaceContainerHighest = Color(0xFFEDDEE1),
    outline = Color(0xFF857377),
    outlineVariant = Color(0xFFD6C2C7),
    inverseSurface = Color(0xFF382E31),
    inverseOnSurface = Color(0xFFFBEFF0),
    inversePrimary = Color(0xFFFFB1C5),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    scrim = Color(0xFF000000),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFFFB1C5),
    onPrimary = Color(0xFF541D2D),
    primaryContainer = Color(0xFF6E3344),
    onPrimaryContainer = Color(0xFFFFD9E1),
    secondary = Color(0xFFD5BFCB),
    onSecondary = Color(0xFF3A2D36),
    secondaryContainer = Color(0xFF52414C),
    onSecondaryContainer = Color(0xFFF2DCE7),
    tertiary = Color(0xFFE3BDC6),
    onTertiary = Color(0xFF45262E),
    tertiaryContainer = Color(0xFF5E3C44),
    onTertiaryContainer = Color(0xFFFFD9E0),
    background = Color(0xFF1A1113),
    onBackground = Color(0xFFEFDFE1),
    surface = Color(0xFF1A1113),
    onSurface = Color(0xFFEFDFE1),
    surfaceVariant = Color(0xFF524347),
    onSurfaceVariant = Color(0xFFD6C2C6),
    surfaceContainerLowest = Color(0xFF140C0E),
    surfaceContainerLow = Color(0xFF221A1C),
    surfaceContainer = Color(0xFF271F21),
    surfaceContainerHigh = Color(0xFF322A2C),
    surfaceContainerHighest = Color(0xFF3D3436),
    outline = Color(0xFF9F8C90),
    outlineVariant = Color(0xFF524347),
    inverseSurface = Color(0xFFEFDFE1),
    inverseOnSurface = Color(0xFF382E31),
    inversePrimary = Color(0xFF8C5A66),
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

    MaterialTheme(
        colorScheme = colorScheme,
        typography = AppTypography,
        shapes = AppShapes,
        // 克制的标准 Material 动效方案，避免夸张弹簧与过度位移（文档 §1.2 / §8）。
        motionScheme = MotionScheme.standard(),
        content = content,
    )
}
