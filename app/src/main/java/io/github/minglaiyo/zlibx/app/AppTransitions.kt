package io.github.minglaiyo.zlibx.app

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.ui.graphics.TransformOrigin
import io.github.minglaiyo.zlibx.core.datastore.PageTransitionStyle
import io.github.minglaiyo.zlibx.core.designsystem.AppMotion

/**
 * 统一页面转场策略（设置页可切换风格，实时生效）。
 *
 * 四种风格都是整套策略，前进 / 返回 / 手势 seek 全部对齐：
 * - [PageTransitionStyle.INSTANT]：双向 [EnterTransition.None]，零转场开销；
 * - [PageTransitionStyle.SLIDE]：纯位移滑动（只动 translationX，不碰
 *   alpha / scale / clip，也不做离屏圆角裁剪）。前进新页从右滑入、旧页
 *   向左退出；返回旧页从左侧滑回、当前页向右滑出。位移方向与系统预测
 *   性返回手势完全一致，手势进度直接映射为滑动进度；
 * - [PageTransitionStyle.FADE]：双向交叉淡化，无位移缩放；
 * - [PageTransitionStyle.ZOOM]：前进淡入淡出；返回当前页缩小到 92%
 *   退场（无 alpha），上一页静置在下层直接露出。不再叠加全屏圆角
 *   clipping（旧版 page 包装每帧对整页做圆角裁剪，是返回卡顿主因之一）。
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

    private fun slideIn(fromRight: Boolean, durationMillis: Int, easing: Easing) =
        slideInHorizontally(
            animationSpec = tween(durationMillis = durationMillis, easing = easing),
            initialOffsetX = { fullWidth -> if (fromRight) fullWidth else -fullWidth },
        )

    private fun slideOut(toRight: Boolean, durationMillis: Int, easing: Easing) =
        slideOutHorizontally(
            animationSpec = tween(durationMillis = durationMillis, easing = easing),
            targetOffsetX = { fullWidth -> if (toRight) fullWidth else -fullWidth },
        )

    /** 前进进入：新页进入。 */
    fun forwardEnter(style: PageTransitionStyle): EnterTransition = when (style) {
        PageTransitionStyle.INSTANT -> EnterTransition.None
        // 新页从右侧滑入，与返回手势方向一致。
        PageTransitionStyle.SLIDE -> slideIn(
            fromRight = true,
            durationMillis = AppMotion.Navigation.Forward,
            easing = AppMotion.StandardEasing,
        )
        PageTransitionStyle.FADE, PageTransitionStyle.ZOOM ->
            fadeIn(fadeInSpec(AppMotion.Navigation.Forward))
    }

    /** 前进离开：旧页退出。 */
    fun forwardExit(style: PageTransitionStyle): ExitTransition = when (style) {
        PageTransitionStyle.INSTANT -> ExitTransition.None
        // 旧页向左滑出，与新页滑动等长同曲线，两页并排移动不重叠。
        PageTransitionStyle.SLIDE -> slideOut(
            toRight = false,
            durationMillis = AppMotion.Navigation.Forward,
            easing = AppMotion.StandardEasing,
        )
        PageTransitionStyle.FADE, PageTransitionStyle.ZOOM ->
            fadeOut(fadeOutSpec(AppMotion.Navigation.Forward))
    }

    /** 返回进入：上一页回归。 */
    fun popEnter(style: PageTransitionStyle): EnterTransition = when (style) {
        PageTransitionStyle.INSTANT -> EnterTransition.None
        // 上一页原本在左侧，向右滑回原位。
        PageTransitionStyle.SLIDE -> slideIn(
            fromRight = false,
            durationMillis = AppMotion.Navigation.Pop,
            easing = AppMotion.PopEasing,
        )
        PageTransitionStyle.FADE -> fadeIn(fadeInSpec(AppMotion.Navigation.Forward))
        // 缩放风格：上一页不透明静置在下层直接露出。
        PageTransitionStyle.ZOOM -> EnterTransition.None
    }

    /** 返回离开：当前页退场。 */
    fun popExit(style: PageTransitionStyle): ExitTransition = when (style) {
        PageTransitionStyle.INSTANT -> ExitTransition.None
        // 当前页向右滑出，与返回手势进度一致。
        PageTransitionStyle.SLIDE -> slideOut(
            toRight = true,
            durationMillis = AppMotion.Navigation.Pop,
            easing = AppMotion.PopEasing,
        )
        PageTransitionStyle.FADE -> fadeOut(fadeOutSpec(AppMotion.Navigation.Forward))
        // 返回时当前页纯缩放到 92% 退场（无 alpha）。
        PageTransitionStyle.ZOOM -> scaleOut(
            animationSpec = tween(
                durationMillis = AppMotion.Navigation.Pop,
                easing = AppMotion.PopEasing,
            ),
            targetScale = 0.92f,
            transformOrigin = TransformOrigin.Center,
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
