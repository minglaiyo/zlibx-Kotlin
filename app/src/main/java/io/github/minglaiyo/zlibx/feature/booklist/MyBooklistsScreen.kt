package io.github.minglaiyo.zlibx.feature.booklist

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.SubcomposeAsyncImage
import io.github.minglaiyo.zlibx.R
import io.github.minglaiyo.zlibx.core.designsystem.components.AppTopBar
import io.github.minglaiyo.zlibx.core.designsystem.components.EmptyState
import io.github.minglaiyo.zlibx.core.designsystem.components.ErrorState
import io.github.minglaiyo.zlibx.core.designsystem.components.LoadingState
import io.github.minglaiyo.zlibx.core.designsystem.pressScale
import io.github.minglaiyo.zlibx.core.designsystem.staggerEntrance
import io.github.minglaiyo.zlibx.core.ui.CoverUrl
import io.github.minglaiyo.zlibx.feature.booklist.data.BooklistCard
import io.github.minglaiyo.zlibx.feature.booklist.data.BooklistsSection
import io.github.minglaiyo.zlibx.feature.booklist.ui.MyBooklistsViewModel

/**
 * 我的书单页：三个分区（我的 / 收藏 / 发现）+ 搜索 + 分页。
 * 我的分区支持新建 / 编辑 / 删除 / 公私切换；所有分区都支持收藏书单。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MyBooklistsScreen(
    onBack: () -> Unit,
    onOpenBooklist: (card: BooklistCard, mine: Boolean) -> Unit,
    viewModel: MyBooklistsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    var showCreateDialog by remember { mutableStateOf(false) }
    var editTarget by remember { mutableStateOf<BooklistCard?>(null) }
    var deleteTarget by remember { mutableStateOf<BooklistCard?>(null) }

    Scaffold(
        topBar = {
            AppTopBar(
                title = stringResource(R.string.my_booklists_title),
                onBack = onBack,
            )
        },
        floatingActionButton = {
            if (state.section == BooklistsSection.MINE && !state.needLogin) {
                FloatingActionButton(
                    onClick = { showCreateDialog = true },
                    shape = MaterialTheme.shapes.large,
                ) {
                    Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.my_booklists_create))
                }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            TabRow(selectedTabIndex = state.section.ordinal) {
                BooklistsSection.entries.forEach { section ->
                    Tab(
                        selected = state.section == section,
                        onClick = { viewModel.setSection(section) },
                        text = {
                            Text(
                                when (section) {
                                    BooklistsSection.MINE -> stringResource(R.string.my_booklists_tab_mine)
                                    BooklistsSection.FAVORITE -> stringResource(R.string.my_booklists_tab_favorite)
                                    BooklistsSection.PUBLIC -> stringResource(R.string.my_booklists_tab_public)
                                },
                            )
                        },
                    )
                }
            }
            SearchBarRow(
                draft = state.queryDraft,
                onDraftChange = viewModel::updateQueryDraft,
                onSubmit = viewModel::submitQuery,
            )
            state.message?.let { message ->
                MessageBanner(text = message, onDismiss = viewModel::consumeMessage)
            }
            Box(Modifier.fillMaxSize()) {
                when {
                    state.loading -> LoadingState(rows = 4)
                    state.needLogin -> EmptyState(
                        title = stringResource(R.string.my_booklists_need_login),
                    )
                    state.error != null -> ErrorState(
                        message = state.error.orEmpty(),
                        retryText = stringResource(R.string.search_retry),
                        onRetry = viewModel::load,
                    )
                    state.lists.isEmpty() -> EmptyState(
                        title = if (state.section == BooklistsSection.MINE) {
                            stringResource(R.string.my_booklists_empty_mine)
                        } else {
                            stringResource(R.string.my_booklists_empty_generic)
                        },
                    )
                    else -> BooklistCards(
                        state = state,
                        onOpen = onOpenBooklist,
                        onLoadMore = viewModel::loadMore,
                        onToggleFavorite = viewModel::toggleFavorite,
                        onTogglePublic = viewModel::togglePublic,
                        onEdit = { editTarget = it },
                        onDelete = { deleteTarget = it },
                    )
                }
            }
        }
    }

    if (showCreateDialog) {
        BooklistEditDialog(
            title = stringResource(R.string.my_booklists_create),
            initialName = "",
            initialDescription = "",
            initialPrivate = false,
            busy = state.creating,
            onDismiss = { showCreateDialog = false },
            onConfirm = { name, description, private ->
                viewModel.createBooklist(name, description, private)
                showCreateDialog = false
            },
        )
    }
    editTarget?.let { target ->
        BooklistEditDialog(
            title = stringResource(R.string.my_booklists_edit_title),
            initialName = target.name,
            initialDescription = target.description,
            initialPrivate = target.isPrivate,
            busy = target.id in state.busyIds,
            onDismiss = { editTarget = null },
            onConfirm = { name, description, private ->
                viewModel.editBooklist(target.id, name, description, private)
                editTarget = null
            },
        )
    }
    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text(stringResource(R.string.my_booklists_delete_title)) },
            text = { Text(stringResource(R.string.my_booklists_delete_text, target.name)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteBooklist(target.id)
                    deleteTarget = null
                }) { Text(stringResource(R.string.my_booklists_delete_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text(stringResource(R.string.my_booklists_cancel))
                }
            },
        )
    }
}

@Composable
private fun SearchBarRow(
    draft: String,
    onDraftChange: (String) -> Unit,
    onSubmit: () -> Unit,
) {
    OutlinedTextField(
        value = draft,
        onValueChange = onDraftChange,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        shape = MaterialTheme.shapes.large,
        placeholder = { Text(stringResource(R.string.my_booklists_search_hint)) },
        singleLine = true,
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
        textStyle = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
private fun MessageBanner(text: String, onDismiss: () -> Unit) {
    LaunchedEffect(text) { kotlinx.coroutines.delay(2500); onDismiss() }
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun BooklistCards(
    state: io.github.minglaiyo.zlibx.feature.booklist.ui.MyBooklistsUiState,
    onOpen: (BooklistCard, Boolean) -> Unit,
    onLoadMore: () -> Unit,
    onToggleFavorite: (BooklistCard) -> Unit,
    onTogglePublic: (BooklistCard) -> Unit,
    onEdit: (BooklistCard) -> Unit,
    onDelete: (BooklistCard) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        itemsIndexed(state.lists, key = { _, it -> it.id }) { index, card ->
            BooklistCardRow(
                card = card,
                mine = state.section == BooklistsSection.MINE,
                busy = card.id in state.busyIds,
                onOpen = { onOpen(card, state.section == BooklistsSection.MINE) },
                onToggleFavorite = { onToggleFavorite(card) },
                onTogglePublic = { onTogglePublic(card) },
                onEdit = { onEdit(card) },
                onDelete = { onDelete(card) },
                modifier = Modifier.staggerEntrance(index),
            )
        }
        item {
            when {
                state.loadingMore -> Box(
                    Modifier.fillMaxWidth().padding(12.dp),
                    Alignment.Center,
                ) { CircularProgressIndicator(Modifier.size(20.dp)) }
                state.hasMore -> OutlinedButton(
                    onClick = onLoadMore,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                ) { Text(stringResource(R.string.my_booklists_load_more)) }
            }
        }
    }
}

@Composable
private fun BooklistCardRow(
    card: BooklistCard,
    mine: Boolean,
    busy: Boolean,
    onOpen: () -> Unit,
    onToggleFavorite: () -> Unit,
    onTogglePublic: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.large,
        modifier = modifier
            .fillMaxWidth()
            .pressScale(interactionSource),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .then(
                    if (!busy) {
                        Modifier.clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = onOpen,
                        )
                    } else {
                        Modifier
                    },
                )
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CoverStrip(card = card)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        card.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (card.isPrivate) {
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            Icons.Filled.Lock,
                            contentDescription = stringResource(R.string.my_booklists_private),
                            modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    buildString {
                        card.count?.let { append(stringResource(R.string.booklist_books_count, it)) }
                        if (card.author.isNotBlank() && !mine) {
                            if (isNotEmpty()) append(" · ")
                            append(card.author)
                        }
                        if (card.description.isNotBlank()) {
                            if (isNotEmpty()) append(" · ")
                            append(card.description)
                        }
                    }.ifEmpty { " " },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onToggleFavorite, enabled = !busy, modifier = Modifier.size(32.dp)) {
                Icon(
                    if (card.isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                    contentDescription = stringResource(R.string.my_booklists_favorite),
                    modifier = Modifier.size(18.dp),
                    tint = if (card.isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (mine) {
                Box {
                    IconButton(onClick = { menuOpen = true }, enabled = !busy, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Filled.MoreVert, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.my_booklists_menu_edit)) },
                            onClick = { menuOpen = false; onEdit() },
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    if (card.isPrivate) stringResource(R.string.my_booklists_menu_public)
                                    else stringResource(R.string.my_booklists_menu_private)
                                )
                            },
                            onClick = { menuOpen = false; onTogglePublic() },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.my_booklists_menu_delete)) },
                            onClick = { menuOpen = false; onDelete() },
                        )
                    }
                }
            }
        }
    }
}

/** 卡片左侧预览封面条：最多 5 张小封面；一张都没有时画一个占位块。 */
@Composable
private fun CoverStrip(card: BooklistCard) {
    val covers = if (card.previewCovers.isNotEmpty()) {
        card.previewCovers
    } else {
        listOfNotNull(card.coverUrl)
    }
    if (covers.isEmpty()) {
        Box(
            Modifier
                .size(width = 56.dp, height = 74.dp)
                .clip(RoundedCornerShape(6.dp)),
        ) {}
        return
    }
    Row {
        covers.take(io.github.minglaiyo.zlibx.feature.booklist.data.BooklistsPageRepository.PREVIEW_LIMIT)
            .forEachIndexed { index, url ->
                val shown = CoverUrl.atWidth(url, 200)
                SubcomposeAsyncImage(
                    model = shown,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    // 封面互相叠一点：padding 不允许负值，用 offset 实现重叠
                    // （负 padding 会抛 IllegalArgumentException 崩溃，v0.16.0 事故）。
                    modifier = Modifier
                        .offset(x = if (index > 0) (-8).dp else 0.dp)
                        .size(width = 28.dp, height = 74.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    loading = {},
                    error = {},
                )
            }
    }
}

/** 新建/编辑书单对话框（名称 + 描述 + 私密开关）。 */
@Composable
private fun BooklistEditDialog(
    title: String,
    initialName: String,
    initialDescription: String,
    initialPrivate: Boolean,
    busy: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (name: String, description: String, private: Boolean) -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    var description by remember { mutableStateOf(initialDescription) }
    var private by remember { mutableStateOf(initialPrivate) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.my_booklists_name_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text(stringResource(R.string.my_booklists_desc_label)) },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                )
                Spacer(Modifier.height(4.dp))
                androidx.compose.material3.ListItem(
                    headlineContent = { Text(stringResource(R.string.my_booklists_private)) },
                    supportingContent = { Text(stringResource(R.string.my_booklists_private_hint)) },
                    trailingContent = {
                        androidx.compose.material3.Switch(checked = private, onCheckedChange = { private = it })
                    },
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && name.isNotBlank(),
                onClick = { onConfirm(name, description, private) },
            ) { Text(stringResource(R.string.my_booklists_confirm)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.my_booklists_cancel)) }
        },
    )
}
