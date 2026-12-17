package io.github.minglaiyo.zlibx.app

import android.net.Uri
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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
import io.github.minglaiyo.zlibx.feature.categories.ui.CategoriesDirectoryScreen
import io.github.minglaiyo.zlibx.feature.categories.CategoryBooksScreen
import io.github.minglaiyo.zlibx.feature.comments.CommentsScreen
import io.github.minglaiyo.zlibx.feature.comments.MyCommentsScreen
import io.github.minglaiyo.zlibx.feature.comments.UserProfileScreen
import io.github.minglaiyo.zlibx.feature.comments.ui.CommentsViewModel
import io.github.minglaiyo.zlibx.feature.detail.DetailScreen
import io.github.minglaiyo.zlibx.feature.detail.ui.DetailViewModel
import io.github.minglaiyo.zlibx.feature.diagnostics.DiagnosticsScreen
import io.github.minglaiyo.zlibx.feature.errorreport.ErrorReportsScreen
import io.github.minglaiyo.zlibx.feature.account.AccountScreen
import io.github.minglaiyo.zlibx.feature.favorites.FavoritesScreen
import io.github.minglaiyo.zlibx.feature.feed.FeedScreen
import io.github.minglaiyo.zlibx.feature.feed.ui.FeedType
import io.github.minglaiyo.zlibx.feature.feed.ui.FeedViewModel
import io.github.minglaiyo.zlibx.feature.history.ViewHistoryScreen
import io.github.minglaiyo.zlibx.feature.home.HomeScreen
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
                containerColor = MaterialTheme.colorScheme.background,
                // 沉浸式：顶部不消费 inset，页面内容与透明顶栏直接延伸到
                // 状态栏下方；底部保留系统导航栏与左右安全区。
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
    // 悬浮胶囊导航栏（参考 legado-with-MD3 的悬浮底栏）：
    // 与屏幕边缘留出间距、四角全圆角、带投影浮在页面背景之上，
    // 选中态由一块可滑动的胶囊指示器标出，图标轻微放大。
    val destinations = TopLevelDestination.entries
    val selectedIndex = destinations.indexOfFirst { destination ->
        currentDestination?.hierarchy?.any { it.route == destination.route } == true
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp)
            .padding(top = 4.dp, bottom = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
            tonalElevation = 0.dp,
            shadowElevation = 6.dp,
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(4.dp),
            ) {
                val tabWidth = maxWidth / destinations.size
                val indicatorOffset by animateDpAsState(
                    targetValue = tabWidth * selectedIndex.coerceAtLeast(0),
                    animationSpec = spring(dampingRatio = 0.85f, stiffness = 380f),
                    label = "navIndicatorOffset",
                )
                if (selectedIndex >= 0) {
                    Box(
                        modifier = Modifier
                            .offset(x = indicatorOffset)
                            .width(tabWidth)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.secondaryContainer),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    destinations.forEachIndexed { index, destination ->
                        val selected = index == selectedIndex
                        FloatingNavItem(
                            label = stringResource(destination.labelRes),
                            icon = if (selected) destination.selectedIcon else destination.icon,
                            selected = selected,
                            onClick = { onNavigate(destination) },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FloatingNavItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val iconScale by animateFloatAsState(
        targetValue = if (selected) 1.08f else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 420f),
        label = "navIconScale",
    )
    val tint = if (selected) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Column(
        modifier = modifier
            .clip(CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Tab,
                onClick = onClick,
            )
            .semantics { contentDescription = label },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier
                .size(22.dp)
                .graphicsLayer {
                    scaleX = iconScale
                    scaleY = iconScale
                },
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
        )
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
        // 首页（发现 / 推荐页）：搜索胶囊 + HOT/NEW 快捷入口 + 随机
        // 推荐流，布局逻辑对齐 Flutter 原版 HomeTab。
        composable(
            route = TopLevelDestination.SEARCH.route,
            enterTransition = { AppTransitions.topLevelEnter() },
            exitTransition = { AppTransitions.topLevelExit() },
        ) {
            HomeScreen(
                onOpenSearch = { navController.navigate(SEARCH_PAGE_ROUTE) },
                onOpenFeed = { navController.navigate("$FEED_ROUTE/${it.routeKey}") },
                onBookClick = { bookId, hash, title -> openDetail(bookId, hash, title) },
            )
        }
        // 搜索页（发现页搜索胶囊点按进入的二级页）。
        composable(SEARCH_PAGE_ROUTE) {
            SearchScreen(
                onBack = { navController.popBackStack() },
                onOpenCategories = { navController.navigate(CATEGORIES_DIRECTORY_ROUTE) },
                onBookClick = { book ->
                    val hash = book.hash ?: return@SearchScreen
                    val id = book.id.ifBlank { return@SearchScreen }
                    openDetail(id, hash, book.title)
                },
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
                onBack = { navController.popBackStack() },
                onOpenCategories = { navController.navigate(CATEGORIES_DIRECTORY_ROUTE) },
                onBookClick = { book ->
                    val hash = book.hash ?: return@SearchScreen
                    val id = book.id.ifBlank { return@SearchScreen }
                    openDetail(id, hash, book.title)
                },
            )
        }
        // 分类目录（站点 /categories 树形浏览）。
        composable(CATEGORIES_DIRECTORY_ROUTE) {
            CategoriesDirectoryScreen(
                onBack = { navController.popBackStack() },
                onOpenCategory = { categoryId, name ->
                    navController.navigate("$CATEGORY_BOOKS_ROUTE/$categoryId/${Uri.encode(name)}")
                },
            )
        }
        // 分类浏览页：一个分类下的书（HTML 分页路由）。
        composable(
            route = "$CATEGORY_BOOKS_ROUTE/{${CategoryBooks_ARG_ID}}/{${CategoryBooks_ARG_NAME}}",
            arguments = listOf(
                navArgument(CategoryBooks_ARG_ID) { type = NavType.StringType },
                navArgument(CategoryBooks_ARG_NAME) { type = NavType.StringType },
            ),
        ) {
            CategoryBooksScreen(
                onBack = { navController.popBackStack() },
                onBookClick = { bookId, hash, title -> openDetail(bookId, hash, title) },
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
        ) { LibraryScreen(onOpenSearch = { navController.navigate(SEARCH_PAGE_ROUTE) }) }
        // 账号页（原「收藏」tab）：资料卡 + 我的图书馆/书单/历史/下载入口。
        composable(
            route = TopLevelDestination.ACCOUNT.route,
            enterTransition = { AppTransitions.topLevelEnter() },
            exitTransition = { AppTransitions.topLevelExit() },
        ) {
            AccountScreen(
                onOpenFavorites = { navController.navigate(FAVORITE_BOOKS_ROUTE) },
                onOpenBooklists = { navController.navigate(MY_BOOKLISTS_ROUTE) },
                onOpenHistory = { navController.navigate(HISTORY_ROUTE) },
                onOpenMyComments = { navController.navigate(MY_COMMENTS_ROUTE) },
                onOpenDownloads = { navController.navigateToTopLevel(TopLevelDestination.LIBRARY) },
            )
        }
        // 我的图书馆（收藏书架）：账号页进入的二级页。
        composable(FAVORITE_BOOKS_ROUTE) {
            FavoritesScreen(
                onBack = { navController.popBackStack() },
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
        // 我的评论（账号页入口）：当前用户发过的书评，可删除。
        composable(MY_COMMENTS_ROUTE) {
            MyCommentsScreen(
                onBack = { navController.popBackStack() },
                onOpenBookComments = { bookId, title ->
                    navController.navigate("$COMMENTS_ROUTE/$bookId/${Uri.encode(title.ifBlank { "-" })}")
                },
            )
        }
        // 用户资料页（评论头像点进来）：ta 的书单 + ta 的评论。
        composable(
            route = "$USER_PROFILE_ROUTE/{${UserProfile_ARG_USER_ID}}/{${UserProfile_ARG_USER_HASH}}/{${UserProfile_ARG_USER_NAME}}/{${UserProfile_ARG_USER_AVATAR}}",
            arguments = listOf(
                navArgument(UserProfile_ARG_USER_ID) { type = NavType.StringType },
                navArgument(UserProfile_ARG_USER_HASH) { type = NavType.StringType },
                navArgument(UserProfile_ARG_USER_NAME) { type = NavType.StringType },
                navArgument(UserProfile_ARG_USER_AVATAR) { type = NavType.StringType },
            ),
        ) {
            UserProfileScreen(
                onBack = { navController.popBackStack() },
                onOpenBookComments = { bookId, title ->
                    navController.navigate("$COMMENTS_ROUTE/$bookId/${Uri.encode(title.ifBlank { "-" })}")
                },
                onOpenBooklist = { url, id, name ->
                    navController.navigate(
                        "$BOOKLIST_DETAIL_ROUTE/$id/${Uri.encode(url)}/${Uri.encode(name.ifBlank { "-" })}",
                    )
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
            CommentsScreen(
                onBack = { navController.popBackStack() },
                onOpenProfile = { userId, userHash, userName, avatarUrl ->
                    navController.navigate(
                        "$USER_PROFILE_ROUTE/$userId/${Uri.encode(userHash)}/${Uri.encode(userName.ifBlank { "-" })}/${Uri.encode(avatarUrl)}",
                    )
                },
            )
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
/** 我的图书馆（收藏书架）页路由（账号页入口）。 */
const val FAVORITE_BOOKS_ROUTE: String = "favorite_books"
/** 书籍详情页路由前缀：book/{id}/{hash}。 */
const val DETAIL_ROUTE: String = "book"
/** 浏览历史页路由。 */
const val HISTORY_ROUTE: String = "history"
/** 相似书籍页路由前缀：similar/{id}/{hash}/{title}。 */
const val SIMILAR_ROUTE: String = "similar"
/** 带初始查询词的搜索路由前缀。 */
const val SEARCH_QUERY_ROUTE: String = "search_query"
/** 搜索页路由（发现页搜索胶囊点按进入的二级页）。 */
const val SEARCH_PAGE_ROUTE: String = "search_page"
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
/** 分类目录页路由。 */
const val CATEGORIES_DIRECTORY_ROUTE: String = "categories_directory"
/** 分类浏览页路由前缀：category_books/{id}/{name}。 */
const val CATEGORY_BOOKS_ROUTE: String = "category_books"
/** 我的评论页路由（账号页入口）。 */
const val MY_COMMENTS_ROUTE: String = "my_comments"
/** 用户资料页路由前缀：user_profile/{userId}/{hash}/{name}/{avatar}。 */
const val USER_PROFILE_ROUTE: String = "user_profile"
/** 分类浏览路由参数名（CategoryBooksViewModel.ARG_* 的转发）。 */
const val CategoryBooks_ARG_ID: String = "id"
const val CategoryBooks_ARG_NAME: String = "name"
/** 用户资料路由参数名（UserProfileViewModel.ARG_* 的转发）。 */
const val UserProfile_ARG_USER_ID: String = "userId"
const val UserProfile_ARG_USER_HASH: String = "hash"
const val UserProfile_ARG_USER_NAME: String = "name"
const val UserProfile_ARG_USER_AVATAR: String = "avatar"
/** 信息流类型参数名（FeedViewModel.ARG_TYPE 的转发，避免直接 import）。 */
const val FeedViewModel_ARG_TYPE: String = "type"
