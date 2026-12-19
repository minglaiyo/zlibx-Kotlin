package io.github.minglaiyo.zlibx.feature.categories

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.minglaiyo.zlibx.core.designsystem.AppSpacing
import io.github.minglaiyo.zlibx.core.designsystem.components.AppTopBar
import io.github.minglaiyo.zlibx.core.designsystem.components.EmptyState
import io.github.minglaiyo.zlibx.core.designsystem.components.ErrorState
import io.github.minglaiyo.zlibx.core.designsystem.components.LoadingState
import io.github.minglaiyo.zlibx.core.ui.BookGridCard
import io.github.minglaiyo.zlibx.feature.categories.ui.CategoryBooksUiState
import io.github.minglaiyo.zlibx.feature.categories.ui.CategoryBooksViewModel

/**
 * 分类浏览页（对照原版 category 页面）：一个分类下的书，HTML 路由
 * 分页累积加载 + 上滑自动加载下一页，点书进详情。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryBooksScreen(
    onBack: () -> Unit,
    onBookClick: (bookId: String, hash: String, title: String) -> Unit,
    viewModel: CategoryBooksViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            AppTopBar(
                // 标题只取末级短名（"社会、政治与哲学 - 政治" → "政治"），
                // 上一级在分类目录里已经展示过。
                title = state.name.ifEmpty { "分类" }
                    .let { full -> full.substringAfterLast(" - ", full) },
                onBack = onBack,
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                state.loading -> LoadingState(rows = 5)

                state.error != null && state.books.isEmpty() -> ErrorState(
                    message = state.error.orEmpty(),
                    retryText = "重试",
                    onRetry = viewModel::load,
                )

                state.books.isEmpty() -> EmptyState(title = "该分类暂时没有内容")

                else -> CategoryGrid(state, viewModel, onBookClick)
            }
            state.message?.let { message ->
                Box(
                    Modifier
                        .fillMaxSize()
                        .padding(bottom = 48.dp),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.large,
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

@Composable
private fun CategoryGrid(
    state: CategoryBooksUiState,
    viewModel: CategoryBooksViewModel,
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
    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Adaptive(minSize = 104.dp),
        contentPadding = PaddingValues(
            horizontal = AppSpacing.ScreenHorizontal,
            vertical = AppSpacing.Lg,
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
                bookId = book.id,
                onClick = click,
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
}
