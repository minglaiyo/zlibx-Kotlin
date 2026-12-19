package io.github.minglaiyo.zlibx.feature.booklist

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkRemove
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.minglaiyo.zlibx.R
import io.github.minglaiyo.zlibx.core.designsystem.components.AppTopBar
import io.github.minglaiyo.zlibx.core.designsystem.components.EmptyState
import io.github.minglaiyo.zlibx.core.designsystem.components.ErrorState
import io.github.minglaiyo.zlibx.core.designsystem.components.LoadingState
import io.github.minglaiyo.zlibx.core.ui.BookListRow
import io.github.minglaiyo.zlibx.feature.booklist.ui.BooklistDetailUiState
import io.github.minglaiyo.zlibx.feature.booklist.ui.BooklistDetailViewModel
import io.github.minglaiyo.zlibx.feature.search.domain.SearchBook

/** 书单详情：标题 + 书籍列表，第 1 页来自 HTML、后续页来自 papi。
 *  mine=true（从"我的书单"进入）时行内可把书移出书单。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BooklistDetailScreen(
    onBack: () -> Unit,
    onBookClick: (id: String, hash: String, title: String) -> Unit,
    viewModel: BooklistDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            AppTopBar(
                title = viewModel.title.ifBlank { stringResource(R.string.booklist_detail_title) },
                onBack = onBack,
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                state.loading -> LoadingState(rows = 5)
                state.error != null -> ErrorState(
                    message = stringResource(R.string.booklist_detail_load_failed),
                    retryText = stringResource(R.string.search_retry),
                    onRetry = viewModel::load,
                )
                state.books.isEmpty() -> EmptyState(
                    title = stringResource(R.string.booklist_detail_empty),
                )
                else -> BooklistBookList(state, viewModel, onBookClick)
            }
            state.message?.let { message ->
                LaunchedEffect(message) { kotlinx.coroutines.delay(2500); viewModel.consumeMessage() }
                Text(
                    message,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .padding(12.dp),
                )
            }
        }
    }
}

@Composable
private fun BooklistBookList(
    state: BooklistDetailUiState,
    viewModel: BooklistDetailViewModel,
    onBookClick: (id: String, hash: String, title: String) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(0.dp),
    ) {
        item {
            Text(
                stringResource(R.string.booklist_books_count, state.books.size),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
            )
        }
        itemsIndexed(state.books, key = { _, it -> it.id }) { index, book ->
            val hash = book.hash
            BookListRow(
                title = book.title,
                author = book.author,
                metaLine = book.metaLine,
                coverUrl = book.coverUrl,
                extension = book.format,
                bookId = book.id,
                onClick = if (hash != null) {
                    { onBookClick(book.id, hash, book.title) }
                } else {
                    null
                },
                trailing = if (viewModel.mine) {
                    {
                        val busy = book.id in state.busyBookIds
                        IconButton(
                            onClick = { viewModel.removeBook(book) },
                            enabled = !busy,
                        ) {
                            Icon(
                                Icons.Filled.BookmarkRemove,
                                contentDescription = stringResource(R.string.booklist_remove_from_list),
                            )
                        }
                    }
                } else {
                    null
                },
            )
        }
        item {
            when {
                state.loadingMore -> Box(Modifier.fillMaxWidth().padding(12.dp), Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(20.dp))
                }
                state.hasMore -> OutlinedButton(
                    onClick = viewModel::loadMore,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) { Text(stringResource(R.string.search_load_more)) }
            }
        }
    }
}
