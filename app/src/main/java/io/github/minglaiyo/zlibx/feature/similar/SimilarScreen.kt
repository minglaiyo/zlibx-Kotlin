package io.github.minglaiyo.zlibx.feature.similar

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.GridView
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
import io.github.minglaiyo.zlibx.core.common.userFacingText
import io.github.minglaiyo.zlibx.R
import io.github.minglaiyo.zlibx.core.ui.BookGridCard
import io.github.minglaiyo.zlibx.core.ui.BookListRow
import io.github.minglaiyo.zlibx.feature.similar.ui.SimilarStatus
import io.github.minglaiyo.zlibx.feature.similar.ui.SimilarViewModel

/**
 * 相似书籍页。原书名横条 + 网格↔列表切换（不持久化）；一次性加载
 * 无分页。点行进对应书的详情。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SimilarScreen(
    onBack: () -> Unit,
    onBookClick: (bookId: String, hash: String) -> Unit,
    viewModel: SimilarViewModel = hiltViewModel(),
) {
    val status by viewModel.status.collectAsStateWithLifecycle()
    val title = viewModel.title.ifBlank { stringResource(R.string.similar_title) }
    var gridMode by remember { mutableStateOf(true) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    }
                },
                actions = {
                    IconButton(onClick = { gridMode = !gridMode }) {
                        Icon(
                            if (gridMode) Icons.Filled.ViewList else Icons.Filled.GridView,
                            contentDescription = null,
                        )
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
                is SimilarStatus.Loading -> Box(
                    Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) { CircularProgressIndicator() }

                is SimilarStatus.Empty -> CenterMessage(stringResource(R.string.similar_empty))
                is SimilarStatus.Failure -> CenterMessage(
                    text = s.error?.userFacingText(stringResource(R.string.similar_error))
                        ?: stringResource(R.string.similar_error),
                    action = stringResource(R.string.search_retry),
                    onAction = viewModel::load,
                )
                is SimilarStatus.Loaded -> {
                    if (gridMode) {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 110.dp),
                            contentPadding = PaddingValues(vertical = 8.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            items(s.books, key = { "${it.id}-${it.format}" }) { book ->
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
                        LazyColumn(modifier = Modifier.fillMaxSize()) {
                            items(s.books, key = { "${it.id}-${it.format}" }) { book ->
                                BookListRow(
                                    title = book.title,
                                    author = book.author,
                                    metaLine = book.metaLine,
                                    coverUrl = book.coverUrl,
                                    extension = book.format,
                                    onClick = book.openDetail(onBookClick),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun io.github.minglaiyo.zlibx.feature.search.domain.SearchBook.openDetail(
    onBookClick: (bookId: String, hash: String) -> Unit,
): (() -> Unit)? {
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
    androidx.compose.foundation.layout.Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (action != null && onAction != null) {
            Button(onClick = onAction) { Text(action) }
        }
    }
}
