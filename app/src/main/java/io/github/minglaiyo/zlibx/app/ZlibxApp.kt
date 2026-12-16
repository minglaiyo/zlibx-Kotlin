package io.github.minglaiyo.zlibx.app

import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import io.github.minglaiyo.zlibx.core.designsystem.AppSizes
import io.github.minglaiyo.zlibx.core.errorreport.ErrorReporter
import io.github.minglaiyo.zlibx.feature.author.AuthorScreen
import io.github.minglaiyo.zlibx.feature.author.ui.AuthorViewModel
import io.github.minglaiyo.zlibx.feature.booklist.BooklistDetailScreen
import io.github.minglaiyo.zlibx.feature.booklist.MyBooklistsScreen
import io.github.minglaiyo.zlibx.feature.booklist.RelatedBooklistsScreen
import io.github.minglaiyo.zlibx.feature.booklist.data.BooklistCard
import io.github.minglaiyo.zlibx.feature.booklist.data.RelatedBooklist
import io.github.minglaiyo.zlibx.feature.booklist.ui.BooklistDetailViewModel
import io.github.minglaiyo.zlibx.feature.booklist.ui.MyBooklistsViewModel
import io.github.minglaiyo.zlibx.feature.booklist.ui.RelatedBooklistsViewModel
import io.github.minglaiyo.zlibx.feature.comments.CommentsScreen
import io.github.minglaiyo.zlibx.feature.comments.ui.CommentsViewModel
import io.github.minglaiyo.zlibx.feature.detail.DetailScreen
import io.github.minglaiyo.zlibx.feature.detail.ui.DetailViewModel
import io.github.minglaiyo.zlibx.feature.diagnostics.DiagnosticsScreen
import io.github.minglaiyo.zlibx.feature.errorreport.ErrorReportsScreen
import io.github.minglaiyo.zlibx.feature.favorites.FavoritesScreen
import io.github.minglaiyo.zlibx.feature.feed.FeedScreen
import io.github.minglaiyo.zlibx.feature.feed.ui.FeedType
import io.github.minglaiyo.zlibx.feature.feed.ui.FeedViewModel
import io.github.minglaiyo.zlibx.feature.history.ViewHistoryScreen
import io.github.minglaiyo.zlibx.feature.library.LibraryScreen
import io.github.minglaiyo.zlibx.feature.reader.ReaderScreen
import io.github.minglaiyo.zlibx.feature.search.SearchScreen
import io.github.minglaiyo.zlibx.feature.search.ui.SearchViewModel
import io.github.minglaiyo.zlibx.feature.settings.SettingsScreen
import io.github.minglaiyo.zlibx.feature.similar.SimilarScreen
import io.github.minglaiyo.zlibx.feature.similar.ui.SimilarViewModel

/**
 * 应用导航壳（设计文档 §3）：
 * - 手机使用 NavigationBar，宽屏使用 NavigationRail；
 * - 导航仅在一级目的地显示，详情页/阅读器等二级页面自动隐藏；
 * - 顶层切换不重置各页面滚动与搜索状态（saveState/restoreState）；
 * - 内容按可用宽度限制最大宽度，避免大屏无限拉宽；
 * - 转场策略封装在 [AppTransitions]，不绑定实验 API。
 */
