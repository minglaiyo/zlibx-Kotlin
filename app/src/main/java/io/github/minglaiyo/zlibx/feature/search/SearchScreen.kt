package io.github.minglaiyo.zlibx.feature.search

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExpandedFullScreenContainedSearchBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SearchBar
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.SearchBarValue
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberContainedSearchBarState
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.minglaiyo.zlibx.R
import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.NetworkKind
import io.github.minglaiyo.zlibx.core.designsystem.AppMotion
import io.github.minglaiyo.zlibx.core.designsystem.AppRadius
import io.github.minglaiyo.zlibx.core.designsystem.AppSpacing
import io.github.minglaiyo.zlibx.core.designsystem.components.AppTopBar
import io.github.minglaiyo.zlibx.core.designsystem.components.EmptyState
import io.github.minglaiyo.zlibx.core.designsystem.components.ErrorState
import io.github.minglaiyo.zlibx.core.designsystem.components.LoadingState
import io.github.minglaiyo.zlibx.core.ui.BookListRow
import io.github.minglaiyo.zlibx.feature.search.domain.SearchBook
import io.github.minglaiyo.zlibx.feature.search.domain.SearchFilters
import io.github.minglaiyo.zlibx.feature.search.domain.SearchContentType
import io.github.minglaiyo.zlibx.feature.search.domain.SearchSource
import io.github.minglaiyo.zlibx.feature.search.ui.SearchStatus
import io.github.minglaiyo.zlibx.feature.search.ui.SearchUiState
import io.github.minglaiyo.zlibx.feature.search.ui.SearchViewModel
import kotlinx.coroutines.launch

