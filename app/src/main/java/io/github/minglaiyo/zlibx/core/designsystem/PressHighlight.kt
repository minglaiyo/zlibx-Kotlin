package io.github.minglaiyo.zlibx.core.designsystem

import android.graphics.RuntimeShader
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.max

/**
 * 按压高光：AGSL RuntimeShader 径向渐变跟随触点，强度由
 * spring(dampingRatio=0.5, stiffness=300) 驱动（按下涨起、松开
 * 带一点过冲衰减）。与现有 [pressScale] 叠加使用（本修饰符内含
 * pressScale，调用方不要再叠一层）。
 *
 * - minSdk 33，RuntimeShader（API 33+）全覆盖；仍 runCatching 兜底，
 *   shader 创建失败时退化为纯 pressScale。
 * - 触点用 Initial pass 只观察不消费，不影响 clickable 的点击/水波纹。
 * - 高光绘制在内容之上、调用方 clip 之内（调用方需先 clip 形状，
 *   否则高光是方角矩形）。
 */
@Composable
fun Modifier.pressHighlight(
    interactionSource: InteractionSource,
    highlightColor: Color = Color.White.copy(alpha = 0.28f),
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    var touch by remember { mutableStateOf(Offset.Unspecified) }
    val strength = remember { Animatable(0f) }
    LaunchedEffect(pressed) {
        strength.animateTo(
            targetValue = if (pressed) 1f else 0f,
            animationSpec = spring(dampingRatio = 0.5f, stiffness = 300f),
        )
    }
    val shader = remember { runCatching { RuntimeShader(PRESS_HIGHLIGHT_AGSL) }.getOrNull() }

    var result = this.pressScale(interactionSource)
    result = result.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                event.changes.forEach { change ->
                    if (change.pressed) touch = change.position
                }
            }
        }
    }
    if (shader != null) {
        result = result.drawWithContent {
            drawContent()
            val s = strength.value
            if (s > 0.001f) {
                val center = if (touch == Offset.Unspecified) {
                    Offset(size.width / 2f, size.height / 2f)
                } else {
                    touch
                }
                shader.setFloatUniform("center", center.x, center.y)
                shader.setFloatUniform("radius", max(size.width, size.height) * 0.75f)
                shader.setFloatUniform("strength", s)
                shader.setFloatUniform(
                    "tint",
                    highlightColor.red,
                    highlightColor.green,
                    highlightColor.blue,
                    highlightColor.alpha,
                )
                drawRect(
                    brush = ShaderBrush(shader),
                    size = size,
                    blendMode = BlendMode.Plus,
                )
            }
        }
    }
    return result
}

/** 自写 AGSL：以触点为心的径向衰减高光，smoothstep 做柔边。 */
private const val PRESS_HIGHLIGHT_AGSL = """
uniform float2 center;
uniform float radius;
uniform float strength;
uniform float4 tint;

half4 main(float2 fragCoord) {
    float dist = distance(fragCoord, center);
    float falloff = smoothstep(radius, 0.0, dist);
    float a = falloff * strength;
    return half4(tint.rgb * tint.a * a, tint.a * a);
}
"""
