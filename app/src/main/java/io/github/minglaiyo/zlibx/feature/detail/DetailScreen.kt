package io.github.minglaiyo.zlibx.feature.detail

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Comment
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.SubcomposeAsyncImage
import io.github.minglaiyo.zlibx.R
import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.NetworkKind
import io.github.minglaiyo.zlibx.core.designsystem.AppSizes
import io.github.minglaiyo.zlibx.core.designsystem.AppSpacing
import io.github.minglaiyo.zlibx.core.designsystem.components.AppTopBar
import io.github.minglaiyo.zlibx.core.designsystem.components.EmptyState
import io.github.minglaiyo.zlibx.core.designsystem.components.ErrorState
import io.github.minglaiyo.zlibx.core.designsystem.components.ExpandableSection
import io.github.minglaiyo.zlibx.core.designsystem.components.LoadingState
import io.github.minglaiyo.zlibx.core.designsystem.pressScale
import io.github.minglaiyo.zlibx.core.designsystem.rememberCoverSeedColor
import io.github.minglaiyo.zlibx.core.designsystem.rememberSeedColorScheme
import io.github.minglaiyo.zlibx.core.ui.BookCover
import io.github.minglaiyo.zlibx.core.ui.CoverUrl
import io.github.minglaiyo.zlibx.core.ui.coverSharedKey
import io.github.minglaiyo.zlibx.feature.booklist.AddToBooklistDialog
import io.github.minglaiyo.zlibx.feature.detail.domain.BookDetail
import io.github.minglaiyo.zlibx.feature.detail.ui.DetailStatus
import io.github.minglaiyo.zlibx.feature.detail.ui.DetailViewModel
import io.github.minglaiyo.zlibx.feature.download.data.DownloadEntity
import io.github.minglaiyo.zlibx.feature.search.data.EapiBookJson
import kotlinx.coroutines.launch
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

private fun BookDetail.ratingBadge(): String? =
    ratingInterest?.takeIf { it > 0 }?.let { "%.1f".format(Locale.US, it) }

