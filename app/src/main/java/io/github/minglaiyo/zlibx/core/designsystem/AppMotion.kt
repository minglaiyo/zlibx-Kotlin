package io.github.minglaiyo.zlibx.core.designsystem

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.EaseIn
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween

/**
 * 统一动效令牌（对应设计文档 §8.1）：
 * 点击反馈 100ms / Switch 180ms / Chip 180ms / 底部导航 200ms /
 * Tab 切换 200ms / 页面切换 250ms / 图书卡片进入 250ms /
 * 空状态进入 350ms / 封面加载 250ms。
 */
object AppMotion {
    /** 点击反馈。 */
    const val Instant = 100
    /** Switch / Chip 状态。 */
    const val Fast = 180
    /** 标准：导航、Tab、淡入淡出。 */
    const val Standard = 200
    /** 页面切换 / 卡片进入 / 封面。 */
    const val Emphasized = 250

    /** 标准缓动：Material 3 的 emphasized 曲线。 */
    val StandardEasing = CubicBezierEasing(0.2f, 0.0f, 0.0f, 1.0f)
    /** M3 emphasized decelerate：新页面 / 元素进入。 */
    val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
    /** M3 emphasized accelerate：旧页面 / 元素离开。 */
    val EmphasizedAccelerate = CubicBezierEasing(0.3f, 0.0f, 0.8f, 0.15f)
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

    /** 展开区块 / 空状态进入专用时长。 */
    object Expand {
        const val Enter = 250
        const val Exit = 180
        /** 空状态进入。 */
        const val EmptyEnter = 350
    }

    /** 页面转场专用时长。 */
    object Navigation {
        /** M3 shared axis / fade through 的总时长。 */
        const val Forward = 300
        const val Pop = 300
        const val TopLevel = 300
        /** 旧页先淡出的时长。 */
        const val FadeOut = 90
        /** 新页延迟 [FadeOut] 后淡入的时长。 */
        const val FadeIn = 210
    }

    /** 列表与封面。 */
    object Content {
        const val CardEnter = 250
        const val Cover = 250
        const val Tab = 200
    }
}
