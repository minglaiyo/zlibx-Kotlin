package io.github.minglaiyo.zlibx.feature.history

import io.github.minglaiyo.zlibx.core.common.BookLanguages

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.outlined.Delete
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
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.minglaiyo.zlibx.R
import io.github.minglaiyo.zlibx.core.designsystem.components.AppTopBar
import io.github.minglaiyo.zlibx.core.designsystem.components.ConfirmDialog
import io.github.minglaiyo.zlibx.core.designsystem.components.EmptyState
import io.github.minglaiyo.zlibx.core.ui.BookListRow
import io.github.minglaiyo.zlibx.feature.history.data.ViewHistoryItem
import io.github.minglaiyo.zlibx.feature.history.ui.ViewHistoryViewModel
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/**
 * 浏览历史页。本地置顶序（最近在前），清空需确认，点行进详情
 * （缺 hash 的行不可点——无法重建详情路由）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ViewHistoryScreen(
    onBack: () -> Unit,
    onBookClick: (bookId: String, hash: String) -> Unit,
    viewModel: ViewHistoryViewModel = hiltViewModel(),
) {
    val entries by viewModel.entries.collectAsStateWithLifecycle()
    var confirmClear by remember { mutableStateOf(false) }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            AppTopBar(
                title = stringResource(R.string.history_title),
                onBack = onBack,
                actions = {
                    if (entries.isNotEmpty()) {
                        IconButton(onClick = { confirmClear = true }) {
                            Icon(Icons.Outlined.Delete, contentDescription = null)
                        }
                    }
                },
            )
        },
    ) { padding ->
        if (entries.isEmpty()) {
            EmptyState(
                title = stringResource(R.string.history_empty),
                icon = Icons.Filled.History,
                modifier = Modifier.padding(padding),
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
            ) {
                itemsIndexed(entries, key = { _, it -> it.id }) { index, item ->
                    ViewHistoryRow(
                        item = item,
                        onBookClick = onBookClick,
                    )
                }
            }
        }
    }

    if (confirmClear) {
        ConfirmDialog(
            title = stringResource(R.string.history_clear),
            message = stringResource(R.string.history_clear_confirm),
            confirmText = stringResource(R.string.history_clear),
            cancelText = stringResource(R.string.history_cancel),
            dangerous = true,
            onConfirm = {
                confirmClear = false
                viewModel.clear()
            },
            onDismiss = { confirmClear = false },
        )
    }
}

@Composable
private fun ViewHistoryRow(
    item: ViewHistoryItem,
    onBookClick: (bookId: String, hash: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val meta = buildList {
        item.year?.let { add(it.toString()) }
        BookLanguages.localized(item.language)?.let { add(it) }
        item.extension?.let { add(it.uppercase(Locale.ROOT)) }
        add(DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(item.viewedAt)))
    }.joinToString(" · ")
    val hash = item.hash
    BookListRow(
        title = item.title,
        author = item.author,
        metaLine = meta,
        coverUrl = item.cover,
        extension = item.extension,
        bookId = item.id,
        onClick = if (hash != null) {
            { onBookClick(item.id, hash) }
        } else {
            null
        },
        modifier = modifier,
    )
}
