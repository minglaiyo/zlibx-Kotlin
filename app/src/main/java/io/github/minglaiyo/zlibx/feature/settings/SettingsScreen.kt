package io.github.minglaiyo.zlibx.feature.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import io.github.minglaiyo.zlibx.BuildConfig
import io.github.minglaiyo.zlibx.R
import io.github.minglaiyo.zlibx.core.datastore.AppSettings
import io.github.minglaiyo.zlibx.core.datastore.ContrastLevel
import io.github.minglaiyo.zlibx.core.datastore.PaletteStyleOption
import io.github.minglaiyo.zlibx.core.datastore.SeedPreset
import io.github.minglaiyo.zlibx.core.datastore.ThemeMode
import io.github.minglaiyo.zlibx.core.datastore.UiDensity
import io.github.minglaiyo.zlibx.core.designsystem.AppMotion
import io.github.minglaiyo.zlibx.core.designsystem.AppRadius
import io.github.minglaiyo.zlibx.core.designsystem.AppSpacing
import io.github.minglaiyo.zlibx.core.designsystem.components.SettingsSection

@Composable
fun SettingsScreen(
    modifier: Modifier = Modifier,
    onOpenDiagnostics: () -> Unit = {},
    onOpenErrorReports: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by viewModel.uiState.collectAsStateWithLifecycle()
    val blockedKeywords by viewModel.blockedKeywords.collectAsStateWithLifecycle()
    val mirrorUi by viewModel.mirrorUi.collectAsStateWithLifecycle()
    SettingsContent(
        settings = settings,
        blockedKeywords = blockedKeywords,
        mirrorUi = mirrorUi,
        onThemeModeChange = viewModel::setThemeMode,
        onDynamicColorChange = viewModel::setDynamicColor,
        onSeedPresetChange = viewModel::setSeedPreset,
        onPaletteStyleChange = viewModel::setPaletteStyle,
        onContrastLevelChange = viewModel::setContrastLevel,
        onUiDensityChange = viewModel::setUiDensity,
        onWifiOnlyChange = viewModel::setWifiOnlyDownloads,
        onAddBlockedKeyword = viewModel::addBlockedKeyword,
        onRemoveBlockedKeyword = viewModel::removeBlockedKeyword,
        onPinMirror = viewModel::pinMirror,
        onUnpinMirror = viewModel::unpinMirror,
        onOpenDiagnostics = onOpenDiagnostics,
        onOpenErrorReports = onOpenErrorReports,
        modifier = modifier,
    )
}