@Composable
fun ZlibxApp() {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination

    // 操作轨迹：每次进入新页面记一条面包屑，崩溃/错误报告可还原用户路径。
    LaunchedEffect(currentDestination?.route) {
        currentDestination?.route?.let { route ->
            ErrorReporter.global?.breadcrumb(
                "nav",
                "页面 ${route.substringBefore('/').substringBefore('?')}",
            )
        }
    }

    val topLevelRoutes = TopLevelDestination.entries.map { it.route }.toSet()
    val showNavigation = currentDestination?.hierarchy?.any { it.route in topLevelRoutes } == true

    val openDetail: (String, String, String?) -> Unit = { id, hash, title ->
        val base = "$DETAIL_ROUTE/$id/${Uri.encode(hash)}"
        val route = if (title.isNullOrBlank()) {
            base
        } else {
            "$base?${DetailViewModel.ARG_TITLE}=${Uri.encode(title)}"
        }
        navController.navigate(route)
    }
    val openBooklist: (RelatedBooklist) -> Unit = { list ->
        navController.navigate(
            "$BOOKLIST_DETAIL_ROUTE/${list.id}/${Uri.encode(list.url)}/${Uri.encode(list.name.ifBlank { "-" })}",
        )
    }
    val openBooklistCard: (BooklistCard, Boolean) -> Unit = { card, mine ->
        val base = "$BOOKLIST_DETAIL_ROUTE/${card.id}/${Uri.encode(card.url)}/${Uri.encode(card.name.ifBlank { "-" })}"
        navController.navigate(if (mine) "$base?mine=true" else base)
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= AppSizes.RailBreakpointDp.dp

        Row(modifier = Modifier.fillMaxSize()) {
            if (useRail && showNavigation) {
                AppNavigationRail(
                    currentDestination = currentDestination,
                    onNavigate = { destination ->
                        navController.navigateToTopLevel(destination)
                    },
                )
            }

            Scaffold(
                modifier = Modifier.weight(1f),
                // 沉浸式：顶部不消费 inset，状态栏区域交给页面自己的
                // TopAppBar 绘制背景；底部保留系统导航栏与左右安全区。
                contentWindowInsets = WindowInsets.systemBars.only(
                    WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom,
                ),
                bottomBar = {
                    if (!useRail && showNavigation) {
                        AppBottomNavigationBar(
                            currentDestination = currentDestination,
                            onNavigate = { destination ->
                                navController.navigateToTopLevel(destination)
                            },
                        )
                    }
                },
            ) { innerPadding ->
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    AppNavHost(
                        navController = navController,
                        modifier = Modifier
                            .widthIn(max = AppSizes.ContentMaxWidth)
                            .padding(innerPadding),
                        openDetail = openDetail,
                        openBooklist = openBooklist,
                        openBooklistCard = openBooklistCard,
                    )
                }
            }
        }
    }
}