/**
 * 书籍详情页（设计文档 §3.3）：标准返回栏 + 清晰信息层级的封面/书名/作者，
 * 下载使用主按钮、收藏使用图标切换；元数据分组、简介可折叠；下载开始后
 * 按钮区原地转为进度与任务操作，不跳转。
 *
 * 移除了旧版的整屏高斯模糊与 3D 拖拽旋转——它们与「内容优先、克制动效、
 * 首屏性能」的设计基线冲突。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(
    onBack: () -> Unit,
    onOpenSimilar: (bookId: String, hash: String, title: String) -> Unit = { _, _, _ -> },
    onOpenComments: (bookId: String, title: String) -> Unit = { _, _ -> },
    onOpenAuthor: (author: String) -> Unit = {},
    onOpenRelatedBooklists: (href: String) -> Unit = {},
    onSearchQuery: (query: String, field: String) -> Unit = { _, _ -> },
    onSearchCategory: (category: String) -> Unit = {},
    onReadOnline: (url: String, title: String) -> Unit = { _, _ -> },
    viewModel: DetailViewModel = hiltViewModel(),
) {
    val status by viewModel.status.collectAsStateWithLifecycle()
    val downloadState by viewModel.downloadState.collectAsStateWithLifecycle()
    val isFavorited by viewModel.isFavorited.collectAsStateWithLifecycle()
    val existingFile by viewModel.existingFile.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val detailScope = rememberCoroutineScope()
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
    val needLoginText = stringResource(R.string.booklist_need_login)
    LaunchedEffect(favoriteMessage) {
        val message = favoriteMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.consumeFavoriteMessage()
    }
    val notifPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }

    // 封面取色：种子色生成局部 ColorScheme 包内容区（顶栏/对话框保持
    // 原主题）；取色失败或灰度封面时 seed 为 null，即原主题。
    val coverSeed by rememberCoverSeedColor((status as? DetailStatus.Success)?.book?.cover)
    val seedColorScheme = rememberSeedColorScheme(coverSeed)

    var showFolderDialog by remember { mutableStateOf(false) }
    var showAddBooklist by remember { mutableStateOf(false) }
    var hdCover by remember { mutableStateOf<String?>(null) }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            AppTopBar(
                title = stringResource(R.string.detail_title),
                onBack = onBack,
                actions = {
                    IconButton(
                        onClick = viewModel::toggleFavorite,
                        enabled = status is DetailStatus.Success,
                    ) {
                        Icon(
                            if (isFavorited) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                            contentDescription = stringResource(R.string.detail_add_favorite),
                            tint = if (isFavorited) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (val s = status) {
                is DetailStatus.Loading -> LoadingState(rows = 3)

                is DetailStatus.Success -> MaterialTheme(colorScheme = seedColorScheme) {
                    DetailBody(
                        book = s.book,
                        downloadState = downloadState,
                        isFavorited = isFavorited,
                        onFavorite = viewModel::toggleFavorite,
                        onDownload = {
                            if (Build.VERSION.SDK_INT >= 33) {
                                notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                            viewModel.startDownload()
                        },
                        onDownloadToFolder = { showFolderDialog = true },
                        onRemove = viewModel::removeDownload,
                        onOpenFile = { uri -> openContent(context, uri) },
                        onOpenSimilar = onOpenSimilar,
                        onOpenComments = onOpenComments,
                        onOpenAuthor = onOpenAuthor,
                        onOpenRelatedBooklists = onOpenRelatedBooklists,
                        onSearchQuery = onSearchQuery,
                        onSearchCategory = onSearchCategory,
                        onReadOnline = onReadOnline,
                        onLongPressCover = { hdCover = it },
                        onAddBooklist = { showAddBooklist = true },
                    )
                }

                is DetailStatus.Failure -> ErrorBody(error = s.error, onRetry = viewModel::load)
            }
        }
    }

    if (showFolderDialog) {
        FolderDialog(
            onDismiss = { showFolderDialog = false },
            onConfirm = { folder ->
                showFolderDialog = false
                viewModel.downloadToFolder(folder)
            },
        )
    }
    if (showAddBooklist) {
        val bookId = (status as? DetailStatus.Success)?.book?.id.orEmpty()
        AddToBooklistDialog(
            bookId = bookId,
            onDismiss = { showAddBooklist = false },
            onNeedLogin = {
                showAddBooklist = false
                detailScope.launch { snackbarHostState.showSnackbar(needLoginText) }
            },
        )
    }
    existingFile?.let { uri ->
        AlertDialog(
            onDismissRequest = viewModel::dismissExistingFile,
            title = { Text(stringResource(R.string.detail_file_exists_title)) },
            text = { Text(stringResource(R.string.detail_file_exists_body)) },
            confirmButton = {
                TextButton(onClick = {
                    openContent(context, Uri.parse(uri))
                    viewModel.dismissExistingFile()
                }) { Text(stringResource(R.string.detail_file_exists_open)) }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.redownloadAfterExisting() }) {
                    Text(stringResource(R.string.detail_file_exists_redownload))
                }
            },
        )
    }
    hdCover?.let { cover ->
        HdCoverDialog(cover = cover, onDismiss = { hdCover = null })
    }
}

@Composable
private fun DetailBody(
    book: BookDetail,
    downloadState: DownloadEntity?,
    isFavorited: Boolean,
    onFavorite: () -> Unit,
    onDownload: () -> Unit,
    onDownloadToFolder: () -> Unit,
    onRemove: () -> Unit,
    onOpenFile: (android.net.Uri) -> Unit,
    onOpenSimilar: (bookId: String, hash: String, title: String) -> Unit,
    onOpenComments: (bookId: String, title: String) -> Unit,
    onOpenAuthor: (author: String) -> Unit,
    onOpenRelatedBooklists: (href: String) -> Unit,
    onSearchQuery: (query: String, field: String) -> Unit,
    onSearchCategory: (category: String) -> Unit,
    onReadOnline: (url: String, title: String) -> Unit,
    onLongPressCover: (String) -> Unit,
    onAddBooklist: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        // 封面 + 标题 + 作者 + 来源：大圆角 tonal 卡片，清晰层级，不铺满装饰背景。
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = MaterialTheme.shapes.large,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AppSpacing.ScreenHorizontal, vertical = AppSpacing.Md),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(AppSpacing.Lg),
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.Lg),
            ) {
            Box {
                BookCover(
                    coverUrl = book.cover,
                    extension = book.extension,
                    contentDescription = stringResource(R.string.detail_title),
                    widthDp = 800,
                    modifier = Modifier
                        .size(width = AppSizes.DetailCoverWidth, height = AppSizes.DetailCoverHeight)
                        .clip(MaterialTheme.shapes.medium)
                        .clickable(enabled = !book.cover.isNullOrBlank()) {
                            book.cover?.let(onLongPressCover)
                        },
                    contentScale = ContentScale.Crop,
                    sharedKey = coverSharedKey(book.id),
                )
                val rating = book.ratingBadge()
                if (rating != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.9f),
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(AppSpacing.Xs),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = AppSpacing.Sm, vertical = 3.dp),
                        ) {
                            Icon(
                                Icons.Filled.Star,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.inversePrimary,
                                modifier = Modifier.size(13.dp),
                            )
                            Spacer(Modifier.width(3.dp))
                            Text(rating, style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.inverseOnSurface)
                        }
                    }
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppSpacing.Sm)) {
                Text(
                    book.title,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
                book.author?.takeIf { it.isNotBlank() }?.let { author ->
                    Text(
                        text = author,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable { onOpenAuthor(author) },
                    )
                }
                book.publisher?.takeIf { it.isNotBlank() }?.let { pub ->
                    Text(
                        text = pub,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.clickable { onSearchQuery(pub, "publisher") },
                    )
                }
            }
        }
        }

        Column(
            Modifier.padding(horizontal = AppSpacing.ScreenHorizontal, vertical = AppSpacing.Md),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.Sm),
        ) {
            // 标签行：格式 / 大小 / 年份 / 分类（分类可点 → 分类搜索）
            val tags = buildList {
                book.extension?.let { add(Tag(it.uppercase(Locale.ROOT), null)) }
                (book.filesizeString ?: book.filesizeBytes?.let(EapiBookJson::formatFileSize))
                    ?.let { add(Tag(it, null)) }
                book.year?.takeIf { it != 0 }?.let { add(Tag(it.toString(), null)) }
                book.categories.forEach { add(Tag(it, it)) }
            }
            if (tags.isNotEmpty()) {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.Sm),
                ) {
                    tags.forEach { tag ->
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(AppRadiusSmall),
                            modifier = Modifier.clickable(enabled = tag.category != null) {
                                tag.category?.let(onSearchCategory)
                            },
                        ) {
                            Text(
                                text = tag.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (tag.category != null) {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
                                },
                                modifier = Modifier.padding(horizontal = AppSpacing.Sm, vertical = AppSpacing.Xs),
                            )
                        }
                    }
                }
            }

            // 快捷行：相似 / 关联书单 / 加入书单 / 评论
            if (book.hash?.isNotBlank() == true) {
                ActionTile(Icons.Filled.AutoStories, stringResource(R.string.detail_similar)) {
                    onOpenSimilar(book.id, book.hash!!, book.title)
                }
            }
            if (book.href?.isNotBlank() == true) {
                ActionTile(Icons.Filled.LibraryBooks, stringResource(R.string.detail_related_booklists)) {
                    onOpenRelatedBooklists(book.href!!)
                }
            }
            ActionTile(Icons.Filled.LibraryBooks, stringResource(R.string.detail_add_booklist), onAddBooklist)
            ActionTile(Icons.Filled.Comment, stringResource(R.string.detail_comments)) {
                onOpenComments(book.id, book.title)
            }

            // 简介：可折叠区块，展开状态带高度 + 淡入淡出过渡。
            book.description?.takeIf { it.isNotBlank() }?.let { description ->
                ExpandableDescription(text = description)
            }

            // 出版信息：可折叠区块，避免首屏塞满字段。
            InfoSection(book = book, onSearchQuery = onSearchQuery)
            Spacer(Modifier.height(AppSpacing.Lg))
        }

        BottomActionBar(
            book = book,
            downloadState = downloadState,
            isFavorited = isFavorited,
            onFavorite = onFavorite,
            onDownload = onDownload,
            onDownloadToFolder = onDownloadToFolder,
            onRemove = onRemove,
            onOpenFile = onOpenFile,
            onReadOnline = { book.readOnlineUrl?.let { onReadOnline(it, book.title) } },
        )
    }
}

@Composable
private fun BottomActionBar(
    book: BookDetail,
    downloadState: DownloadEntity?,
    isFavorited: Boolean,
    onFavorite: () -> Unit,
    onDownload: () -> Unit,
    onDownloadToFolder: () -> Unit,
    onRemove: () -> Unit,
    onOpenFile: (android.net.Uri) -> Unit,
    onReadOnline: () -> Unit,
) {
    val hasRead = book.readOnlineUrl?.isNotBlank() == true
    Surface(
        tonalElevation = 2.dp,
        shadowElevation = 6.dp,
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = AppSpacing.Lg, vertical = AppSpacing.Md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilledTonalIconButton(onClick = onFavorite) {
                Icon(
                    if (isFavorited) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                    contentDescription = stringResource(R.string.detail_add_favorite),
                    tint = if (isFavorited) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(AppSpacing.Sm))
            Box(Modifier.weight(1f)) {
                when {
                    downloadState?.state == DownloadEntity.STATE_COMPLETED -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Button(
                                onClick = {
                                    downloadState.contentUri?.let { onOpenFile(Uri.parse(it)) }
                                },
                                modifier = Modifier.weight(1f),
                            ) { Text(stringResource(R.string.detail_open_file)) }
                            Spacer(Modifier.width(AppSpacing.Sm))
                            FilledTonalIconButton(onClick = onRemove) {
                                Icon(
                                    Icons.Filled.Delete,
                                    contentDescription = stringResource(R.string.detail_remove_download),
                                )
                            }
                        }
                    }
                    downloadState?.state == DownloadEntity.STATE_RUNNING ||
                        downloadState?.state == DownloadEntity.STATE_QUEUED -> {
                        Column {
                            val total = downloadState.totalBytes
                            val percent = if (total > 0) (downloadState.receivedBytes * 100 / total).toInt() else null
                            Text(
                                percent?.let { stringResource(R.string.download_progress_percent, it) }
                                    ?: stringResource(R.string.download_progress_running),
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Spacer(Modifier.height(AppSpacing.Xs))
                            LinearProgressIndicator(
                                progress = { percent?.div(100f) ?: 0f },
                                modifier = Modifier.fillMaxWidth().height(6.dp),
                            )
                        }
                    }
                    downloadState?.state == DownloadEntity.STATE_FAILED -> {
                        Button(onClick = onDownload, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.download_retry))
                        }
                    }
                    else -> {
                        Button(
                            onClick = onDownload,
                            modifier = Modifier
                                .fillMaxWidth()
                                .pointerInput(Unit) {
                                    detectTapGestures(onLongPress = { onDownloadToFolder() })
                                },
                        ) { Text(stringResource(R.string.detail_download)) }
                    }
                }
            }
            if (hasRead) {
                Spacer(Modifier.width(AppSpacing.Sm))
                OutlinedButton(onClick = onReadOnline) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(AppSpacing.Xs))
                    Text(stringResource(R.string.detail_read_online))
                }
            }
        }
    }
}

/** 长按下载指定子文件夹对话框。 */
@Composable
private fun FolderDialog(onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.detail_custom_folder)) },
        text = {
            Column {
                androidx.compose.material3.OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = { Text(stringResource(R.string.detail_custom_folder_hint)) },
                    singleLine = true,
                )
                Spacer(Modifier.height(AppSpacing.Sm))
                val preview = text.trim().trim('/').takeIf { it.isNotBlank() }
                Text(
                    stringResource(R.string.detail_custom_folder_preview, preview ?: ""),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(text.trim()) }) { Text(stringResource(R.string.detail_download)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.history_cancel)) }
        },
    )
}

