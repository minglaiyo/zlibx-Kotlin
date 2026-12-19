package io.github.minglaiyo.zlibx.feature.bookactions

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.minglaiyo.zlibx.R
import io.github.minglaiyo.zlibx.core.designsystem.AppSpacing
import io.github.minglaiyo.zlibx.core.designsystem.components.AppBottomSheet
import io.github.minglaiyo.zlibx.core.ui.BookActionTarget
import io.github.minglaiyo.zlibx.core.ui.LocalBookLongPressAction
import io.github.minglaiyo.zlibx.feature.booklist.AddToBooklistDialog
import kotlinx.coroutines.launch

/**
 * 长按书籍（[io.github.minglaiyo.zlibx.core.ui.BookGridCard] /
 * [io.github.minglaiyo.zlibx.core.ui.BookListRow]）的全局接管器：
 *
 * - 在根节点提供 [LocalBookLongPressAction]，底部弹出「收藏 / 取消收藏」与
 *   「加入书单」两项；收藏复用详情页同一套本地镜像 + 服务端乐观写；
 * - 加入书单直接复用 [AddToBooklistDialog]（含未登录提示）；
 * - 操作结果 / 失败原因用底部 Snackbar 提示，不离开当前页。
 *
 * 必须包住承载书封面的 NavHost（见 ZlibxApp），否则封面不响应长按。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookActionsHost(content: @Composable () -> Unit) {
    val resources = LocalResources.current
    val viewModel: BookActionsViewModel = hiltViewModel()
    val savedIds by viewModel.savedIds.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var target by remember { mutableStateOf<BookActionTarget?>(null) }
    var booklistBookId by remember { mutableStateOf<String?>(null) }

    // 关面板：先播完收起动画再移除，避免直接消失。
    fun closeSheet(after: () -> Unit = {}) {
        scope.launch {
            runCatching { sheetState.hide() }
            target = null
            after()
        }
    }

    LaunchedEffect(message) {
        val current = message ?: return@LaunchedEffect
        val text = resources.getString(current.res) +
            (current.serverMessage?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: "")
        snackbarHostState.showSnackbar(text)
        viewModel.consumeMessage()
    }

    val onLongPress: (BookActionTarget) -> Unit = remember {
        { pressed -> target = pressed }
    }
    val needLoginText = stringResource(R.string.booklist_need_login)

    Box(modifier = Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalBookLongPressAction provides onLongPress) {
            content()
        }
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = AppSpacing.Xl),
        )
    }

    target?.let { pressed ->
        val favorited = pressed.bookId in savedIds
        AppBottomSheet(
            onDismiss = { closeSheet() },
            sheetState = sheetState,
            title = pressed.title,
        ) {
            BookActionRow(
                icon = if (favorited) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                label = stringResource(
                    if (favorited) R.string.book_action_unfavorite else R.string.detail_add_favorite,
                ),
                onClick = {
                    viewModel.toggleFavorite(pressed.bookId)
                    closeSheet()
                },
            )
            BookActionRow(
                icon = Icons.Outlined.BookmarkAdd,
                label = stringResource(R.string.detail_add_booklist),
                onClick = {
                    val bookId = pressed.bookId
                    closeSheet { booklistBookId = bookId }
                },
            )
            Spacer(Modifier.height(AppSpacing.Md))
        }
    }

    booklistBookId?.let { bookId ->
        AddToBooklistDialog(
            bookId = bookId,
            onDismiss = { booklistBookId = null },
            onNeedLogin = {
                booklistBookId = null
                scope.launch { snackbarHostState.showSnackbar(needLoginText) }
            },
        )
    }
}

@Composable
private fun BookActionRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .padding(horizontal = AppSpacing.Sm, vertical = AppSpacing.Md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.IconText),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(text = label, style = MaterialTheme.typography.bodyLarge)
    }
}