/**
 * 设置页（设计文档 §3）：分组卡片结构。分组顺序：
 * 服务器与网络 / 外观（主题 + 动态取色）/ 下载（仅 Wi-Fi + 屏蔽关键词）/
 * 账号 / 网络 / 关于；页面左右边距 20dp，分组间距 24dp。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsContent(
    settings: AppSettings,
    blockedKeywords: List<String>,
    mirrorUi: io.github.minglaiyo.zlibx.feature.settings.MirrorUiState,
    onThemeModeChange: (ThemeMode) -> Unit,
    onDynamicColorChange: (Boolean) -> Unit,
    onWifiOnlyChange: (Boolean) -> Unit,
    onAddBlockedKeyword: (String) -> Unit,
    onRemoveBlockedKeyword: (String) -> Unit,
    onSeedPresetChange: (SeedPreset) -> Unit = {},
    onPaletteStyleChange: (PaletteStyleOption) -> Unit = {},
    onContrastLevelChange: (ContrastLevel) -> Unit = {},
    onUiDensityChange: (UiDensity) -> Unit = {},
    onPinMirror: (String) -> Unit = {},
    onUnpinMirror: () -> Unit = {},
    onOpenDiagnostics: () -> Unit = {},
    onOpenErrorReports: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(
        rememberTopAppBarState(),
    )

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        modifier = modifier,
        topBar = {
            LargeTopAppBar(
                title = {
                    Text(
                        stringResource(R.string.nav_settings),
                        style = MaterialTheme.typography.headlineSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    scrolledContainerColor = Color.Transparent,
                ),
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .nestedScroll(scrollBehavior.nestedScrollConnection)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = AppSpacing.ScreenHorizontal),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.GroupSpacing),
        ) {
            Spacer(Modifier.height(4.dp))

            // 服务器与网络
            SettingsSection(stringResource(R.string.settings_mirror_title)) {
                MirrorRows(mirrorUi = mirrorUi, onPin = onPinMirror, onUnpin = onUnpinMirror)
            }

            // 外观
            SettingsSection(stringResource(R.string.settings_appearance)) {
                Column(Modifier.selectableGroup()) {
                    ThemeOption(
                        label = stringResource(R.string.settings_theme_system),
                        selected = settings.themeMode == ThemeMode.SYSTEM,
                        onSelect = { onThemeModeChange(ThemeMode.SYSTEM) },
                    )
                    ThemeOption(
                        label = stringResource(R.string.settings_theme_light),
                        selected = settings.themeMode == ThemeMode.LIGHT,
                        onSelect = { onThemeModeChange(ThemeMode.LIGHT) },
                    )
                    ThemeOption(
                        label = stringResource(R.string.settings_theme_dark),
                        selected = settings.themeMode == ThemeMode.DARK,
                        onSelect = { onThemeModeChange(ThemeMode.DARK) },
                    )
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                        modifier = Modifier.padding(horizontal = AppSpacing.CardPadding, vertical = 4.dp),
                    )
                    SwitchRow(
                        title = stringResource(R.string.settings_dynamic_color),
                        summary = stringResource(R.string.settings_dynamic_color_summary),
                        checked = settings.dynamicColor,
                        onCheckedChange = onDynamicColorChange,
                    )
                    AppearanceDivider()
                    SeedPresetRow(
                        selected = settings.seedPreset,
                        onSelect = onSeedPresetChange,
                    )
                    AppearanceDivider()
                    ChoiceChipsRow(
                        title = stringResource(R.string.settings_palette_style),
                        options = PaletteStyleOption.entries,
                        selected = settings.paletteStyle,
                        label = { paletteStyleLabel(it) },
                        onSelect = onPaletteStyleChange,
                    )
                    AppearanceDivider()
                    ChoiceChipsRow(
                        title = stringResource(R.string.settings_contrast),
                        options = ContrastLevel.entries,
                        selected = settings.contrastLevel,
                        label = { contrastLevelLabel(it) },
                        onSelect = onContrastLevelChange,
                    )
                    AppearanceDivider()
                    ChoiceChipsRow(
                        title = stringResource(R.string.settings_ui_density),
                        summary = stringResource(R.string.settings_ui_density_summary),
                        options = UiDensity.entries,
                        selected = settings.uiDensity,
                        label = { uiDensityLabel(it) },
                        onSelect = onUiDensityChange,
                    )
                }
            }

            // 下载
            SettingsSection(stringResource(R.string.settings_download)) {
                SwitchRow(
                    title = stringResource(R.string.settings_wifi_only),
                    summary = stringResource(R.string.settings_wifi_only_summary),
                    checked = settings.wifiOnlyDownloads,
                    onCheckedChange = onWifiOnlyChange,
                )
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                    modifier = Modifier.padding(horizontal = AppSpacing.CardPadding, vertical = 4.dp),
                )
                BlockedKeywordsRow(
                    keywords = blockedKeywords,
                    onAdd = onAddBlockedKeyword,
                    onRemove = onRemoveBlockedKeyword,
                )
            }

            // 网络
            SettingsSection(stringResource(R.string.settings_network)) {
                NavigationRow(
                    title = stringResource(R.string.settings_diagnostics),
                    summary = stringResource(R.string.settings_diagnostics_summary),
                    onClick = onOpenDiagnostics,
                )
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                    modifier = Modifier.padding(horizontal = AppSpacing.CardPadding, vertical = 4.dp),
                )
                NavigationRow(
                    title = stringResource(R.string.settings_error_reports),
                    summary = stringResource(R.string.settings_error_reports_summary),
                    onClick = onOpenErrorReports,
                )
            }

            // 关于
            SettingsSection(stringResource(R.string.settings_about)) {
                UpdateCheckRow()
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                    modifier = Modifier.padding(horizontal = AppSpacing.CardPadding, vertical = 4.dp),
                )
                InfoRow(title = stringResource(R.string.settings_version, BuildConfig.VERSION_NAME))
                InfoRow(title = stringResource(R.string.settings_stage))
            }

            Spacer(Modifier.height(AppSpacing.Huge))
        }
    }
}

@Composable
private fun MirrorRows(
    mirrorUi: io.github.minglaiyo.zlibx.feature.settings.MirrorUiState,
    onPin: (String) -> Unit,
    onUnpin: () -> Unit,
) {
    val host = mirrorUi.baseUrl.removePrefix("https://").substringBefore('/')
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = AppSpacing.CardPadding, vertical = AppSpacing.Sm),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.CardSpacing),
    ) {
        // 当前线路信息卡片（独立 Surface，24dp 大圆角）
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(AppSpacing.CardPadding),
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.IconText),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = CircleShape,
                    modifier = Modifier.size(44.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.Wifi,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.settings_mirror_current, host),
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(
                            if (mirrorUi.pinned) R.string.settings_mirror_pinned else R.string.settings_mirror_auto,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // 域名输入框独立放置，不与线路信息混杂
        var input by rememberSaveable { mutableStateOf("") }
        OutlinedTextField(
            value = input,
            onValueChange = { input = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text(stringResource(R.string.settings_mirror_hint)) },
            singleLine = true,
            shape = MaterialTheme.shapes.medium,
        )
        if (mirrorUi.invalid) {
            Text(
                text = stringResource(R.string.settings_mirror_invalid),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.CardSpacing)) {
            Button(
                onClick = { onPin(input); input = "" },
                enabled = input.isNotBlank(),
                shape = RoundedCornerShape(AppRadius.Button),
            ) {
                Text(stringResource(R.string.settings_mirror_set))
            }
            if (mirrorUi.pinned) {
                OutlinedButton(
                    onClick = onUnpin,
                    shape = RoundedCornerShape(AppRadius.Button),
                ) {
                    Text(stringResource(R.string.settings_mirror_unpin))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BlockedKeywordsRow(
    keywords: List<String>,
    onAdd: (String) -> Unit,
    onRemove: (String) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(horizontal = AppSpacing.CardPadding, vertical = AppSpacing.RowVertical),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.settings_blocked_keywords),
                    style = MaterialTheme.typography.bodyLarge,
                )
                Text(
                    text = stringResource(R.string.settings_blocked_keywords_count, keywords.size),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val rotation by animateFloatAsState(
                targetValue = if (expanded) 180f else 0f,
                animationSpec = tween(AppMotion.Fast),
                label = "blockedKeywordsChevron",
            )
            Icon(
                imageVector = Icons.Filled.KeyboardArrowDown,
                contentDescription = stringResource(
                    if (expanded) R.string.settings_blocked_keywords_collapse
                    else R.string.settings_blocked_keywords_manage,
                ),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.rotate(rotation),
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(tween(AppMotion.Expand.Enter)) + fadeIn(tween(AppMotion.Fast)),
            exit = shrinkVertically(tween(AppMotion.Expand.Exit)) + fadeOut(tween(AppMotion.Fast)),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = AppSpacing.CardPadding, end = AppSpacing.CardPadding, bottom = AppSpacing.CardPadding),
            ) {
                Text(
                    text = stringResource(R.string.settings_blocked_keywords_summary),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(AppSpacing.Md))
                var newKeyword by rememberSaveable { mutableStateOf("") }
                fun submit() {
                    val keyword = newKeyword.trim()
                    if (keyword.isNotEmpty()) {
                        onAdd(keyword)
                        newKeyword = ""
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = newKeyword,
                        onValueChange = { newKeyword = it },
                        modifier = Modifier.weight(1f),
                        placeholder = { Text(stringResource(R.string.settings_blocked_keyword_hint)) },
                        singleLine = true,
                        shape = MaterialTheme.shapes.medium,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { submit() }),
                    )
                    Spacer(Modifier.width(AppSpacing.Sm))
                    Button(
                        onClick = ::submit,
                        shape = RoundedCornerShape(AppRadius.Button),
                    ) {
                        Text(stringResource(R.string.settings_blocked_keyword_add))
                    }
                }
                if (keywords.isNotEmpty()) {
                    Spacer(Modifier.height(AppSpacing.Md))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(AppSpacing.Sm),
                        verticalArrangement = Arrangement.spacedBy(AppSpacing.Sm),
                    ) {
                        keywords.forEach { keyword ->
                            InputChip(
                                selected = false,
                                onClick = { onRemove(keyword) },
                                label = { Text(keyword) },
                                shape = RoundedCornerShape(percent = AppRadius.PillPercent),
                                trailingIcon = {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = stringResource(R.string.settings_blocked_keyword_remove),
                                    )
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NavigationRow(title: String, summary: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = AppSpacing.CardPadding, vertical = AppSpacing.RowVertical),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = summary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            Icons.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun InfoRow(title: String, summary: String? = null) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = AppSpacing.CardPadding, vertical = AppSpacing.RowVertical),
    ) {
        Text(text = title, style = MaterialTheme.typography.bodyLarge)
        if (!summary.isNullOrBlank()) {
            Text(
                text = summary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ThemeOption(label: String, selected: Boolean, onSelect: () -> Unit) {
    val background by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        } else {
            Color.Transparent
        },
        animationSpec = tween(AppMotion.Fast),
        label = "themeOptionBackground",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .clip(RoundedCornerShape(AppRadius.Medium))
            .background(background)
            .selectable(selected = selected, onClick = onSelect, role = Role.RadioButton)
            .padding(horizontal = 8.dp, vertical = AppSpacing.Sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(start = AppSpacing.Sm),
        )
    }
}

@Composable
private fun SwitchRow(
    title: String,
    summary: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            )
            .padding(horizontal = AppSpacing.CardPadding, vertical = AppSpacing.RowVertical),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = summary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun AppearanceDivider() {
    HorizontalDivider(
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
        modifier = Modifier.padding(horizontal = AppSpacing.CardPadding, vertical = 4.dp),
    )
}

@Composable
private fun seedPresetLabel(preset: SeedPreset): String = stringResource(
    when (preset) {
        SeedPreset.GRAY_PINK -> R.string.settings_seed_gray_pink
        SeedPreset.TEAL -> R.string.settings_seed_teal
        SeedPreset.INDIGO -> R.string.settings_seed_indigo
        SeedPreset.AMBER -> R.string.settings_seed_amber
        SeedPreset.FOREST -> R.string.settings_seed_forest
        SeedPreset.PLUM -> R.string.settings_seed_plum
        SeedPreset.SLATE -> R.string.settings_seed_slate
        SeedPreset.TERRACOTTA -> R.string.settings_seed_terracotta
    },
)

@Composable
private fun paletteStyleLabel(style: PaletteStyleOption): String = stringResource(
    when (style) {
        PaletteStyleOption.TONAL_SPOT -> R.string.settings_palette_style_tonal_spot
        PaletteStyleOption.NEUTRAL -> R.string.settings_palette_style_neutral
        PaletteStyleOption.VIBRANT -> R.string.settings_palette_style_vibrant
        PaletteStyleOption.EXPRESSIVE -> R.string.settings_palette_style_expressive
        PaletteStyleOption.RAINBOW -> R.string.settings_palette_style_rainbow
        PaletteStyleOption.FRUIT_SALAD -> R.string.settings_palette_style_fruit_salad
        PaletteStyleOption.MONOCHROME -> R.string.settings_palette_style_monochrome
        PaletteStyleOption.FIDELITY -> R.string.settings_palette_style_fidelity
        PaletteStyleOption.CONTENT -> R.string.settings_palette_style_content
    },
)

@Composable
private fun contrastLevelLabel(level: ContrastLevel): String = stringResource(
    when (level) {
        ContrastLevel.DEFAULT -> R.string.settings_contrast_default
        ContrastLevel.MEDIUM -> R.string.settings_contrast_medium
        ContrastLevel.HIGH -> R.string.settings_contrast_high
    },
)

@Composable
private fun uiDensityLabel(density: UiDensity): String = stringResource(
    when (density) {
        UiDensity.COMPACT -> R.string.settings_ui_density_compact
        UiDensity.STANDARD -> R.string.settings_ui_density_standard
        UiDensity.COMFORTABLE -> R.string.settings_ui_density_comfortable
    },
)

/** 预置种子色色点行：点选即换种子，选中态描边 + 对勾。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SeedPresetRow(selected: SeedPreset, onSelect: (SeedPreset) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = AppSpacing.CardPadding, vertical = AppSpacing.RowVertical),
    ) {
        Text(
            text = stringResource(R.string.settings_seed_preset),
            style = MaterialTheme.typography.bodyLarge,
        )
        Text(
            text = stringResource(R.string.settings_seed_preset_summary),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(AppSpacing.Md))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.Sm),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.Sm),
        ) {
            SeedPreset.entries.forEach { preset ->
                val label = seedPresetLabel(preset)
                val isSelected = preset == selected
                Column(
                    modifier = Modifier.width(56.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(Color(preset.argb))
                            .then(
                                if (isSelected) {
                                    Modifier.border(
                                        width = 3.dp,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        shape = CircleShape,
                                    )
                                } else {
                                    Modifier
                                },
                            )
                            .selectable(
                                selected = isSelected,
                                onClick = { onSelect(preset) },
                                role = Role.RadioButton,
                            )
                            .semantics { contentDescription = label },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(AppSpacing.Xs))
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** 通用单选 Chip 行（配色风格 / 对比度 / 界面密度共用）。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> ChoiceChipsRow(
    title: String,
    summary: String? = null,
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = AppSpacing.CardPadding, vertical = AppSpacing.RowVertical),
    ) {
        Text(text = title, style = MaterialTheme.typography.bodyLarge)
        if (!summary.isNullOrBlank()) {
            Text(
                text = summary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(AppSpacing.Md))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.Sm),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.Sm),
        ) {
            options.forEach { option ->
                InputChip(
                    selected = option == selected,
                    onClick = { onSelect(option) },
                    label = { Text(label(option)) },
                    shape = RoundedCornerShape(percent = AppRadius.PillPercent),
                )
            }
        }
    }
}

/**
 * 「检查更新」行（对照原版 update_provider 的手动入口）：点按查
 * GitHub 最新 Release，弹结果对话框——已是最新或发现新版本（带
 * 更新说明 + 前往发布页）。
 */
