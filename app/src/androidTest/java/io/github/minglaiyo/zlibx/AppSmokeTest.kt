package io.github.minglaiyo.zlibx

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 阶段 0 冒烟：空壳能起来、三个顶层入口都在、设置页能渲染。
 * 这是「启动不崩 + 导航骨架存在」的最低保证，业务断言留给后续阶段。
 */
@RunWith(AndroidJUnit4::class)
class AppSmokeTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun bottomNavigationShowsAllTopLevelDestinations() {
        composeRule.onNodeWithText("搜索").assertIsDisplayed()
        composeRule.onNodeWithText("书架").assertIsDisplayed()
        composeRule.onNodeWithText("设置").assertIsDisplayed()
    }

    @Test
    fun settingsScreenRendersAppearanceSection() {
        composeRule.onNodeWithText("设置").performClick()
        composeRule.onNodeWithText("外观").assertIsDisplayed()
        composeRule.onNodeWithText("动态取色").assertIsDisplayed()
    }
}
