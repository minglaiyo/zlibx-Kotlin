package io.github.minglaiyo.zlibx.feature.library

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.minglaiyo.zlibx.R
import io.github.minglaiyo.zlibx.core.designsystem.AppMotion
import io.github.minglaiyo.zlibx.core.designsystem.AppSpacing
import io.github.minglaiyo.zlibx.core.designsystem.components.EmptyState
import io.github.minglaiyo.zlibx.core.designsystem.pressScale
import io.github.minglaiyo.zlibx.feature.download.data.DownloadEntity
import io.github.minglaiyo.zlibx.feature.library.ui.LibraryTab
import io.github.minglaiyo.zlibx.feature.library.ui.LibraryViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * 书架 / 下载页（设计文档 §3.3 / §5.6）：大标题 + 两个 Tab + 任务行。
 * 状态不只依赖颜色——每行都有文字与图标标识；进度随真实数据更新，
 * 已完成项不播放动画，进度更新只影响对应行。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    modifier: Modifier = Modifier,
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val tab by viewModel.tab.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(
        rememberTopAppBarState(),
    )

    val activeList = downloads.filter { it.state != DownloadEntity.STATE_COMPLETED }
        .sortedByDescending { it.updatedAt }
    val completedList = downloads.filter { it.state == DownloadEntity.STATE_COMPLETED }
        .sortedByDescending { it.updatedAt }

    Scaffold(
        modifier = modifier,
        topBar = {
            LargeTopAppBar(
                title = {
                    Text(
                        stringResource(R.string.library_title),
                        style = MaterialTheme.typography.headlineSmall,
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
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .nestedScroll(scrollBehavior.nestedScrollConnection),
        ) {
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
}

@Composable
private fun ActiveList(
    items: List<DownloadEntity>,
    onRetryAll: () -> Unit,
    onRetry: (DownloadEntity) -> Unit,
    onRemove: (DownloadEntity) -> Unit,
) {
    if (items.isEmpty()) {
        EmptyState(
            title = stringResource(R.string.library_placeholder_title),
            icon = Icons.Default.Refresh,
        )
        return
    }
    Column(Modifier.fillMaxSize()) {
        val failedCount = items.count { it.state == DownloadEntity.STATE_FAILED }
        AnimatedVisibility(
            visible = failedCount > 1,
            enter = fadeIn(AppMotion.standard()),
            exit = fadeOut(AppMotion.fast()),
        ) {
            TextButton(onClick = onRetryAll) {
                Text(stringResource(R.string.library_retry_all, failedCount))
            }
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(AppSpacing.Sm)) {
            items(items, key = { it.id }) { item ->
                DownloadRow(
                    item = item,
                    onRemove = { onRemove(item) },
                    onRetry = { onRetry(item) },
                    modifier = Modifier.animateItem(),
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
        EmptyState(
            title = stringResource(R.string.library_placeholder_title),
            icon = Icons.Default.CheckCircle,
        )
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

    LazyColumn(verticalArrangement = Arrangement.spacedBy(AppSpacing.Sm)) {
        groups.forEach { (labelRes, groupItems) ->
            item(key = "header-$labelRes") {
                Text(
                    text = stringResource(labelRes),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(
                        horizontal = AppSpacing.ScreenHorizontal,
                        vertical = AppSpacing.Md,
                    ),
                )
            }
            items(groupItems, key = { it.id }) { item ->
                DownloadRow(
                    item = item,
                    onRemove = { onRemove(item) },
                    onOpen = onOpen,
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }
}

@Composable
private fun DownloadRow(
    item: DownloadEntity,
    onRemove: () -> Unit,
    onRetry: () -> Unit = {},
    onOpen: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val canOpen = item.state == DownloadEntity.STATE_COMPLETED && item.contentUri != null
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.large,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = AppSpacing.ScreenHorizontal, vertical = 4.dp)
            .then(if (canOpen) Modifier.pressScale(interactionSource) else Modifier),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (canOpen) {
                            Modifier.clickable(
                                interactionSource = interactionSource,
                                indication = null,
                            ) { item.contentUri?.let(onOpen) }
                        } else {
                            Modifier
                        },
                    )
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
            // 状态图标：颜色不是唯一提示，图标形状也能区分。
            StatusIcon(item)
            Spacer(Modifier.size(AppSpacing.Md))
            Column(Modifier.weight(1f)) {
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
                    color = if (item.state == DownloadEntity.STATE_FAILED) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            if (item.state == DownloadEntity.STATE_FAILED) {
                IconButton(onClick = onRetry) {
                    Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.library_retry))
                }
            }
            IconButton(onClick = onRemove) {
                Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.detail_remove_download))
            }
        }
        when (item.state) {
            DownloadEntity.STATE_RUNNING, DownloadEntity.STATE_QUEUED -> {
                val total = item.totalBytes
                val percent = if (total > 0) (item.receivedBytes * 100 / total).toInt() else 0
                LinearProgressIndicator(
                    progress = { percent.coerceIn(0, 100).div(100f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp)
                        .height(6.dp),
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
                        modifier = Modifier.padding(
                            horizontal = 14.dp,
                            vertical = AppSpacing.Sm,
                        ),
                    )
                }
            }
        }
    }
}
}

@Composable
private fun StatusIcon(item: DownloadEntity) {
    val (icon, tint) = when (item.state) {
        DownloadEntity.STATE_COMPLETED -> Icons.Default.CheckCircle to MaterialTheme.colorScheme.primary
        DownloadEntity.STATE_FAILED -> Icons.Default.Error to MaterialTheme.colorScheme.error
        else -> Icons.Default.Refresh to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Icon(
        imageVector = icon,
        contentDescription = null,
        tint = tint,
        modifier = Modifier.size(24.dp),
    )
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