@Composable
private fun UpdateCheckRow() {
    var checking by rememberSaveable { mutableStateOf(false) }
    var result by remember { mutableStateOf<io.github.minglaiyo.zlibx.feature.update.UpdateInfo?>(null) }
    var failed by rememberSaveable { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current

    NavigationRow(
        title = stringResource(R.string.settings_update_check),
        summary = stringResource(R.string.settings_update_check_summary),
        onClick = {
            if (!checking) {
                checking = true
                failed = false
                scope.launch {
                    result = io.github.minglaiyo.zlibx.feature.update.UpdateChecker.check()
                        ?: run {
                            failed = true
                            null
                        }
                    checking = false
                }
            }
        },
    )
    checking.let { busy ->
        if (busy) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = AppSpacing.CardPadding),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(AppSpacing.IconText))
                Text(
                    text = stringResource(R.string.update_checking),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    failed.let {
        if (it && !checking && result == null) {
            Text(
                text = stringResource(R.string.update_check_failed),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = AppSpacing.CardPadding),
            )
        }
    }

    result?.let { info ->
        AlertDialog(
            onDismissRequest = { result = null },
            title = {
                Text(
                    text = if (info.isNewer) {
                        stringResource(R.string.update_available_title)
                    } else {
                        stringResource(R.string.update_up_to_date_title)
                    },
                )
            },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (info.isNewer) {
                        Text(
                            text = stringResource(R.string.update_available_version, info.latestVersion),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(AppSpacing.Sm))
                    }
                    if (info.releaseNotes.isNotBlank()) {
                        Text(
                            text = info.releaseNotes.take(1200),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
            confirmButton = {
                if (info.isNewer && info.releaseUrl.isNotBlank()) {
                    Button(onClick = {
                        runCatching {
                            android.content.Intent(android.content.Intent.ACTION_VIEW)
                                .apply { data = android.net.Uri.parse(info.releaseUrl) }
                                .let(context::startActivity)
                        }
                        result = null
                    }) { Text(stringResource(R.string.update_open_release)) }
                } else {
                    TextButton(onClick = { result = null }) {
                        Text(stringResource(R.string.error_reports_cancel))
                    }
                }
            },
            dismissButton = {
                if (info.isNewer) {
                    TextButton(onClick = { result = null }) {
                        Text(stringResource(R.string.error_reports_cancel))
                    }
                }
            },
        )
    }
}
