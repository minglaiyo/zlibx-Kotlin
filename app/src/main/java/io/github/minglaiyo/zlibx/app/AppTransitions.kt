package io.github.minglaiyo.zlibx.app

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import io.github.minglaiyo.zlibx.core.designsystem.AppMotion
import kotlin.math.roundToInt

/**
 * 页面转场：安卓原生 MD3 风格，全应用只有这一套。
 *
 * 不做横向整页滑动——那是 iOS 的转场语言。这里按安卓官方规范来：
 *
 * - **返回手势**：Android Design「Predictive back」对全屏页面的规定。
 *   当前页缩到 90% 并淡出，在手势进度 35% 处完全消失；上一页从 110%
 *   缩回原尺寸、从 35% 处开始淡入（fade through）。松手提交就继续做完，
 *   取消手势由 NavHost 沿同一条曲线退回。
 * - **前进 / 点返回键**（没有手势进度）：同一条时间轴直接播完，所以
 *   点返回和手势返回看起来是同一个动画。
 * - **底部导航切换**：MD3 fade through——旧页先淡出，新页从 92% 放大淡入。
 *
 * 手势进度是按整条转场时间轴的百分比驱动的（NavHost 对转场调
 * `seekTo(progress)`，每个动画在「进度 × 总时长」这个时间点求值），所以
 * 35% 的交换点用时长表达：退场淡出只占总时长的 35%，入场淡入延迟到
 * 35% 再开始。
 *
 * 转场封装在导航层，升级导航库时只需改这里。
 */
object AppTransitions {

    /** 整条页面转场时间轴（毫秒）。 */
    val DURATION_MILLIS: Int = AppMotion.Navigation.Duration

    /** 退场页淡出结束、入场页淡入开始的时间点：总时长的 35%（规范值）。 */
    val SWAP_MILLIS: Int = (DURATION_MILLIS * AppMotion.Navigation.SwapFraction).roundToInt()

    /** 离开的页面缩到这个比例（规范：Exit Scale 100% → 90%）。 */
    const val EXIT_SCALE: Float = 0.9f

    /** 到达的页面从这个比例落回原尺寸（规范：Enter Scale 110% → 100%）。 */
    const val ENTER_SCALE: Float = 1.1f

    /** 底部导航切换时，到达的页面从这个比例放大到原尺寸（MD3 fade through）。 */
    const val TOP_LEVEL_ENTER_SCALE: Float = 0.92f

    private val easing = AppMotion.PredictiveBackEasing

    /** 到达的页面：从 110% 落回原尺寸，淡入从交换点开始。 */
    fun enter(): EnterTransition =
        fadeIn(
            animationSpec = tween(
                durationMillis = DURATION_MILLIS - SWAP_MILLIS,
                delayMillis = SWAP_MILLIS,
                easing = easing,
            ),
        ) + scaleIn(
            animationSpec = tween(durationMillis = DURATION_MILLIS, easing = easing),
            initialScale = ENTER_SCALE,
        )

    /** 离开的页面：缩到 90%，淡出在交换点完成。 */
    fun exit(): ExitTransition =
        fadeOut(animationSpec = tween(durationMillis = SWAP_MILLIS, easing = easing)) +
            scaleOut(
                animationSpec = tween(durationMillis = DURATION_MILLIS, easing = easing),
                targetScale = EXIT_SCALE,
            )

    /** 底部导航切换：到达的页面在旧页淡出后，从 92% 放大淡入。 */
    fun topLevelEnter(): EnterTransition =
        fadeIn(
            animationSpec = tween(
                durationMillis = AppMotion.Navigation.TopLevelEnter,
                delayMillis = AppMotion.Navigation.TopLevelExit,
                easing = AppMotion.EmphasizedDecelerate,
            ),
        ) + scaleIn(
            animationSpec = tween(
                durationMillis = AppMotion.Navigation.TopLevelEnter,
                delayMillis = AppMotion.Navigation.TopLevelExit,
                easing = AppMotion.EmphasizedDecelerate,
            ),
            initialScale = TOP_LEVEL_ENTER_SCALE,
        )

    /** 底部导航切换：旧页先淡出。 */
    fun topLevelExit(): ExitTransition =
        fadeOut(
            animationSpec = tween(
                durationMillis = AppMotion.Navigation.TopLevelExit,
                easing = AppMotion.EmphasizedAccelerate,
            ),
        )
}
