package io.github.minglaiyo.zlibx.feature.downloadhistory

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.minglaiyo.zlibx.R
import io.github.minglaiyo.zlibx.core.common.userFacingText
import io.github.minglaiyo.zlibx.core.designsystem.components.AppTopBar
import io.github.minglaiyo.zlibx.core.designsystem.components.EmptyState
import io.github.minglaiyo.zlibx.core.designsystem.components.ErrorState
import io.github.minglaiyo.zlibx.core.designsystem.components.LoadingState
import io.github.minglaiyo.zlibx.core.ui.BookListRow
import io.github.minglaiyo.zlibx.core.ui.coverSharedKey
import io.github.minglaiyo.zlibx.feature.downloadhistory.data.DownloadRecord
import io.github.minglaiyo.zlibx.feature.downloadhistory.ui.DownloadHistoryStatus
import io.github.minglaiyo.zlibx.feature.downloadhistory.ui.DownloadHistoryViewModel
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/** 排序方式（对照原版 _HistorySort，默认服务端序：最新下载在前）。 */
private enum class HistorySort {
    DATE_DESC, DATE_ASC, TITLE_ASC, TITLE_DESC, YEAR, SIZE_DESC, SIZE_ASC,
}

/**
 * 下载记录（云端下载历史）。对照 Flutter 版 HistoryScreen：
 * 账号维度逐次下载日志（含其他设备/网页端），缓存先显 + 静默
 * 对账，下拉强制刷新，日期排序时按 今天/昨天/本周/更早/未知时间
 * 分组，右上角排序对话框，点行进详情。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadHistoryScreen(
    onBack: () -> Unit,
    onBookClick: (bookId: String, hash: String, title: String?) -> Unit,
    viewModel: DownloadHistoryViewModel = hiltViewModel(),
) {
    val status by viewModel.status.collectAsStateWithLifecycle()
    val refreshing by viewModel.refreshing.collectAsStateWithLifecycle()
    val resolvedCovers by viewModel.resolvedCovers.collectAsStateWithLifecycle()
    var sort by remember { mutableStateOf(HistorySort.DATE_DESC) }
    var showSortDialog by remember { mutableStateOf(false) }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(
        rememberTopAppBarState(),
    )

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            AppTopBar(
                title = stringResource(R.string.download_history_title),
                onBack = onBack,
                scrollBehavior = scrollBehavior,
                actions = {
                    IconButton(onClick = { showSortDialog = true }) {
                        Icon(
                            Icons.Filled.SwapVert,
                            contentDescription = stringResource(R.string.download_history_sort),
                        )
                    }
                },
            )
        },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = viewModel::refresh,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .nestedScroll(scrollBehavior.nestedScrollConnection),
        ) {
            Box(Modifier.fillMaxSize()) {
                when (val s = status) {
                    is DownloadHistoryStatus.Loading -> LoadingState(rows = 5)
                    is DownloadHistoryStatus.NotLoggedIn -> EmptyState(
                        title = stringResource(R.string.download_history_not_logged_in),
                        icon = Icons.Filled.CloudDownload,
                    )
                    is DownloadHistoryStatus.Empty -> EmptyState(
                        title = stringResource(R.string.download_history_empty),
                        body = stringResource(R.string.download_history_empty_message),
                        icon = Icons.Filled.CloudDownload,
                    )
                    is DownloadHistoryStatus.Failure -> ErrorState(
                        message = s.error?.userFacingText(
                            stringResource(R.string.download_history_error),
                        ) ?: stringResource(R.string.download_history_error),
                        retryText = stringResource(R.string.search_retry),
                        onRetry = viewModel::retry,
                    )
                    is DownloadHistoryStatus.Loaded -> RecordList(
                        records = s.records,
                        sort = sort,
                        resolvedCovers = resolvedCovers,
                        onResolveCover = viewModel::resolveCover,
                        onBookClick = onBookClick,
                    )
                }
            }
        }
    }

    if (showSortDialog) {
        SortDialog(
            current = sort,
            onPick = {
                sort = it
                showSortDialog = false
            },
            onDismiss = { showSortDialog = false },
        )
    }
}

@Composable
private fun RecordList(
    records: List<DownloadRecord>,
    sort: HistorySort,
    resolvedCovers: Map<String, String>,
    onResolveCover: (DownloadRecord) -> Unit,
    onBookClick: (bookId: String, hash: String, title: String?) -> Unit,
) {
    val sorted = remember(records, sort) { sortedRecords(records, sort) }
    // 日期分组只在日期排序下有意义（原版同规则）。
    val grouped = sort == HistorySort.DATE_DESC || sort == HistorySort.DATE_ASC
    val todayLabel = stringResource(R.string.download_history_group_today)
    val yesterdayLabel = stringResource(R.string.download_history_group_yesterday)
    val thisWeekLabel = stringResource(R.string.download_history_group_this_week)
    val earlierLabel = stringResource(R.string.download_history_group_earlier)
    val unknownLabel = stringResource(R.string.download_history_group_unknown)
    val labels = DateGroupLabels(todayLabel, yesterdayLabel, thisWeekLabel, earlierLabel, unknownLabel)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = 2.dp),
    ) {
        if (!grouped) {
            items(sorted, key = { it.dedupeKey }) { record ->
                RecordRow(record, resolvedCovers[record.id], onResolveCover, onBookClick)
            }
        } else {
            // 连续同标签分段（列表已按日期排好，一遍即可）。
            var lastLabel: String? = null
            for (record in sorted) {
                val label = dateGroupLabel(record.downloadedAt, labels)
                if (label != lastLabel) {
                    lastLabel = label
                    item(key = "header-$label-${record.dedupeKey}") {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = 24.dp, top = 12.dp, bottom = 4.dp),
                        )
                    }
                }
                item(key = record.dedupeKey) {
                    RecordRow(record, resolvedCovers[record.id], onResolveCover, onBookClick)
                }
            }
        }
    }
}

@Composable
private fun RecordRow(
    record: DownloadRecord,
    resolvedCover: String?,
    onResolveCover: (DownloadRecord) -> Unit,
    onBookClick: (bookId: String, hash: String, title: String?) -> Unit,
) {
    // 无效列表封面当缺失：collections//<hash>.jpg（缺目录）与
    // /img/cover-not-exists.png（占位图）不发请求，改补详情封面。
    val listed = record.coverUrl?.takeUnless { isInvalidHistoryCover(it) }
    val cover = resolvedCover ?: listed
    if (cover == null) {
        LaunchedEffect(record.id) { onResolveCover(record) }
    }
    val formatSize = listOfNotNull(
        record.format?.takeIf { it.isNotBlank() }?.uppercase(Locale.ROOT),
        record.sizeText?.takeIf { it.isNotBlank() },
    ).joinToString(" • ").takeIf { it.isNotEmpty() }
    val metaLine = listOfNotNull(record.downloadedAt, formatSize).joinToString("  ·  ")
    BookListRow(
        title = record.title,
        author = record.author,
        metaLine = metaLine,
        coverUrl = cover,
        extension = record.format,
        onClick = record.hash?.takeIf { it.isNotBlank() }?.let { hash ->
            { onBookClick(record.id, hash, record.title) }
        },
        trailing = {
            Icon(
                Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        sharedKey = coverSharedKey(record.id),
    )
}

@Composable
private fun SortDialog(
    current: HistorySort,
    onPick: (HistorySort) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.download_history_sort)) },
        text = {
            Column {
                for (sort in HistorySort.entries) {
                    val selected = sort == current
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPick(sort) }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            if (selected) Icons.Filled.CheckCircle else Icons.Outlined.Circle,
                            contentDescription = null,
                            tint = if (selected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                        Text(
                            text = sortLabel(sort),
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            color = if (selected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.download_history_close))
            }
        },
    )
}

@Composable
private fun sortLabel(sort: HistorySort): String = stringResource(
    when (sort) {
        HistorySort.DATE_DESC -> R.string.download_history_sort_date_desc
        HistorySort.DATE_ASC -> R.string.download_history_sort_date_asc
        HistorySort.TITLE_ASC -> R.string.download_history_sort_title_asc
        HistorySort.TITLE_DESC -> R.string.download_history_sort_title_desc
        HistorySort.YEAR -> R.string.download_history_sort_year
        HistorySort.SIZE_DESC -> R.string.download_history_sort_size_desc
        HistorySort.SIZE_ASC -> R.string.download_history_sort_size_asc
    },
)

private fun sortedRecords(records: List<DownloadRecord>, sort: HistorySort): List<DownloadRecord> =
    when (sort) {
        // 服务端序已是最新在前。
        HistorySort.DATE_DESC -> records
        HistorySort.DATE_ASC -> records.reversed()
        HistorySort.TITLE_ASC -> records.sortedBy { it.title.lowercase(Locale.ROOT) }
        HistorySort.TITLE_DESC -> records.sortedByDescending { it.title.lowercase(Locale.ROOT) }
        // 年份新→旧，无年份排最后。
        HistorySort.YEAR -> records.sortedWith(
            compareBy<DownloadRecord> { it.year == null }
                .thenByDescending { it.year ?: Int.MIN_VALUE },
        )
        // 大小排序，无大小两种方向都排最后。
        HistorySort.SIZE_DESC -> records.sortedWith(
            compareBy<DownloadRecord> { it.sizeBytes == null }
                .thenByDescending { it.sizeBytes ?: Long.MIN_VALUE },
        )
        HistorySort.SIZE_ASC -> records.sortedWith(
            compareBy<DownloadRecord> { it.sizeBytes == null }
                .thenBy { it.sizeBytes ?: Long.MAX_VALUE },
        )
    }

private data class DateGroupLabels(
    val today: String,
    val yesterday: String,
    val thisWeek: String,
    val earlier: String,
    val unknown: String,
)

/**
 * 日期分组标签（原版 dateGroupLabel）：时间戳原样回放，分组按它
 * 自己的日历日算；本周 = 本周一至今；无时间戳归未知时间。
 */
private fun dateGroupLabel(stamp: String?, labels: DateGroupLabels): String {
    val day = stamp?.take(10)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        ?: return labels.unknown
    val today = LocalDate.now()
    return when {
        day == today -> labels.today
        day == today.minusDays(1) -> labels.yesterday
        !day.isBefore(today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))) ->
            labels.thisWeek
        else -> labels.earlier
    }
}

/** 历史列表用不了的封面（原版 isInvalidHistoryCover 同规则）。 */
private fun isInvalidHistoryCover(cover: String?): Boolean {
    if (cover.isNullOrBlank()) return true
    val value = cover.trim()
    return value.contains("collections//") || value.contains("cover-not-exists.png")
}
