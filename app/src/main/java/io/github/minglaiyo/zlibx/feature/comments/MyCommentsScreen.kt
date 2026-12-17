package io.github.minglaiyo.zlibx.feature.comments

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.SubcomposeAsyncImage
import io.github.minglaiyo.zlibx.R
import io.github.minglaiyo.zlibx.core.designsystem.AppSpacing
import io.github.minglaiyo.zlibx.core.designsystem.components.AppTopBar
import io.github.minglaiyo.zlibx.core.designsystem.components.ConfirmDialog
import io.github.minglaiyo.zlibx.core.designsystem.components.EmptyState
import io.github.minglaiyo.zlibx.core.designsystem.components.ErrorState
import io.github.minglaiyo.zlibx.core.designsystem.components.LoadingState
import io.github.minglaiyo.zlibx.feature.comments.data.UserCommentEntry
import io.github.minglaiyo.zlibx.feature.comments.ui.MyCommentsViewModel

/**
 * 我的评论页（对照原版 MyCommentsScreen）：当前用户发过的书评——
 * 书名行 + 评论内容 + 相对时间 + 点赞数。点书名行进该书评论页；删除
 * 有确认对话框（站点删除接口），删除成功本地即时移除。
 */
@Composable
fun MyCommentsScreen(
    onBack: () -> Unit,
    onOpenBookComments: (bookId: String, bookTitle: String) -> Unit,
    viewModel: MyCommentsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(state.error) {
        state.error?.let { snackbar.showSnackbar(it); viewModel.consumeError() }
    }
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            AppTopBar(
                title = stringResource(R.string.my_comments_title),
                onBack = onBack,
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                state.loading && state.entries.isEmpty() -> LoadingState(rows = 4)
                state.needLogin -> EmptyState(
                    title = stringResource(R.string.comments_need_login),
                )
                state.error != null && state.entries.isEmpty() -> ErrorState(
                    message = state.error.orEmpty(),
                    retryText = stringResource(R.string.search_retry),
                    onRetry = viewModel::load,
                )
                state.entries.isEmpty() -> EmptyState(
                    title = stringResource(R.string.my_comments_empty),
                )
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        horizontal = AppSpacing.ScreenHorizontal,
                        vertical = AppSpacing.Sm,
                    ),
                ) {
                    items(state.entries, key = { it.comment.id }) { entry ->
                        MyCommentRow(
                            entry = entry,
                            deleting = state.deletingId == entry.comment.id,
                            onOpen = {
                                if (entry.bookId.isNotEmpty()) {
                                    onOpenBookComments(
                                        entry.bookId,
                                        entry.bookTitle.ifBlank { entry.comment.text.take(24) },
                                    )
                                }
                            },
                            onDelete = { viewModel.delete(entry) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MyCommentRow(
    entry: UserCommentEntry,
    deleting: Boolean,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
) {
    var confirmDelete by remember { mutableStateOf(false) }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = AppSpacing.Xs),
    ) {
        Column(Modifier.padding(AppSpacing.CardPadding)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = entry.bookId.isNotEmpty(), onClick = onOpen),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Avatar(entry.comment.userAvatar, entry.bookTitle.ifBlank { "书" })
                Spacer(Modifier.width(AppSpacing.IconText))
                Text(
                    text = entry.bookTitle.ifBlank { stringResource(R.string.my_comments_unknown_book) },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 2,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(AppSpacing.Sm))
            Text(entry.comment.text, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(AppSpacing.Xs))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = entry.comment.date.ifEmpty { entry.comment.dateRelative },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    Icons.Filled.Favorite,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "${entry.comment.likeCount}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(AppSpacing.Sm))
                if (deleting) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Icon(
                        Icons.Filled.Delete,
                        contentDescription = stringResource(R.string.comments_delete),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(20.dp)
                            .clickable { confirmDelete = true },
                    )
                }
            }
        }
    }
    if (confirmDelete) {
        ConfirmDialog(
            title = stringResource(R.string.comments_delete),
            message = stringResource(R.string.my_comments_delete_confirm),
            confirmText = stringResource(R.string.comments_delete),
            cancelText = stringResource(R.string.error_reports_cancel),
            dangerous = true,
            onConfirm = {
                confirmDelete = false
                onDelete()
            },
            onDismiss = { confirmDelete = false },
        )
    }
}

@Composable
private fun Avatar(url: String, name: String) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.size(40.dp),
    ) {
        if (url.isBlank()) {
            Box(contentAlignment = Alignment.Center) {
                Text(name.take(1), color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        } else {
            SubcomposeAsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                loading = {
                    Box(contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(16.dp))
                    }
                },
                error = {
                    Box(contentAlignment = Alignment.Center) {
                        Text(name.take(1), color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                },
            )
        }
    }
}
