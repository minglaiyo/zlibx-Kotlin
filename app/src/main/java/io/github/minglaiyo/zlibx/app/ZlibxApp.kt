package io.github.minglaiyo.zlibx.app

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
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
import io.github.minglaiyo.zlibx.feature.feed.FeedScreen
import io.github.minglaiyo.zlibx.feature.feed.ui.FeedType
import io.github.minglaiyo.zlibx.feature.comments.ui.CommentsViewModel
import io.github.minglaiyo.zlibx.feature.detail.DetailScreen
import io.github.minglaiyo.zlibx.feature.detail.ui.DetailViewModel
import io.github.minglaiyo.zlibx.feature.diagnostics.DiagnosticsScreen
import io.github.minglaiyo.zlibx.feature.favorites.FavoritesScreen
import io.github.minglaiyo.zlibx.feature.history.ViewHistoryScreen
import io.github.minglaiyo.zlibx.feature.library.LibraryScreen
import io.github.minglaiyo.zlibx.feature.reader.ReaderScreen
import io.github.minglaiyo.zlibx.feature.search.SearchScreen
import io.github.minglaiyo.zlibx.feature.search.ui.SearchViewModel
import io.github.minglaiyo.zlibx.feature.settings.SettingsScreen
import io.github.minglaiyo.zlibx.feature.similar.ui.SimilarViewModel
import io.github.minglaiyo.zlibx.feature.similar.SimilarScreen
import android.net.Uri

@Composable
fun ZlibxApp() {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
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
    val currentDestination = backStackEntry?.destination

    // MD3 Expressive 动效 token：转场与底栏选中动画统一取主题 motionScheme。
    val motionScheme = MaterialTheme.motionScheme
    Scaffold(
        bottomBar = {
            // MD3E 浮动工具栏式底栏：tonal 浮岛 + extraLarge 大圆角，
            // 与内容留边距；内部仍是 NavigationBar，导航行为不变。
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = MaterialTheme.shapes.extraLarge,
                    shadowElevation = 6.dp,
                ) {
                    NavigationBar(containerColor = Color.Transparent) {
                        TopLevelDestination.entries.forEach { destination ->
                            val selected = currentDestination?.hierarchy?.any { it.route == destination.route } == true
                            val iconScale by animateFloatAsState(
                                targetValue = if (selected) 1.18f else 1f,
                                animationSpec = motionScheme.fastSpatialSpec(),
                                label = "navIconScale",
                            )
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(destination.route) {
                                        popUpTo(navController.graph.startDestinationId) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        destination.icon,
                                        contentDescription = null,
                                        modifier = Modifier.graphicsLayer {
                                            scaleX = iconScale
                                            scaleY = iconScale
                                        },
                                    )
                                },
                                label = { Text(stringResource(destination.labelRes)) },
                            )
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = TopLevelDestination.SEARCH.route,
            modifier = Modifier.padding(innerPadding),
            // MD3E fade-through 转场：淡入 + 轻微缩放，spring 物理曲线。
            enterTransition = {
                fadeIn(motionScheme.defaultEffectsSpec()) +
                    scaleIn(motionScheme.defaultSpatialSpec(), initialScale = 0.96f)
            },
            exitTransition = {
                fadeOut(motionScheme.fastEffectsSpec()) +
                    scaleOut(motionScheme.fastSpatialSpec(), targetScale = 1.02f)
            },
            popEnterTransition = {
                fadeIn(motionScheme.defaultEffectsSpec()) +
                    scaleIn(motionScheme.defaultSpatialSpec(), initialScale = 1.02f)
            },
            popExitTransition = {
                fadeOut(motionScheme.fastEffectsSpec()) +
                    scaleOut(motionScheme.fastSpatialSpec(), targetScale = 0.96f)
            },
        ) {
            composable(TopLevelDestination.SEARCH.route) {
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
                route = "$FEED_ROUTE/{${FeedViewModel_ARG_TYPE}}",
                arguments = listOf(
                    navArgument(FeedViewModel_ARG_TYPE) { type = NavType.StringType },
                ),
            ) {
                FeedScreen(
                    onBack = { navController.popBackStack() },
                    onBookClick = { bookId, hash, title -> openDetail(bookId, hash, title) },
                )
            }
            composable(TopLevelDestination.LIBRARY.route) { LibraryScreen() }
            composable(TopLevelDestination.FAVORITES.route) {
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
            composable(TopLevelDestination.SETTINGS.route) {
                SettingsScreen(onOpenDiagnostics = { navController.navigate(DIAGNOSTICS_ROUTE) })
            }
            composable(DIAGNOSTICS_ROUTE) {
                DiagnosticsScreen(onBack = { navController.popBackStack() })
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
}

/** 网络诊断页路由（设置页入口）。 */
const val DIAGNOSTICS_ROUTE: String = "diagnostics"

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
