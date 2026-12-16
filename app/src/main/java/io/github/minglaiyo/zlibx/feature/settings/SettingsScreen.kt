package io.github.minglaiyo.zlibx.feature.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.Button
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.minglaiyo.zlibx.BuildConfig
import io.github.minglaiyo.zlibx.R
import io.github.minglaiyo.zlibx.core.datastore.AppSettings
import io.github.minglaiyo.zlibx.core.datastore.ThemeMode
import io.github.minglaiyo.zlibx.core.designsystem.AppSpacing
import io.github.minglaiyo.zlibx.core.designsystem.pressScale

@Composable
fun SettingsScreen(
    modifier: Modifier = Modifier,
    onOpenDiagnostics: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by viewModel.uiState.collectAsStateWithLifecycle()
    val blockedKeywords by viewModel.blockedKeywords.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()
    val authUi by viewModel.authUi.collectAsStateWithLifecycle()
    val mirrorUi by viewModel.mirrorUi.collectAsStateWithLifecycle()
    SettingsContent(
        settings = settings,
        blockedKeywords = blockedKeywords,
        session = session,
        authUi = authUi,
        mirrorUi = mirrorUi,
        onThemeModeChange = viewModel::setThemeMode,
        onDynamicColorChange = viewModel::setDynamicColor,
        onWifiOnlyChange = viewModel::setWifiOnlyDownloads,
        onAddBlockedKeyword = viewModel::addBlockedKeyword,
        onRemoveBlockedKeyword = viewModel::removeBlockedKeyword,
        onLogin = viewModel::login,
        onLogout = viewModel::logout,
        onImportCookie = viewModel::importCookie,
        onPinMirror = viewModel::pinMirror,
        onUnpinMirror = viewModel::unpinMirror,
        onOpenDiagnostics = onOpenDiagnostics,
        modifier = modifier,
    )
}

/**
 * 设置页（设计文档 §3.3）：标准 Settings 列表结构——分区标题 + 行，
 * 不把每项包进 Card。分组：账号与服务 / 下载 / 阅读偏好 / 外观 / 网络 / 关于。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsContent(
    settings: AppSettings,
    blockedKeywords: List<String>,
    session: io.github.minglaiyo.zlibx.core.auth.SessionSnapshot?,
    authUi: io.github.minglaiyo.zlibx.feature.settings.AuthUiState,
    mirrorUi: io.github.minglaiyo.zlibx.feature.settings.MirrorUiState,
    onThemeModeChange: (ThemeMode) -> Unit,
    onDynamicColorChange: (Boolean) -> Unit,
    onWifiOnlyChange: (Boolean) -> Unit,
    onAddBlockedKeyword: (String) -> Unit,
    onRemoveBlockedKeyword: (String) -> Unit,
    onLogin: (String, String) -> Unit,
    onLogout: () -> Unit,
    onImportCookie: (String) -> Unit = {},
    onPinMirror: (String) -> Unit = {},
    onUnpinMirror: () -> Unit = {},
    onOpenDiagnostics: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(
        rememberTopAppBarState(),
    )

    Scaffold(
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
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .nestedScroll(scrollBehavior.nestedScrollConnection)
                .verticalScroll(rememberScrollState()),
        ) {
            // 账号与服务
            SettingsGroup(stringResource(R.string.settings_account)) {
                AccountRows(
                    session = session,
                    authUi = authUi,
                    onLogin = onLogin,
                    onLogout = onLogout,
                    onImportCookie = onImportCookie,
                )
            }

            // 线路
            SettingsGroup(stringResource(R.string.settings_mirror_title)) {
                MirrorRows(mirrorUi = mirrorUi, onPin = onPinMirror, onUnpin = onUnpinMirror)
            }

            // 外观
            SettingsGroup(stringResource(R.string.settings_appearance)) {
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
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SwitchRow(
                        title = stringResource(R.string.settings_dynamic_color),
                        summary = stringResource(R.string.settings_dynamic_color_summary),
                        checked = settings.dynamicColor,
                        onCheckedChange = onDynamicColorChange,
                    )
                }
            }

            // 下载
            SettingsGroup(stringResource(R.string.settings_download)) {
                SwitchRow(
                    title = stringResource(R.string.settings_wifi_only),
                    summary = stringResource(R.string.settings_wifi_only_summary),
                    checked = settings.wifiOnlyDownloads,
                    onCheckedChange = onWifiOnlyChange,
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                BlockedKeywordsRow(
                    keywords = blockedKeywords,
                    onAdd = onAddBlockedKeyword,
                    onRemove = onRemoveBlockedKeyword,
                )
            }

            // 网络
            SettingsGroup(stringResource(R.string.settings_network)) {
                NavigationRow(
                    title = stringResource(R.string.settings_diagnostics),
                    summary = stringResource(R.string.settings_diagnostics_summary),
                    onClick = onOpenDiagnostics,
                )
            }

            // 关于
            SettingsGroup(stringResource(R.string.settings_about)) {
                InfoRow(title = stringResource(R.string.settings_version, BuildConfig.VERSION_NAME))
                InfoRow(title = stringResource(R.string.settings_stage))
            }

            Spacer(Modifier.height(AppSpacing.Huge))
        }
    }
}

/** 设置分区：小标题 + 一组行，行间用细分割线，不用 Card。 */
@Composable
private fun SettingsGroup(
    title: String,
    content: @Composable () -> Unit,
) {
    Column {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(
                horizontal = AppSpacing.ScreenHorizontal,
                vertical = AppSpacing.Md,
            ),
        )
        content()
        HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant,
            thickness = 0.5.dp,
        )
    }
}

