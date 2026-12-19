package io.github.minglaiyo.zlibx.feature.feed

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.minglaiyo.zlibx.core.designsystem.components.AppTopBar
import io.github.minglaiyo.zlibx.feature.settings.SettingsViewModel
import io.github.minglaiyo.zlibx.core.designsystem.components.EmptyState
import io.github.minglaiyo.zlibx.core.designsystem.components.ErrorState
import io.github.minglaiyo.zlibx.core.designsystem.components.LoadingState
import io.github.minglaiyo.zlibx.core.designsystem.AppSpacing
import io.github.minglaiyo.zlibx.core.ui.BookGridCard
import io.github.minglaiyo.zlibx.core.ui.BookListRow
import io.github.minglaiyo.zlibx.feature.feed.ui.FeedUiState
import io.github.minglaiyo.zlibx.feature.feed.ui.FeedType
import io.github.minglaiyo.zlibx.feature.feed.ui.FeedViewModel
import io.github.minglaiyo.zlibx.feature.search.domain.SearchBook

/**
 * 信息流页（热门 / 最新上架 / 随机推送）。累积网格 + 上滑自动加载
 * 下一页（尾部预触发），下拉刷新换新（随机流刷新 = 换一批全新的）。
 * 网格↔列表切换与相似页同一套交互；点书进详情（带书名，短 hash
 * 回退在详情侧处理）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeedScreen(
    onBack: () -> Unit,
    onBookClick: (bookId: String, hash: String, title: String) -> Unit,
    viewModel: FeedViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val settingsViewModel: SettingsViewModel = hiltViewModel()
    val gridMode = settingsViewModel.uiState.collectAsStateWithLifecycle().value.bookGridMode

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            AppTopBar(
                title = feedTitle(state.type),
                onBack = onBack,
                actions = {
                    IconButton(onClick = viewModel::refresh, enabled = !state.refreshing) {
                        Icon(Icons.Filled.Refresh, contentDescription = null)
                    }
                    IconButton(onClick = { settingsViewModel.setBookGridMode(!gridMode) }) {
                        Icon(
                            if (gridMode) Icons.Filled.ViewList else Icons.Filled.GridView,
                            contentDescription = null,
                        )
                    }
                },
            )
        },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = state.refreshing,
            onRefresh = viewModel::refresh,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            Box(Modifier.fillMaxSize()) {
                when {
                    state.loading -> LoadingState(rows = 5)

                    state.error != null && state.books.isEmpty() -> ErrorState(
                        message = state.error.orEmpty(),
                        retryText = "重试",
                        onRetry = viewModel::load,
                    )

                    state.books.isEmpty() -> EmptyState(
                        title = "暂无内容",
                        actionText = "换一批",
                        onAction = viewModel::load,
                    )

                    else -> FeedContent(state, gridMode, viewModel, onBookClick)
                }
            }
        }
    }
}

@Composable
private fun FeedContent(
    state: FeedUiState,
    gridMode: Boolean,
    viewModel: FeedViewModel,
    onBookClick: (bookId: String, hash: String, title: String) -> Unit,
) {
    val click: (SearchBook) -> (() -> Unit)? = { book ->
        val hash = book.hash
        if (hash == null) {
            null
        } else {
            { onBookClick(book.id, hash, book.title) }
        }
    }
    if (gridMode) {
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
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Adaptive(minSize = 104.dp),
            contentPadding = PaddingValues(horizontal = AppSpacing.ScreenHorizontal, vertical = 16.dp),
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            items(state.books, key = { "${it.id}-${it.format ?: ""}" }) { book ->
                BookGridCard(
                    title = book.title,
                    metaLine = book.metaLine,
                    coverUrl = book.coverUrl,
                    extension = book.format,
                    bookId = book.id,
                    onClick = click(book),
                )
            }
            if (state.loadingMore) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Box(
                        Modifier.fillMaxWidth().padding(vertical = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) { CircularProgressIndicator() }
                }
            }
        }
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(vertical = 2.dp),
        ) {
            items(state.books, key = { "${it.id}-${it.format ?: ""}" }) { book ->
                BookListRow(
                    title = book.title,
                    author = book.author,
                    metaLine = book.metaLine,
                    coverUrl = book.coverUrl,
                    extension = book.format,
                    bookId = book.id,
                    onClick = click(book),
                )
            }
            if (state.loadingMore) {
                item {
                    Box(
                        Modifier.fillMaxWidth().padding(vertical = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) { CircularProgressIndicator() }
                }
            }
        }
    }
    // 明文提示条（加载更多失败等）：不影响已有内容。
    state.message?.let { message ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            Text(
                text = message,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
            )
        }
    }
}

@Composable
private fun feedTitle(type: FeedType): String = when (type) {
    FeedType.POPULAR -> "热门"
    FeedType.RECENT -> "最新上架"
    FeedType.RANDOM -> "随机推送"
}
