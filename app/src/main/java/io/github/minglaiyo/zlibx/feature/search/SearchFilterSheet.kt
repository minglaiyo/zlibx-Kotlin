package io.github.minglaiyo.zlibx.feature.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.minglaiyo.zlibx.R
import io.github.minglaiyo.zlibx.feature.search.domain.SearchFilterOptions
import io.github.minglaiyo.zlibx.feature.search.domain.SearchFilters

/**
 * 高级搜索过滤弹层。对照 Flutter 版 search_filter_dialog 的信息层级：
 * 语言 / 格式 / 排序单选，年份范围与精确匹配开在意顶部。
 *
 * 弹层内维护本地草稿：取消（下滑）不改动，点「应用」才回写并重搜；
 * 「重置」回空过滤器并立即应用。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SearchFilterSheet(
    current: SearchFilters,
    onApply: (SearchFilters) -> Unit,
    onDismiss: () -> Unit,
    onOpenCategories: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var language by remember { mutableStateOf(current.language) }
    var extension by remember { mutableStateOf(current.extension) }
    var order by remember { mutableStateOf(current.order) }
    var yearFrom by remember { mutableStateOf(current.yearFrom?.toString() ?: "") }
    var yearTo by remember { mutableStateOf(current.yearTo?.toString() ?: "") }
    var exact by remember { mutableStateOf(current.exact) }

    fun buildFilters(): SearchFilters = SearchFilters(
        language = language,
        extension = extension,
        order = order,
        yearFrom = yearFrom.trim().toIntOrNull(),
        yearTo = yearTo.trim().toIntOrNull(),
        exact = exact,
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.search_filter_title), style = MaterialTheme.typography.titleLarge)
                TextButton(onClick = {
                    language = null
                    extension = null
                    order = null
                    yearFrom = ""
                    yearTo = ""
                    exact = false
                    onApply(SearchFilters())
                }) { Text(stringResource(R.string.search_filter_reset)) }
            }
            Spacer(Modifier.height(4.dp))

            // 年份范围：留空不过滤；非法输入 toIntOrNull 丢弃。
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = yearFrom,
                    onValueChange = { yearFrom = it.take(4) },
                    modifier = Modifier.weight(1f),
                    shape = MaterialTheme.shapes.large,
                    label = { Text(stringResource(R.string.search_filter_year_from)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                OutlinedTextField(
                    value = yearTo,
                    onValueChange = { yearTo = it.take(4) },
                    modifier = Modifier.weight(1f),
                    shape = MaterialTheme.shapes.large,
                    label = { Text(stringResource(R.string.search_filter_year_to)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.search_filter_exact), style = MaterialTheme.typography.bodyMedium)
                Switch(checked = exact, onCheckedChange = { exact = it })
            }

            SectionLabel(stringResource(R.string.search_filter_language))
            ChipGroup(
                options = SearchFilterOptions.languages.map { it.apiValue to it.label },
                selected = language,
                onSelect = { language = it },
            )

            SectionLabel(stringResource(R.string.search_filter_extension))
            ChipGroup(
                options = SearchFilterOptions.extensions.map { it.apiValue to it.label },
                selected = extension,
                onSelect = { extension = it },
            )

            SectionLabel(stringResource(R.string.search_filter_order))
            ChipGroup(
                options = SearchFilterOptions.orders.map { it.apiValue to it.label },
                selected = order,
                onSelect = { order = it },
            )

            // 分类目录入口（原版把分类浏览收进搜索筛选的 CategoryPickerDialog）。
            Spacer(Modifier.height(4.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable {
                        onDismiss()
                        onOpenCategories()
                    }
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Outlined.Category,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        text = stringResource(R.string.categories_directory_title),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Text(
                        text = stringResource(R.string.categories_directory_summary),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.weight(1f))
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(12.dp))
            Button(
                onClick = { onApply(buildFilters()) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.search_filter_apply))
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Spacer(Modifier.height(12.dp))
    Text(text, style = MaterialTheme.typography.titleSmall)
    Spacer(Modifier.height(8.dp))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChipGroup(
    options: List<Pair<String?, String>>,
    selected: String?,
    onSelect: (String?) -> Unit,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { (value, label) ->
            FilterChip(
                selected = selected == value,
                onClick = { onSelect(value) },
                label = { Text(label) },
            )
        }
    }
}
