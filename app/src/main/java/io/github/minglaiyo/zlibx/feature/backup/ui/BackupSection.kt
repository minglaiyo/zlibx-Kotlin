package io.github.minglaiyo.zlibx.feature.backup.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.minglaiyo.zlibx.R
import io.github.minglaiyo.zlibx.core.backup.BackupCrypto
import io.github.minglaiyo.zlibx.core.backup.BackupSummary
import io.github.minglaiyo.zlibx.core.designsystem.AppSpacing
import io.github.minglaiyo.zlibx.feature.backup.BackupErrorKind
import io.github.minglaiyo.zlibx.feature.backup.BackupPreview
import io.github.minglaiyo.zlibx.feature.backup.BackupResult
import io.github.minglaiyo.zlibx.feature.backup.BackupViewModel
import java.text.DateFormat
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Date

/**
 * 设置页的「备份与恢复」区块。
 *
 * 交互刻意分成两步：导出先设口令再选文件；导入先选文件、输口令，
 * **解密成功后才弹确认框**——口令错误不会写任何本机数据，确认框里
 * 能看到备份时间、包含的条数与账号，避免误覆盖。
 */
@Composable
fun BackupSection(
    modifier: Modifier = Modifier,
    viewModel: BackupViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var pending by remember { mutableStateOf<PendingBackupAction?>(null) }

    // SAF：不申请存储权限，文件位置由用户在系统选择器里决定。
    val createDocument = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        if (uri != null) pending = PendingBackupAction.Export(uri)
    }
    val openDocument = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) pending = PendingBackupAction.Import(uri)
    }

    Column(modifier = modifier) {
        BackupRow(
            title = stringResource(R.string.settings_backup_export),
            summary = stringResource(R.string.settings_backup_export_summary),
            enabled = !state.busy,
            onClick = { createDocument.launch(defaultBackupFileName()) },
        )
        HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
            modifier = Modifier.padding(horizontal = AppSpacing.CardPadding, vertical = 4.dp),
        )
        BackupRow(
            title = stringResource(R.string.settings_backup_import),
            summary = stringResource(R.string.settings_backup_import_summary),
            enabled = !state.busy,
            onClick = { openDocument.launch(arrayOf("*/*")) },
        )
        HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
            modifier = Modifier.padding(horizontal = AppSpacing.CardPadding, vertical = 4.dp),
        )
        Text(
            text = stringResource(R.string.settings_backup_encryption_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = AppSpacing.CardPadding, vertical = AppSpacing.Sm),
        )
        if (state.busy) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = AppSpacing.CardPadding, vertical = AppSpacing.Sm),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.Sm),
            ) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Text(
                    text = stringResource(R.string.settings_backup_working),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    when (val action = pending) {
        is PendingBackupAction.Export -> BackupPasswordDialog(
            title = stringResource(R.string.settings_backup_password_set),
            confirmLabel = stringResource(R.string.settings_backup_export_action),
            requireConfirmation = true,
            onDismiss = { pending = null },
            onConfirm = { password ->
                pending = null
                viewModel.export(action.uri, password)
            },
        )

        is PendingBackupAction.Import -> BackupPasswordDialog(
            title = stringResource(R.string.settings_backup_password_input),
            confirmLabel = stringResource(R.string.settings_backup_decrypt_action),
            requireConfirmation = false,
            onDismiss = { pending = null },
            onConfirm = { password ->
                pending = null
                viewModel.inspect(action.uri, password)
            },
        )

        null -> Unit
    }

    state.preview?.let { preview ->
        BackupRestoreDialog(
            preview = preview,
            onDismiss = viewModel::dismissPreview,
            onConfirm = viewModel::restore,
        )
    }

    state.result?.let { result ->
        BackupResultDialog(result = result, onDismiss = viewModel::consumeResult)
    }
}

private sealed interface PendingBackupAction {
    data class Export(val uri: android.net.Uri) : PendingBackupAction
    data class Import(val uri: android.net.Uri) : PendingBackupAction
}

@Composable
private fun BackupRow(
    title: String,
    summary: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = AppSpacing.CardPadding, vertical = AppSpacing.RowVertical),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = if (enabled) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
            },
        )
        Text(
            text = summary,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (enabled) 1f else 0.5f),
        )
    }
}

