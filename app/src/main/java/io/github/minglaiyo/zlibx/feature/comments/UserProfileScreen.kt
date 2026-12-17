package io.github.minglaiyo.zlibx.feature.comments

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.outlined.Person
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import io.github.minglaiyo.zlibx.core.designsystem.components.EmptyState
import io.github.minglaiyo.zlibx.core.designsystem.components.ErrorState
import io.github.minglaiyo.zlibx.core.designsystem.components.LoadingState
import io.github.minglaiyo.zlibx.feature.comments.ui.UserProfileViewModel

/**
 * 用户资料页（对照原版 UserProfileScreen）：从评论头像点进来。
 * 头部渐变卡（头像 + 名字）+ ta 的书单（每页最多 10 张，更多按需
 * 加载）+ ta 发过的评论（点评论进该书评论页）。
 */
@Composable
fun UserProfileScreen(
    onBack: () -> Unit,
    onOpenBookComments: (bookId: String, bookTitle: String) -> Unit,
    onOpenBooklist: (listUrl: String, listId: String, listName: String) -> Unit,
    viewModel: UserProfileViewModel = hiltViewModel(),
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
                title = state.userName.ifEmpty { stringResource(R.string.user_profile_title) },
                onBack = onBack,
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                state.loading -> LoadingState(rows = 4)

                state.error != null && state.comments.isEmpty() && state.booklists.isEmpty() -> ErrorState(
                    message = state.error.orEmpty(),
                    retryText = stringResource(R.string.search_retry),
                    onRetry = viewModel::load,
                )

                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        horizontal = AppSpacing.ScreenHorizontal,
                        vertical = AppSpacing.Lg,
                    ),
                ) {
                    item(key = "profile-header") { ProfileHeader(state.userName, state.avatarUrl) }

                    if (state.booklists.isNotEmpty()) {
                        item(key = "booklists-label") {
                            SectionLabel(
                                icon = { Icon(Icons.Filled.CollectionsBookmark, null, Modifier.size(18.dp)) },
                                text = stringResource(R.string.user_profile_booklists),
                            )
                        }
                        items(state.booklists, key = { "bl-${it.id}-${it.url.hashCode()}" }) { card ->
                            BooklistRow(card) {
                                onOpenBooklist(card.url, card.id, card.name)
                            }
                        }
                        if (state.booklistsPage < state.booklistsPagesTotal) {
                            item(key = "booklists-more") {
                                Row(
                                    Modifier.fillMaxWidth().padding(vertical = AppSpacing.Md),
                                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                                ) {
                                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                                }
                                LaunchedEffect(Unit) { viewModel.loadMoreBooklists() }
                            }
                        }
                    }

                    item(key = "comments-label") {
                        SectionLabel(
                            icon = { Icon(Icons.Outlined.Person, null, Modifier.size(18.dp)) },
                            text = stringResource(R.string.user_profile_comments),
                        )
                    }
                    if (state.comments.isEmpty()) {
                        item(key = "comments-empty") {
                            Text(
                                text = stringResource(R.string.user_profile_no_comments),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = AppSpacing.Sm),
                            )
                        }
                    } else {
                        items(state.comments, key = { "c-${it.comment.id}" }) { entry ->
                            UserCommentRow(entry) {
                                if (entry.bookId.isNotEmpty()) {
                                    onOpenBookComments(
                                        entry.bookId,
                                        entry.bookTitle.ifBlank { entry.comment.text.take(24) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileHeader(name: String, avatarUrl: String) {
    val isDark = MaterialTheme.colorScheme.background.let {
        0.299f * it.red + 0.587f * it.green + 0.114f * it.blue
    } < 0.5f
    Surface(
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        listOf(
                            MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.18f else 0.08f),
                            MaterialTheme.colorScheme.secondary.copy(alpha = if (isDark) 0.14f else 0.06f),
                        ),
                    ),
                )
                .padding(AppSpacing.CardPadding + 2.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ProfileAvatar(avatarUrl, name)
                Spacer(Modifier.width(AppSpacing.Lg))
                Column {
                    Text(
                        text = name.ifBlank { stringResource(R.string.user_profile_fallback_name) },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = stringResource(R.string.user_profile_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfileAvatar(url: String, name: String) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.size(64.dp),
    ) {
        if (url.isBlank()) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = name.take(1).uppercase(),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        } else {
            SubcomposeAsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                loading = {
                    Box(contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(20.dp))
                    }
                },
                error = {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = name.take(1).uppercase(),
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                },
            )
        }
    }
}

@Composable
private fun SectionLabel(icon: @Composable () -> Unit, text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(top = AppSpacing.GroupSpacing, bottom = AppSpacing.Sm),
    ) {
        icon()
        Spacer(Modifier.width(AppSpacing.IconText))
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun BooklistRow(card: io.github.minglaiyo.zlibx.feature.booklist.data.BooklistCard, onClick: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = AppSpacing.Xs)
            .clickable(onClick = onClick),
    ) {
        Column(Modifier.padding(AppSpacing.CardPadding)) {
            Text(
                text = card.name,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 2,
            )
            if (card.description.isNotBlank()) {
                Spacer(Modifier.size(AppSpacing.Xs))
                Text(
                    text = card.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                )
            }
            card.count?.let {
                Spacer(Modifier.size(AppSpacing.Xs))
                Text(
                    text = stringResource(R.string.booklists_count_books, it),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun UserCommentRow(
    entry: io.github.minglaiyo.zlibx.feature.comments.data.UserCommentEntry,
    onOpen: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = AppSpacing.Xs)
            .clickable(enabled = entry.bookId.isNotEmpty(), onClick = onOpen),
    ) {
        Column(Modifier.padding(AppSpacing.CardPadding)) {
            if (entry.bookTitle.isNotBlank()) {
                Text(
                    text = entry.bookTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 2,
                )
                Spacer(Modifier.size(AppSpacing.Xs))
            }
            Text(entry.comment.text, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.size(AppSpacing.Xs))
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
            }
        }
    }
}
