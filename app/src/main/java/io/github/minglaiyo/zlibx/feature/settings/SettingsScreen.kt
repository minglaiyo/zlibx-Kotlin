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
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.minglaiyo.zlibx.BuildConfig
import io.github.minglaiyo.zlibx.R
import io.github.minglaiyo.zlibx.core.datastore.AppSettings
import io.github.minglaiyo.zlibx.core.datastore.ThemeMode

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

@OptIn(ExperimentalLayoutApi::class)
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
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 24.dp),
    ) {
        Text(
            text = stringResource(R.string.nav_settings),
            style = MaterialTheme.typography.headlineMedium,
        )
        Spacer(Modifier.height(24.dp))

        AccountSection(
            session = session,
            authUi = authUi,
            onLogin = onLogin,
            onLogout = onLogout,
            onImportCookie = onImportCookie,
        )
        Spacer(Modifier.height(24.dp))

        MirrorSection(
            mirrorUi = mirrorUi,
            onPin = onPinMirror,
            onUnpin = onUnpinMirror,
        )
        Spacer(Modifier.height(24.dp))

        SectionTitle(stringResource(R.string.settings_appearance))
        Card(modifier = Modifier.fillMaxWidth()) {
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
                HorizontalDivider()
                SwitchRow(
                    title = stringResource(R.string.settings_dynamic_color),
                    summary = stringResource(R.string.settings_dynamic_color_summary),
                    checked = settings.dynamicColor,
                    onCheckedChange = onDynamicColorChange,
                )
            }
        }

        Spacer(Modifier.height(24.dp))
        SectionTitle(stringResource(R.string.settings_download))
        Card(modifier = Modifier.fillMaxWidth()) {
            SwitchRow(
                title = stringResource(R.string.settings_wifi_only),
                summary = stringResource(R.string.settings_wifi_only_summary),
                checked = settings.wifiOnlyDownloads,
                onCheckedChange = onWifiOnlyChange,
            )
        }

        Spacer(Modifier.height(24.dp))
        SectionTitle(stringResource(R.string.settings_blocked_keywords))
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    text = stringResource(R.string.settings_blocked_keywords_summary),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                var newKeyword by remember { mutableStateOf("") }
                fun submit() {
                    val keyword = newKeyword.trim()
                    if (keyword.isNotEmpty()) {
                        onAddBlockedKeyword(keyword)
                        newKeyword = ""
                    }
                }
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = newKeyword,
                        onValueChange = { newKeyword = it },
                        modifier = Modifier.weight(1f),
                        placeholder = { Text(stringResource(R.string.settings_blocked_keyword_hint)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { submit() }),
                    )
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = ::submit) {
                        Text(stringResource(R.string.settings_blocked_keyword_add))
                    }
                }
                if (blockedKeywords.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        blockedKeywords.forEach { keyword ->
                            InputChip(
                                selected = false,
                                onClick = { onRemoveBlockedKeyword(keyword) },
                                label = { Text(keyword) },
                                trailingIcon = {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = stringResource(
                                            R.string.settings_blocked_keyword_remove,
                                        ),
                                        modifier = Modifier.clickable {
                                            onRemoveBlockedKeyword(keyword)
                                        },
                                    )
                                },
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(24.dp))
        SectionTitle(stringResource(R.string.settings_network))
        Card(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenDiagnostics)
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.settings_diagnostics),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Text(
                        text = stringResource(R.string.settings_diagnostics_summary),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = "›",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Spacer(Modifier.height(24.dp))
        SectionTitle(stringResource(R.string.settings_about))
        Text(
            text = stringResource(R.string.settings_version, BuildConfig.VERSION_NAME),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = stringResource(R.string.settings_stage),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/** 账号区块：未登录显示登录表单；已登录显示账号信息与退出。 */
@Composable
private fun AccountSection(
    session: io.github.minglaiyo.zlibx.core.auth.SessionSnapshot?,
    authUi: io.github.minglaiyo.zlibx.feature.settings.AuthUiState,
    onLogin: (String, String) -> Unit,
    onLogout: () -> Unit,
    onImportCookie: (String) -> Unit = {},
) {
    SectionTitle(stringResource(R.string.settings_account))
    Card(modifier = Modifier.fillMaxWidth()) {
        if (session != null) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    text = session.name.ifEmpty { session.email },
                    style = MaterialTheme.typography.bodyLarge,
                )
                if (session.email.isNotEmpty() && session.name.isNotEmpty()) {
                    Text(
                        text = session.email,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                session.downloadsLeft?.let {
                    Text(
                        text = stringResource(R.string.settings_account_downloads_left, it),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                Spacer(Modifier.height(12.dp))
                Button(onClick = onLogout) {
                    Text(stringResource(R.string.settings_account_logout))
                }
            }
        } else {
            Column(Modifier.padding(16.dp)) {
                Text(
                    text = stringResource(R.string.settings_account_login_summary),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                var email by remember { mutableStateOf("") }
                var password by remember { mutableStateOf("") }
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text(stringResource(R.string.settings_account_email)) },
                    singleLine = true,
                    enabled = !authUi.loggingIn,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text(stringResource(R.string.settings_account_password)) },
                    singleLine = true,
                    enabled = !authUi.loggingIn,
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
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = { onLogin(email, password) },
                    enabled = !authUi.loggingIn && email.isNotBlank() && password.isNotBlank(),
                ) {
                    Text(
                        stringResource(
                            if (authUi.loggingIn) R.string.settings_account_logging_in
                            else R.string.settings_account_login,
                        ),
                    )
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    text = stringResource(R.string.settings_account_cookie_title),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                var cookieText by remember { mutableStateOf("") }
                OutlinedTextField(
                    value = cookieText,
                    onValueChange = { cookieText = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text(stringResource(R.string.settings_account_cookie_hint)) },
                    minLines = 2,
                    enabled = !authUi.loggingIn,
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        onImportCookie(cookieText)
                        cookieText = ""
                    },
                    enabled = !authUi.loggingIn && cookieText.isNotBlank(),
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
}

/** 线路区块：显示当前域名与固定态，支持手动固定 / 恢复自动。 */
@Composable
private fun MirrorSection(
    mirrorUi: io.github.minglaiyo.zlibx.feature.settings.MirrorUiState,
    onPin: (String) -> Unit,
    onUnpin: () -> Unit,
) {
    SectionTitle(stringResource(R.string.settings_mirror_title))
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            val host = mirrorUi.baseUrl
                .removePrefix("https://")
                .substringBefore('/')
            Text(
                text = stringResource(R.string.settings_mirror_current, host),
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                text = stringResource(
                    if (mirrorUi.pinned) R.string.settings_mirror_pinned
                    else R.string.settings_mirror_auto,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
            Spacer(Modifier.height(12.dp))
            var input by remember { mutableStateOf("") }
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(stringResource(R.string.settings_mirror_hint)) },
                singleLine = true,
            )
            if (mirrorUi.invalid) {
                Text(
                    text = stringResource(R.string.settings_mirror_invalid),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = {
                        onPin(input)
                        input = ""
                    },
                    enabled = input.isNotBlank(),
                ) {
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
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(bottom = 8.dp),
    )
}

@Composable
private fun ThemeOption(
    label: String,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, onClick = onSelect, role = Role.RadioButton)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(start = 16.dp),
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
            .padding(horizontal = 16.dp, vertical = 12.dp),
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
