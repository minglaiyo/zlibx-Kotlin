package io.github.minglaiyo.zlibx.app

import io.github.minglaiyo.zlibx.core.designsystem.AppMotion
import org.junit.Assert.assertEquals
import org.junit.Test

/** 把 Android Design「Predictive back」规范的数值钉住，防止后续改动悄悄漂移。 */
class AppTransitionsTest {

    @Test
    fun `swap point sits at 35 percent of the navigation timeline`() {
        // 返回手势进度按整条时间轴的百分比驱动，交换点必须正好落在 35% 进度上
        assertEquals(300, AppTransitions.DURATION_MILLIS)
        assertEquals(0.35f, AppMotion.Navigation.SwapFraction, 0f)
        assertEquals(105, AppTransitions.SWAP_MILLIS)
    }

    @Test
    fun `scales follow the predictive back spec`() {
        assertEquals(0.9f, AppTransitions.EXIT_SCALE, 0f)
        assertEquals(1.1f, AppTransitions.ENTER_SCALE, 0f)
    }
}