/**
 * 搜索页（设计文档 §3.3 / §5.5）：从首页搜索胶囊点按进入的二级页。
 * 折叠态搜索胶囊 + 三源单选 + 状态驱动的结果区；点按胶囊全屏展开
 * （material3 1.5 的 ExpandedFullScreenContainedSearchBar，展开层内
 * 同样是三源单选 + 历史/结果区，输入防抖搜索照常实时刷新）。
 * 首次加载用骨架；结果刷新保留稳定 key 的列表项，用 animateItem
 * 而非逐项入场动画。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    onBack: () -> Unit = {},
    onOpenCategories: () -> Unit = {},
    modifier: Modifier = Modifier,
    onBookClick: (SearchBook) -> Unit = {},
    viewModel: SearchViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    SearchContent(
        state = state,
        onBack = onBack,
        onOpenCategories = onOpenCategories,
        onQueryChange = viewModel::onQueryChange,
        onSubmit = { viewModel.submitSearch() },
        onClearQuery = viewModel::clearQuery,
        onSourceChange = viewModel::switchSource,
        onContentTypeChange = viewModel::switchContentType,
        onHistorySearch = viewModel::onHistorySearch,
        onDeleteHistory = viewModel::deleteHistory,
        onClearHistory = viewModel::clearHistory,
        onLoadMore = viewModel::loadMore,
        onRetry = viewModel::retry,
        onApplyFilters = viewModel::applyFilters,
        onBookClick = onBookClick,
        modifier = modifier,
    )
}

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
    ExperimentalLayoutApi::class,
)
@Composable
fun SearchContent(
    state: SearchUiState,
    onBack: () -> Unit = {},
    onOpenCategories: () -> Unit = {},
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onClearQuery: () -> Unit,
    onSourceChange: (SearchSource) -> Unit,
    onContentTypeChange: (SearchContentType) -> Unit = {},
    onHistorySearch: (String) -> Unit,
    onDeleteHistory: (String) -> Unit,
    onClearHistory: () -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onApplyFilters: (SearchFilters) -> Unit = {},
    onBookClick: (SearchBook) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var showFilterSheet by remember { mutableStateOf(false) }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(
        rememberTopAppBarState(),
    )
    val listState = rememberLazyListState()
    val expandedListState = rememberLazyListState()

    // 上滑接近底部自动加载下一页（与信息流同款 nearEnd 触发）；
    // 折叠态与展开层两个列表任一接近底部都触发，loadMore 内部防重。
    val nearEnd by remember {
        derivedStateOf {
            listOf(listState, expandedListState).any { lazyState ->
                val info = lazyState.layoutInfo
                val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
                info.totalItemsCount > 0 && last >= info.totalItemsCount - 6
            }
        }
    }
    LaunchedEffect(nearEnd) {
        if (nearEnd) onLoadMore()
    }

    // 全屏展开搜索：折叠胶囊与展开层共用一个 SearchBarState 和同一
    // inputField（官方 contained 变体，展开动画为内置 spring）。
    val scope = rememberCoroutineScope()
    val searchBarState = rememberContainedSearchBarState()
    val textFieldState = rememberTextFieldState(state.query)

    // TextFieldState <-> ViewModel 的 String query 双向同步。
    // 输入方向：snapshotFlow 把每次文本变化推给 onQueryChange（防抖在
    // ViewModel 内，不变）。回写方向只认「外部改动」——初始查询词、
    // 提交时 trim 等从未由输入框推出过的值；输入的回声（含滞后到达
    // 的旧值）一律忽略，避免打字途中被旧 query 覆盖。清除/历史点选
    // 在回调处直接改 textFieldState，不依赖回写。
    val pushedQueries = remember { mutableSetOf(state.query) }
    val currentOnQueryChange by rememberUpdatedState(onQueryChange)
    LaunchedEffect(textFieldState) {
        snapshotFlow { textFieldState.text.toString() }.collect { text ->
            if (pushedQueries.size > 256) {
                pushedQueries.clear()
            }
            pushedQueries += text
            currentOnQueryChange(text)
        }
    }
    LaunchedEffect(state.query) {
        if (state.query !in pushedQueries) {
            pushedQueries += state.query
            if (textFieldState.text.toString() != state.query) {
                textFieldState.setTextAndPlaceCursorAtEnd(state.query)
            }
        }
    }

    val collapseSearch: () -> Unit = {
        scope.launch { searchBarState.animateToCollapsed() }
    }
    val inputField: @Composable () -> Unit = {
        SearchBarDefaults.InputField(
            textFieldState = textFieldState,
            searchBarState = searchBarState,
            onSearch = {
                onSubmit()
                collapseSearch()
            },
            placeholder = {
                Text(
                    text = stringResource(R.string.search_hint),
                    modifier = Modifier.clearAndSetSemantics {},
                )
            },
            leadingIcon = {
                if (searchBarState.currentValue == SearchBarValue.Expanded) {
                    IconButton(onClick = collapseSearch) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    }
                } else {
                    Icon(Icons.Default.Search, contentDescription = null)
                }
            },
            trailingIcon = {
                if (textFieldState.text.isNotEmpty()) {
                    IconButton(
                        onClick = {
                            textFieldState.clearText()
                            onClearQuery()
                        },
                    ) {
                        Icon(
                            Icons.Default.Clear,
                            contentDescription = stringResource(R.string.search_clear_query),
                        )
                    }
                }
            },
        )
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        modifier = modifier,
        topBar = {
            AppTopBar(
                title = stringResource(R.string.search_page_title),
                onBack = onBack,
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            state = listState,
            verticalArrangement = Arrangement.spacedBy(AppSpacing.Sm),
        ) {
            item(key = "search-header") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = AppSpacing.ScreenHorizontal)
                        .animateItem(),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(AppSpacing.Sm),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SearchBar(
                            state = searchBarState,
                            inputField = inputField,
                            modifier = Modifier.weight(1f),
                            colors = SearchBarDefaults.containedColors(state = searchBarState),
                        )
                        FilterButton(
                            filterCount = state.filters.activeCount,
                            filtersEnabled = state.source == SearchSource.ZLIBRARY,
                            onOpenFilters = { showFilterSheet = true },
                        )
                    }
                    Spacer(Modifier.height(AppSpacing.Md))
                    SourceSelector(selected = state.source, onSelect = onSourceChange)
                    if (state.source == SearchSource.ZLIBRARY) {
                        Spacer(Modifier.height(AppSpacing.Sm))
                        ContentTypeSelector(
                            selected = state.filters.contentType,
                            onSelect = onContentTypeChange,
                        )
                    }
                }
            }

            searchStatusItems(
                state = state,
                onHistorySearch = { keyword ->
                    textFieldState.setTextAndPlaceCursorAtEnd(keyword)
                    onHistorySearch(keyword)
                },
                onDeleteHistory = onDeleteHistory,
                onClearHistory = onClearHistory,
                onLoadMore = onLoadMore,
                onRetry = onRetry,
                onBookClick = onBookClick,
            )
        }
    }

    // 全屏展开层（独立 dialog 窗口，覆盖整屏）：顶部同一 inputField，
    // 下方三源单选 + 筛选，再下是与折叠态共用的历史/结果区。
    // 历史点选/点书/开筛选都先收起展开层，回到折叠态页面继续。
    ExpandedFullScreenContainedSearchBar(
        state = searchBarState,
        inputField = inputField,
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = AppSpacing.ScreenHorizontal, vertical = AppSpacing.Sm),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.Sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SourceSelector(
                selected = state.source,
                onSelect = onSourceChange,
                modifier = Modifier.weight(1f),
            )
            FilterButton(
                filterCount = state.filters.activeCount,
                filtersEnabled = state.source == SearchSource.ZLIBRARY,
                onOpenFilters = {
                    // 先等展开层收起再弹筛选 sheet，避免两个 dialog 叠放。
                    scope.launch {
                        searchBarState.animateToCollapsed()
                        showFilterSheet = true
                    }
                },
            )
        }
        if (state.source == SearchSource.ZLIBRARY) {
            ContentTypeSelector(
                selected = state.filters.contentType,
                onSelect = onContentTypeChange,
                modifier = Modifier.padding(
                    horizontal = AppSpacing.ScreenHorizontal,
                    vertical = AppSpacing.Sm,
                ),
            )
        }
        LazyColumn(
            state = expandedListState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.Sm),
        ) {
            searchStatusItems(
                state = state,
                onHistorySearch = { keyword ->
                    textFieldState.setTextAndPlaceCursorAtEnd(keyword)
                    onHistorySearch(keyword)
                    collapseSearch()
                },
                onDeleteHistory = onDeleteHistory,
                onClearHistory = onClearHistory,
                onLoadMore = onLoadMore,
                onRetry = onRetry,
                onBookClick = { book ->
                    collapseSearch()
                    onBookClick(book)
                },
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
            onOpenCategories = onOpenCategories,
        )
    }
}

/**
 * 状态驱动的历史/结果区，折叠态列表与全屏展开层共用同一份 items，
 * 保证两处状态、key 与 animateItem 行为一致。
 */
