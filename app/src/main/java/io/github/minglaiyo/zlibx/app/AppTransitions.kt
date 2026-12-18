package io.github.minglaiyo.zlibx.app

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import io.github.minglaiyo.zlibx.core.designsystem.AppMotion

/**
 * 统一页面转场策略：最简洁的纯淡入淡出（150ms）。
 *
 * 前进 / 返回 / 顶层切换一律无位移、无缩放、无延迟：shared axis
 * 小位移 + 顺序淡入淡出 + 封面共享 morph 在真机上叠加掉帧、
 * 观感花哨（2026-12-18 真机反馈），已整套去掉。预测性返回的
 * 整页缩放预览也在 AndroidManifest 关闭
 * （enableOnBackInvokedCallback=false），返回即刻触发本淡出。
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

    /** 前进进入：纯淡入。 */
    fun forwardEnter(): EnterTransition =
        fadeIn(fadeInSpec(AppMotion.Navigation.Forward))

    /** 前进离开：纯淡出。 */
    fun forwardExit(): ExitTransition =
        fadeOut(fadeOutSpec(AppMotion.Navigation.Forward))

    /** 返回进入：纯淡入。 */
    fun popEnter(): EnterTransition =
        fadeIn(fadeInSpec(AppMotion.Navigation.Pop))

    /** 返回离开：纯淡出。 */
    fun popExit(): ExitTransition =
        fadeOut(fadeOutSpec(AppMotion.Navigation.Pop))

    /** 顶层切换进入：纯淡入。 */
    fun topLevelEnter(): EnterTransition =
        fadeIn(fadeInSpec(AppMotion.Navigation.TopLevel))

    /** 顶层切换离开：纯淡出。 */
    fun topLevelExit(): ExitTransition =
        fadeOut(fadeOutSpec(AppMotion.Navigation.TopLevel))
}
