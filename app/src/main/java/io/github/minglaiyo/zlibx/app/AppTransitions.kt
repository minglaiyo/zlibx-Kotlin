package io.github.minglaiyo.zlibx.app

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import io.github.minglaiyo.zlibx.core.designsystem.AppMotion

/**
 * 统一页面转场策略，遵循 Material 3 motion：
 *
 * - 二级页前进 / 返回：shared axis X。页面沿 X 轴位移约 1/12 屏宽
 *   （360dp 屏约 30dp），旧页先在 90ms 内淡出，新页延迟 90ms 再用 210ms 淡入，
 *   两页不会同时半透明叠在一起。
 * - 顶层切换：fade through。旧页淡出，新页淡入并从 92% 缩放到 100%，
 *   不做横向推页，避免被误解为浏览历史栈。
 *
 * 转场封装在导航层，升级导航库时只需改这里。
 */
object AppTransitions {

    private const val SlideFraction = 12 // 位移 = 屏宽 / 12 ≈ 30dp

    private val fadeOutSpec = tween<Float>(
        durationMillis = AppMotion.Navigation.FadeOut,
        easing = AppMotion.EmphasizedAccelerate,
    )
    private val fadeInSpec = tween<Float>(
        durationMillis = AppMotion.Navigation.FadeIn,
        delayMillis = AppMotion.Navigation.FadeOut,
        easing = AppMotion.EmphasizedDecelerate,
    )

    private fun <T> slideSpec(duration: Int) =
        tween<T>(durationMillis = duration, easing = AppMotion.StandardEasing)

    /** 前进进入：从右侧位移进入，延迟淡入。 */
    fun forwardEnter(): EnterTransition =
        slideInHorizontally(slideSpec(AppMotion.Navigation.Forward)) { it / SlideFraction } +
            fadeIn(fadeInSpec)

    /** 前进离开：向左位移，快速淡出。 */
    fun forwardExit(): ExitTransition =
        slideOutHorizontally(slideSpec(AppMotion.Navigation.Forward)) { -it / SlideFraction } +
            fadeOut(fadeOutSpec)

    /** 返回进入：从左侧位移进入，延迟淡入。 */
    fun popEnter(): EnterTransition =
        slideInHorizontally(slideSpec(AppMotion.Navigation.Pop)) { -it / SlideFraction } +
            fadeIn(fadeInSpec)

    /** 返回离开：向右位移，快速淡出。 */
    fun popExit(): ExitTransition =
        slideOutHorizontally(slideSpec(AppMotion.Navigation.Pop)) { it / SlideFraction } +
            fadeOut(fadeOutSpec)

    /** 顶层切换进入：延迟淡入 + 轻微放大（fade through）。 */
    fun topLevelEnter(): EnterTransition =
        fadeIn(fadeInSpec) +
            scaleIn(
                animationSpec = tween(
                    durationMillis = AppMotion.Navigation.FadeIn,
                    delayMillis = AppMotion.Navigation.FadeOut,
                    easing = AppMotion.EmphasizedDecelerate,
                ),
                initialScale = 0.92f,
            )

    /** 顶层切换离开：快速淡出，不位移。 */
    fun topLevelExit(): ExitTransition = fadeOut(fadeOutSpec)
}
