package io.github.minglaiyo.zlibx.app

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.unit.IntOffset
import io.github.minglaiyo.zlibx.core.designsystem.AppMotion
import io.github.minglaiyo.zlibx.core.designsystem.ExpressiveSpring

/**
 * 统一页面转场策略。把转场封装在导航层，升级导航库时只需改这里。
 *
 * 前进/返回改为 spring 侧推（规格见 [ExpressiveSpring]，对应 expressive
 * spatial token 量级；转场 lambda 非 composable，读不到 MotionScheme，
 * 故用固化常量）：
 * - 前进：新页自右侧整幅推入；旧页缩到 0.85 + 淡出 + 轻微左移，
 *   形成层次纵深（与封面共享元素叠加时旧页退后、新页覆盖）。
 * - 返回：反向。退出页向右整幅滑出并缩到 0.9，transformOrigin 取
 *   左侧中心——近似预测性返回的 pivot（页面像被从左缘牵引离开）。
 *   注意这只是 pivot 近似：本代码没有把系统预测性返回手势进度绑定到
 *   转场进度；若导航库在手势中 seek 该转场，pivot 会在 seek 过程中
 *   生效，但进度映射由库决定，非此处实现。
 * - 顶层切换：纯淡入淡出 200ms，不做横向推页（避免误解为浏览历史栈）。
 */
object AppTransitions {

    /** 前进进入：新页自右侧整幅侧推 + 淡入。 */
    fun forwardEnter(): EnterTransition =
        slideInHorizontally(animationSpec = ExpressiveSpring.pagePush<IntOffset>()) { it } +
            fadeIn(animationSpec = ExpressiveSpring.pagePush())

    /** 前进去除：旧页缩到 0.85（中心为轴）+ 淡出 + 轻微左移。 */
    fun forwardExit(): ExitTransition =
        scaleOut(
            animationSpec = ExpressiveSpring.pagePush(),
            targetScale = 0.85f,
            transformOrigin = TransformOrigin(0.5f, 0.5f),
        ) + slideOutHorizontally(animationSpec = ExpressiveSpring.pagePush<IntOffset>()) { -it / 8 } +
            fadeOut(animationSpec = ExpressiveSpring.pagePush())

    /** 返回进入：下层页自 0.85 放大回位 + 淡入 + 轻微右移归位。 */
    fun popEnter(): EnterTransition =
        scaleIn(
            animationSpec = ExpressiveSpring.pagePop(),
            initialScale = 0.85f,
            transformOrigin = TransformOrigin(0.5f, 0.5f),
        ) + slideInHorizontally(animationSpec = ExpressiveSpring.pagePop<IntOffset>()) { -it / 8 } +
            fadeIn(animationSpec = ExpressiveSpring.pagePop())

    /**
     * 返回出去：退出页向右整幅滑出 + 缩到 0.9 + 淡出。
     * transformOrigin 左侧中心（0, 0.5）作预测性返回 pivot 近似。
     */
    fun popExit(): ExitTransition =
        slideOutHorizontally(animationSpec = ExpressiveSpring.pagePop<IntOffset>()) { it } +
            scaleOut(
                animationSpec = ExpressiveSpring.pagePop(),
                targetScale = 0.9f,
                transformOrigin = TransformOrigin(0f, 0.5f),
            ) + fadeOut(animationSpec = ExpressiveSpring.pagePop())

    /** 顶层切换进入：纯淡入 200ms，避免页面整体跳动。 */
    fun topLevelEnter(): EnterTransition =
        fadeIn(animationSpec = tween(AppMotion.Navigation.TopLevel))

    /** 顶层切换出去：短淡出。 */
    fun topLevelExit(): ExitTransition =
        fadeOut(animationSpec = tween(AppMotion.Navigation.TopLevel))
}