private fun LazyListScope.searchStatusItems(
    state: SearchUiState,
    onHistorySearch: (String) -> Unit,
    onDeleteHistory: (String) -> Unit,
    onClearHistory: () -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onBookClick: (SearchBook) -> Unit,
) {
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
                    BookListRow(
                        title = book.title,
                        author = book.author,
                        metaLine = book.metaLine,
                        coverUrl = book.coverUrl,
                        extension = book.format,
                        bookId = book.id,
                        onClick = { onBookClick(book) },
                        modifier = Modifier.animateItem(),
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

@Composable
private fun FilterButton(
    filterCount: Int,
    filtersEnabled: Boolean,
    onOpenFilters: () -> Unit,
) {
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

@Composable
private fun SourceSelector(
    selected: SearchSource,
    onSelect: (SearchSource) -> Unit,
    modifier: Modifier = Modifier,
) {
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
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
private fun ContentTypeSelector(
    selected: SearchContentType,
    onSelect: (SearchContentType) -> Unit,
    modifier: Modifier = Modifier,
) {
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
        SearchContentType.entries.forEachIndexed { index, type ->
            SegmentedButton(
                selected = selected == type,
                onClick = { onSelect(type) },
                shape = SegmentedButtonDefaults.itemShape(
                    index = index,
                    count = SearchContentType.entries.size,
                ),
                icon = { SegmentedButtonDefaults.Icon(active = selected == type) },
                label = {
                    Text(
                        stringResource(
                            when (type) {
                                SearchContentType.BOOK -> R.string.search_content_book
                                SearchContentType.ARTICLE -> R.string.search_content_article
                            },
                        ),
                        maxLines = 1,
                    )
                },
            )
        }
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
                style = MaterialTheme.typography.titleLarge,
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
                    shape = RoundedCornerShape(percent = AppRadius.PillPercent),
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
            hasMore -> androidx.compose.material3.Button(
                onClick = onLoadMore,
                shape = RoundedCornerShape(AppRadius.Button),
            ) {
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
        NetworkKind.SERVER -> R.string.search_error_server
        NetworkKind.RATE_LIMITED -> R.string.search_error_rate_limited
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
