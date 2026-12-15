package io.github.minglaiyo.zlibx.feature.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FiberNew
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Badge
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.AssistChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.minglaiyo.zlibx.core.designsystem.pressScale
import io.github.minglaiyo.zlibx.core.designsystem.staggerEntrance
import androidx.compose.foundation.interaction.MutableInteractionSource
import io.github.minglaiyo.zlibx.R
import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.NetworkKind
import io.github.minglaiyo.zlibx.core.common.toDiagnosticText
import io.github.minglaiyo.zlibx.core.ui.CoverUrl
import io.github.minglaiyo.zlibx.feature.search.domain.SearchBook
import io.github.minglaiyo.zlibx.feature.search.domain.SearchFilters
import io.github.minglaiyo.zlibx.feature.search.domain.SearchSource
import io.github.minglaiyo.zlibx.feature.search.ui.SearchStatus
import io.github.minglaiyo.zlibx.feature.search.ui.SearchUiState
import io.github.minglaiyo.zlibx.feature.search.ui.SearchViewModel

/**
 * 搜索页：输入框（+高级搜索筛选入口）+ 三源切换器 + 结果列表。
 * 封面用 Coil 加载（eapi covers CDN 按展示宽度换档位），加载中/
 * 失败回落格式占位格。高级搜索（语言/格式/排序/年份/精确匹配）
 * 只对 Z-Library 源生效。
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
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
        OutlinedTextField(
            value = state.query,
            onValueChange = onQueryChange,
            modifier = Modifier.weight(1f),
            // MD3E 搜索框全圆角 pill。
            shape = RoundedCornerShape(percent = 50),
            placeholder = { Text(stringResource(R.string.search_hint)) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = {
                if (state.query.isNotEmpty()) {
                    IconButton(onClick = onClearQuery) {
                        Icon(Icons.Default.Clear, contentDescription = stringResource(R.string.search_clear_query))
                    }
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
        )
        BadgedBox(
            badge = {
                if (state.filters.activeCount > 0) {
                    Badge { Text(state.filters.activeCount.toString()) }
                }
            },
        ) {
            IconButton(
                onClick = { showFilterSheet = true },
                enabled = state.source == SearchSource.ZLIBRARY,
            ) {
                Icon(Icons.Default.Tune, contentDescription = stringResource(R.string.search_filter_open))
            }
        }
        }
        Spacer(Modifier.height(12.dp))
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            SearchSource.entries.forEachIndexed { index, source ->
                SegmentedButton(
                    selected = state.source == source,
                    onClick = { onSourceChange(source) },
                    shape = SegmentedButtonDefaults.itemShape(
                        index = index,
                        count = SearchSource.entries.size,
                    ),
                    // 不放来源图标：三段等宽时图标 + "Anna's Archive" 放不下，
                    // 文字换行会把中间段撑高、露出直角边框。未选中不占位，
                    // 选中只显示对勾。
                    icon = { SegmentedButtonDefaults.Icon(active = state.source == source) },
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
        Spacer(Modifier.height(12.dp))
        // 发现入口：热门 / 最新上架 / 随机推送（与原版首页信息流同源）。
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AssistChip(
                onClick = { onOpenFeed(io.github.minglaiyo.zlibx.feature.feed.ui.FeedType.POPULAR) },
                label = { Text(stringResource(R.string.feed_popular_title)) },
                leadingIcon = {
                    Icon(
                        Icons.Default.LocalFireDepartment,
                        contentDescription = null,
                        Modifier.size(18.dp),
                    )
                },
            )
            AssistChip(
                onClick = { onOpenFeed(io.github.minglaiyo.zlibx.feature.feed.ui.FeedType.RECENT) },
                label = { Text(stringResource(R.string.feed_recent_title)) },
                leadingIcon = {
                    Icon(
                        Icons.Default.FiberNew,
                        contentDescription = null,
                        Modifier.size(18.dp),
                    )
                },
            )
            AssistChip(
                onClick = { onOpenFeed(io.github.minglaiyo.zlibx.feature.feed.ui.FeedType.RANDOM) },
                label = { Text(stringResource(R.string.feed_random_title)) },
                leadingIcon = {
                    Icon(
                        Icons.Default.Shuffle,
                        contentDescription = null,
                        Modifier.size(18.dp),
                    )
                },
            )
        }
        Spacer(Modifier.height(12.dp))
        when (val status = state.status) {
            SearchStatus.Idle -> RecentSearches(
                state = state,
                onHistorySearch = onHistorySearch,
                onDeleteHistory = onDeleteHistory,
                onClearHistory = onClearHistory,
            )
            SearchStatus.Loading -> Box(
                Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
            is SearchStatus.Success -> BookList(
                status = status,
                isLoadingMore = state.isLoadingMore,
                onLoadMore = onLoadMore,
                onBookClick = onBookClick,
            )
            is SearchStatus.Error -> SearchError(
                error = status.error,
                onRetry = onRetry,
            )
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecentSearches(
    state: SearchUiState,
    onHistorySearch: (String) -> Unit,
    onDeleteHistory: (String) -> Unit,
    onClearHistory: () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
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
        Spacer(Modifier.height(8.dp))
        if (state.recentSearches.isEmpty()) {
            Text(
                text = stringResource(R.string.search_empty_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                state.recentSearches.forEach { keyword ->
                    InputChip(
                        selected = false,
                        onClick = { onHistorySearch(keyword) },
                        label = { Text(keyword) },
                        leadingIcon = {
                            Icon(Icons.Default.History, contentDescription = null)
                        },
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
}

@Composable
private fun BookList(
    status: SearchStatus.Success,
    isLoadingMore: Boolean,
    onLoadMore: () -> Unit,
    onBookClick: (SearchBook) -> Unit = {},
) {
    if (status.books.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(R.string.search_no_results),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        itemsIndexed(status.books, key = { _, book -> book.id }) { index, book ->
            val interactionSource = remember { MutableInteractionSource() }
            BookRow(
                book = book,
                modifier = Modifier
                    .staggerEntrance(index)
                    .pressScale(interactionSource)
                    .clickable(interactionSource = interactionSource, indication = null) { onBookClick(book) },
            )
        }
        item {
            if (isLoadingMore) {
                Box(
                    Modifier.fillMaxWidth().padding(16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            } else if (status.hasMore) {
                Button(
                    onClick = onLoadMore,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.search_load_more))
                }
            } else {
                Text(
                    text = stringResource(R.string.search_no_more),
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun BookRow(book: SearchBook, modifier: Modifier = Modifier) {
    // MD3E 卡片：tonal surface + large 大圆角（按压反馈在调用方 modifier）。
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.large,
        modifier = modifier.fillMaxWidth(),
    ) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 封面：eapi 源给的是 covers CDN 原图链接，按 72dp 高换到
        // 200 档（DPR 3 也不糊）；Anna/LibGen 的外链原样加载。加载
        // 中/失败回落到格式占位格。
        val coverModel = CoverUrl.atWidth(book.coverUrl, 200)
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.size(width = 48.dp, height = 72.dp),
        ) {
            if (coverModel == null) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = book.format?.uppercase() ?: "—",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                SubcomposeAsyncImage(
                    model = coverModel,
                    contentDescription = null,
                    modifier = Modifier.size(width = 48.dp, height = 72.dp),
                    loading = {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = book.format?.uppercase() ?: "—",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    error = {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = book.format?.uppercase() ?: "—",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                )
            }
        }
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
            book.publisher?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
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
}

@Composable
private fun SearchError(error: AppError, onRetry: () -> Unit) {
    Column(
        Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = stringResource(errorMessageRes(error)),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        // 明文诊断（测试版约定）：类型 + 服务端原文 + HTTP 码。
        error?.let {
            Text(
                text = it.toDiagnosticText(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        Spacer(Modifier.height(12.dp))
        Button(onClick = onRetry) {
            Text(stringResource(R.string.search_retry))
        }
    }
}

private fun errorMessageRes(error: AppError): Int = when (error) {
    is AppError.Network -> when (error.kind) {
        NetworkKind.TIMEOUT -> R.string.search_error_timeout
        // NO_ROUTE（域名解析失败）与 IO（连接被拒/重置等）分开提示：
        // 多半是当前来源的线路域名不可达，不是手机没网。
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

