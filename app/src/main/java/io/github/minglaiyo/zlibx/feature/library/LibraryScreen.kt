package io.github.minglaiyo.zlibx.feature.library

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.minglaiyo.zlibx.R
import io.github.minglaiyo.zlibx.feature.download.data.DownloadEntity
import io.github.minglaiyo.zlibx.feature.library.ui.LibraryTab
import io.github.minglaiyo.zlibx.feature.library.ui.LibraryViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * 书架：下载管理两个 tab（对齐 Flutter 版下载页的信息层级）——
 * 进行中（排队/下载中/失败，失败可单条或一键全部重试）与已完成
 * （按日期分组：今天/昨天/本周/更早）。点已完成的条目用系统查看器
 * 打开；任何条目都可删记录。
 */
@Composable
fun LibraryScreen(
    modifier: Modifier = Modifier,
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val tab by viewModel.tab.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val activeList = downloads.filter { it.state != DownloadEntity.STATE_COMPLETED }
        .sortedByDescending { it.updatedAt }
    val completedList = downloads.filter { it.state == DownloadEntity.STATE_COMPLETED }
        .sortedByDescending { it.updatedAt }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text(
            text = stringResource(R.string.library_title),
            style = MaterialTheme.typography.titleLarge,
        )
        Spacer(Modifier.height(8.dp))
        TabRow(selectedTabIndex = tab.ordinal) {
            Tab(
                selected = tab == LibraryTab.ACTIVE,
                onClick = { viewModel.switchTab(LibraryTab.ACTIVE) },
                text = {
                    Text(
                        stringResource(R.string.library_tab_active) +
                            if (activeList.isEmpty()) "" else " (${activeList.size})",
                    )
                },
            )
            Tab(
                selected = tab == LibraryTab.COMPLETED,
                onClick = { viewModel.switchTab(LibraryTab.COMPLETED) },
                text = {
                    Text(
                        stringResource(R.string.library_tab_completed) +
                            if (completedList.isEmpty()) "" else " (${completedList.size})",
                    )
                },
            )
        }
        Spacer(Modifier.height(8.dp))

        when (tab) {
            LibraryTab.ACTIVE -> ActiveList(
                items = activeList,
                onRetryAll = viewModel::retryAllFailed,
                onRetry = viewModel::retry,
                onRemove = viewModel::remove,
            )
            LibraryTab.COMPLETED -> CompletedList(
                items = completedList,
                onOpen = { uri ->
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW)
                                .setDataAndType(Uri.parse(uri), context.contentResolver.getType(Uri.parse(uri)))
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                        )
                    }
                },
                onRemove = viewModel::remove,
            )
        }
    }
}

@Composable
private fun ActiveList(
    items: List<DownloadEntity>,
    onRetryAll: () -> Unit,
    onRetry: (DownloadEntity) -> Unit,
    onRemove: (DownloadEntity) -> Unit,
) {
    if (items.isEmpty()) {
        EmptyBox()
        return
    }
    Column(Modifier.fillMaxSize()) {
        val failedCount = items.count { it.state == DownloadEntity.STATE_FAILED }
        if (failedCount > 1) {
            TextButton(onClick = onRetryAll) {
                Text(stringResource(R.string.library_retry_all, failedCount))
            }
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(items, key = { it.id }) { item ->
                DownloadRow(
                    item = item,
                    onRemove = { onRemove(item) },
                    onRetry = { onRetry(item) },
                )
            }
        }
    }
}

/** 已完成条目按「今天/昨天/本周/更早」分组后的一个组。 */
private data class CompletedGroup(val label: Int, val items: List<DownloadEntity>)

@Composable
private fun CompletedList(
    items: List<DownloadEntity>,
    onOpen: (String) -> Unit,
    onRemove: (DownloadEntity) -> Unit,
) {
    if (items.isEmpty()) {
        EmptyBox()
        return
    }
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val groups = items.groupBy { item ->
        val date = Instant.ofEpochMilli(item.updatedAt).atZone(zone).toLocalDate()
        when {
            date == today -> R.string.library_group_today
            date == today.minusDays(1) -> R.string.library_group_yesterday
            date.isAfter(today.minusDays(7)) -> R.string.library_group_week
            else -> R.string.library_group_earlier
        }
    }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        groups.forEach { (labelRes, groupItems) ->
            item(key = "header-$labelRes") {
                Text(
                    text = stringResource(labelRes),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            items(groupItems, key = { it.id }) { item ->
                DownloadRow(
                    item = item,
                    onRemove = { onRemove(item) },
                    onOpen = onOpen,
                )
            }
        }
    }
}

@Composable
private fun EmptyBox() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text = stringResource(R.string.library_placeholder_title),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun DownloadRow(
    item: DownloadEntity,
    onRemove: () -> Unit,
    onRetry: () -> Unit = {},
    onOpen: (String) -> Unit = {},
) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                Modifier
                    .weight(1f)
                    .clickableIfCompleted(item) { item.contentUri?.let(onOpen) },
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                item.author?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = stateLabel(item),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (item.state == DownloadEntity.STATE_FAILED) {
                IconButton(onClick = onRetry) {
                    Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.library_retry))
                }
            }
            IconButton(onClick = onRemove) {
                Icon(Icons.Default.Delete, contentDescription = null)
            }
        }
        when (item.state) {
            DownloadEntity.STATE_RUNNING, DownloadEntity.STATE_QUEUED -> {
                val total = item.totalBytes
                val percent = if (total > 0) (item.receivedBytes * 100 / total).toInt() else 0
                LinearProgressIndicator(
                    progress = { (percent.coerceIn(0, 100)).div(100f) },
                    modifier = Modifier.fillMaxWidth().height(6.dp),
                )
            }
            DownloadEntity.STATE_FAILED -> {
                item.error?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

private fun Modifier.clickableIfCompleted(item: DownloadEntity, onClick: () -> Unit): Modifier =
    if (item.state == DownloadEntity.STATE_COMPLETED &&
        item.contentUri != null
    ) {
        this.clickable(onClick = onClick)
    } else {
        this
    }

@Composable
private fun stateLabel(item: DownloadEntity): String = when (item.state) {
    DownloadEntity.STATE_QUEUED -> stringResource(R.string.download_state_queued)
    DownloadEntity.STATE_RUNNING ->
        if (item.totalBytes > 0) {
            stringResource(
                R.string.download_progress_percent,
                (item.receivedBytes * 100 / item.totalBytes).toInt().coerceIn(0, 100),
            )
        } else {
            stringResource(R.string.download_progress_running)
        }
    DownloadEntity.STATE_COMPLETED -> stringResource(R.string.download_state_completed)
    else -> stringResource(R.string.download_state_failed)
}
