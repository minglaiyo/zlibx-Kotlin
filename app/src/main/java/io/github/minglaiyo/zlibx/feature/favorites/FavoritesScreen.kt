package io.github.minglaiyo.zlibx.feature.favorites

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.minglaiyo.zlibx.R
import io.github.minglaiyo.zlibx.core.common.userFacingText
import io.github.minglaiyo.zlibx.core.designsystem.components.EmptyState
import io.github.minglaiyo.zlibx.core.designsystem.components.ErrorState
import io.github.minglaiyo.zlibx.core.designsystem.components.LoadingState
import io.github.minglaiyo.zlibx.core.designsystem.staggerEntrance
import io.github.minglaiyo.zlibx.core.ui.BookGridCard
import io.github.minglaiyo.zlibx.core.ui.BookListRow
import io.github.minglaiyo.zlibx.feature.favorites.ui.FavoritesStatus
import io.github.minglaiyo.zlibx.feature.favorites.ui.FavoritesViewModel
import io.github.minglaiyo.zlibx.feature.search.domain.SearchBook

/**
 * 我的图书馆（收藏书架）。z 站服务端收藏列表：网格↔列表切换（不
 * 持久化，与原版一致）、滚动加载下一页、右上角进浏览历史。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FavoritesScreen(
    onOpenHistory: () -> Unit,
    onOpenBooklists: () -> Unit,
    onBookClick: (bookId: String, hash: String) -> Unit,
    viewModel: FavoritesViewModel = hiltViewModel(),
) {
    val status by viewModel.status.collectAsStateWithLifecycle()
    var gridMode by remember { mutableStateOf(true) }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(
        rememberTopAppBarState(),
    )

    Scaffold(
        topBar = {
            LargeTopAppBar(
                title = {
                    Text(
                        stringResource(R.string.favorites_title),
                        style = MaterialTheme.typography.headlineSmall,
                    )
                },
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
                actions = {
                    IconButton(onClick = { gridMode = !gridMode }) {
                        Icon(
                            if (gridMode) Icons.Filled.ViewList else Icons.Filled.GridView,
                            contentDescription = null,
                        )
                    }
                    IconButton(onClick = onOpenBooklists) {
                        Icon(Icons.Filled.Bookmarks, contentDescription = stringResource(R.string.my_booklists_title))
                    }
                    IconButton(onClick = onOpenHistory) {
                        Icon(Icons.Filled.History, contentDescription = null)
                    }
                },
            )
        },
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .nestedScroll(scrollBehavior.nestedScrollConnection),
        ) {
            when (val s = status) {
                is FavoritesStatus.Loading -> LoadingState(rows = 5)

                is FavoritesStatus.NotLoggedIn -> EmptyState(
                    title = stringResource(R.string.favorites_not_logged_in),
                    icon = Icons.Filled.Bookmarks,
                )
                is FavoritesStatus.Empty -> EmptyState(
                    title = stringResource(R.string.favorites_empty),
                    icon = Icons.Filled.Bookmarks,
                )
                is FavoritesStatus.Failure -> ErrorState(
                    message = s.error?.userFacingText(stringResource(R.string.favorites_error))
                        ?: stringResource(R.string.favorites_error),
                    retryText = stringResource(R.string.search_retry),
                    onRetry = viewModel::refresh,
                )
                is FavoritesStatus.Loaded -> BookList(
                    books = s.books,
                    gridMode = gridMode,
                    onBookClick = onBookClick,
                    onLoadMore = viewModel::loadMore,
                )
            }
        }
    }
}

@Composable
private fun BookList(
    books: List<SearchBook>,
    gridMode: Boolean,
    onBookClick: (bookId: String, hash: String) -> Unit,
    onLoadMore: () -> Unit,
) {
    if (gridMode) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 110.dp),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp),
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            itemsIndexed(books, key = { _, it -> "${it.id}-${it.format}" }) { index, book ->
                BookGridCard(
                    title = book.title,
                    metaLine = book.metaLine,
                    coverUrl = book.coverUrl,
                    extension = book.format,
                    onClick = book.openDetail(onBookClick),
                    modifier = Modifier.staggerEntrance(index),
                )
            }
        }
    } else {
        val listState = rememberLazyListState()
        // 距底 5 项自动加载下一页（对照原版分页触底加载）。
        val nearEnd by remember {
            derivedStateOf {
                val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                last >= listState.layoutInfo.totalItemsCount - 5
            }
        }
        LaunchedEffect(nearEnd, books.size) {
            if (nearEnd) onLoadMore()
        }
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
            itemsIndexed(books, key = { _, it -> "${it.id}-${it.format}" }) { index, book ->
                BookListRow(
                    title = book.title,
                    author = book.author,
                    metaLine = book.metaLine,
                    coverUrl = book.coverUrl,
                    extension = book.format,
                    onClick = book.openDetail(onBookClick),
                    modifier = Modifier.staggerEntrance(index),
                )
            }
            item {
                androidx.compose.foundation.layout.Spacer(Modifier.padding(bottom = 24.dp))
            }
        }
    }
}

/** 有 hash 才能进详情（同搜索页导航规则）；没有的行不可点。 */
private fun SearchBook.openDetail(onBookClick: (bookId: String, hash: String) -> Unit): (() -> Unit)? {
    val hash = hash ?: return null
    if (id.isBlank()) return null
    return { onBookClick(id, hash) }
}
