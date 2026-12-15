package io.github.minglaiyo.zlibx.app

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.ui.unit.IntOffset
import io.github.minglaiyo.zlibx.core.designsystem.AppMotion

/**
 * 统一页面转场策略（设计文档 §5.3）。把转场封装在导航层，升级导航库时
 * 只需改这里。缓动全部复用 [AppMotion.StandardEasing]，不自创 spring。
 *
 * - 前进：新页从右侧轻微进入 + 淡入；旧页轻微左移淡出。
 * - 返回：反向过渡。
 * - 顶层切换：短淡入 + 极轻微位移，不做横向推页（避免误解为浏览历史栈）。
 *
 * 这些函数本身不依赖导航作用域，可在任意 `enterTransition/exitTransition`
 * lambda 中直接调用；位移量使用相对比例，与屏幕宽度无关。
 */
object AppTransitions {

    /** 前进进入：从右侧 1/12 宽度滑入 + 淡入。 */
    fun forwardEnter(): EnterTransition {
        val spec = tween<IntOffset>(
            AppMotion.Navigation.Forward,
            easing = AppMotion.StandardEasing,
        )
        return slideInHorizontally(animationSpec = spec) { it / 12 } +
            fadeIn(animationSpec = tween(AppMotion.Navigation.Forward))
    }

    /** 前进去除：向左轻微位移 + 淡出。 */
    fun forwardExit(): ExitTransition {
        val spec = tween<IntOffset>(
            AppMotion.Navigation.Forward,
            easing = AppMotion.StandardEasing,
        )
        return slideOutHorizontally(animationSpec = spec) { -it / 24 } +
            fadeOut(animationSpec = tween(AppMotion.Navigation.Forward))
    }

    /** 返回进入：从左侧轻微位移 + 淡入。 */
    fun popEnter(): EnterTransition {
        val spec = tween<IntOffset>(
            AppMotion.Navigation.Pop,
            easing = AppMotion.StandardEasing,
        )
        return slideInHorizontally(animationSpec = spec) { -it / 24 } +
            fadeIn(animationSpec = tween(AppMotion.Navigation.Pop))
    }

    /** 返回出去：向右侧滑出 + 淡出。 */
    fun popExit(): ExitTransition {
        val spec = tween<IntOffset>(
            AppMotion.Navigation.Pop,
            easing = AppMotion.StandardEasing,
        )
        return slideOutHorizontally(animationSpec = spec) { it / 12 } +
            fadeOut(animationSpec = tween(AppMotion.Navigation.Pop))
    }

    /** 顶层切换进入：短淡入 + 极轻微垂直位移，不用横向推页。 */
    fun topLevelEnter(): EnterTransition =
        fadeIn(animationSpec = tween(AppMotion.Navigation.TopLevel)) +
            slideInVertically(animationSpec = tween(AppMotion.Navigation.TopLevel)) { it / 40 }

    /** 顶层切换出去：短淡出。 */
    fun topLevelExit(): ExitTransition =
        fadeOut(animationSpec = tween(AppMotion.Navigation.TopLevel))
}
