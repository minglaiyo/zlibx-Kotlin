package io.github.minglaiyo.zlibx.feature.search

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.animateItem
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FiberNew
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.minglaiyo.zlibx.R
import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.NetworkKind
import io.github.minglaiyo.zlibx.core.designsystem.AppMotion
import io.github.minglaiyo.zlibx.core.designsystem.AppSpacing
import io.github.minglaiyo.zlibx.core.designsystem.components.EmptyState
import io.github.minglaiyo.zlibx.core.designsystem.components.ErrorState
import io.github.minglaiyo.zlibx.core.designsystem.components.LoadingState
import io.github.minglaiyo.zlibx.core.ui.BookCover
import io.github.minglaiyo.zlibx.feature.search.domain.SearchBook
import io.github.minglaiyo.zlibx.feature.search.domain.SearchFilters
import io.github.minglaiyo.zlibx.feature.search.domain.SearchSource
import io.github.minglaiyo.zlibx.feature.search.ui.SearchStatus
import io.github.minglaiyo.zlibx.feature.search.ui.SearchUiState
import io.github.minglaiyo.zlibx.feature.search.ui.SearchViewModel

/**
 * 搜索页（设计文档 §3.3 / §5.5）：
 * 大标题 + 搜索框 + 三源单选 + 发现入口 + 状态驱动的结果区。
 * 首次加载用骨架；搜索框获得焦点只做轻微容器色变化；结果刷新保留
 * 稳定 key 的列表项，用 animateItem 而非逐项入场动画。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    modifier: Modifier = Modifier,
    onBookClick: (SearchBook) -> Unit = {},
    onOpenFeed: (io.github.minglaiyo.zlibx.feature.feed.ui.FeedType) -> Unit = {},
    viewModel: SearchViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    SearchContent(
        state = state,
        onQueryChange = viewModel::onQueryChange,
        onSubmit = { viewModel.submitSearch() },
        onClearQuery = viewModel::clearQuery,
        onSourceChange = viewModel::switchSource,
        onHistorySearch = viewModel::onHistorySearch,
        onDeleteHistory = viewModel::deleteHistory,
        onClearHistory = viewModel::clearHistory,
        onLoadMore = viewModel::loadMore,
        onRetry = viewModel::retry,
        onApplyFilters = viewModel::applyFilters,
        onBookClick = onBookClick,
        onOpenFeed = onOpenFeed,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SearchContent(
    state: SearchUiState,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onClearQuery: () -> Unit,
    onSourceChange: (SearchSource) -> Unit,
    onHistorySearch: (String) -> Unit,
    onDeleteHistory: (String) -> Unit,
    onClearHistory: () -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onApplyFilters: (SearchFilters) -> Unit = {},
    onBookClick: (SearchBook) -> Unit = {},
    onOpenFeed: (io.github.minglaiyo.zlibx.feature.feed.ui.FeedType) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var showFilterSheet by remember { mutableStateOf(false) }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(
        rememberTopAppBarState(),
    )
    val listState = rememberLazyListState()

    Scaffold(
        modifier = modifier,
        topBar = {
            LargeTopAppBar(
                title = {
                    Text(
                        stringResource(R.string.search_title),
                        style = MaterialTheme.typography.headlineSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            state = listState,
            verticalArrangement = Arrangement.spacedBy(AppSpacing.Md),
        ) {
            item(key = "search-header") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = AppSpacing.ScreenHorizontal)
                        .animateItem(),
                ) {
                    SearchInputRow(
                        query = state.query,
                        onQueryChange = onQueryChange,
                        onSubmit = onSubmit,
                        onClearQuery = onClearQuery,
                        filterCount = state.filters.activeCount,
                        filtersEnabled = state.source == SearchSource.ZLIBRARY,
                        onOpenFilters = { showFilterSheet = true },
                    )
                    Spacer(Modifier.height(AppSpacing.Md))
                    SourceSelector(selected = state.source, onSelect = onSourceChange)
                    Spacer(Modifier.height(AppSpacing.Md))
                    DiscoveryChips(onOpenFeed = onOpenFeed)
                }
            }

            when (val status = state.status) {
                SearchStatus.Idle -> item(key = "recent") {
                    Column(Modifier.animateItem()) {
                        RecentSearches(
                            state = state,
                            onHistorySearch = onHistorySearch,
                            onDeleteHistory = onDeleteHistory,
                            onClearHistory = onClearHistory,
                        )
                    }
                }

                SearchStatus.Loading -> item(key = "loading") {
                    Column(Modifier.animateItem()) {
                        LoadingState(rows = 5)
                    }
                }

                is SearchStatus.Success -> {
                    if (status.books.isEmpty()) {
                        item(key = "empty") {
                            Column(Modifier.animateItem()) {
                                EmptyState(
                                    title = stringResource(R.string.search_no_results),
                                    icon = Icons.Default.Search,
                                )
                            }
                        }
                    } else {
                        items(
                            items = status.books,
                            key = { book -> "${book.source.name}-${book.id}" },
                        ) { book ->
                            BookRow(
                                book = book,
                                modifier = Modifier
                                    .clickable { onBookClick(book) }
                                    .animateItem(),
                            )
                        }
                        item(key = "load-more") {
                            LoadMoreRow(
                                isLoadingMore = state.isLoadingMore,
                                hasMore = status.hasMore,
                                onLoadMore = onLoadMore,
                                modifier = Modifier.animateItem(),
                            )
                        }
                    }
                }

                is SearchStatus.Error -> item(key = "error") {
                    Column(Modifier.animateItem()) {
                        SearchError(error = status.error, onRetry = onRetry)
                    }
                }
            }
        }
    }

    if (showFilterSheet) {
        SearchFilterSheet(
            current = state.filters,
            onApply = {
                onApplyFilters(it)
                showFilterSheet = false
            },
            onDismiss = { showFilterSheet = false },
        )
    }
}

@Composable
private fun SearchInputRow(
    query: String,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onClearQuery: () -> Unit,
    filterCount: Int,
    filtersEnabled: Boolean,
    onOpenFilters: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.Sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.material3.OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier.weight(1f),
            placeholder = { Text(stringResource(R.string.search_hint)) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = onClearQuery) {
                        Icon(Icons.Default.Clear, contentDescription = stringResource(R.string.search_clear_query))
                    }
                }
            },
            singleLine = true,
            shape = MaterialTheme.shapes.large,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
        )
        BadgedBox(
            badge = {
                if (filterCount > 0) {
                    Badge { Text(filterCount.toString()) }
                }
            },
        ) {
            IconButton(onClick = onOpenFilters, enabled = filtersEnabled) {
                Icon(Icons.Default.Tune, contentDescription = stringResource(R.string.search_filter_open))
            }
        }
    }
}

@Composable
private fun SourceSelector(selected: SearchSource, onSelect: (SearchSource) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        SearchSource.entries.forEachIndexed { index, source ->
            SegmentedButton(
                selected = selected == source,
                onClick = { onSelect(source) },
                shape = SegmentedButtonDefaults.itemShape(
                    index = index,
                    count = SearchSource.entries.size,
                ),
                icon = { SegmentedButtonDefaults.Icon(active = selected == source) },
                label = {
                    Text(
                        stringResource(sourceLabel(source)),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
            )
        }
    }
}

@Composable
private fun DiscoveryChips(
    onOpenFeed: (io.github.minglaiyo.zlibx.feature.feed.ui.FeedType) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.Sm),
    ) {
        AssistChip(
            onClick = { onOpenFeed(io.github.minglaiyo.zlibx.feature.feed.ui.FeedType.POPULAR) },
            label = { Text(stringResource(R.string.feed_popular_title)) },
            leadingIcon = {
                Icon(Icons.Default.LocalFireDepartment, contentDescription = null, Modifier.size(18.dp))
            },
        )
        AssistChip(
            onClick = { onOpenFeed(io.github.minglaiyo.zlibx.feature.feed.ui.FeedType.RECENT) },
            label = { Text(stringResource(R.string.feed_recent_title)) },
            leadingIcon = {
                Icon(Icons.Default.FiberNew, contentDescription = null, Modifier.size(18.dp))
            },
        )
        AssistChip(
            onClick = { onOpenFeed(io.github.minglaiyo.zlibx.feature.feed.ui.FeedType.RANDOM) },
            label = { Text(stringResource(R.string.feed_random_title)) },
            leadingIcon = {
                Icon(Icons.Default.Shuffle, contentDescription = null, Modifier.size(18.dp))
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecentSearches(
    state: SearchUiState,
    onHistorySearch: (String) -> Unit,
    onDeleteHistory: (String) -> Unit,
    onClearHistory: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = AppSpacing.ScreenHorizontal),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.search_recent),
                style = MaterialTheme.typography.titleMedium,
            )
            if (state.recentSearches.isNotEmpty()) {
                TextButton(onClick = onClearHistory) {
                    Text(stringResource(R.string.search_clear_all))
                }
            }
        }
        Spacer(Modifier.height(AppSpacing.Sm))
        AnimatedVisibility(
            visible = state.recentSearches.isEmpty(),
            enter = fadeIn(AppMotion.standard()),
            exit = fadeOut(AppMotion.fast()),
        ) {
            Text(
                text = stringResource(R.string.search_empty_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.Sm),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.Sm),
        ) {
            state.recentSearches.forEach { keyword ->
                InputChip(
                    selected = false,
                    onClick = { onHistorySearch(keyword) },
                    label = { Text(keyword) },
                    leadingIcon = { Icon(Icons.Default.History, contentDescription = null) },
                    trailingIcon = {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = stringResource(R.string.search_delete_history),
                            modifier = Modifier.clickable { onDeleteHistory(keyword) },
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun LoadMoreRow(
    isLoadingMore: Boolean,
    hasMore: Boolean,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .fillMaxWidth()
            .padding(AppSpacing.Lg),
        contentAlignment = Alignment.Center,
    ) {
        when {
            isLoadingMore -> CircularProgressIndicator(
                modifier = Modifier.size(24.dp),
                strokeWidth = 2.dp,
            )
            hasMore -> androidx.compose.material3.Button(onClick = onLoadMore) {
                Text(stringResource(R.string.search_load_more))
            }
            else -> Text(
                text = stringResource(R.string.search_no_more),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun BookRow(book: SearchBook, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = AppSpacing.ScreenHorizontal, vertical = AppSpacing.Sm),
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.Md),
    ) {
        BookCover(
            coverUrl = book.coverUrl,
            extension = book.format,
            contentDescription = null,
            widthDp = 200,
            modifier = Modifier.size(width = 56.dp, height = 80.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = book.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            book.author?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val meta = book.metaLine
            if (meta.isNotEmpty()) {
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SearchError(error: AppError, onRetry: () -> Unit) {
    ErrorState(
        message = stringResource(errorMessageRes(error)),
        retryText = stringResource(R.string.search_retry),
        onRetry = onRetry,
    )
}

private fun errorMessageRes(error: AppError): Int = when (error) {
    is AppError.Network -> when (error.kind) {
        NetworkKind.TIMEOUT -> R.string.search_error_timeout
        NetworkKind.NO_ROUTE -> R.string.search_error_dns
        NetworkKind.IO -> R.string.search_error_connect
        NetworkKind.SERVER, NetworkKind.RATE_LIMITED -> R.string.search_error_server
        else -> R.string.search_error_generic
    }
    is AppError.Auth -> R.string.search_error_challenge
    is AppError.Parse -> R.string.search_error_parse
    else -> R.string.search_error_generic
}

private fun sourceLabel(source: SearchSource): Int = when (source) {
    SearchSource.ZLIBRARY -> R.string.search_source_zlibrary
    SearchSource.ANNA -> R.string.search_source_anna
    SearchSource.LIBGEN -> R.string.search_source_libgen
}
