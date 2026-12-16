package io.github.minglaiyo.zlibx.app

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.ui.unit.IntOffset
import io.github.minglaiyo.zlibx.core.designsystem.AppMotion

/**
 * 统一页面转场策略（设计文档 §8.2）。把转场封装在导航层，升级导航库时
 * 只需改这里。缓动全部复用 [AppMotion.StandardEasing]，不使用弹簧。
 *
 * - 前进：新页轻微进入 + 淡入；旧页轻微左移淡出（250ms）。
 * - 返回：反向过渡。
 * - 顶层切换：纯淡入淡出 200ms，不做横向推页（避免误解为浏览历史栈）。
 */
object AppTransitions {

    /** 前进进入：从右侧 1/24 宽度轻微滑入 + 淡入。 */
    fun forwardEnter(): EnterTransition {
        val spec = tween<IntOffset>(
            AppMotion.Navigation.Forward,
            easing = AppMotion.StandardEasing,
        )
        return slideInHorizontally(animationSpec = spec) { it / 24 } +
            fadeIn(animationSpec = tween(AppMotion.Navigation.Forward))
    }

    /** 前进去除：轻微左移 + 淡出。 */
    fun forwardExit(): ExitTransition {
        val spec = tween<IntOffset>(
            AppMotion.Navigation.Forward,
            easing = AppMotion.StandardEasing,
        )
        return slideOutHorizontally(animationSpec = spec) { -it / 32 } +
            fadeOut(animationSpec = tween(AppMotion.Navigation.Forward))
    }

    /** 返回进入：从左侧轻微位移 + 淡入。 */
    fun popEnter(): EnterTransition {
        val spec = tween<IntOffset>(
            AppMotion.Navigation.Pop,
            easing = AppMotion.StandardEasing,
        )
        return slideInHorizontally(animationSpec = spec) { -it / 32 } +
            fadeIn(animationSpec = tween(AppMotion.Navigation.Pop))
    }

    /** 返回出去：向右侧滑出 + 淡出。 */
    fun popExit(): ExitTransition {
        val spec = tween<IntOffset>(
            AppMotion.Navigation.Pop,
            easing = AppMotion.StandardEasing,
        )
        return slideOutHorizontally(animationSpec = spec) { it / 24 } +
            fadeOut(animationSpec = tween(AppMotion.Navigation.Pop))
    }

    /** 顶层切换进入：纯淡入 200ms，避免页面整体跳动。 */
    fun topLevelEnter(): EnterTransition =
        fadeIn(animationSpec = tween(AppMotion.Navigation.TopLevel))

    /** 顶层切换出去：短淡出。 */
    fun topLevelExit(): ExitTransition =
        fadeOut(animationSpec = tween(AppMotion.Navigation.TopLevel))
}
