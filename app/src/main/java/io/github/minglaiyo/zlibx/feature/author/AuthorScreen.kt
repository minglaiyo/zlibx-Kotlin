package io.github.minglaiyo.zlibx.feature.author

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.minglaiyo.zlibx.R
import io.github.minglaiyo.zlibx.core.designsystem.AppSpacing
import io.github.minglaiyo.zlibx.core.designsystem.components.AppTopBar
import io.github.minglaiyo.zlibx.core.designsystem.components.EmptyState
import io.github.minglaiyo.zlibx.core.designsystem.components.ErrorState
import io.github.minglaiyo.zlibx.core.designsystem.components.LoadingState
import io.github.minglaiyo.zlibx.core.ui.BookListRow
import io.github.minglaiyo.zlibx.feature.author.ui.AuthorUiState
import io.github.minglaiyo.zlibx.feature.author.ui.AuthorViewModel
import io.github.minglaiyo.zlibx.feature.search.domain.SearchBook

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuthorScreen(
    onBack: () -> Unit,
    onBookClick: (id: String, hash: String, title: String) -> Unit,
    onSearchAuthor: (String) -> Unit,
    viewModel: AuthorViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            AppTopBar(
                title = viewModel.author.ifBlank { stringResource(R.string.author_title) },
                onBack = onBack,
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                state.loading -> LoadingState(rows = 5)
                state.error != null -> ErrorState(
                    message = state.error.orEmpty(),
                    retryText = stringResource(R.string.search_retry),
                    onRetry = viewModel::loadMore,
                )
                state.books.isEmpty() -> EmptyState(
                    title = stringResource(R.string.author_empty),
                    actionText = stringResource(R.string.author_search_fallback),
                    onAction = { onSearchAuthor(viewModel.author) },
                )
                else -> AuthorList(state, onBookClick, onSearchAuthor, viewModel::loadMore)
            }
        }
    }
}

@Composable
private fun AuthorList(
    state: AuthorUiState,
    onBookClick: (id: String, hash: String, title: String) -> Unit,
    onSearchAuthor: (String) -> Unit,
    onLoadMore: () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Text(
            stringResource(R.string.author_books_count, state.books.size),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = AppSpacing.ScreenHorizontal, vertical = AppSpacing.Sm),
        )
        LazyColumn(
            Modifier.fillMaxSize().weight(1f),
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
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
                )
            }
            item {
                when {
                    state.loadingMore -> Box(Modifier.fillMaxWidth().padding(12.dp), Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(20.dp))
                    }
                    state.hasMore -> OutlinedButton(
                        onClick = onLoadMore,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = AppSpacing.ScreenHorizontal, vertical = AppSpacing.Sm),
                    ) { Text(stringResource(R.string.search_load_more)) }
                }
            }
        }
    }
}
