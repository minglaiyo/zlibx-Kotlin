package io.github.minglaiyo.zlibx.feature.booklist

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.minglaiyo.zlibx.R
import io.github.minglaiyo.zlibx.feature.booklist.ui.AddToBooklistViewModel

/** 加入书单对话框：从详情页唤起，勾选/取消即时生效不关窗。 */
@Composable
fun AddToBooklistDialog(
    bookId: String,
    onDismiss: () -> Unit,
    onNeedLogin: () -> Unit,
    viewModel: AddToBooklistViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }

    LaunchedEffect(bookId) { viewModel.init(bookId) }
    LaunchedEffect(state.needLogin) {
        if (state.needLogin) onNeedLogin()
    }
    LaunchedEffect(state.message) {
        state.message?.let { viewModel.consumeMessage() }
    }

    val filtered = remember(state.lists, query) {
        if (query.isBlank()) state.lists
        else state.lists.filter { it.title.contains(query, ignoreCase = true) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.booklist_add_title)) },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(stringResource(R.string.booklist_search_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                when {
                    state.loading -> Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(24.dp))
                    }
                    state.needLogin -> Text(stringResource(R.string.booklist_need_login))
                    filtered.isEmpty() -> Text(stringResource(R.string.booklist_add_empty))
                    else -> LazyColumn(Modifier.height(240.dp)) {
                        items(filtered, key = { it.booklistId }) { item ->
                            val busy = item.booklistId in state.busyIds
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !busy) { viewModel.toggle(item) }
                                    .padding(vertical = 12.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    item.title.ifBlank { "书单 ${item.booklistId}" },
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (busy) {
                                    CircularProgressIndicator(Modifier.size(18.dp))
                                } else if (item.isMember) {
                                    Icon(
                                        Icons.Filled.Check,
                                        contentDescription = stringResource(R.string.booklist_added),
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.detail_collapse)) }
        },
    )
}
