package io.github.minglaiyo.zlibx.core.designsystem

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.EaseIn
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween

/**
 * 统一动效令牌（对应设计文档 §5 / §6.1）。
 *
 * 目标：快速、克制、连续。同类交互复用同一时长与缓动，业务代码里
 * 不散落 magic number。动画只反映状态，不负责状态本身。
 */
object AppMotion {
    /** 极短反馈：按钮按下、图标反馈。 */
    const val Instant = 80
    /** 快速：Chip / Tab 选中、菜单、Toolbar 显隐。 */
    const val Fast = 120
    /** 标准：小展开、列表局部变化、淡入淡出。 */
    const val Standard = 200
    /** 强调：页面前进 / 返回、容器尺寸变化。 */
    const val Emphasized = 280

    /** 标准缓动：Material 3 的 emphasized 曲线。 */
    val StandardEasing = CubicBezierEasing(0.2f, 0.0f, 0.0f, 1.0f)
    /** 进入缓动：减速，元素进入视口。 */
    val EnterEasing = EaseOut
    /** 退出缓动：加速，元素离开视口。 */
    val ExitEasing = EaseIn
    /** 线性：仅用于进度等连续量。 */
    val Linear = LinearEasing

    /** 标准 tween spec。 */
    fun <T> standard(
        durationMillis: Int = Standard,
        easing: androidx.compose.animation.core.Easing = StandardEasing,
    ): FiniteAnimationSpec<T> = tween(durationMillis = durationMillis, easing = easing)

    /** 快速 tween spec。 */
    fun <T> fast(
        durationMillis: Int = Fast,
        easing: androidx.compose.animation.core.Easing = EnterEasing,
    ): FiniteAnimationSpec<T> = tween(durationMillis = durationMillis, easing = easing)

    /** 仅用于可交互物理反馈（拖拽）的 spring，不用于普通转场。 */
    fun <T> interactiveSpring(): FiniteAnimationSpec<T> =
        spring(dampingRatio = 0.8f, stiffness = 400f)

    /** 展开区块专用时长。 */
    object Expand {
        const val Enter = 220
        const val Exit = 180
    }

    /** 页面转场专用时长。 */
    object Navigation {
        const val Forward = 280
        const val Pop = 280
        const val TopLevel = 200
    }
}
