package io.github.minglaiyo.zlibx.feature.lines

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.minglaiyo.zlibx.R
import io.github.minglaiyo.zlibx.core.designsystem.AppRadius
import io.github.minglaiyo.zlibx.core.designsystem.AppSpacing
import io.github.minglaiyo.zlibx.core.designsystem.components.AppTopBar

/**
 * 线路页：进入即对全部候选并发测速，结果按速度自动排序（快的在上、
 * 不可用沉底）；点按某条线路即切换并固定；顶部可选「自动（最快）」；
 * 底部支持添加/删除自定义线路。
 */
@Composable
fun LinesScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: LinesViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LinesContent(
        state = state,
        onBack = onBack,
        onRefresh = viewModel::refresh,
        onUseAuto = viewModel::useAuto,
        onSwitch = viewModel::switchTo,
        onCustomInputChange = viewModel::onCustomInputChange,
        onAddCustom = viewModel::addCustomLine,
        onRemoveCustom = viewModel::removeCustomLine,
        modifier = modifier,
    )
}

@Composable
fun LinesContent(
    state: LinesUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onUseAuto: () -> Unit,
    onSwitch: (String) -> Unit,
    onCustomInputChange: (String) -> Unit,
    onAddCustom: () -> Unit,
    onRemoveCustom: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        modifier = modifier,
        topBar = {
            AppTopBar(
                title = stringResource(R.string.lines_title),
                onBack = onBack,
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(
                start = AppSpacing.ScreenHorizontal,
                end = AppSpacing.ScreenHorizontal,
                top = AppSpacing.Sm,
                bottom = AppSpacing.Huge,
            ),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.CardSpacing),
        ) {
            item(key = "auto") {
                AutoModeCard(selected = !state.pinned, onClick = onUseAuto)
            }
            item(key = "status") {
                TestStatusRow(state = state, onRefresh = onRefresh)
            }
            item(key = "custom-input") {
                CustomLineInput(
                    state = state,
                    onInputChange = onCustomInputChange,
                    onAdd = onAddCustom,
                )
            }
            item(key = "list-header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = AppSpacing.Sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.lines_section_title),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = stringResource(
                            R.string.lines_section_count,
                            state.availableCount,
                            state.totalCount,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(state.items, key = { it.url }) { item ->
                LineRow(
                    item = item,
                    onSwitch = onSwitch,
                    onRemoveCustom = onRemoveCustom,
                )
            }
        }
    }
}

@Composable
private fun AutoModeCard(
    selected: Boolean,
    onClick: () -> Unit,
) {
    val shape = MaterialTheme.shapes.large
    Surface(
        shape = shape,
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(AppSpacing.CardPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(selected = selected, onClick = null)
            Spacer(Modifier.width(AppSpacing.Sm))
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.lines_auto_title),
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    text = stringResource(R.string.lines_auto_summary),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun TestStatusRow(
    state: LinesUiState,
    onRefresh: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            if (state.testing) {
                Text(
                    text = stringResource(
                        R.string.lines_testing,
                        state.doneCount,
                        state.totalCount,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                val progress = if (state.totalCount > 0) {
                    state.doneCount.toFloat() / state.totalCount
                } else {
                    0f
                }
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                Text(
                    text = stringResource(
                        R.string.lines_test_done,
                        state.availableCount,
                        state.totalCount,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.width(AppSpacing.Md))
        OutlinedButton(
            onClick = onRefresh,
            enabled = !state.testing,
            shape = RoundedCornerShape(AppRadius.Button),
        ) {
            Text(stringResource(R.string.lines_retest))
        }
    }
}

@Composable
private fun CustomLineInput(
    state: LinesUiState,
    onInputChange: (String) -> Unit,
    onAdd: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(AppSpacing.CardPadding),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.Sm),
        ) {
            Text(
                text = stringResource(R.string.lines_custom_title),
                style = MaterialTheme.typography.titleSmall,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = state.customInput,
                    onValueChange = onInputChange,
                    modifier = Modifier.weight(1f),
                    placeholder = { Text(stringResource(R.string.lines_custom_hint)) },
                    singleLine = true,
                    isError = state.inputInvalid,
                    shape = MaterialTheme.shapes.medium,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onAdd() }),
                )
                Spacer(Modifier.width(AppSpacing.Sm))
                Button(
                    onClick = onAdd,
                    enabled = state.customInput.isNotBlank(),
                    shape = RoundedCornerShape(AppRadius.Button),
                ) {
                    Text(stringResource(R.string.lines_custom_add))
                }
            }
            if (state.inputInvalid) {
                Text(
                    text = stringResource(R.string.lines_invalid),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun LineRow(
    item: LineItem,
    onSwitch: (String) -> Unit,
    onRemoveCustom: (String) -> Unit,
) {
    val shape = MaterialTheme.shapes.medium
    Surface(
        shape = shape,
        color = if (item.isCurrent) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable { onSwitch(item.url) },
    ) {
        Row(
            modifier = Modifier.padding(
                start = AppSpacing.CardPadding,
                end = AppSpacing.Sm,
                top = AppSpacing.Md,
                bottom = AppSpacing.Md,
            ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.Sm),
                ) {
                    Text(
                        text = item.host,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (item.custom) {
                        TagBadge(text = stringResource(R.string.lines_custom_tag))
                    }
                    if (item.isCurrent) {
                        TagBadge(
                            text = stringResource(R.string.lines_current_tag),
                            highlighted = true,
                        )
                    }
                }
                Text(
                    text = when (item.status) {
                        LineStatus.TESTING -> stringResource(R.string.lines_item_testing)
                        LineStatus.AVAILABLE -> stringResource(R.string.lines_item_ready)
                        LineStatus.FAILED -> when (val code = item.httpCode) {
                            null -> stringResource(R.string.lines_failed_network)
                            else -> stringResource(R.string.lines_failed_http, code)
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(AppSpacing.Sm))
            when (item.status) {
                LineStatus.AVAILABLE -> Text(
                    text = stringResource(
                        R.string.lines_latency_ms,
                        item.elapsedMillis ?: 0L,
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (item.isCurrent) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                )
                LineStatus.TESTING -> CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                )
                LineStatus.FAILED -> Text(
                    text = stringResource(R.string.lines_item_failed),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (item.custom) {
                IconButton(onClick = { onRemoveCustom(item.url) }) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.lines_custom_delete),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                Spacer(Modifier.width(AppSpacing.Xs))
            }
            RadioButton(
                selected = item.isCurrent,
                onClick = { onSwitch(item.url) },
            )
        }
    }
}

@Composable
private fun TagBadge(
    text: String,
    highlighted: Boolean = false,
) {
    val container = if (highlighted) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.secondaryContainer
    }
    val content = if (highlighted) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        MaterialTheme.colorScheme.onSecondaryContainer
    }
    Surface(
        color = container,
        contentColor = content,
        shape = RoundedCornerShape(AppRadius.PillPercent),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}
