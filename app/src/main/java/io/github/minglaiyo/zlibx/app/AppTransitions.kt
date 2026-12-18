package io.github.minglaiyo.zlibx.app

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.ui.graphics.TransformOrigin
import io.github.minglaiyo.zlibx.core.designsystem.AppMotion

/**
 * 统一页面转场策略：前进/顶层纯淡入淡出，返回纯缩放。
 *
 * shared axis 小位移 + 顺序淡入淡出 + 封面共享 morph 在真机上
 * 叠加掉帧、观感花哨（2026-12-18 真机反馈），已整套去掉。
 * 预测性返回已在 Manifest 开启（enableOnBackInvokedCallback=true），
 * navigation-compose 以 seekable 方式驱动 pop 转场：手势进度
 * 直接映射到 [popExit] 的缩放进度，圆角裁剪由页面容器按同一
 * transition 进度在绘制阶段施加（见 ZlibxApp 的 page 包装），
 * 静止时不裁剪。返回全程无 alpha：当前页不透明缩放，上一页
 * 不透明静置在下层露出，避免双页淡入淡出的离屏混合开销；
 * 松手确认后只补完剩余缩放进度，不再叠淡出拖尾。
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

    /** 返回进入：无动画，上一页不透明静置在下层直接露出。 */
    fun popEnter(): EnterTransition = EnterTransition.None

    /** 返回离开：纯缩放至 90%（无 alpha），手势 seek / 松手补尾同 spec。 */
    fun popExit(): ExitTransition = scaleOut(
        animationSpec = tween(
            durationMillis = AppMotion.Navigation.Pop,
            easing = AppMotion.PopEasing,
        ),
        targetScale = 0.90f,
        transformOrigin = TransformOrigin.Center,
    )

    /** 顶层切换进入：纯淡入。 */
    fun topLevelEnter(): EnterTransition =
        fadeIn(fadeInSpec(AppMotion.Navigation.TopLevel))

    /** 顶层切换离开：纯淡出。 */
    fun topLevelExit(): ExitTransition =
        fadeOut(fadeOutSpec(AppMotion.Navigation.TopLevel))
}
