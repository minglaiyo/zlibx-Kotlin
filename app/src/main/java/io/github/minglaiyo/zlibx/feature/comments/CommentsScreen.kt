package io.github.minglaiyo.zlibx.feature.comments

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Reply
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.SubcomposeAsyncImage
import io.github.minglaiyo.zlibx.R
import io.github.minglaiyo.zlibx.feature.comments.data.BookComment
import io.github.minglaiyo.zlibx.feature.comments.ui.CommentsViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommentsScreen(
    onBack: () -> Unit,
    viewModel: CommentsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(state.message) {
        state.message?.let { snackbar.showSnackbar(it); viewModel.consumeMessage() }
    }
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.comments_title))
                        if (viewModel.bookTitle.isNotBlank()) {
                            Text(
                                viewModel.bookTitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Box(Modifier.weight(1f)) {
                when {
                    state.loading -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                        CircularProgressIndicator()
                    }
                    state.needLogin -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                        Text(
                            stringResource(R.string.comments_need_login),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    state.disabled -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                        Text(stringResource(R.string.comments_disabled))
                    }
                    state.error != null -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            val errorText = state.error.orEmpty()
                            val fallbackText = stringResource(R.string.comments_load_failed)
                            Text(fallbackText)
                            if (errorText != fallbackText) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    errorText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Button(onClick = viewModel::load) { Text(stringResource(R.string.search_retry)) }
                        }
                    }
                    else -> CommentList(state, viewModel)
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
) {
    val listState = rememberLazyListState()
    val visible = state.comments.take(state.visibleCount)
    if (visible.isEmpty()) {
        Box(Modifier.fillMaxSize(), Alignment.Center) {
            Text(stringResource(R.string.comments_empty))
        }
        return
    }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items(visible, key = { it.id }) { comment ->
            CommentCard(
                comment = comment,
                isReply = comment.parentId != null,
                onLike = { viewModel.like(comment) },
                onReply = { viewModel.beginReply(comment) },
                onDelete = { viewModel.delete(comment) },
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
) {
    var confirmDelete by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = if (isReply) 32.dp else 0.dp, top = 8.dp, bottom = 8.dp),
    ) {
        Avatar(comment.userAvatar, comment.userName)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    comment.userName.ifBlank { "用户" },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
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
                        tint = if (comment.isLiked) Color(0xFFE91E63) else MaterialTheme.colorScheme.onSurfaceVariant,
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
                    Icon(Icons.Filled.Reply, contentDescription = stringResource(R.string.comments_reply), modifier = Modifier.size(16.dp))
                }
                if (comment.isCurrentUser) {
                    IconButton(onClick = { confirmDelete = true }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.comments_delete), modifier = Modifier.size(16.dp))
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
    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHighest)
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
    Column(Modifier.fillMaxWidth().padding(12.dp)) {
        state.replyTo?.let { reply ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.comments_replying_to, reply.userName),
                    style = MaterialTheme.typography.labelSmall,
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
