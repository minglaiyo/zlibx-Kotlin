package io.github.minglaiyo.zlibx.feature.account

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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ManageHistory
import androidx.compose.material.icons.filled.RateReview
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.Login
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.minglaiyo.zlibx.R
import io.github.minglaiyo.zlibx.core.auth.SessionSnapshot
import io.github.minglaiyo.zlibx.core.designsystem.AppRadius
import io.github.minglaiyo.zlibx.core.designsystem.AppSpacing
import io.github.minglaiyo.zlibx.core.designsystem.LocalFloatingNavBottomPadding
import io.github.minglaiyo.zlibx.core.designsystem.components.ConfirmDialog

/**
 * 账号页（对齐 Flutter 原版 AccountScreen）：已登录时是资料卡
 * （头像 / 昵称 / 邮箱 / 今日剩余下载）+ 功能入口卡（我的图书馆 /
 * 我的书单 / 浏览历史 / 下载记录）+ 底部退出登录；未登录时直接给出
 * 登录表单（密码登录 + Cookie 导入）。原设置页的账号区已移到这里。
 */
@Composable
fun AccountScreen(
    onOpenFavorites: () -> Unit,
    onOpenBooklists: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenMyComments: () -> Unit,
    onOpenDownloads: () -> Unit,
    viewModel: AccountViewModel = hiltViewModel(),
) {
    val session by viewModel.session.collectAsStateWithLifecycle()
    val authUi by viewModel.authUi.collectAsStateWithLifecycle()

    // 进入账号页即刷新资料/额度（best-effort），与原版一致。
    LaunchedEffect(Unit) { viewModel.refreshProfile() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
    ) {
        if (session == null) {
            NotLoggedInContent(
                authUi = authUi,
                onLogin = viewModel::login,
                onImportCookie = viewModel::importCookie,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            LoggedInContent(
                session = session ?: return,
                busy = authUi.busy,
                onOpenFavorites = onOpenFavorites,
                onOpenBooklists = onOpenBooklists,
                onOpenHistory = onOpenHistory,
                onOpenMyComments = onOpenMyComments,
                onOpenDownloads = onOpenDownloads,
                onLogout = viewModel::logout,
            )
        }
    }
}

// ---------------------------------------------------------------------------
// 未登录：登录表单（密码登录 + Cookie 导入）
// ---------------------------------------------------------------------------

@Composable
private fun NotLoggedInContent(
    authUi: AccountAuthUiState,
    onLogin: (String, String) -> Unit,
    onImportCookie: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var cookieText by rememberSaveable { mutableStateOf("") }
    // 底部避让悬浮胶囊（Rail 模式为 0）。
    val floatingNavPadding = LocalFloatingNavBottomPadding.current

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = AppSpacing.ScreenHorizontal)
            .padding(top = 48.dp, bottom = AppSpacing.Huge + floatingNavPadding),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(AppSpacing.Md),
    ) {
        // 头像占位 + 标语
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = CircleShape,
            modifier = Modifier.size(72.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Filled.Person,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(36.dp),
                )
            }
        }
        Text(
            text = stringResource(R.string.nav_account),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = stringResource(R.string.account_login_to_continue),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(AppSpacing.Md))

        Column(
            verticalArrangement = Arrangement.spacedBy(AppSpacing.CardSpacing),
            modifier = Modifier.fillMaxWidth(),
        ) {
            OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(stringResource(R.string.settings_account_email)) },
                singleLine = true,
                enabled = !authUi.busy,
                shape = MaterialTheme.shapes.medium,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            )
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(stringResource(R.string.settings_account_password)) },
                singleLine = true,
                enabled = !authUi.busy,
                shape = MaterialTheme.shapes.medium,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(
                    onDone = { if (email.isNotBlank() && password.isNotBlank()) onLogin(email, password) },
                ),
            )
            authUi.error?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Button(
                onClick = { onLogin(email, password) },
                enabled = !authUi.busy && email.isNotBlank() && password.isNotBlank(),
                shape = RoundedCornerShapeCompat,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (authUi.busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(Modifier.size(AppSpacing.Sm))
                }
                Text(
                    stringResource(
                        if (authUi.busy) R.string.settings_account_logging_in
                        else R.string.settings_account_login,
                    ),
                )
            }

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                modifier = Modifier.padding(vertical = AppSpacing.Sm),
            )
            Text(
                text = stringResource(R.string.settings_account_cookie_title),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = cookieText,
                onValueChange = { cookieText = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(stringResource(R.string.settings_account_cookie_hint)) },
                minLines = 2,
                enabled = !authUi.busy,
                shape = MaterialTheme.shapes.medium,
            )
            OutlinedButton(
                onClick = { onImportCookie(cookieText); cookieText = "" },
                enabled = !authUi.busy && cookieText.isNotBlank(),
                shape = RoundedCornerShapeCompat,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    stringResource(
                        if (authUi.busy) R.string.settings_account_cookie_importing
                        else R.string.settings_account_cookie_import,
                    ),
                )
            }
        }
    }
}

