package io.github.minglaiyo.zlibx.app

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import io.github.minglaiyo.zlibx.core.datastore.PageTransitionStyle
import io.github.minglaiyo.zlibx.core.designsystem.AppMotion
import kotlin.math.roundToInt

/**
 * 统一页面转场策略（设置页可切换风格，实时生效）。
 *
 * 四种风格都是整套策略，前进 / 返回 / 手势 seek 全部对齐：
 * - [PageTransitionStyle.INSTANT]：双向 [EnterTransition.None]，零转场开销；
 * - [PageTransitionStyle.SLIDE]：借鉴 MyGoolApk 的分层滑动（只动
 *   translationX，不碰 alpha / scale / clip，也不做离屏圆角裁剪）。
 *   前进新页从右滑入（100%→0），下层页向左退 22%（视差）并压暗 10%；
 *   返回当前页向右滑出（0→100%），下层页从 -22% 滑回原位、压暗淡出。
 *   位移方向与系统预测性返回手势完全一致，手势进度直接映射为滑动进度；
 * - [PageTransitionStyle.FADE]：双向交叉淡化，无位移缩放；
 * - [PageTransitionStyle.ZOOM]：前进淡入淡出；返回当前页缩小到 92%
 *   退场（无 alpha），上一页静置在下层直接露出。不再叠加全屏圆角
 *   clipping（旧版 page 包装每帧对整页做圆角裁剪，是返回卡顿主因之一）。
 *
 * 返回（popEnter / popExit）统一为滑动：除「极速（无动画）」外，无论
 * 前进选哪种风格，返回都按滑动方向驱动，保证与预测性返回手势一致。
 * 全部导航时长统一 135ms（见 AppMotion.Navigation）。
 *
 * 转场封装在导航层，升级导航库时只需改这里。
 */
object AppTransitions {

    private fun fadeInSpec(durationMillis: Int) = tween<Float>(
        durationMillis = durationMillis,
        easing = AppMotion.StandardEasing,
    )

    private fun fadeOutSpec(durationMillis: Int) = tween<Float>(
        durationMillis = durationMillis,
        easing = AppMotion.StandardEasing,
    )

    /** 下层页被覆盖时的视差位移（占页宽比例）：向左退 22%。 */
    const val COVERED_SHIFT_FRACTION: Float = -0.22f

    /** 下层页被覆盖时的压暗遮罩不透明度（MyGoolApk 同款 black/10）。 */
    const val COVERED_SCRIM_ALPHA: Float = 0.10f

    private fun slideIn(fraction: Float, durationMillis: Int, easing: Easing) =
        slideInHorizontally(
            animationSpec = tween(durationMillis = durationMillis, easing = easing),
            initialOffsetX = { fullWidth -> (fullWidth * fraction).roundToInt() },
        )

    private fun slideOut(fraction: Float, durationMillis: Int, easing: Easing) =
        slideOutHorizontally(
            animationSpec = tween(durationMillis = durationMillis, easing = easing),
            targetOffsetX = { fullWidth -> (fullWidth * fraction).roundToInt() },
        )

    /** 前进进入：新页进入。 */
    fun forwardEnter(style: PageTransitionStyle): EnterTransition = when (style) {
        PageTransitionStyle.INSTANT -> EnterTransition.None
        // 新页从右侧整页滑入（100%→0），盖住下层页。
        PageTransitionStyle.SLIDE -> slideIn(
            fraction = 1f,
            durationMillis = AppMotion.Navigation.Forward,
            easing = AppMotion.PopEasing,
        )
        PageTransitionStyle.FADE, PageTransitionStyle.ZOOM ->
            fadeIn(fadeInSpec(AppMotion.Navigation.Forward))
    }

    /** 前进离开：旧页退出。 */
    fun forwardExit(style: PageTransitionStyle): ExitTransition = when (style) {
        PageTransitionStyle.INSTANT -> ExitTransition.None
        // 旧页不滑走，只向左退 22% 作视差并衬在新页下方。
        PageTransitionStyle.SLIDE -> slideOut(
            fraction = COVERED_SHIFT_FRACTION,
            durationMillis = AppMotion.Navigation.Forward,
            easing = AppMotion.PopEasing,
        )
        PageTransitionStyle.FADE, PageTransitionStyle.ZOOM ->
            fadeOut(fadeOutSpec(AppMotion.Navigation.Forward))
    }

    /** 返回进入：上一页从 -22% 视差位滑回原位（除极速外统一滑动）。 */
    fun popEnter(style: PageTransitionStyle): EnterTransition =
        if (style == PageTransitionStyle.INSTANT) {
            EnterTransition.None
        } else {
            slideIn(
                fraction = COVERED_SHIFT_FRACTION,
                durationMillis = AppMotion.Navigation.Pop,
                easing = AppMotion.PopEasing,
            )
        }

    /** 返回离开：当前页向右整页滑出（除极速外统一滑动）。 */
    fun popExit(style: PageTransitionStyle): ExitTransition =
        if (style == PageTransitionStyle.INSTANT) {
            ExitTransition.None
        } else {
            slideOut(
                fraction = 1f,
                durationMillis = AppMotion.Navigation.Pop,
                easing = AppMotion.PopEasing,
            )
        }

    /** 顶层切换进入：淡入（极速模式直接切换）。 */
    fun topLevelEnter(style: PageTransitionStyle): EnterTransition =
        if (style == PageTransitionStyle.INSTANT) {
            EnterTransition.None
        } else {
            fadeIn(fadeInSpec(AppMotion.Navigation.TopLevel))
        }

    /** 顶层切换离开：淡出（极速模式直接切换）。 */
    fun topLevelExit(style: PageTransitionStyle): ExitTransition =
        if (style == PageTransitionStyle.INSTANT) {
            ExitTransition.None
        } else {
            fadeOut(fadeOutSpec(AppMotion.Navigation.TopLevel))
        }
}
