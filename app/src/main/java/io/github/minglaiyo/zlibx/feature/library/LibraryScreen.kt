package io.github.minglaiyo.zlibx.feature.library

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import io.github.minglaiyo.zlibx.feature.library.ui.LibraryViewModel

/**
 * 书架：下载历史与进行中的任务（阶段 3 本地域：不登录、无收藏书单，
 * 账号域从阶段 4 开始按 scope 隔离）。点已完成的条目用系统查看器
 * 打开；进行中的显示进度；任何条目都可删记录。
 */
@Composable
fun LibraryScreen(
    modifier: Modifier = Modifier,
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val context = LocalContext.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text(
            text = stringResource(R.string.library_title),
            style = MaterialTheme.typography.titleLarge,
        )
        val list = downloads
        if (list.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(R.string.library_placeholder_title),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            return@Column
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(list, key = { it.id }) { item ->
                DownloadRow(
                    item = item,
                    onRemove = { viewModel.remove(item) },
                    onOpen = { uri ->
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW)
                                    .setDataAndType(Uri.parse(uri), context.contentResolver.getType(Uri.parse(uri)))
                                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                            )
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun DownloadRow(
    item: DownloadEntity,
    onRemove: () -> Unit,
    onOpen: (String) -> Unit,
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
