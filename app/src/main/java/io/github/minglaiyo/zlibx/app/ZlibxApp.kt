package io.github.minglaiyo.zlibx.app

import android.app.Activity
import android.net.Uri
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NamedNavArgument
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.window.layout.WindowMetricsCalculator
import io.github.minglaiyo.zlibx.core.datastore.PageTransitionStyle
import io.github.minglaiyo.zlibx.core.designsystem.AppMotion
import io.github.minglaiyo.zlibx.core.designsystem.AppSizes
import io.github.minglaiyo.zlibx.core.designsystem.LocalFloatingNavBottomPadding
import io.github.minglaiyo.zlibx.core.ui.LocalSharedCoverClickState
import io.github.minglaiyo.zlibx.core.ui.SharedCoverClickState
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
import io.github.minglaiyo.zlibx.feature.downloadhistory.DownloadHistoryScreen
import io.github.minglaiyo.zlibx.feature.errorreport.ErrorReportsScreen
import io.github.minglaiyo.zlibx.feature.account.AccountScreen
import io.github.minglaiyo.zlibx.feature.favorites.FavoritesScreen
import io.github.minglaiyo.zlibx.feature.feed.FeedScreen
import io.github.minglaiyo.zlibx.feature.feed.ui.FeedType
import io.github.minglaiyo.zlibx.feature.feed.ui.FeedViewModel
import io.github.minglaiyo.zlibx.feature.history.ViewHistoryScreen
import io.github.minglaiyo.zlibx.feature.home.HomeScreen
import io.github.minglaiyo.zlibx.feature.library.LibraryScreen
import io.github.minglaiyo.zlibx.feature.lines.LinesScreen
import io.github.minglaiyo.zlibx.feature.reader.ReaderScreen
import io.github.minglaiyo.zlibx.feature.search.SearchScreen
import io.github.minglaiyo.zlibx.feature.search.domain.SearchFilters
import io.github.minglaiyo.zlibx.feature.search.ui.SearchViewModel
import io.github.minglaiyo.zlibx.feature.settings.SettingsScreen
import io.github.minglaiyo.zlibx.feature.similar.SimilarScreen
import io.github.minglaiyo.zlibx.feature.similar.ui.SimilarViewModel
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * 应用导航壳（设计文档 §3）：
 * - 手机使用 NavigationBar，宽屏使用 NavigationRail；
 * - 导航仅在一级目的地显示，详情页/阅读器等二级页面自动隐藏；
 * - 顶层切换不重置各页面滚动与搜索状态（saveState/restoreState）；
 * - 内容按可用宽度限制最大宽度，避免大屏无限拉宽；
 * - 转场策略封装在 [AppTransitions]，不绑定实验 API。
 */
