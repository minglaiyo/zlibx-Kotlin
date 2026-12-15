package io.github.minglaiyo.zlibx.core.designsystem

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay

/**
 * MD3 Expressive 列表入场：淡入 + 上移，spring 物理曲线取
 * [MaterialTheme.motionScheme] 的 spatial token，按下标错峰。
 * 只对首屏若干项错峰（下标封顶），滚动中途出现的项不长时间等待。
 * 在 Lazy 列表 item 上调用：`Modifier.staggerEntrance(index)`，
 * 需要 itemsIndexed 拿到下标。
 */
@Composable
fun Modifier.staggerEntrance(index: Int): Modifier {
    val progress = remember { Animatable(0f) }
    val spec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    LaunchedEffect(Unit) {
        delay((index.coerceIn(0, MAX_STAGGER_INDEX) * STAGGER_STEP_MS).toLong())
        progress.animateTo(1f, animationSpec = spec)
    }
    return this.graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * ENTRANCE_OFFSET_PX
    }
}

/**
 * MD3 Expressive 按压反馈：按下时轻微缩小，松开以 spring 弹回。
 * 与 clickable 共用同一个 [interactionSource] 传入。
 */
@Composable
fun Modifier.pressScale(
    interactionSource: InteractionSource,
    pressedScale: Float = 0.97f,
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "pressScale",
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

private const val MAX_STAGGER_INDEX = 8
private const val STAGGER_STEP_MS = 35
private const val ENTRANCE_OFFSET_PX = 48f
