package io.github.minglaiyo.zlibx.core.designsystem

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer

/**
 * 列表项轻量进入：仅淡入（250ms），不做错峰延迟与大幅位移
 * （文档 §4.3 / §6.6：不要给每个卡片添加复杂的动画状态）。
 * 在 Lazy 列表 item 上调用：`Modifier.staggerEntrance()`。
 */
@Composable
fun Modifier.staggerEntrance(index: Int = 0): Modifier {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(1f, animationSpec = tween(AppMotion.Content.CardEnter))
    }
    return this.graphicsLayer { alpha = progress.value }
}

/**
 * 点击按压反馈：按下时轻微缩小 100ms，仅用于次要的自定义可点击区域；
 * 优先使用 Material 3 组件自带的水波纹反馈。
 */
@Composable
fun Modifier.pressScale(
    interactionSource: InteractionSource,
    pressedScale: Float = 0.98f,
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = tween(AppMotion.Instant),
        label = "pressScale",
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Expressive 量级的 spring 规格常量。Material 3 MotionScheme 的 spatial
 * token 需 @Composable 上下文读取（MaterialTheme.motionScheme），而
 * BoundsTransform 不是 composable，故在此固化等量级常量。
 * 页面转场已改 M3 shared axis / fade through 的 tween 方案
 * （见 AppTransitions），spring 只剩封面共享元素在用。
 */
object ExpressiveSpring {
    /** 封面共享元素 bounds：轻微欠阻尼，落位有一点弹性。 */
    fun <T> sharedCover(): FiniteAnimationSpec<T> =
        spring(dampingRatio = 0.85f, stiffness = 380f)
}
