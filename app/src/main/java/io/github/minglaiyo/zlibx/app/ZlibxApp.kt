package io.github.minglaiyo.zlibx.app

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import io.github.minglaiyo.zlibx.feature.detail.DetailScreen
import io.github.minglaiyo.zlibx.feature.detail.ui.DetailViewModel
import io.github.minglaiyo.zlibx.feature.diagnostics.DiagnosticsScreen
import io.github.minglaiyo.zlibx.feature.favorites.FavoritesScreen
import io.github.minglaiyo.zlibx.feature.history.ViewHistoryScreen
import io.github.minglaiyo.zlibx.feature.library.LibraryScreen
import io.github.minglaiyo.zlibx.feature.search.SearchScreen
import io.github.minglaiyo.zlibx.feature.settings.SettingsScreen
import io.github.minglaiyo.zlibx.feature.similar.ui.SimilarViewModel
import io.github.minglaiyo.zlibx.feature.similar.SimilarScreen
import android.net.Uri

@Composable
fun ZlibxApp() {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination

    Scaffold(
        bottomBar = {
            NavigationBar {
                TopLevelDestination.entries.forEach { destination ->
                    val selected = currentDestination?.hierarchy?.any { it.route == destination.route } == true
                    NavigationBarItem(
                        selected = selected,
                        onClick = {
                            navController.navigate(destination.route) {
                                popUpTo(navController.graph.startDestinationId) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(destination.icon, contentDescription = null) },
                        label = { Text(stringResource(destination.labelRes)) },
                    )
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = TopLevelDestination.SEARCH.route,
            modifier = Modifier.padding(innerPadding),
        ) {
            composable(TopLevelDestination.SEARCH.route) {
                SearchScreen(
                    onBookClick = { book ->
                        // hash 必填：搜索行没有 hash 时（极少数）不进详情，
                        // 避免拼出 /eapi/book/{id}/ 这种必然失败的请求。
                        val hash = book.hash ?: return@SearchScreen
                        val id = book.id.ifBlank { return@SearchScreen }
                        navController.navigate("$DETAIL_ROUTE/$id/$hash")
                    },
                )
            }
            composable(TopLevelDestination.LIBRARY.route) { LibraryScreen() }
            composable(TopLevelDestination.FAVORITES.route) {
                FavoritesScreen(
                    onOpenHistory = { navController.navigate(HISTORY_ROUTE) },
                    onBookClick = { bookId, hash ->
                        navController.navigate("$DETAIL_ROUTE/$bookId/$hash")
                    },
                )
            }
            composable(TopLevelDestination.SETTINGS.route) {
                SettingsScreen(onOpenDiagnostics = { navController.navigate(DIAGNOSTICS_ROUTE) })
            }
            composable(DIAGNOSTICS_ROUTE) {
                DiagnosticsScreen(onBack = { navController.popBackStack() })
            }
            composable(HISTORY_ROUTE) {
                ViewHistoryScreen(
                    onBack = { navController.popBackStack() },
                    onBookClick = { bookId, hash ->
                        navController.navigate("$DETAIL_ROUTE/$bookId/$hash")
                    },
                )
            }
            composable(
                route = "$SIMILAR_ROUTE/{${SimilarViewModel.ARG_ID}}/{${SimilarViewModel.ARG_HASH}}/{${SimilarViewModel.ARG_TITLE}}",
                arguments = listOf(
                    navArgument(SimilarViewModel.ARG_ID) { type = NavType.StringType },
                    navArgument(SimilarViewModel.ARG_HASH) { type = NavType.StringType },
                    navArgument(SimilarViewModel.ARG_TITLE) { type = NavType.StringType },
                ),
            ) {
                SimilarScreen(
                    onBack = { navController.popBackStack() },
                    onBookClick = { bookId, hash ->
                        navController.navigate("$DETAIL_ROUTE/$bookId/$hash")
                    },
                )
            }
            composable(
                route = "$DETAIL_ROUTE/{${DetailViewModel.ARG_ID}}/{${DetailViewModel.ARG_HASH}}",
                arguments = listOf(
                    navArgument(DetailViewModel.ARG_ID) { type = NavType.StringType },
                    navArgument(DetailViewModel.ARG_HASH) { type = NavType.StringType },
                ),
            ) {
                DetailScreen(
                    onBack = { navController.popBackStack() },
                    onOpenSimilar = { bookId, hash, title ->
                        navController.navigate(
                            "$SIMILAR_ROUTE/$bookId/$hash/${Uri.encode(title)}",
                        )
                    },
                )
            }
        }
    }
}

/** 网络诊断页路由（设置页入口）。 */
const val DIAGNOSTICS_ROUTE: String = "diagnostics"

/** 书籍详情页路由前缀：book/{id}/{hash}。 */
const val DETAIL_ROUTE: String = "book"

/** 浏览历史页路由。 */
const val HISTORY_ROUTE: String = "history"

/** 相似书籍页路由前缀：similar/{id}/{hash}/{title}。 */
const val SIMILAR_ROUTE: String = "similar"
