package io.github.minglaiyo.zlibx.feature.categories.ui

import androidx.compose.animation.animateContentSize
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.minglaiyo.zlibx.R
import io.github.minglaiyo.zlibx.core.designsystem.AppSpacing
import io.github.minglaiyo.zlibx.core.designsystem.components.AppTopBar
import io.github.minglaiyo.zlibx.core.designsystem.components.EmptyState
import io.github.minglaiyo.zlibx.core.designsystem.components.ErrorState
import io.github.minglaiyo.zlibx.core.designsystem.components.LoadingState
import io.github.minglaiyo.zlibx.feature.categories.data.CategoryGroup
import io.github.minglaiyo.zlibx.feature.categories.data.CategoryLink

/**
 * 分类目录页（方案 F1，对照原版 CategoriesDirectoryScreen）：站点
 * `/categories` 页的树形浏览。顶级分类可展开看子分类（带藏书计数），
 * 点任一分类进分类浏览页。第一组默认展开，页面打开即有可点内容。
 */
@Composable
fun CategoriesDirectoryScreen(
    onBack: () -> Unit,
    onOpenCategory: (categoryId: Int, name: String) -> Unit,
    viewModel: CategoriesViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            AppTopBar(
                title = stringResource(R.string.categories_directory_title),
                onBack = onBack,
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                state.loading -> LoadingState(rows = 5)
                state.error != null && state.groups.isEmpty() -> ErrorState(
                    message = state.error.orEmpty(),
                    retryText = stringResource(R.string.search_retry),
                    onRetry = viewModel::load,
                )
                state.groups.isEmpty() -> EmptyState(
                    icon = Icons.Outlined.Category,
                    title = stringResource(R.string.categories_empty),
                )
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        horizontal = AppSpacing.ScreenHorizontal,
                        vertical = AppSpacing.Sm,
                    ),
                ) {
                    items(state.groups, key = { it.parent.id }) { group ->
                        GroupTile(
                            group = group,
                            initiallyExpanded = group === state.groups.firstOrNull(),
                            onOpenCategory = onOpenCategory,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupTile(
    group: CategoryGroup,
    initiallyExpanded: Boolean,
    onOpenCategory: (Int, String) -> Unit,
) {
    var expanded by rememberSaveable(group.parent.id) { mutableStateOf(initiallyExpanded) }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = AppSpacing.Xs)
            .animateContentSize(),
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(horizontal = AppSpacing.CardPadding, vertical = AppSpacing.RowVertical),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = group.parent.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (group.children.isNotEmpty()) {
                        Text(
                            text = "${group.children.size}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Icon(
                    imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (expanded) {
                DirectoryLinkRow(
                    link = group.parent,
                    isParent = true,
                    onClick = { onOpenCategory(group.parent.id, group.parent.name) },
                )
                for (child in group.children) {
                    DirectoryLinkRow(
                        link = child,
                        isParent = false,
                        onClick = { onOpenCategory(child.id, child.name) },
                    )
                }
                Spacer(Modifier.height(AppSpacing.Sm))
            }
        }
    }
}

@Composable
private fun DirectoryLinkRow(
    link: CategoryLink,
    isParent: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(
                start = 28.dp,
                end = AppSpacing.CardPadding,
                top = AppSpacing.Xs,
                bottom = AppSpacing.Xs,
            )
            .height(36.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isParent) {
            Icon(
                imageVector = Icons.Filled.FolderOpen,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.size(AppSpacing.IconText))
        }
        Text(
            text = link.name,
            style = MaterialTheme.typography.bodyMedium,
            color = if (isParent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
            maxLines = 1,
        )
        link.count?.let { count ->
            Text(
                text = "$count",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
