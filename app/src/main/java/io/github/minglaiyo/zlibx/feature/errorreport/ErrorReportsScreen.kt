package io.github.minglaiyo.zlibx.feature.errorreport

import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.minglaiyo.zlibx.R
import io.github.minglaiyo.zlibx.core.designsystem.AppMotion
import io.github.minglaiyo.zlibx.core.designsystem.AppRadius
import io.github.minglaiyo.zlibx.core.designsystem.AppSpacing
import io.github.minglaiyo.zlibx.core.designsystem.components.AppTopBar
import io.github.minglaiyo.zlibx.core.designsystem.components.ConfirmDialog
import io.github.minglaiyo.zlibx.core.designsystem.components.EmptyState
import io.github.minglaiyo.zlibx.core.errorreport.ErrorReport
import io.github.minglaiyo.zlibx.core.errorreport.ErrorReportFormatter
import io.github.minglaiyo.zlibx.core.errorreport.ErrorSeverity

/**
 * 错误报告页（设置 → 错误报告）：展示本地保存的崩溃与非致命错误。
 *
 * - 每条报告按指纹合并，卡片显示出现次数与最近时间；
 * - 展开可查看堆栈、附加信息与崩溃前的操作轨迹（复制/分享时全部带出）；
 * - 支持单条复制/分享/删除与清空全部，便于用户把问题反馈给开发者。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ErrorReportsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ErrorReportsViewModel = hiltViewModel(),
) {
    val reports by viewModel.reports.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    var expandedId by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmClear by remember { mutableStateOf(false) }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        modifier = modifier,
        topBar = {
            AppTopBar(
                title = stringResource(R.string.error_reports_title),
                onBack = onBack,
                subtitle = stringResource(R.string.error_reports_count, reports.size),
            )
        },
    ) { innerPadding ->
        if (reports.isEmpty()) {
            EmptyState(
                title = stringResource(R.string.error_reports_empty_title),
                body = stringResource(R.string.error_reports_empty_body),
                icon = Icons.Filled.BugReport,
                modifier = Modifier.padding(innerPadding),
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = AppSpacing.ScreenHorizontal, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.CardSpacing),
                ) {
                    Button(
                        onClick = {
                            val text = ErrorReportFormatter.formatAll(reports)
                            if (text.isNotBlank()) {
                                clipboard.setText(AnnotatedString(text))
                                Toast.makeText(
                                    context,
                                    R.string.error_reports_copied,
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                        },
                        shape = RoundedCornerShape(AppRadius.Button),
                    ) {
                        Text(stringResource(R.string.error_reports_copy_all))
                    }
                    OutlinedButton(
                        onClick = { confirmClear = true },
                        shape = RoundedCornerShape(AppRadius.Button),
                    ) {
                        Text(
                            text = stringResource(R.string.error_reports_clear_all),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = AppSpacing.ScreenHorizontal,
                        end = AppSpacing.ScreenHorizontal,
                        top = 4.dp,
                        bottom = AppSpacing.Huge,
                    ),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.CardSpacing),
                ) {
                    items(reports, key = { it.id }) { report ->
                        ErrorReportCard(
                            report = report,
                            expanded = expandedId == report.id,
                            onToggle = {
                                expandedId = if (expandedId == report.id) null else report.id
                            },
                            onCopy = {
                                clipboard.setText(
                                    AnnotatedString(ErrorReportFormatter.format(report)),
                                )
                                Toast.makeText(
                                    context,
                                    R.string.error_reports_copied,
                                    Toast.LENGTH_SHORT,
                                ).show()
                            },
                            onShare = { shareReport(context, report) },
                            onDelete = {
                                if (expandedId == report.id) expandedId = null
                                viewModel.delete(report.id)
                            },
                        )
                    }
                }
            }
        }
    }

    if (confirmClear) {
        ConfirmDialog(
            title = stringResource(R.string.error_reports_clear_title),
            message = stringResource(R.string.error_reports_clear_message),
            confirmText = stringResource(R.string.error_reports_clear_confirm),
            onConfirm = {
                confirmClear = false
                expandedId = null
                viewModel.clear()
            },
            onDismiss = { confirmClear = false },
            cancelText = stringResource(R.string.error_reports_cancel),
            dangerous = true,
        )
    }
}

@Composable
private fun ErrorReportCard(
    report: ErrorReport,
    expanded: Boolean,
    onToggle: () -> Unit,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle)
                .padding(AppSpacing.CardPadding),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SeverityBadge(report.severity)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = report.category.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.weight(1f))
                if (report.occurrenceCount > 1) {
                    Text(
                        text = stringResource(
                            R.string.error_reports_occurrences,
                            report.occurrenceCount,
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = report.message.ifBlank { report.source.ifBlank { "(无摘要)" } },
                style = MaterialTheme.typography.bodyLarge,
                maxLines = if (expanded) Int.MAX_VALUE else 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = report.source.ifBlank { "?" },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = stringResource(
                        R.string.error_reports_last_time,
                        ErrorReportFormatter.formatShortTime(report.lastTimestamp),
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = fadeIn(tween(AppMotion.Standard)) +
                    expandVertically(tween(AppMotion.Expand.Enter)),
                exit = fadeOut(tween(AppMotion.Fast)) +
                    shrinkVertically(tween(AppMotion.Expand.Exit)),
            ) {
                Column(
                    modifier = Modifier.padding(top = AppSpacing.Md),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.Sm),
                ) {
                    Text(
                        text = stringResource(
                            R.string.error_reports_first_time,
                            ErrorReportFormatter.formatTime(report.timestamp),
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (report.extras.isNotEmpty()) {
                        SectionTitle(stringResource(R.string.error_reports_extras))
                        report.extras.forEach { (key, value) ->
                            SelectionContainer {
                                Text(
                                    text = "$key = $value",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    SectionTitle(stringResource(R.string.error_reports_breadcrumbs))
                    if (report.breadcrumbs.isEmpty()) {
                        Text(
                            text = stringResource(R.string.error_reports_empty_breadcrumbs),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            shape = RoundedCornerShape(AppRadius.Small),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            SelectionContainer {
                                Text(
                                    text = report.breadcrumbs.takeLast(20).joinToString("\n") { crumb ->
                                        "${ErrorReportFormatter.formatShortTime(crumb.timestamp)} " +
                                            "[${crumb.category}] ${crumb.message}"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(10.dp),
                                )
                            }
                        }
                    }
                    if (report.stackTrace.isNotBlank()) {
                        SectionTitle(stringResource(R.string.error_reports_stack))
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            shape = RoundedCornerShape(AppRadius.Small),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            SelectionContainer {
                                Text(
                                    text = report.stackTrace.take(8_000),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(10.dp),
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onCopy) {
                    Text(stringResource(R.string.error_reports_copy))
                }
                TextButton(onClick = onShare) {
                    Text(stringResource(R.string.error_reports_share))
                }
                TextButton(onClick = onDelete) {
                    Text(
                        text = stringResource(R.string.error_reports_delete),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

@Composable
private fun SeverityBadge(severity: ErrorSeverity) {
    val container = when (severity) {
        ErrorSeverity.FATAL -> MaterialTheme.colorScheme.error
        ErrorSeverity.ERROR -> MaterialTheme.colorScheme.errorContainer
        ErrorSeverity.WARNING -> MaterialTheme.colorScheme.tertiaryContainer
    }
    val content = when (severity) {
        ErrorSeverity.FATAL -> MaterialTheme.colorScheme.onError
        ErrorSeverity.ERROR -> MaterialTheme.colorScheme.onErrorContainer
        ErrorSeverity.WARNING -> MaterialTheme.colorScheme.onTertiaryContainer
    }
    Surface(color = container, shape = RoundedCornerShape(6.dp)) {
        Text(
            text = severity.label,
            style = MaterialTheme.typography.labelSmall,
            color = content,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

private fun shareReport(context: android.content.Context, report: ErrorReport) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, "zlibx 错误报告")
        putExtra(Intent.EXTRA_TEXT, ErrorReportFormatter.format(report))
    }
    val chooser = Intent.createChooser(intent, context.getString(R.string.error_reports_share_chooser))
    runCatching { context.startActivity(chooser) }
}