// 复用设计令牌里的按钮圆角（AppRadius.Button 是 Int dp 值）。
private val RoundedCornerShapeCompat
    get() = androidx.compose.foundation.shape.RoundedCornerShape(AppRadius.Button)

// ---------------------------------------------------------------------------
// 已登录：资料卡 + 入口卡 + 退出登录
// ---------------------------------------------------------------------------

@Composable
private fun LoggedInContent(
    session: SessionSnapshot,
    busy: Boolean,
    onOpenFavorites: () -> Unit,
    onOpenBooklists: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenMyComments: () -> Unit,
    onOpenDownloads: () -> Unit,
    onLogout: () -> Unit,
) {
    var confirmLogout by rememberSaveable { mutableStateOf(false) }
    // 底部避让悬浮胶囊（Rail 模式为 0）。
    val floatingNavPadding = LocalFloatingNavBottomPadding.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = AppSpacing.ScreenHorizontal)
            .padding(top = AppSpacing.Lg, bottom = AppSpacing.XxL + floatingNavPadding),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.CardSpacing),
    ) {
        ProfileHeroCard(session = session, busy = busy)

        EntryCard(
            icon = Icons.Filled.LibraryBooks,
            title = stringResource(R.string.account_my_library),
            summary = stringResource(R.string.account_my_library_summary),
            onClick = onOpenFavorites,
        )
        EntryCard(
            icon = Icons.Filled.CollectionsBookmark,
            title = stringResource(R.string.account_booklists),
            summary = stringResource(R.string.account_booklists_summary),
            onClick = onOpenBooklists,
        )
        EntryCard(
            icon = Icons.Filled.ManageHistory,
            title = stringResource(R.string.account_history),
            summary = stringResource(R.string.account_history_summary),
            onClick = onOpenHistory,
        )
        EntryCard(
            icon = Icons.Filled.RateReview,
            title = stringResource(R.string.account_my_comments),
            summary = stringResource(R.string.account_my_comments_summary),
            onClick = onOpenMyComments,
        )
        EntryCard(
            icon = Icons.Filled.CloudDownload,
            title = stringResource(R.string.account_downloads),
            summary = stringResource(R.string.account_downloads_summary),
            onClick = onOpenDownloads,
        )

        Spacer(Modifier.height(AppSpacing.Md))
        TextButton(
            onClick = { confirmLogout = true },
            modifier = Modifier.align(Alignment.CenterHorizontally),
        ) {
            Icon(
                Icons.Filled.Logout,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.size(AppSpacing.Sm))
            Text(stringResource(R.string.settings_account_logout))
        }
    }

    if (confirmLogout) {
        ConfirmDialog(
            title = stringResource(R.string.account_logout_confirm_title),
            message = stringResource(R.string.account_logout_confirm_message),
            confirmText = stringResource(R.string.settings_account_logout),
            cancelText = stringResource(R.string.error_reports_cancel),
            dangerous = true,
            onConfirm = {
                confirmLogout = false
                onLogout()
            },
            onDismiss = { confirmLogout = false },
        )
    }
}

/** 资料 hero 卡：渐变底 + 首字母头像 + 昵称/邮箱 + 今日剩余下载 chip。 */
@Composable
private fun ProfileHeroCard(session: SessionSnapshot, busy: Boolean) {
    val isDark = MaterialTheme.colorScheme.background.luminanceCompat() < 0.5f
    Surface(
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(
            modifier = Modifier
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
            Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.Md)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // 首字母头像（原版 _Avatar 的等价实现）
                    val name = session.name.ifEmpty { session.email.ifEmpty { "?" } }
                    Surface(
                        color = MaterialTheme.colorScheme.primary,
                        shape = CircleShape,
                        modifier = Modifier.size(60.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = name.first().uppercase(),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                        }
                    }
                    Spacer(Modifier.size(AppSpacing.Lg))
                    Column {
                        Text(
                            text = session.name.ifEmpty { session.email },
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        )
                        if (session.email.isNotEmpty() && session.email != session.name) {
                            Text(
                                text = session.email,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                session.downloadsLeft?.let { left ->
                    Surface(
                        color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.14f),
                        shape = CircleShape,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (busy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                            Text(
                                text = stringResource(R.string.account_downloads_left, left),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 功能入口卡：圆形图标位 + 标题/说明 + 右箭头（原版 _EntryCard）。 */
@Composable
private fun EntryCard(
    icon: ImageVector,
    title: String,
    summary: String,
    onClick: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .clickable(onClick = onClick)
                .padding(horizontal = AppSpacing.CardPadding, vertical = AppSpacing.RowVertical),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.Lg),
        ) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = CircleShape,
                modifier = Modifier.size(44.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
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
}

/** 简化亮度计算（0–1），用于 hero 渐变在深浅主题下的透明度。 */
private fun androidx.compose.ui.graphics.Color.luminanceCompat(): Float =
    0.299f * red + 0.587f * green + 0.114f * blue
