package io.github.minglaiyo.zlibx.feature.detail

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.minglaiyo.zlibx.R
import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.NetworkKind
import io.github.minglaiyo.zlibx.feature.detail.domain.BookDetail
import io.github.minglaiyo.zlibx.feature.detail.ui.DetailStatus
import io.github.minglaiyo.zlibx.feature.detail.ui.DetailViewModel
import io.github.minglaiyo.zlibx.feature.search.data.EapiBookJson
import java.util.Locale

/**
 * 书籍详情页（阶段 3 第一块）。对照 Flutter 版 detail 页的信息层级：
 * 封面/格式位 + 标题 + 作者 + 元信息行 + 描述 + 出版信息表。
 *
 * - 封面沿用搜索页的占位格（不引 Coil，见 SearchScreen 注释）。
 * - 「下载」按钮是占位：下载引擎（前台服务/断点续传/MediaStore）是
 *   阶段 3 的下一块，按钮先置灰并提示，不假装可用。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(
    onBack: () -> Unit,
    viewModel: DetailViewModel = hiltViewModel(),
) {
    val status by viewModel.status.collectAsStateWithLifecycle()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.detail_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    }
                },
            )
        },
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            when (val s = status) {
                is DetailStatus.Loading -> Box(
                    Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) { CircularProgressIndicator() }

                is DetailStatus.Success -> DetailBody(s.book)
                is DetailStatus.Failure -> ErrorBody(
                    error = s.error,
                    onRetry = viewModel::load,
                )
            }
        }
    }
}

@Composable
private fun DetailBody(book: BookDetail) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.size(width = 96.dp, height = 144.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = book.extension?.uppercase(Locale.ROOT) ?: "—",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleLarge,
                )
                book.author?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val meta = listOfNotNull(
                    book.publisher,
                    book.year?.toString(),
                    book.language,
                    book.filesizeString ?: book.filesizeBytes?.let(EapiBookJson::formatFileSize),
                ).joinToString(" · ")
                if (meta.isNotEmpty()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = {},
                enabled = false,
                modifier = Modifier.weight(1f),
            ) {
                Text(stringResource(R.string.detail_download_coming))
            }
            OutlinedButton(
                onClick = {},
                enabled = book.readOnlineUrl != null,
                modifier = Modifier.weight(1f),
            ) {
                Text(stringResource(R.string.detail_read_online))
            }
        }

        book.description?.let {
            SectionTitle(R.string.detail_section_description)
            Text(it, style = MaterialTheme.typography.bodyMedium)
        }

        SectionTitle(R.string.detail_section_info)
        InfoRow(R.string.detail_info_format, book.extension?.uppercase(Locale.ROOT))
        InfoRow(R.string.detail_info_size, book.filesizeString)
        InfoRow(R.string.detail_info_pages, book.pages?.toString())
        InfoRow(R.string.detail_info_series, book.series)
        InfoRow(R.string.detail_info_edition, book.edition)
        InfoRow(R.string.detail_info_publisher, book.publisher)
        InfoRow(R.string.detail_info_year, book.year?.toString())
        InfoRow(R.string.detail_info_language, book.language)
        InfoRow(R.string.detail_info_isbn10, book.isbn10)
        InfoRow(R.string.detail_info_isbn13, book.isbn13)
        if (book.categories.isNotEmpty()) {
            InfoRow(R.string.detail_info_categories, book.categories.joinToString(" / "))
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun SectionTitle(res: Int) {
    Text(
        text = stringResource(res),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun InfoRow(labelRes: Int, value: String?) {
    if (value.isNullOrBlank()) return
    Column {
        Row(Modifier.fillMaxWidth()) {
            Text(
                text = stringResource(labelRes),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(72.dp),
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHighest)
    }
}

@Composable
private fun ErrorBody(error: AppError?, onRetry: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = stringResource(errorMessageRes(error)),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        Button(onClick = onRetry) {
            Text(stringResource(R.string.search_retry))
        }
    }
}

private fun errorMessageRes(error: AppError?): Int = when (error) {
    is AppError.Network -> when (error.kind) {
        NetworkKind.TIMEOUT -> R.string.search_error_timeout
        NetworkKind.NO_ROUTE -> R.string.search_error_dns
        NetworkKind.IO -> R.string.search_error_connect
        NetworkKind.SERVER, NetworkKind.RATE_LIMITED -> R.string.search_error_server
        else -> R.string.search_error_generic
    }
    is AppError.Auth -> R.string.search_error_challenge
    is AppError.Parse -> R.string.search_error_parse
    else -> R.string.search_error_generic
}