/** 高清大图查看器（点任意处关闭）。 */
@Composable
private fun HdCoverDialog(cover: String, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Box(
            Modifier.fillMaxWidth().height(460.dp).background(androidx.compose.ui.graphics.Color.Black)
                .clickable { onDismiss() },
            Alignment.Center,
        ) {
            SubcomposeAsyncImage(
                model = CoverUrl.atWidth(cover, 800),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                loading = { CircularProgressIndicator() },
                error = { Text("—") },
            )
        }
    }
}

private data class Tag(val label: String, val category: String?)

@Composable
private fun ExpandableDescription(text: String) {
    var expanded by remember(text) { mutableStateOf(false) }
    ExpandableSection(
        expanded = expanded,
        onToggle = { expanded = !expanded },
        title = stringResource(R.string.detail_section_description),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(bottom = AppSpacing.Sm),
        )
    }
}

@Composable
private fun InfoSection(
    book: BookDetail,
    onSearchQuery: (query: String, field: String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    ExpandableSection(
        expanded = expanded,
        onToggle = { expanded = !expanded },
        title = stringResource(R.string.detail_section_info),
    ) {
        Column(Modifier.padding(bottom = AppSpacing.Sm)) {
            InfoRow(R.string.detail_info_format, book.extension?.uppercase(Locale.ROOT))
            InfoRow(R.string.detail_info_size, book.filesizeString)
            InfoRow(R.string.detail_info_pages, book.pages?.toString())
            InfoRow(R.string.detail_info_series, book.series)
            book.publisher?.takeIf { it.isNotBlank() }?.let { pub ->
                ClickableInfoRow(R.string.detail_info_publisher, pub) { onSearchQuery(pub, "publisher") }
            }
            InfoRow(R.string.detail_info_year, book.year?.toString())
            InfoRow(R.string.detail_info_language, book.language)
            InfoRow(R.string.detail_info_isbn10, book.isbn10)
            InfoRow(R.string.detail_info_isbn13, book.isbn13)
            if (book.categories.isNotEmpty()) {
                InfoRow(R.string.detail_info_categories, book.categories.joinToString(" / "))
            }
        }
    }
}

@Composable
private fun ActionTile(icon: ImageVector, label: String, onClick: () -> Unit) {
    val interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .pressScale(interactionSource),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onClick,
                )
                .padding(horizontal = 14.dp, vertical = 14.dp),
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(
                label,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f).padding(start = AppSpacing.Md),
            )
            Text(
                stringResource(R.string.detail_open),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Icon(
                Icons.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun InfoRow(labelRes: Int, value: String?) {
    if (value.isNullOrBlank()) return
    Row(Modifier.fillMaxWidth().padding(vertical = AppSpacing.Sm)) {
        Text(
            stringResource(labelRes),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(72.dp),
        )
        Text(value, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ClickableInfoRow(labelRes: Int, value: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onClick() }.padding(vertical = AppSpacing.Sm)) {
        Text(
            stringResource(labelRes),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(72.dp),
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ErrorBody(error: AppError?, onRetry: () -> Unit) {
    ErrorState(
        message = stringResource(errorMessageRes(error)),
        retryText = stringResource(R.string.search_retry),
        onRetry = onRetry,
    )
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

private val AppRadiusSmall = 8.dp
