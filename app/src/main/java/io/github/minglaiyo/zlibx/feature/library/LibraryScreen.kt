package io.github.minglaiyo.zlibx.feature.library

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.AutoStories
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import io.github.minglaiyo.zlibx.core.designsystem.LocalFloatingNavBottomPadding
import io.github.minglaiyo.zlibx.core.designsystem.components.EmptyState
import io.github.minglaiyo.zlibx.core.ui.BookCover
import io.github.minglaiyo.zlibx.feature.download.data.DownloadEntity
import io.github.minglaiyo.zlibx.feature.library.ui.LibraryTab
import io.github.minglaiyo.zlibx.feature.library.ui.LibraryViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/**
 * 书架 / 下载页（文档 §5）：页面标题 + 搜索入口 + 进行中/已完成 Tab。
 * 空状态提供居中插画、主标题、辅助说明与「去搜索」按钮；下载任务卡
 * 展示封面、书名、真实状态、进度与文件大小，并保留原有重试/删除操作。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    modifier: Modifier = Modifier,
    onOpenSearch: () -> Unit = {},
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
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        modifier = modifier,
        topBar = {
            LargeTopAppBar(
                title = {
                    Text(
                        stringResource(R.string.library_title),
                        style = MaterialTheme.typography.headlineSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                actions = {
                    IconButton(onClick = onOpenSearch) {
                        Icon(Icons.Filled.Search, contentDescription = stringResource(R.string.library_search))
                    }
                },
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    scrolledContainerColor = Color.Transparent,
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
            TabRow(
                selectedTabIndex = tab.ordinal,
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ) {
                Tab(
                    selected = tab == LibraryTab.ACTIVE,
                    onClick = { viewModel.switchTab(LibraryTab.ACTIVE) },
                    text = {
                        Text(
                            stringResource(R.string.library_tab_active) + " (${activeList.size})",
                        )
                    },
                )
                Tab(
                    selected = tab == LibraryTab.COMPLETED,
                    onClick = { viewModel.switchTab(LibraryTab.COMPLETED) },
                    text = {
                        Text(
                            stringResource(R.string.library_tab_completed) + " (${completedList.size})",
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
                    onOpenSearch = onOpenSearch,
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
                    onOpenSearch = onOpenSearch,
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
    onOpenSearch: () -> Unit,
) {
    if (items.isEmpty()) {
        EmptyState(
            title = stringResource(R.string.library_placeholder_title),
            body = stringResource(R.string.library_placeholder_body),
            icon = Icons.Outlined.AutoStories,
            actionText = stringResource(R.string.library_placeholder_action),
            onAction = onOpenSearch,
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
        val floatingNavPadding = LocalFloatingNavBottomPadding.current
        LazyColumn(
            contentPadding = PaddingValues(top = 8.dp, bottom = 8.dp + floatingNavPadding),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.CardSpacing),
        ) {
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
    onOpenSearch: () -> Unit,
) {
    if (items.isEmpty()) {
        EmptyState(
            title = stringResource(R.string.library_placeholder_title),
            body = stringResource(R.string.library_placeholder_body),
            icon = Icons.Outlined.AutoStories,
            actionText = stringResource(R.string.library_placeholder_action),
            onAction = onOpenSearch,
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

    val floatingNavPadding = LocalFloatingNavBottomPadding.current
    LazyColumn(
        contentPadding = PaddingValues(top = 8.dp, bottom = 8.dp + floatingNavPadding),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.CardSpacing),
    ) {
        groups.forEach { (labelRes, groupItems) ->
            item(key = "header-$labelRes") {
                Text(
                    text = stringResource(labelRes),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(
                        start = AppSpacing.ScreenHorizontal,
                        end = AppSpacing.ScreenHorizontal,
                        top = AppSpacing.Md,
                        bottom = AppSpacing.Xs,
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
    val canOpen = item.state == DownloadEntity.STATE_COMPLETED && item.contentUri != null
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.medium,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = AppSpacing.ScreenHorizontal),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (canOpen) {
                            Modifier.clickable { item.contentUri?.let(onOpen) }
                        } else {
                            Modifier
                        },
                    )
                    .padding(AppSpacing.CardPadding),
            ) {
                BookCover(
                    coverUrl = null,
                    extension = item.format,
                    contentDescription = null,
                    widthDp = 200,
                    modifier = Modifier.size(width = 56.dp, height = 80.dp),
                )
                Spacer(Modifier.size(AppSpacing.IconText))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    item.author?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodyMedium,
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
                    if (item.totalBytes > 0) {
                        Text(
                            text = stringResource(
                                R.string.library_size_progress,
                                formatBytes(item.receivedBytes),
                                formatBytes(item.totalBytes),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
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
                            .padding(start = AppSpacing.CardPadding, end = AppSpacing.CardPadding, bottom = AppSpacing.CardPadding)
                            .height(6.dp),
                        strokeCap = androidx.compose.ui.graphics.StrokeCap.Round,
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
                                start = AppSpacing.CardPadding,
                                end = AppSpacing.CardPadding,
                                bottom = AppSpacing.CardPadding,
                            ),
                        )
                    }
                }
            }
        }
    }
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

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0) return "0 B"
    val kb = 1024.0
    val mb = kb * 1024
    val gb = mb * 1024
    return when {
        bytes >= gb -> String.format(Locale.ROOT, "%.2f GB", bytes / gb)
        bytes >= mb -> String.format(Locale.ROOT, "%.1f MB", bytes / mb)
        bytes >= kb -> String.format(Locale.ROOT, "%.0f KB", bytes / kb)
        else -> "$bytes B"
    }
}