@Composable
private fun AccountRows(
    session: io.github.minglaiyo.zlibx.core.auth.SessionSnapshot?,
    authUi: io.github.minglaiyo.zlibx.feature.settings.AuthUiState,
    onLogin: (String, String) -> Unit,
    onLogout: () -> Unit,
    onImportCookie: (String) -> Unit,
) {
    if (session != null) {
        InfoRow(title = session.name.ifEmpty { session.email }, summary = session.email.takeIf { it != session.name })
        session.downloadsLeft?.let {
            InfoRow(title = stringResource(R.string.settings_account_downloads_left, it))
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onLogout)
                .padding(horizontal = AppSpacing.ScreenHorizontal, vertical = AppSpacing.Md),
        ) {
            Text(
                stringResource(R.string.settings_account_logout),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.error,
            )
        }
    } else {
        var email by remember { mutableStateOf("") }
        var password by remember { mutableStateOf("") }
        Column(Modifier.padding(horizontal = AppSpacing.ScreenHorizontal, vertical = AppSpacing.Sm)) {
            Text(
                text = stringResource(R.string.settings_account_login_summary),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(AppSpacing.Md))
            OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(stringResource(R.string.settings_account_email)) },
                singleLine = true,
                enabled = !authUi.loggingIn,
                shape = MaterialTheme.shapes.medium,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            )
            Spacer(Modifier.height(AppSpacing.Sm))
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(stringResource(R.string.settings_account_password)) },
                singleLine = true,
                enabled = !authUi.loggingIn,
                shape = MaterialTheme.shapes.medium,
                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(
                    onDone = { if (email.isNotBlank() && password.isNotBlank()) onLogin(email, password) },
                ),
            )
            authUi.error?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = AppSpacing.Sm),
                )
            }
            Spacer(Modifier.height(AppSpacing.Md))
            Button(
                onClick = { onLogin(email, password) },
                enabled = !authUi.loggingIn && email.isNotBlank() && password.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    stringResource(
                        if (authUi.loggingIn) R.string.settings_account_logging_in
                        else R.string.settings_account_login,
                    ),
                )
            }
            Spacer(Modifier.height(AppSpacing.Lg))
            Text(
                text = stringResource(R.string.settings_account_cookie_title),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(AppSpacing.Sm))
            var cookieText by remember { mutableStateOf("") }
            OutlinedTextField(
                value = cookieText,
                onValueChange = { cookieText = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(stringResource(R.string.settings_account_cookie_hint)) },
                minLines = 2,
                enabled = !authUi.loggingIn,
                shape = MaterialTheme.shapes.medium,
            )
            Spacer(Modifier.height(AppSpacing.Sm))
            OutlinedButton(
                onClick = { onImportCookie(cookieText); cookieText = "" },
                enabled = !authUi.loggingIn && cookieText.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    stringResource(
                        if (authUi.loggingIn) R.string.settings_account_cookie_importing
                        else R.string.settings_account_cookie_import,
                    ),
                )
            }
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
    InfoRow(
        title = stringResource(R.string.settings_mirror_current, host),
        summary = stringResource(
            if (mirrorUi.pinned) R.string.settings_mirror_pinned else R.string.settings_mirror_auto,
        ),
    )
    Column(Modifier.padding(horizontal = AppSpacing.ScreenHorizontal, vertical = AppSpacing.Sm)) {
        var input by remember { mutableStateOf("") }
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
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = AppSpacing.Xs),
            )
        }
        Spacer(Modifier.height(AppSpacing.Sm))
        Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.Md)) {
            Button(onClick = { onPin(input); input = "" }, enabled = input.isNotBlank()) {
                Text(stringResource(R.string.settings_mirror_set))
            }
            if (mirrorUi.pinned) {
                OutlinedButton(onClick = onUnpin) {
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
    Column(Modifier.padding(horizontal = AppSpacing.ScreenHorizontal, vertical = AppSpacing.Md)) {
        Text(
            text = stringResource(R.string.settings_blocked_keywords),
            style = MaterialTheme.typography.bodyLarge,
        )
        Text(
            text = stringResource(R.string.settings_blocked_keywords_summary),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(AppSpacing.Md))
        var newKeyword by remember { mutableStateOf("") }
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
            Button(onClick = ::submit) {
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

@Composable
private fun NavigationRow(title: String, summary: String, onClick: () -> Unit) {
    val interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pressScale(interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = AppSpacing.ScreenHorizontal, vertical = AppSpacing.Md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall,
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
            .padding(horizontal = AppSpacing.ScreenHorizontal, vertical = AppSpacing.Md),
    ) {
        Text(text = title, style = MaterialTheme.typography.bodyLarge)
        if (!summary.isNullOrBlank()) {
            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ThemeOption(label: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, onClick = onSelect, role = Role.RadioButton)
            .padding(horizontal = AppSpacing.ScreenHorizontal, vertical = AppSpacing.Md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(start = AppSpacing.Lg),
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
            .padding(horizontal = AppSpacing.ScreenHorizontal, vertical = AppSpacing.Md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
