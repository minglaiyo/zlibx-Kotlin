package io.github.minglaiyo.zlibx.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.minglaiyo.zlibx.R
import io.github.minglaiyo.zlibx.core.designsystem.AppSpacing
import io.github.minglaiyo.zlibx.core.designsystem.LocalFloatingNavBottomPadding
import io.github.minglaiyo.zlibx.core.designsystem.components.EmptyState
import io.github.minglaiyo.zlibx.core.designsystem.components.ErrorState
import io.github.minglaiyo.zlibx.core.designsystem.components.LoadingState
import io.github.minglaiyo.zlibx.core.ui.BookGridCard
import io.github.minglaiyo.zlibx.feature.feed.ui.FeedType
import java.util.Calendar

/**
 * 首页（发现 / 推荐页），布局逻辑对齐 Flutter 原版 HomeTab：
 *
 * - 顶部一行：搜索胶囊（点按进入搜索页，原版搜索栏同样只是触发条）
 *   + HOT / NEW 两个圆形快捷按钮（热门 / 最新上架信息流）；
 * - 搜索胶囊下方是时段问候语 + 用户名（原版 greeting）；
 * - 主体是随机推荐信息流网格：下拉刷新换新一批，上滑自动加载下一批；
 * - 全部用 Material 3 原生组件（Surface 胶囊 / PullToRefreshBox /
 *   LazyVerticalGrid），贴合安卓原生观感。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onOpenSearch: () -> Unit,
    onOpenFeed: (FeedType) -> Unit,
    onBookClick: (bookId: String, hash: String, title: String) -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()

    // 启动更新检查（对照原版 HomeTab 的 addPostFrameCallback 检查）：
    // 首帧后查一次 GitHub 最新 Release，发现新版本弹对话框；失败静默。
    var pendingUpdate by remember { mutableStateOf<io.github.minglaiyo.zlibx.feature.update.UpdateInfo?>(null) }
    LaunchedEffect(Unit) {
        val info = io.github.minglaiyo.zlibx.feature.update.UpdateChecker.check()
        if (info?.isNewer == true) pendingUpdate = info
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    pendingUpdate?.let { info ->
        AlertDialog(
            onDismissRequest = { pendingUpdate = null },
            title = { Text(stringResource(R.string.update_available_title)) },
            text = {
                Column {
                    Text(
                        text = stringResource(R.string.update_available_version, info.latestVersion),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (info.releaseNotes.isNotBlank()) {
                        Spacer(Modifier.height(AppSpacing.Sm))
                        Text(
                            text = info.releaseNotes.take(800),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    runCatching {
                        android.content.Intent(android.content.Intent.ACTION_VIEW)
                            .apply { data = android.net.Uri.parse(info.releaseUrl) }
                            .let(context::startActivity)
                    }
                    pendingUpdate = null
                }) { Text(stringResource(R.string.update_open_release)) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { pendingUpdate = null }) {
                    Text(stringResource(R.string.update_later))
                }
            },
        )
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            HomeHeader(
                userName = session?.name?.ifEmpty { session?.email }.orEmpty(),
                onOpenSearch = onOpenSearch,
                onOpenFeed = onOpenFeed,
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .weight(1f),
            ) {
                PullToRefreshBox(
                    isRefreshing = state.refreshing,
                    onRefresh = viewModel::refresh,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    when {
                        state.loading -> LoadingState(rows = 5)

                        state.error != null && state.books.isEmpty() -> ErrorState(
                            message = state.error.orEmpty(),
                            retryText = "重试",
                            onRetry = viewModel::load,
                        )

                        state.books.isEmpty() -> EmptyState(
                            title = "暂无推荐内容",
                            actionText = "换一批",
                            onAction = viewModel::load,
                        )

                        else -> HomeGrid(state, viewModel, onBookClick)
                    }
                }
                state.message?.let { message ->
                    Box(
                        Modifier
                            .fillMaxSize()
                            .padding(bottom = 96.dp),
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.inverseSurface,
                            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                        ) {
                            Text(
                                text = message,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 首页头部：搜索胶囊 + HOT/NEW 快捷按钮 + 时段问候语。 */
@Composable
private fun HomeHeader(
    userName: String,
    onOpenSearch: () -> Unit,
    onOpenFeed: (FeedType) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = AppSpacing.ScreenHorizontal, vertical = AppSpacing.Md),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SearchPill(
                onOpenSearch = onOpenSearch,
                modifier = Modifier.weight(1f),
            )
            HeaderCircleButton(
                label = "HOT",
                contentDescription = "热门",
                onClick = { onOpenFeed(FeedType.POPULAR) },
            )
            HeaderCircleButton(
                label = "NEW",
                contentDescription = "最新上架",
                onClick = { onOpenFeed(FeedType.RECENT) },
            )
        }
        Spacer(Modifier.height(AppSpacing.Lg))
        Column {
            Text(
                text = greetingText(),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(AppSpacing.Xs))
            Text(
                text = userName.ifEmpty { stringResource(R.string.home_greeting_reader) },
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
        }
    }
}

/** 搜索胶囊：整个胶囊就是搜索入口的触发条（原版同款交互）。 */
@Composable
private fun SearchPill(onOpenSearch: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onOpenSearch,
        modifier = modifier.height(52.dp),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = AppSpacing.Xl),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Filled.Search,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(AppSpacing.Md))
            Text(
                text = stringResource(R.string.search_hint),
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
            )
        }
    }
}

/** HOT / NEW 圆形快捷按钮：外观与搜索胶囊同款。 */
@Composable
private fun HeaderCircleButton(
    label: String,
    contentDescription: String,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = Modifier.size(52.dp),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.4.sp,
            )
        }
    }
}

/** 推荐流网格：上滑接近底部自动加载下一批（对照原版 600px 预触发）。 */
@Composable
private fun HomeGrid(
    state: HomeUiState,
    viewModel: HomeViewModel,
    onBookClick: (String, String, String) -> Unit,
) {
    val gridState = rememberLazyGridState()
    val nearEnd by remember {
        derivedStateOf {
            val info = gridState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 0 && last >= info.totalItemsCount - 6
        }
    }
    LaunchedEffect(nearEnd) {
        if (nearEnd) viewModel.loadMore()
    }
    // 底部避让悬浮胶囊：最后一行能完整滚到胶囊上方。
    val floatingNavPadding = LocalFloatingNavBottomPadding.current
    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Adaptive(minSize = 104.dp),
        contentPadding = PaddingValues(
            start = AppSpacing.ScreenHorizontal,
            end = AppSpacing.ScreenHorizontal,
            top = AppSpacing.Lg,
            bottom = AppSpacing.Lg + floatingNavPadding,
        ),
        modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        items(
            items = state.books,
            key = { "${it.id}-${it.format ?: ""}" },
        ) { book ->
            val click: (() -> Unit)? = book.hash?.let { hash ->
                { onBookClick(book.id, hash, book.title) }
            }
            BookGridCard(
                title = book.title,
                metaLine = book.metaLine,
                coverUrl = book.coverUrl,
                extension = book.format,
                onClick = click,
            )
        }
        if (state.loadingMore) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp),
                    contentAlignment = Alignment.Center,
                ) { CircularProgressIndicator() }
            }
        }
    }
}

/** 时段问候语（对齐原版 greeting：深夜/早上/中午/下午/晚上）。 */
private fun greetingText(): String {
    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    return when {
        hour < 6 -> "夜深了"
        hour < 12 -> "早上好"
        hour < 14 -> "中午好"
        hour < 18 -> "下午好"
        hour < 22 -> "晚上好"
        else -> "夜深了"
    }
}
