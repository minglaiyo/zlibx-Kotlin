package io.github.minglaiyo.zlibx.feature.detail

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import coil.compose.SubcomposeAsyncImage
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.minglaiyo.zlibx.R
import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.NetworkKind
import io.github.minglaiyo.zlibx.core.ui.CoverUrl
import io.github.minglaiyo.zlibx.feature.detail.domain.BookDetail
import io.github.minglaiyo.zlibx.feature.detail.ui.DetailStatus
import io.github.minglaiyo.zlibx.feature.detail.ui.DetailViewModel
import io.github.minglaiyo.zlibx.feature.download.data.DownloadEntity
import io.github.minglaiyo.zlibx.feature.search.data.EapiBookJson
import java.util.Locale

/** 用系统查看器打开已发布的文件（MediaStore 的 content:// 有读授权）。 */
private fun openContent(context: android.content.Context, uri: Uri) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, context.contentResolver.getType(uri))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
        )
    }
}

/** 评分徽章文案：interestScore 有值才显（原版 hero 星标药丸语义）。 */
private fun BookDetail.ratingBadge(): String? =
    ratingInterest?.takeIf { it > 0 }?.let { "%.1f".format(Locale.US, it) }

/**
 * 书籍详情页（阶段 3 第一块）。对照 Flutter 版 detail 页的信息层级：
 * 封面/格式位 + 标题 + 作者 + 元信息行 + 描述 + 出版信息表。
 *
 * - 封面用 Coil 加载 800 档大图（对照 Flutter 版详情页），加载中/
 *   失败回落格式占位格。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(
    onBack: () -> Unit,
    onOpenSimilar: (bookId: String, hash: String, title: String) -> Unit = { _, _, _ -> },
    viewModel: DetailViewModel = hiltViewModel(),
) {
    val status by viewModel.status.collectAsStateWithLifecycle()
    val downloadState by viewModel.downloadState.collectAsStateWithLifecycle()
    val isFavorited by viewModel.isFavorited.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    // 收藏反馈文案在组合态解析（避免 LocalContext 读资源的 lint 错误）。
    // 失败时把服务端原文一并带上（探针：区分 Please login / Invalid
    // credentials / 其他拒绝原因）。
    val favoriteMessageRes by viewModel.favoriteMessage.collectAsStateWithLifecycle()
    val favoriteMessage = favoriteMessageRes?.let { m ->
        buildString {
            append(stringResource(m.res))
            if (!m.serverMessage.isNullOrBlank()) {
                append("：")
                append(m.serverMessage)
            }
        }
    }
    LaunchedEffect(favoriteMessage) {
        val message = favoriteMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.consumeFavoriteMessage()
    }
    // POST_NOTIFICATIONS 是 33+ 的运行时权限：下载进度通知需要它，
    // 拒绝也不影响下载本身（只是没有通知条）。
    val notifPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }
    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.detail_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    }
                },
                actions = {
                    // 收藏心形：服务端 saved/unsave，乐观切换（原版 hero）。
                    IconButton(
                        onClick = viewModel::toggleFavorite,
                        enabled = status is DetailStatus.Success,
                    ) {
                        Icon(
                            if (isFavorited) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                            contentDescription = null,
                            tint = if (isFavorited) {
                                Color(0xFFE91E63)
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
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

                is DetailStatus.Success -> DetailBody(
                    book = s.book,
                    downloadState = downloadState,
                    onDownload = {
                        if (Build.VERSION.SDK_INT >= 33) {
                            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        viewModel.startDownload()
                    },
                    onRemove = viewModel::removeDownload,
                    onOpenFile = { uri -> openContent(context, uri) },
                    onOpenSimilar = onOpenSimilar,
                )
                is DetailStatus.Failure -> ErrorBody(
                    error = s.error,
                    onRetry = viewModel::load,
                )
            }
        }
    }
}

@Composable
private fun DetailBody(
    book: BookDetail,
    downloadState: DownloadEntity?,
    onDownload: () -> Unit,
    onRemove: () -> Unit,
    onOpenFile: (android.net.Uri) -> Unit,
    onOpenSimilar: (bookId: String, hash: String, title: String) -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            // 详情大图走 800 档（对照 Flutter 版详情页）；加载中/失败
            // 回落格式占位格。cover-not-exists 占位链接已在 CoverUrl
            // 里折算成 null，不会伪装成真封面。封面右下角评分徽章
            // （原版 hero 的 interestScore 星标药丸）。
            val coverModel = CoverUrl.atWidth(book.cover, 800)
            Box(modifier = Modifier.size(width = 96.dp, height = 144.dp)) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.matchParentSize(),
                ) {
                    if (coverModel == null) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = book.extension?.uppercase(Locale.ROOT) ?: "—",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        SubcomposeAsyncImage(
                            model = coverModel,
                            contentDescription = null,
                            modifier = Modifier.matchParentSize(),
                            loading = {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = book.extension?.uppercase(Locale.ROOT) ?: "—",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            },
                            error = {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = book.extension?.uppercase(Locale.ROOT) ?: "—",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            },
                        )
                    }
                }
                book.ratingBadge()?.let { rating ->
                    Surface(
                        color = Color(0xCC1C1B1F),
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(4.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            Icon(
                                Icons.Filled.Star,
                                contentDescription = null,
                                tint = Color(0xFFFFD54F),
                                modifier = Modifier.size(12.dp),
                            )
                            Text(
                                text = rating,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                            )
                        }
                    }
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
            when {
                downloadState?.state == DownloadEntity.STATE_COMPLETED -> {
                    Button(
                        onClick = {
                            downloadState.contentUri?.let {
                                onOpenFile(android.net.Uri.parse(it))
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.detail_open_file)) }
                    OutlinedButton(onClick = onDownload, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.detail_download_again))
                    }
                }
                downloadState?.state == DownloadEntity.STATE_RUNNING ||
                    downloadState?.state == DownloadEntity.STATE_QUEUED -> {
                    Column(Modifier.weight(1f)) {
                        val total = downloadState.totalBytes
                        val received = downloadState.receivedBytes
                        val percent = if (total > 0) (received * 100 / total).toInt() else null
                        Text(
                            text = if (percent != null) {
                                stringResource(R.string.download_progress_percent, percent)
                            } else {
                                stringResource(R.string.download_progress_running)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        LinearProgressIndicator(
                            progress = { percent?.div(100f) ?: 0f },
                            modifier = Modifier.fillMaxWidth().height(6.dp),
                        )
                    }
                }
                downloadState?.state == DownloadEntity.STATE_FAILED -> {
                    Button(onClick = onDownload, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.download_retry))
                    }
                    Column(Modifier.weight(2f)) {
                        Text(
                            text = stringResource(R.string.download_notification_failed),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                        downloadState.error?.let {
                            Text(
                                text = it,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                else -> {
                    Button(onClick = onDownload, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.detail_download))
                    }
                    OutlinedButton(
                        onClick = {},
                        enabled = book.readOnlineUrl != null,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.detail_read_online))
                    }
                }
            }
        }

        // 标签行：格式（高亮）/大小/年份/分类，一行横滑不换行
        // （对照原版 BookInfoSection tags）。
        val tags = buildList {
            book.extension?.let { add(it.uppercase(Locale.ROOT) to true) }
            (book.filesizeString ?: book.filesizeBytes?.let(EapiBookJson::formatFileSize))
                ?.let { add(it to false) }
            book.year?.takeIf { it != 0 }?.let { add(it.toString() to false) }
            book.categories.forEach { add(it to false) }
        }
        if (tags.isNotEmpty()) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                tags.forEach { (label, highlight) ->
                    Surface(
                        color = if (highlight) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHighest
                        },
                        shape = RoundedCornerShape(6.dp),
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (highlight) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }

        // 快捷入口：相似书籍（有 hash 才显，对照原版 actionTiles）。
        if (!book.hash.isNullOrBlank()) {
            ActionTile(
                icon = { Icon(Icons.Filled.AutoStories, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                label = stringResource(R.string.detail_similar),
                onClick = { onOpenSimilar(book.id, book.hash!!, book.title) },
            )
        }

        book.description?.let {
            SectionTitle(R.string.detail_section_description)
            ExpandableDescription(text = it)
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

/** 简介 6 行展开收起（对照原版 BookDetailDescription _previewLines=6）。 */
@Composable
private fun ExpandableDescription(text: String) {
    var expanded by remember(text) { mutableStateOf(false) }
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        maxLines = if (expanded) Int.MAX_VALUE else 6,
        overflow = if (expanded) TextOverflow.Clip else TextOverflow.Ellipsis,
    )
    TextButton(onClick = { expanded = !expanded }) {
        Text(stringResource(if (expanded) R.string.detail_collapse else R.string.detail_expand))
    }
}

/** 快捷入口行（分隔线 + 图标行，对照原版 actionTile）。 */
@Composable
private fun ActionTile(
    icon: @Composable () -> Unit,
    label: String,
    onClick: () -> Unit,
) {
    Column {
        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHighest)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
        ) {
            icon()
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 12.dp),
            )
            IconButton(onClick = onClick) {
                Text(stringResource(R.string.detail_open), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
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
