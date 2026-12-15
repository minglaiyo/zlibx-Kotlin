package io.github.minglaiyo.zlibx.feature.booklist

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BookmarkRemove
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.SubcomposeAsyncImage
import io.github.minglaiyo.zlibx.R
import io.github.minglaiyo.zlibx.core.ui.CoverUrl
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
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        viewModel.title.ifBlank { stringResource(R.string.booklist_detail_title) },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    }
                },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                state.loading -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                    CircularProgressIndicator()
                }
                state.error != null -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(stringResource(R.string.booklist_detail_load_failed))
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = viewModel::load) {
                            Text(stringResource(R.string.search_retry))
                        }
                    }
                }
                state.books.isEmpty() -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                    Text(
                        stringResource(R.string.booklist_detail_empty),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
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
                        .padding(12.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .padding(8.dp),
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
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        item {
            Text(
                stringResource(R.string.booklist_books_count, state.books.size),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 6.dp),
            )
        }
        items(state.books, key = { it.id }) { book ->
            BooklistBookRow(
                book = book,
                mine = viewModel.mine,
                busy = book.id in state.busyBookIds,
                onRemove = { viewModel.removeBook(book) },
            ) {
                val hash = book.hash ?: return@BooklistBookRow
                onBookClick(book.id, hash, book.title)
            }
        }
        item {
            when {
                state.loadingMore -> Box(Modifier.fillMaxWidth().padding(12.dp), Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(20.dp))
                }
                state.hasMore -> OutlinedButton(
                    onClick = viewModel::loadMore,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                ) { Text(stringResource(R.string.search_load_more)) }
            }
        }
    }
}

@Composable
private fun BooklistBookRow(
    book: SearchBook,
    mine: Boolean,
    busy: Boolean,
    onRemove: () -> Unit,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val cover = CoverUrl.atWidth(book.coverUrl, 200)
        if (cover != null) {
            SubcomposeAsyncImage(
                model = cover,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(width = 48.dp, height = 68.dp)
                    .clip(RoundedCornerShape(4.dp)),
                loading = {},
                error = {},
            )
        } else {
            Box(
                Modifier
                    .size(width = 48.dp, height = 68.dp)
                    .clip(RoundedCornerShape(4.dp)),
            ) {}
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                book.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            book.author?.takeIf { it.isNotBlank() }?.let { author ->
                Spacer(Modifier.height(2.dp))
                Text(
                    author,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (book.metaLine.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    book.metaLine,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (mine) {
            IconButton(onClick = onRemove, enabled = !busy) {
                Icon(
                    Icons.Filled.BookmarkRemove,
                    contentDescription = stringResource(R.string.booklist_remove_from_list),
                )
            }
        }
    }
}
