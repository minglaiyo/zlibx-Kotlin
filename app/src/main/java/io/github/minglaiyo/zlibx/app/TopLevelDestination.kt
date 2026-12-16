package io.github.minglaiyo.zlibx.app

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.LibraryBooks
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.ui.graphics.vector.ImageVector
import io.github.minglaiyo.zlibx.R

/**
 * 顶层导航（设计文档 §3.1）：3–4 个一级目的地。使用 Material 标准的
 * 「未选中轮廓 / 选中实心」图标对，符合 Android 原生惯例。
 *
 * 「账号」tab 对齐 Flutter 原版的 AccountScreen：资料卡 + 各功能入口
 * （我的图书馆 / 我的书单 / 浏览历史 / 下载书架）都收在账号页内。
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
        Icons.Outlined.Search,
        Icons.Filled.Search,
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
