package io.github.minglaiyo.zlibx.feature.similar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.minglaiyo.zlibx.R
import io.github.minglaiyo.zlibx.feature.settings.SettingsViewModel
import io.github.minglaiyo.zlibx.core.common.userFacingText
import io.github.minglaiyo.zlibx.core.designsystem.components.AppTopBar
import io.github.minglaiyo.zlibx.core.designsystem.components.EmptyState
import io.github.minglaiyo.zlibx.core.designsystem.components.ErrorState
import io.github.minglaiyo.zlibx.core.designsystem.components.LoadingState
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
    val settingsViewModel: SettingsViewModel = hiltViewModel()
    val gridMode = settingsViewModel.uiState.collectAsStateWithLifecycle().value.bookGridMode

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            AppTopBar(
                title = title,
                onBack = onBack,
                actions = {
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
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            when (val s = status) {
                is SimilarStatus.Loading -> LoadingState(rows = 5)

                is SimilarStatus.Empty -> EmptyState(
                    title = stringResource(R.string.similar_empty),
                )
                is SimilarStatus.Failure -> ErrorState(
                    message = s.error?.userFacingText(stringResource(R.string.similar_error))
                        ?: stringResource(R.string.similar_error),
                    retryText = stringResource(R.string.search_retry),
                    onRetry = viewModel::load,
                )
                is SimilarStatus.Loaded -> {
                    if (gridMode) {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 110.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp),
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            itemsIndexed(s.books, key = { _, it -> "${it.id}-${it.format}" }) { index, book ->
                                BookGridCard(
                                    title = book.title,
                                    metaLine = book.metaLine,
                                    coverUrl = book.coverUrl,
                                    extension = book.format,
                                    bookId = book.id,
                                    onClick = book.openDetail(onBookClick),
                                )
                            }
                        }
                    } else {
                        LazyColumn(modifier = Modifier.fillMaxSize()) {
                            itemsIndexed(s.books, key = { _, it -> "${it.id}-${it.format}" }) { index, book ->
                                BookListRow(
                                    title = book.title,
                                    author = book.author,
                                    metaLine = book.metaLine,
                                    coverUrl = book.coverUrl,
                                    extension = book.format,
                                    bookId = book.id,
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
