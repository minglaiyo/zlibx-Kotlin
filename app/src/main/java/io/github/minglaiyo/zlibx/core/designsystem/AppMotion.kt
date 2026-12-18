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
    /**
     * 返回转场缓动：Material 3 emphasized-decelerate（快起步、慢落定）。
     * 返回要在首帧就给出明确位移，才不会被首帧组帧耗时读成「卡住再跳」。
     */
    val PopEasing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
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

    /**
     * 页面转场专用时长：前进/顶层纯淡入淡出 150ms；返回纯缩放 220ms。
     * 返回原为 120ms，约 7 帧（60Hz）：返回第一帧要重建下层页面与
     * 底栏，只要丢 1~2 帧整段动画就被吃掉，观感是「卡一下直接跳回」。
     * 220ms + PopEasing 减速曲线让起势明确、收尾柔和；预测性返回
     * 手势 seek 仍按进度驱动，松手只补剩余进度。
     */
    object Navigation {
        const val Forward = 150
        const val Pop = 220
        const val TopLevel = 150
    }

    /** 列表与封面。 */
    object Content {
        const val CardEnter = 250
        const val Cover = 250
        const val Tab = 200
    }
}
