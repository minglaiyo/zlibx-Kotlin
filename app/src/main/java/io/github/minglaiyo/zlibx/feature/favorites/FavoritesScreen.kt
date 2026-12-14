package io.github.minglaiyo.zlibx.feature.favorites

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.minglaiyo.zlibx.R
import io.github.minglaiyo.zlibx.core.ui.BookGridCard
import io.github.minglaiyo.zlibx.core.ui.BookListRow
import io.github.minglaiyo.zlibx.feature.favorites.ui.FavoritesStatus
import io.github.minglaiyo.zlibx.feature.favorites.ui.FavoritesViewModel
import io.github.minglaiyo.zlibx.feature.search.domain.SearchBook
import java.util.Locale

/**
 * 我的图书馆（收藏书架）。z 站服务端收藏列表：网格↔列表切换（不
 * 持久化，与原版一致）、滚动加载下一页、右上角进浏览历史。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FavoritesScreen(
    onOpenHistory: () -> Unit,
    onBookClick: (bookId: String, hash: String) -> Unit,
    viewModel: FavoritesViewModel = hiltViewModel(),
) {
    val status by viewModel.status.collectAsStateWithLifecycle()
    var gridMode by remember { mutableStateOf(true) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.favorites_title)) },
                actions = {
                    IconButton(onClick = { gridMode = !gridMode }) {
                        Icon(
                            if (gridMode) Icons.Filled.ViewList else Icons.Filled.GridView,
                            contentDescription = null,
                        )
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
                .padding(padding),
        ) {
            when (val s = status) {
                is FavoritesStatus.Loading -> Box(
                    Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) { CircularProgressIndicator() }

                is FavoritesStatus.NotLoggedIn -> CenterMessage(
                    text = stringResource(R.string.favorites_not_logged_in),
                )
                is FavoritesStatus.Empty -> CenterMessage(
                    text = stringResource(R.string.favorites_empty),
                )
                is FavoritesStatus.Failure -> {
                    // 探针：把服务端原文（403 的 error 字段等）拼进失败文案。
                    val base = stringResource(R.string.favorites_error)
                    val serverMessage = s.error?.let { e ->
                        when (e) {
                            is io.github.minglaiyo.zlibx.core.common.AppError.Network -> e.message
                            is io.github.minglaiyo.zlibx.core.common.AppError.Auth -> e.message
                            else -> null
                        }
                    }
                    CenterMessage(text = if (serverMessage != null) "$base：$serverMessage" else base,
                        action = stringResource(R.string.search_retry),
                        onAction = viewModel::refresh,
                    )
                }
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
            contentPadding = PaddingValues(vertical = 8.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(books, key = { "${it.id}-${it.format}" }) { book ->
                BookGridCard(
                    title = book.title,
                    metaLine = book.metaLine,
                    coverUrl = book.coverUrl,
                    extension = book.format,
                    onClick = book.openDetail(onBookClick),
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
            items(books, key = { "${it.id}-${it.format}" }) { book ->
                BookListRow(
                    title = book.title,
                    author = book.author,
                    metaLine = book.metaLine,
                    coverUrl = book.coverUrl,
                    extension = book.format,
                    onClick = book.openDetail(onBookClick),
                )
            }
            item {
                Spacer(Modifier.height(24.dp))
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

@Composable
private fun CenterMessage(
    text: String,
    action: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (action != null && onAction != null) {
            Spacer(Modifier.height(12.dp))
            Button(onClick = onAction) { Text(action) }
        }
    }
}
