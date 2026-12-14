package io.github.minglaiyo.zlibx.app

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.ui.graphics.vector.ImageVector
import io.github.minglaiyo.zlibx.R

/** 顶层导航。阶段 0 只有三个占位页，后续阶段在原枚举上追加，不改导航骨架。 */
enum class TopLevelDestination(
    val route: String,
    @param:StringRes val labelRes: Int,
    val icon: ImageVector,
) {
    SEARCH("search", R.string.nav_search, Icons.Filled.Search),
    LIBRARY("library", R.string.nav_library, Icons.Filled.Star),
    FAVORITES("favorites", R.string.nav_favorites, Icons.Filled.Favorite),
    SETTINGS("settings", R.string.nav_settings, Icons.Filled.Settings),
}