@Composable
fun ZlibxApp(transitionStyle: PageTransitionStyle = PageTransitionStyle.Default) {
    val navController = rememberNavController()
    // 转场风格来自设置（DataStore）。转场 lambda 在每次导航开始时执行，
    // 用 rememberUpdatedState 保证切换设置后下一次转场立刻生效。
    val currentTransitionStyle = rememberUpdatedState(transitionStyle)
    val sharedCoverClickState = remember { SharedCoverClickState() }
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
        // 被点行已记录 coverUrl，此处补目标 id，供详情页校验后
        // 提前取色（见 SharedCover）。
        sharedCoverClickState.pendingBookId = id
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

    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current.density
    // 用 WindowMetricsCalculator 取真实窗口 bounds（含系统栏）判 Rail：
    // 宽 >= 600dp 且高 >= 480dp。456-600dp 宽（大屏手机竖屏/小平板）
    // 保持底栏：Rail 占宽后内容区只剩约 376-520dp，与现有
    // ContentMaxWidth 600dp 居中策略冲突；高 < 480dp（横屏手机）
    // 同样底栏，避免 Rail 纵向挤压。Activity 取不到时回退
    // BoxWithConstraints 的 maxWidth 判据。configuration 变化
    // （旋转/折叠/分屏）触发重组并作为 remember key 重算窗口尺寸。
    val windowDp = remember(context, configuration, density) {
        val activity = context as? Activity ?: return@remember null
        runCatching {
            val bounds = WindowMetricsCalculator.getOrCreate()
                .computeCurrentWindowMetrics(activity).bounds
            (bounds.width() / density) to (bounds.height() / density)
        }.getOrNull()
    }

    CompositionLocalProvider(LocalSharedCoverClickState provides sharedCoverClickState) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = windowDp?.let { (widthDp, heightDp) ->
                widthDp >= AppSizes.RailBreakpointDp && heightDp >= 480f
            } ?: (maxWidth >= AppSizes.RailBreakpointDp.dp)

            // 悬浮底栏避让下发：手机模式顶层页滚动内容底部预留
            // 胶囊高+间距+呼吸距；Rail 模式无胶囊，避让为 0。
            CompositionLocalProvider(
                LocalFloatingNavBottomPadding provides
                    if (useRail) 0.dp else AppSizes.FloatingNavContentClearance,
            ) {
                Row(modifier = Modifier.fillMaxSize()) {
                    if (useRail && showNavigation) {
                        AppNavigationRail(
                            currentDestination = currentDestination,
                            onNavigate = { destination ->
                                navController.navigateToTopLevel(destination)
                            },
                        )
                    }

                    // 真悬浮：Scaffold 不再用 bottomBar 占位，内容全高
                    // 铺满（仅扣系统导航栏 inset），胶囊叠在内容之上，
                    // 内容从胶囊下方透出滚动。
                    Box(modifier = Modifier.weight(1f)) {
                        Scaffold(
                            modifier = Modifier.fillMaxSize(),
                            containerColor = MaterialTheme.colorScheme.background,
                            // 沉浸式：顶部不消费 inset，页面内容与透明顶栏直接延伸到
                            // 状态栏下方；底部保留系统导航栏与左右安全区。
                            contentWindowInsets = WindowInsets.systemBars.only(
                                WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom,
                            ),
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
                                    transitionStyle = { currentTransitionStyle.value },
                                )
                            }
                        }

                    // 胶囊叠层：左右 16dp、底部系统导航栏 inset + 12dp
                    // （AppBottomNavigationBar 内部 navigationBarsPadding
                    // + bottom 12dp），无整条不透明背景带。
                    if (!useRail && showNavigation) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth(),
                        ) {
                            AppBottomNavigationBar(
                                currentDestination = currentDestination,
                                onNavigate = { destination ->
                                    navController.navigateToTopLevel(destination)
                                },
                            )
                        }
                    }
                    }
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
    // 指示器可拖拽：拖动时跟随手指并做不对称形变
    // （scaleX spring 0.6/250 拉长、scaleY spring 0.7/250 压扁），
    // 松手吸附最近 tab 并导航；点击行为不变。
    val destinations = TopLevelDestination.entries
    val selectedIndex = destinations.indexOfFirst { destination ->
        currentDestination?.hierarchy?.any { it.route == destination.route } == true
    }
    val scope = rememberCoroutineScope()
    // 指示器位置（tab 单位，可为小数）。拖拽时 snapTo 手指位置，
    // 点击/外部导航时 spring 跟随 selectedIndex。
    val indicatorPos = remember {
        Animatable(selectedIndex.coerceAtLeast(0).toFloat())
    }
    var dragging by remember { mutableStateOf(false) }
    val currentSelected by rememberUpdatedState(selectedIndex)
    val currentOnNavigate by rememberUpdatedState(onNavigate)

    LaunchedEffect(selectedIndex) {
        if (!dragging && selectedIndex >= 0) {
            indicatorPos.animateTo(
                selectedIndex.toFloat(),
                spring(dampingRatio = 0.85f, stiffness = 380f),
            )
        }
    }
    val indicatorScaleX by animateFloatAsState(
        targetValue = if (dragging) 1.28f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 250f),
        label = "navIndicatorScaleX",
    )
    val indicatorScaleY by animateFloatAsState(
        targetValue = if (dragging) 0.86f else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 250f),
        label = "navIndicatorScaleY",
    )
    // 拖拽中高亮离指示器最近的 tab，松手前给吸附预览。
    val displaySelected = if (dragging) {
        indicatorPos.value.roundToInt().coerceIn(0, destinations.lastIndex)
    } else {
        selectedIndex
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp)
            .padding(bottom = AppSizes.FloatingNavBottomMargin),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(AppSizes.FloatingNavHeight),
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
                val tabWidthPx = with(LocalDensity.current) { tabWidth.toPx() }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(tabWidthPx, destinations.size) {
                            detectHorizontalDragGestures(
                                onDragStart = { offset ->
                                    dragging = true
                                    scope.launch {
                                        indicatorPos.stop()
                                        indicatorPos.snapTo(
                                            (offset.x / tabWidthPx - 0.5f)
                                                .coerceIn(0f, destinations.lastIndex.toFloat()),
                                        )
                                    }
                                },
                                onDragEnd = {
                                    dragging = false
                                    val target = indicatorPos.value.roundToInt()
                                        .coerceIn(0, destinations.lastIndex)
                                    scope.launch {
                                        indicatorPos.animateTo(
                                            target.toFloat(),
                                            spring(dampingRatio = 0.75f, stiffness = 320f),
                                        )
                                    }
                                    if (target != currentSelected) {
                                        currentOnNavigate(destinations[target])
                                    }
                                },
                                onDragCancel = {
                                    dragging = false
                                    scope.launch {
                                        indicatorPos.animateTo(
                                            currentSelected.coerceAtLeast(0).toFloat(),
                                            spring(dampingRatio = 0.85f, stiffness = 380f),
                                        )
                                    }
                                },
                                onHorizontalDrag = { change, _ ->
                                    change.consume()
                                    scope.launch {
                                        indicatorPos.snapTo(
                                            (change.position.x / tabWidthPx - 0.5f)
                                                .coerceIn(0f, destinations.lastIndex.toFloat()),
                                        )
                                    }
                                },
                            )
                        },
                ) {
                    if (selectedIndex >= 0 || dragging) {
                        Box(
                            modifier = Modifier
                                .width(tabWidth)
                                .fillMaxHeight()
                                // 位置/形变动画值只在 graphicsLayer 里读：
                                // 旧写法 offset 在组合里读 indicatorPos，
                                // spring/拖拽期间每帧重组整条底栏，
                                // 与顶层 fade-through 转场叠加抢帧。
                                .graphicsLayer {
                                    translationX = tabWidthPx * indicatorPos.value
                                    scaleX = indicatorScaleX
                                    scaleY = indicatorScaleY
                                }
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.secondaryContainer),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        destinations.forEachIndexed { index, destination ->
                            val selected = index == displaySelected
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
    transitionStyle: () -> PageTransitionStyle = { PageTransitionStyle.Default },
) {
    CompositionLocalProvider(LocalNavHostController provides navController) {
    NavHost(
        navController = navController,
        startDestination = TopLevelDestination.SEARCH.route,
        modifier = modifier,
        enterTransition = { AppTransitions.forwardEnter(transitionStyle()) },
        exitTransition = { AppTransitions.forwardExit(transitionStyle()) },
        popEnterTransition = { AppTransitions.popEnter(transitionStyle()) },
        popExitTransition = { AppTransitions.popExit(transitionStyle()) },
        // 预测性返回手势必须复用同一套 pop 滑动转场：不传的话
        // NavHost 会退回默认的 spring 淡入 + 缩放到 0.7，手势预览与
        // 松手落定两套动画，看起来就是「卡一下突然变样」。
        predictivePopEnterTransition = { _ -> AppTransitions.popEnter(transitionStyle()) },
        predictivePopExitTransition = { _ -> AppTransitions.popExit(transitionStyle()) },
    ) {
        // 首页（发现 / 推荐页）：搜索胶囊 + HOT/NEW 快捷入口 + 随机
        // 推荐流，布局逻辑对齐 Flutter 原版 HomeTab。
        page(
            route = TopLevelDestination.SEARCH.route,
            enterTransition = { AppTransitions.topLevelEnter(transitionStyle()) },
            exitTransition = { AppTransitions.topLevelExit(transitionStyle()) },
        ) {
            HomeScreen(
                onOpenSearch = { navController.navigate(SEARCH_PAGE_ROUTE) },
                onOpenFeed = { navController.navigate("$FEED_ROUTE/${it.routeKey}") },
                onBookClick = { bookId, hash, title -> openDetail(bookId, hash, title) },
            )
        }
        // 搜索页（发现页搜索胶囊点按进入的二级页）。
        page(SEARCH_PAGE_ROUTE) {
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
        // 可选 `f` 参数：SearchFilters.toRouteParam 编码的过滤器（标签点击跳转）。
        page(
            route = "$SEARCH_QUERY_ROUTE/{${SearchViewModel.ARG_INITIAL_QUERY}}?f={${SearchViewModel.ARG_FILTERS}}",
            arguments = listOf(
                navArgument(SearchViewModel.ARG_INITIAL_QUERY) { type = NavType.StringType },
                navArgument(SearchViewModel.ARG_FILTERS) {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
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
        page(CATEGORIES_DIRECTORY_ROUTE) {
            CategoriesDirectoryScreen(
                onBack = { navController.popBackStack() },
                onOpenCategory = { categoryId, name ->
                    navController.navigate("$CATEGORY_BOOKS_ROUTE/$categoryId/${Uri.encode(name)}")
                },
            )
        }
        // 分类浏览页：一个分类下的书（HTML 分页路由）。
        page(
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
        page(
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
        page(
            route = TopLevelDestination.LIBRARY.route,
            enterTransition = { AppTransitions.topLevelEnter(transitionStyle()) },
            exitTransition = { AppTransitions.topLevelExit(transitionStyle()) },
        ) { LibraryScreen(onOpenSearch = { navController.navigate(SEARCH_PAGE_ROUTE) }) }
        // 账号页（原「收藏」tab）：资料卡 + 我的图书馆/书单/历史/下载入口。
        page(
            route = TopLevelDestination.ACCOUNT.route,
            enterTransition = { AppTransitions.topLevelEnter(transitionStyle()) },
            exitTransition = { AppTransitions.topLevelExit(transitionStyle()) },
        ) {
            AccountScreen(
                onOpenFavorites = { navController.navigate(FAVORITE_BOOKS_ROUTE) },
                onOpenBooklists = { navController.navigate(MY_BOOKLISTS_ROUTE) },
                onOpenHistory = { navController.navigate(HISTORY_ROUTE) },
                onOpenMyComments = { navController.navigate(MY_COMMENTS_ROUTE) },
                onOpenDownloads = { navController.navigate(DOWNLOAD_HISTORY_ROUTE) },
            )
        }
        // 我的图书馆（收藏书架）：账号页进入的二级页。
        page(FAVORITE_BOOKS_ROUTE) {
            FavoritesScreen(
                onBack = { navController.popBackStack() },
                onBookClick = { bookId, hash -> openDetail(bookId, hash, null) },
            )
        }
        // 我的书单（我的 / 收藏 / 发现 三个分区）
        page(MY_BOOKLISTS_ROUTE) {
            MyBooklistsScreen(
                onBack = { navController.popBackStack() },
                onOpenBooklist = openBooklistCard,
            )
        }
        page(
            route = TopLevelDestination.SETTINGS.route,
            enterTransition = { AppTransitions.topLevelEnter(transitionStyle()) },
            exitTransition = { AppTransitions.topLevelExit(transitionStyle()) },
        ) {
            SettingsScreen(
                onOpenLines = { navController.navigate(LINES_ROUTE) },
                onOpenDiagnostics = { navController.navigate(DIAGNOSTICS_ROUTE) },
                onOpenErrorReports = { navController.navigate(ERROR_REPORTS_ROUTE) },
            )
        }
        page(LINES_ROUTE) {
            LinesScreen(onBack = { navController.popBackStack() })
        }
        page(DIAGNOSTICS_ROUTE) {
            DiagnosticsScreen(onBack = { navController.popBackStack() })
        }
        page(ERROR_REPORTS_ROUTE) {
            ErrorReportsScreen(onBack = { navController.popBackStack() })
        }
        page(HISTORY_ROUTE) {
            ViewHistoryScreen(
                onBack = { navController.popBackStack() },
                onBookClick = { bookId, hash -> openDetail(bookId, hash, null) },
            )
        }
        // 下载记录（云端下载历史）：账号页入口，逐次下载日志。
        // 本地下载任务仍在「书架」tab（LibraryScreen），入口不丢。
        page(DOWNLOAD_HISTORY_ROUTE) {
            DownloadHistoryScreen(
                onBack = { navController.popBackStack() },
                onBookClick = { bookId, hash, title -> openDetail(bookId, hash, title) },
            )
        }
        // 我的评论（账号页入口）：当前用户发过的书评，可删除。
        page(MY_COMMENTS_ROUTE) {
            MyCommentsScreen(
                onBack = { navController.popBackStack() },
                onOpenBookComments = { bookId, title ->
                    navController.navigate("$COMMENTS_ROUTE/$bookId/${Uri.encode(title.ifBlank { "-" })}")
                },
            )
        }
        // 用户资料页（评论头像点进来）：ta 的书单 + ta 的评论。
        page(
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
        page(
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
        page(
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
        page(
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
        page(
            route = "$READER_ROUTE/{${io.github.minglaiyo.zlibx.feature.reader.ui.ReaderViewModel.ARG_URL}}/{${io.github.minglaiyo.zlibx.feature.reader.ui.ReaderViewModel.ARG_TITLE}}",
            arguments = listOf(
                navArgument(io.github.minglaiyo.zlibx.feature.reader.ui.ReaderViewModel.ARG_URL) { type = NavType.StringType },
                navArgument(io.github.minglaiyo.zlibx.feature.reader.ui.ReaderViewModel.ARG_TITLE) { type = NavType.StringType },
            ),
        ) {
            ReaderScreen(onBack = { navController.popBackStack() })
        }
        // 关联书单落地页（解析书页 HTML 的 .related-booklists-block）
        page(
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
        page(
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
        page(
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
                onOpenBookDetail = { bookId, hash, title -> openDetail(bookId, hash, title) },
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
                onOpenCategory = { categoryId, name ->
                    navController.navigate("$CATEGORY_BOOKS_ROUTE/$categoryId/${Uri.encode(name)}")
                },
                onSearchFilters = { query, filters ->
                    // 空查询词用空格占位（路径段不能为空），VM 里按空词处理。
                    val q = Uri.encode(query.ifBlank { " " })
                    val f = filters?.toRouteParam()
                    navController.navigate(
                        "$SEARCH_QUERY_ROUTE/$q" + (f?.let { "?f=${Uri.encode(it)}" } ?: ""),
                    )
                },
                onReadOnline = { url, title ->
                    navController.navigate("$READER_ROUTE/${Uri.encode(url)}/${Uri.encode(title)}")
                },
            )
        }
    }
    }
}

/** 当前 NavHostController：仅供页面包装里的压暗遮罩读取返回栈。 */
private val LocalNavHostController = staticCompositionLocalOf<NavHostController?> { null }

/**
 * NavHost 目的地包装：页面容器只统一铺背景色（转场滑动/缩放时不露
 * 窗口底色），不再挂 graphicsLayer、不读转场进度、不做任何圆角裁剪。
 *
 * 旧版在这里按返回进度给整页做全屏圆角 clipping，每帧都要离屏裁剪，
 * 是返回卡顿的主要来源；现在转场成本全部收拢在 AppTransitions 的
 * translation/fade/scale 上，页面容器本身零开销。
 *
 * 额外叠一层被覆盖时的压暗遮罩（借鉴 MyGoolApk 下层页 black/10
 * scrim）：只在独立小 composable 里读取返回栈，动画值在绘制阶段读，
 * 不带动页面内容重组，也不影响平移转场。
 */
private fun NavGraphBuilder.page(
    route: String,
    arguments: List<NamedNavArgument> = emptyList(),
    enterTransition: (AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition?)? = null,
    exitTransition: (AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition?)? = null,
    content: @Composable AnimatedContentScope.(NavBackStackEntry) -> Unit,
) {
    composable(
        route = route,
        arguments = arguments,
        enterTransition = enterTransition,
        exitTransition = exitTransition,
    ) { entry ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        ) {
            content(entry)
            PageCoverScrim(entry)
        }
    }
}

/**
 * 被覆盖页面上的压暗遮罩：本页仍在返回栈里但不是栈顶时淡入到 10%
 * 黑，返回松手后随转场淡出。返回栈只在自身重组域内收集。
 */
@Composable
private fun PageCoverScrim(entry: NavBackStackEntry) {
    val navController = LocalNavHostController.current ?: return
    val currentTop by navController.currentBackStackEntryAsState()
    // 被覆盖的只有栈顶下面那一页（转场期间最多只叠两层）：
    // 它等于 previousBackStackEntry 且本身不是栈顶时压暗；正在退场的
    // 栈顶页既不是 previous 也不是 current，保持原样不压暗。
    val covered = remember(currentTop, entry.id) {
        currentTop?.id != entry.id && navController.previousBackStackEntry?.id == entry.id
    }
    val scrimAlpha = animateFloatAsState(
        targetValue = if (covered) AppTransitions.COVERED_SCRIM_ALPHA else 0f,
        animationSpec = androidx.compose.animation.core.tween(
            durationMillis = AppMotion.Navigation.Pop,
            easing = AppMotion.PopEasing,
        ),
        label = "pageCoverScrim",
    )
    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawBehind {
                val alpha = scrimAlpha.value
                if (alpha > 0f) drawRect(Color.Black, alpha = alpha)
            },
    )
}

/** 线路页路由（设置页入口）：测速、按速度自动排序、切换线路、自定义线路。 */
const val LINES_ROUTE: String = "lines"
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
/** 下载记录（云端下载历史）页路由（账号页入口）。 */
const val DOWNLOAD_HISTORY_ROUTE: String = "download_history"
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
