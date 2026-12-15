package io.github.minglaiyo.zlibx.feature.author

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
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
import io.github.minglaiyo.zlibx.core.ui.CoverUrl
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
        topBar = {
            TopAppBar(
                title = { Text(viewModel.author, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    androidx.compose.material3.IconButton(onClick = onBack) {
                        androidx.compose.material3.Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    }
                },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                state.loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
                state.error != null || (state.books.isEmpty() && !state.loading) -> AuthorEmpty(state, viewModel.author, onSearchAuthor)
                else -> AuthorList(state, onBookClick, onSearchAuthor, viewModel::loadMore)
            }
        }
    }
}

@Composable
private fun AuthorEmpty(state: AuthorUiState, author: String, onSearchAuthor: (String) -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            stringResource(R.string.author_empty),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))
        Button(onClick = { onSearchAuthor(author) }) {
            Text(stringResource(R.string.author_search_fallback))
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
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        LazyColumn(
            Modifier.fillMaxSize().weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items(state.books, key = { it.id }) { book -> AuthorBookRow(book, onBookClick) }
            item {
                when {
                    state.loadingMore -> Box(Modifier.fillMaxWidth().padding(12.dp), Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(20.dp))
                    }
                    state.hasMore -> OutlinedButton(
                        onClick = onLoadMore,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    ) { Text(stringResource(R.string.search_load_more)) }
                }
            }
        }
    }
}

@Composable
private fun AuthorBookRow(book: SearchBook, onClick: (id: String, hash: String, title: String) -> Unit) {
    val canOpen = book.hash != null
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = canOpen) { book.hash?.let { onClick(book.id, it, book.title) } }
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        coil.compose.SubcomposeAsyncImage(
            model = CoverUrl.atWidth(book.coverUrl, 200),
            contentDescription = null,
            modifier = Modifier.size(width = 42.dp, height = 60.dp),
            loading = {
                androidx.compose.foundation.layout.Box(
                    Modifier.fillMaxSize(),
                    Alignment.Center,
                ) { Text(book.format?.uppercase() ?: "—", style = MaterialTheme.typography.labelSmall) }
            },
            error = {
                androidx.compose.foundation.layout.Box(
                    Modifier.fillMaxSize(),
                    Alignment.Center,
                ) { Text(book.format?.uppercase() ?: "—", style = MaterialTheme.typography.labelSmall) }
            },
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(book.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!book.author.isNullOrBlank()) {
                Text(book.author!!, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(book.metaLine, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