/** 顶层目的地跳转：单一栈顶、弹出到起点并保存/恢复状态。 */
private fun NavHostController.navigateToTopLevel(destination: TopLevelDestination) {
    navigate(destination.route) {
        popUpTo(graph.startDestinationId) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
private fun AppBottomNavigationBar(
    currentDestination: NavDestination?,
    onNavigate: (TopLevelDestination) -> Unit,
) {
    // 标准 Material 3 NavigationBar：柔和强调色的选中指示器，图标与文字
    // 垂直排列，不做自定义浮动岛或夸张缩放动画（文档 §7.1 / §7.2）。
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 0.dp,
    ) {
        TopLevelDestination.entries.forEach { destination ->
            val selected = currentDestination?.hierarchy?.any { it.route == destination.route } == true
            NavigationBarItem(
                selected = selected,
                onClick = { onNavigate(destination) },
                icon = {
                    Icon(
                        imageVector = if (selected) destination.selectedIcon else destination.icon,
                        contentDescription = null,
                    )
                },
                label = { Text(stringResource(destination.labelRes)) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    selectedTextColor = MaterialTheme.colorScheme.onSurface,
                    indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            )
        }
    }
}

@Composable
private fun AppNavigationRail(
    currentDestination: NavDestination?,
    onNavigate: (TopLevelDestination) -> Unit,
) {
    NavigationRail {
        TopLevelDestination.entries.forEach { destination ->
            val selected = currentDestination?.hierarchy?.any { it.route == destination.route } == true
            NavigationRailItem(
                selected = selected,
                onClick = { onNavigate(destination) },
                icon = {
                    Icon(
                        imageVector = if (selected) destination.selectedIcon else destination.icon,
                        contentDescription = null,
                    )
                },
                label = { Text(stringResource(destination.labelRes)) },
            )
        }
    }
}

/**
 * 导航图。所有二级页面统一使用前进/返回转场；四个顶层目的地使用轻量
 * 淡入淡出，避免让底部导航看起来像浏览历史栈。
 */
@Composable
private fun AppNavHost(
    navController: NavHostController,
    modifier: Modifier = Modifier,
    openDetail: (String, String, String?) -> Unit,
    openBooklist: (RelatedBooklist) -> Unit,
    openBooklistCard: (BooklistCard, Boolean) -> Unit,
) {
    NavHost(
        navController = navController,
        startDestination = TopLevelDestination.SEARCH.route,
        modifier = modifier,
        enterTransition = { AppTransitions.forwardEnter() },
        exitTransition = { AppTransitions.forwardExit() },
        popEnterTransition = { AppTransitions.popEnter() },
        popExitTransition = { AppTransitions.popExit() },
    ) {
        composable(
            route = TopLevelDestination.SEARCH.route,
            enterTransition = { AppTransitions.topLevelEnter() },
            exitTransition = { AppTransitions.topLevelExit() },
        ) {
            SearchScreen(
                onBookClick = { book ->
                    val hash = book.hash ?: return@SearchScreen
                    val id = book.id.ifBlank { return@SearchScreen }
                    openDetail(id, hash, book.title)
                },
                onOpenFeed = { navController.navigate("$FEED_ROUTE/${it.routeKey}") },
            )
        }
        // 带初始查询词的搜索（详情页作者/出版社/分类点击）。
        composable(
            route = "$SEARCH_QUERY_ROUTE/{${SearchViewModel.ARG_INITIAL_QUERY}}",
            arguments = listOf(
                navArgument(SearchViewModel.ARG_INITIAL_QUERY) { type = NavType.StringType },
            ),
        ) {
            SearchScreen(
                onBookClick = { book ->
                    val hash = book.hash ?: return@SearchScreen
                    val id = book.id.ifBlank { return@SearchScreen }
                    openDetail(id, hash, book.title)
                },
                onOpenFeed = { navController.navigate("$FEED_ROUTE/${it.routeKey}") },
            )
        }
        // 信息流页：热门 / 最新上架 / 随机推送（type 是路由参数）。
        composable(
            route = "$FEED_ROUTE/{${FeedViewModel.ARG_TYPE}}",
            arguments = listOf(
                navArgument(FeedViewModel_ARG_TYPE) { type = NavType.StringType },
            ),
        ) {
            FeedScreen(
                onBack = { navController.popBackStack() },
                onBookClick = { bookId, hash, title -> openDetail(bookId, hash, title) },
            )
        }
        composable(
            route = TopLevelDestination.LIBRARY.route,
            enterTransition = { AppTransitions.topLevelEnter() },
            exitTransition = { AppTransitions.topLevelExit() },
        ) { LibraryScreen(onOpenSearch = { navController.navigateToTopLevel(TopLevelDestination.SEARCH) }) }
        composable(
            route = TopLevelDestination.FAVORITES.route,
            enterTransition = { AppTransitions.topLevelEnter() },
            exitTransition = { AppTransitions.topLevelExit() },
        ) {
            FavoritesScreen(
                onOpenHistory = { navController.navigate(HISTORY_ROUTE) },
                onOpenBooklists = { navController.navigate(MY_BOOKLISTS_ROUTE) },
                onBookClick = { bookId, hash -> openDetail(bookId, hash, null) },
            )
        }
        // 我的书单（我的 / 收藏 / 发现 三个分区）
        composable(MY_BOOKLISTS_ROUTE) {
            MyBooklistsScreen(
                onBack = { navController.popBackStack() },
                onOpenBooklist = openBooklistCard,
            )
        }
        composable(
            route = TopLevelDestination.SETTINGS.route,
            enterTransition = { AppTransitions.topLevelEnter() },
            exitTransition = { AppTransitions.topLevelExit() },
        ) {
            SettingsScreen(
                onOpenDiagnostics = { navController.navigate(DIAGNOSTICS_ROUTE) },
                onOpenErrorReports = { navController.navigate(ERROR_REPORTS_ROUTE) },
            )
        }
        composable(DIAGNOSTICS_ROUTE) {
            DiagnosticsScreen(onBack = { navController.popBackStack() })
        }
        composable(ERROR_REPORTS_ROUTE) {
            ErrorReportsScreen(onBack = { navController.popBackStack() })
        }
        composable(HISTORY_ROUTE) {
            ViewHistoryScreen(
                onBack = { navController.popBackStack() },
                onBookClick = { bookId, hash -> openDetail(bookId, hash, null) },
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
                onBookClick = { bookId, hash -> openDetail(bookId, hash, null) },
            )
        }
        // 评论页
        composable(
            route = "$COMMENTS_ROUTE/{${CommentsViewModel.ARG_ID}}/{${CommentsViewModel.ARG_TITLE}}",
            arguments = listOf(
                navArgument(CommentsViewModel.ARG_ID) { type = NavType.StringType },
                navArgument(CommentsViewModel.ARG_TITLE) { type = NavType.StringType },
            ),
        ) {
            CommentsScreen(onBack = { navController.popBackStack() })
        }
        // 作者聚合页
        composable(
            route = "$AUTHOR_ROUTE/{${AuthorViewModel.ARG_AUTHOR}}",
            arguments = listOf(
                navArgument(AuthorViewModel.ARG_AUTHOR) { type = NavType.StringType },
            ),
        ) {
            AuthorScreen(
                onBack = { navController.popBackStack() },
                onBookClick = { bookId, hash, title -> openDetail(bookId, hash, title) },
                onSearchAuthor = { author ->
                    navController.navigate("$SEARCH_QUERY_ROUTE/${Uri.encode(author)}")
                },
            )
        }
        // 在线阅读器
        composable(
            route = "$READER_ROUTE/{${io.github.minglaiyo.zlibx.feature.reader.ui.ReaderViewModel.ARG_URL}}/{${io.github.minglaiyo.zlibx.feature.reader.ui.ReaderViewModel.ARG_TITLE}}",
            arguments = listOf(
                navArgument(io.github.minglaiyo.zlibx.feature.reader.ui.ReaderViewModel.ARG_URL) { type = NavType.StringType },
                navArgument(io.github.minglaiyo.zlibx.feature.reader.ui.ReaderViewModel.ARG_TITLE) { type = NavType.StringType },
            ),
        ) {
            ReaderScreen(onBack = { navController.popBackStack() })
        }
        // 关联书单落地页（解析书页 HTML 的 .related-booklists-block）
        composable(
            route = "$RELATED_BOOKLISTS_ROUTE/{${RelatedBooklistsViewModel.ARG_HREF}}",
            arguments = listOf(
                navArgument(RelatedBooklistsViewModel.ARG_HREF) { type = NavType.StringType },
            ),
        ) {
            RelatedBooklistsScreen(
                onBack = { navController.popBackStack() },
                onOpenBooklist = openBooklist,
            )
        }
        // 书单详情（第 1 页 HTML + 后续页 papi；mine=true 时可移除书）
        composable(
            route = "$BOOKLIST_DETAIL_ROUTE/{${BooklistDetailViewModel.ARG_ID}}/{${BooklistDetailViewModel.ARG_URL}}/{${BooklistDetailViewModel.ARG_TITLE}}?${BooklistDetailViewModel.ARG_MINE}={${BooklistDetailViewModel.ARG_MINE}}",
            arguments = listOf(
                navArgument(BooklistDetailViewModel.ARG_ID) { type = NavType.StringType },
                navArgument(BooklistDetailViewModel.ARG_URL) { type = NavType.StringType },
                navArgument(BooklistDetailViewModel.ARG_TITLE) { type = NavType.StringType },
                navArgument(BooklistDetailViewModel.ARG_MINE) {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
            ),
        ) {
            BooklistDetailScreen(
                onBack = { navController.popBackStack() },
                onBookClick = { id, hash, title -> openDetail(id, hash, title) },
            )
        }
        composable(
            route = "$DETAIL_ROUTE/{${DetailViewModel.ARG_ID}}/{${DetailViewModel.ARG_HASH}}?${DetailViewModel.ARG_TITLE}={${DetailViewModel.ARG_TITLE}}",
            arguments = listOf(
                navArgument(DetailViewModel.ARG_ID) { type = NavType.StringType },
                navArgument(DetailViewModel.ARG_HASH) { type = NavType.StringType },
                navArgument(DetailViewModel.ARG_TITLE) {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
            ),
        ) {
            DetailScreen(
                onBack = { navController.popBackStack() },
                onOpenSimilar = { bookId, hash, title ->
                    navController.navigate("$SIMILAR_ROUTE/$bookId/${Uri.encode(hash)}/${Uri.encode(title)}")
                },
                onOpenComments = { bookId, title ->
                    navController.navigate("$COMMENTS_ROUTE/$bookId/${Uri.encode(title.ifBlank { "-" })}")
                },
                onOpenAuthor = { author ->
                    navController.navigate("$AUTHOR_ROUTE/${Uri.encode(author)}")
                },
                onOpenRelatedBooklists = { href ->
                    navController.navigate("$RELATED_BOOKLISTS_ROUTE/${Uri.encode(href)}")
                },
                onSearchQuery = { query, _ ->
                    navController.navigate("$SEARCH_QUERY_ROUTE/${Uri.encode(query)}")
                },
                onSearchCategory = { category ->
                    navController.navigate("$SEARCH_QUERY_ROUTE/${Uri.encode(category)}")
                },
                onReadOnline = { url, title ->
                    navController.navigate("$READER_ROUTE/${Uri.encode(url)}/${Uri.encode(title)}")
                },
            )
        }
    }
}

/** 网络诊断页路由（设置页入口）。 */
const val DIAGNOSTICS_ROUTE: String = "diagnostics"
/** 错误报告页路由（设置页入口）。 */
const val ERROR_REPORTS_ROUTE: String = "error_reports"
/** 书籍详情页路由前缀：book/{id}/{hash}。 */
const val DETAIL_ROUTE: String = "book"
/** 浏览历史页路由。 */
const val HISTORY_ROUTE: String = "history"
/** 相似书籍页路由前缀：similar/{id}/{hash}/{title}。 */
const val SIMILAR_ROUTE: String = "similar"
/** 带初始查询词的搜索路由前缀。 */
const val SEARCH_QUERY_ROUTE: String = "search_query"
/** 评论页路由前缀：comments/{id}/{title}。 */
const val COMMENTS_ROUTE: String = "comments"
/** 作者聚合页路由前缀：author/{name}。 */
const val AUTHOR_ROUTE: String = "author"
/** 在线阅读器路由前缀：reader/{url}/{title}。 */
const val READER_ROUTE: String = "reader"
/** 关联书单落地页路由前缀：related_booklists/{href}。 */
const val RELATED_BOOKLISTS_ROUTE: String = "related_booklists"
/** 书单详情路由前缀：booklist_detail/{id}/{url}/{title}。 */
const val BOOKLIST_DETAIL_ROUTE: String = "booklist_detail"
/** 信息流路由前缀：feed/{type}（popular / recent / random）。 */
const val FEED_ROUTE: String = "feed"
/** 我的书单页路由。 */
const val MY_BOOKLISTS_ROUTE: String = "my_booklists"
/** 信息流类型参数名（FeedViewModel.ARG_TYPE 的转发，避免直接 import）。 */
const val FeedViewModel_ARG_TYPE: String = "type"
