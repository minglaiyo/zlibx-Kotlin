package io.github.minglaiyo.zlibx.feature.comments

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Reply
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.SubcomposeAsyncImage
import io.github.minglaiyo.zlibx.R
import io.github.minglaiyo.zlibx.core.designsystem.components.AppTopBar
import io.github.minglaiyo.zlibx.core.designsystem.components.EmptyState
import io.github.minglaiyo.zlibx.core.designsystem.components.ErrorState
import io.github.minglaiyo.zlibx.core.designsystem.components.LoadingState
import io.github.minglaiyo.zlibx.feature.comments.data.BookComment
import io.github.minglaiyo.zlibx.feature.comments.ui.CommentsViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommentsScreen(
    onBack: () -> Unit,
    onOpenProfile: (userId: Long, userHash: String, userName: String, avatarUrl: String) -> Unit = { _, _, _, _ -> },
    viewModel: CommentsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(state.message) {
        state.message?.let { snackbar.showSnackbar(it); viewModel.consumeMessage() }
    }
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            AppTopBar(
                title = stringResource(R.string.comments_title),
                subtitle = viewModel.bookTitle.takeIf { it.isNotBlank() },
                onBack = onBack,
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding()) {
            Box(Modifier.weight(1f)) {
                when {
                    state.loading -> LoadingState(rows = 4)
                    state.needLogin -> EmptyState(title = stringResource(R.string.comments_need_login))
                    state.disabled -> EmptyState(title = stringResource(R.string.comments_disabled))
                    state.error != null -> {
                        val errorText = state.error.orEmpty()
                        val fallbackText = stringResource(R.string.comments_load_failed)
                        ErrorState(
                            message = if (errorText == fallbackText) fallbackText else errorText,
                            retryText = stringResource(R.string.search_retry),
                            onRetry = viewModel::load,
                        )
                    }
                    else -> CommentList(state, viewModel, onOpenProfile)
                }
            }
            if (!state.loading && !state.needLogin && !state.disabled && state.error == null) {
                CommentComposer(state, viewModel)
            }
        }
    }
}

@Composable
private fun CommentList(
    state: io.github.minglaiyo.zlibx.feature.comments.ui.CommentsUiState,
    viewModel: CommentsViewModel,
    onOpenProfile: (userId: Long, userHash: String, userName: String, avatarUrl: String) -> Unit,
) {
    val listState = rememberLazyListState()
    val visible = state.comments.take(state.visibleCount)
    if (visible.isEmpty()) {
        EmptyState(title = stringResource(R.string.comments_empty))
        return
    }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            horizontal = 12.dp,
            vertical = 8.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        itemsIndexed(visible, key = { _, it -> it.id }) { index, comment ->
            CommentCard(
                comment = comment,
                isReply = comment.parentId != null,
                onLike = { viewModel.like(comment) },
                onReply = { viewModel.beginReply(comment) },
                onDelete = { viewModel.delete(comment) },
                onOpenProfile = {
                    if (!comment.isCurrentUser && comment.userId != 0L) {
                        onOpenProfile(comment.userId, comment.userHash, comment.userName, comment.userAvatar)
                    }
                },
            )
        }
        if (state.visibleCount < state.comments.size) {
            item {
                LaunchedEffect(Unit) { viewModel.revealMore() }
                Spacer(Modifier.height(1.dp))
            }
        }
    }
}

@Composable
private fun CommentCard(
    comment: BookComment,
    isReply: Boolean,
    onLike: () -> Unit,
    onReply: () -> Unit,
    onDelete: () -> Unit,
    onOpenProfile: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var confirmDelete by remember { mutableStateOf(false) }
    Surface(
        color = if (isReply) {
            MaterialTheme.colorScheme.surfaceContainerLow
        } else {
            MaterialTheme.colorScheme.surfaceContainerLowest
        },
        shape = MaterialTheme.shapes.large,
        modifier = modifier
            .fillMaxWidth()
            .padding(start = if (isReply) 24.dp else 0.dp),
    ) {
        Row(Modifier.padding(12.dp)) {
            Box(
                modifier = Modifier.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onOpenProfile,
                ),
            ) {
                Avatar(comment.userAvatar, comment.userName)
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        comment.userName.ifBlank { "用户" },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onOpenProfile,
                        ),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        comment.date,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(comment.text, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onLike, modifier = Modifier.size(32.dp)) {
                        Icon(
                            if (comment.isLiked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                            contentDescription = stringResource(R.string.comments_like),
                            tint = if (comment.isLiked) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Text(
                        "${comment.likeCount}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(8.dp))
                    IconButton(onClick = onReply, modifier = Modifier.size(32.dp)) {
                        Icon(
                            Icons.Filled.Reply,
                            contentDescription = stringResource(R.string.comments_reply),
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (comment.isCurrentUser) {
                        IconButton(onClick = { confirmDelete = true }, modifier = Modifier.size(32.dp)) {
                            Icon(
                                Icons.Filled.Delete,
                                contentDescription = stringResource(R.string.comments_delete),
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                if (confirmDelete) {
                    TextButton(onClick = {
                        onDelete()
                        confirmDelete = false
                    }) { Text(stringResource(R.string.comments_delete_confirm)) }
                }
            }
        }
    }
}

@Composable
private fun Avatar(url: String, name: String) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.size(36.dp),
    ) {
        if (url.isBlank()) {
            Box(contentAlignment = Alignment.Center) {
                Text(name.take(1).uppercase(), color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        } else {
            SubcomposeAsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                loading = { Box(contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(16.dp)) } },
                error = {
                    Box(contentAlignment = Alignment.Center) {
                        Text(name.take(1).uppercase(), color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                },
            )
        }
    }
}

@Composable
private fun CommentComposer(
    state: io.github.minglaiyo.zlibx.feature.comments.ui.CommentsUiState,
    viewModel: CommentsViewModel,
) {
    var text by remember { mutableStateOf("") }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 0.dp,
        modifier = Modifier.fillMaxWidth().navigationBarsPadding(),
    ) {
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
            state.replyTo?.let { reply ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.comments_replying_to, reply.userName),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = viewModel::cancelReply) {
                        Text(stringResource(R.string.comments_cancel_reply))
                    }
                }
            }
            Row(verticalAlignment = Alignment.Bottom) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = { Text(stringResource(R.string.comments_hint)) },
                    modifier = Modifier.weight(1f),
                    shape = MaterialTheme.shapes.large,
                    maxLines = 5,
                )
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = { viewModel.post(text); text = "" },
                    enabled = !state.posting && text.isNotBlank(),
                ) { Text(stringResource(R.string.comments_send)) }
            }
        }
    }
}