@Composable
private fun BackupPasswordDialog(
    title: String,
    confirmLabel: String,
    requireConfirmation: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (CharArray) -> Unit,
) {
    var password by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }

    val minLength = if (requireConfirmation) BackupCrypto.MIN_PASSWORD_LENGTH else 1
    val tooShort = password.isNotEmpty() && password.length < minLength
    val mismatch = requireConfirmation && confirmation.isNotEmpty() && confirmation != password
    val valid = password.length >= minLength && (!requireConfirmation || confirmation == password)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.Sm)) {
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(R.string.settings_backup_password)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (requireConfirmation) {
                    OutlinedTextField(
                        value = confirmation,
                        onValueChange = { confirmation = it },
                        label = { Text(stringResource(R.string.settings_backup_password_confirm)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (tooShort) {
                    Text(
                        text = stringResource(
                            R.string.settings_backup_password_too_short,
                            minLength,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (mismatch) {
                    Text(
                        text = stringResource(R.string.settings_backup_password_mismatch),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (requireConfirmation) {
                    Text(
                        text = stringResource(R.string.settings_backup_password_warning),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(password.toCharArray()) },
                enabled = valid,
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.settings_backup_cancel))
            }
        },
    )
}

@Composable
private fun BackupRestoreDialog(
    preview: BackupPreview,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_backup_restore_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.Sm)) {
                Text(
                    text = stringResource(
                        R.string.settings_backup_created_at,
                        formatTimestamp(preview.createdAt),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (preview.appVersionName.isNotBlank()) {
                    Text(
                        text = stringResource(
                            R.string.settings_backup_app_version,
                            preview.appVersionName,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = summaryText(preview.summary),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = if (preview.summary.accountCount == 0) {
                        stringResource(R.string.settings_backup_no_account)
                    } else {
                        stringResource(
                            R.string.settings_backup_accounts,
                            preview.summary.accountCount,
                            preview.summary.accountEmails.joinToString("、").ifBlank { "—" },
                        )
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = stringResource(R.string.settings_backup_restore_warning),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.settings_backup_restore_action))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.settings_backup_cancel))
            }
        },
    )
}

@Composable
private fun BackupResultDialog(result: BackupResult, onDismiss: () -> Unit) {
    val title: String
    val message: String
    when (result) {
        is BackupResult.Exported -> {
            title = stringResource(R.string.settings_backup_exported_title)
            message = stringResource(
                R.string.settings_backup_exported,
                result.summary.preferenceCount,
                result.summary.historyCount,
                result.summary.favoriteCount,
                result.summary.downloadCount,
            )
        }

        is BackupResult.Restored -> {
            title = stringResource(R.string.settings_backup_restored_title)
            message = stringResource(
                R.string.settings_backup_restored,
                result.summary.preferenceCount,
                result.summary.historyCount,
                result.summary.favoriteCount,
                result.summary.downloadCount,
            )
        }

        is BackupResult.Failed -> {
            title = stringResource(R.string.settings_backup_failed_title)
            message = when (result.kind) {
                BackupErrorKind.WRONG_PASSWORD -> stringResource(R.string.settings_backup_error_password)
                BackupErrorKind.UNSUPPORTED_FORMAT -> stringResource(R.string.settings_backup_error_format)
                BackupErrorKind.IO -> stringResource(R.string.settings_backup_error_io)
                BackupErrorKind.UNKNOWN -> stringResource(R.string.settings_backup_error_unknown)
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message, style = MaterialTheme.typography.bodyMedium) },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.settings_backup_close))
            }
        },
    )
}

@Composable
private fun summaryText(summary: BackupSummary): String = stringResource(
    R.string.settings_backup_contains,
    summary.preferenceCount,
    summary.historyCount,
    summary.favoriteCount,
    summary.downloadCount,
)

private fun formatTimestamp(epochMillis: Long): String {
    if (epochMillis <= 0L) return "—"
    return runCatching {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
            .format(Date(epochMillis))
    }.getOrDefault("—")
}

private fun defaultBackupFileName(): String {
    val stamp = DateTimeFormatter.ofPattern("yyyyMMdd-HHmm").format(LocalDateTime.now())
    return "zlibx-backup-$stamp.zlbx"
}
