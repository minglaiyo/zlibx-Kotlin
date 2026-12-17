package io.github.minglaiyo.zlibx.app

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.LibraryBooks
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.ui.graphics.vector.ImageVector
import io.github.minglaiyo.zlibx.R

/**
 * 顶层导航（设计文档 §3.1）：3–4 个一级目的地。使用 Material 标准的
 * 「未选中轮廓 / 选中实心」图标对，符合 Android 原生惯例。
 *
 * 第一个 tab 是「发现」（原版推荐页布局：搜索胶囊 + 时段问候语 +
 * 随机推荐流），图标对齐原版底栏的火焰；搜索是发现页里点搜索胶囊
 * 进入的二级页。「账号」tab 对齐 Flutter 原版的 AccountScreen：资料
 * 卡 + 各功能入口（我的图书馆 / 我的书单 / 浏览历史 / 下载书架）都
 * 收在账号页内。
 */
enum class TopLevelDestination(
    val route: String,
    @param:StringRes val labelRes: Int,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
) {
    SEARCH(
        "search",
        R.string.nav_search,
        Icons.Outlined.LocalFireDepartment,
        Icons.Filled.LocalFireDepartment,
    ),
    LIBRARY(
        "library",
        R.string.nav_library,
        Icons.Outlined.LibraryBooks,
        Icons.Filled.LibraryBooks,
    ),
    ACCOUNT(
        "account",
        R.string.nav_account,
        Icons.Outlined.Person,
        Icons.Filled.Person,
    ),
    SETTINGS(
        "settings",
        R.string.nav_settings,
        Icons.Outlined.Settings,
        Icons.Filled.Settings,
    ),
}
