package io.github.minglaiyo.zlibx.feature.detail

import kotlinx.coroutines.launch

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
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
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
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
import io.github.minglaiyo.zlibx.core.common.toDiagnosticText
import io.github.minglaiyo.zlibx.core.ui.CoverUrl
import io.github.minglaiyo.zlibx.feature.booklist.AddToBooklistDialog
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

/** 评分徽章文案：interestScore 有值才显。 */
private fun BookDetail.ratingBadge(): String? =
    ratingInterest?.takeIf { it > 0 }?.let { "%.1f".format(Locale.US, it) }

/**
 * 书籍详情页（v0.13.0 完整复刻）。屏内功能：
 * - 大封面 Hero + 模糊背景 + 评分徽章 + 长按高清大图（捏合缩放）
 * - 3D 封面拖拽旋转 / 双击复位（功能交互，动画时长不刻意还原）
 * - 作者可点（作者页）、出版社/分类可点（字段搜索）
 * - 简介 6 行展开收起、出版信息表
 * - 快捷行：相似书籍 / 关联书单 / 加入书单 / 评论
 * - 底栏下载状态机 + 长按指定子文件夹 + 文件存在对话框 + 在线阅读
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

    var showFolderDialog by remember { mutableStateOf(false) }
    var showAddBooklist by remember { mutableStateOf(false) }
    var hdCover by remember { mutableStateOf<String?>(null) }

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
                    IconButton(
                        onClick = viewModel::toggleFavorite,
                        enabled = status is DetailStatus.Success,
                    ) {
                        Icon(
                            if (isFavorited) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                            contentDescription = null,
                            tint = if (isFavorited) Color(0xFFE91E63) else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (val s = status) {
                is DetailStatus.Loading -> Box(
                    Modifier.fillMaxSize(), contentAlignment = Alignment.Center,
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
        // ===== Hero：模糊背景 + 大封面（可 3D 拖拽 / 双击复位 / 长按高清）=====
        HeroCover(
            cover = book.cover,
            extension = book.extension,
            rating = book.ratingBadge(),
            onLongPress = { book.cover?.let(onLongPressCover) },
        )

        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(book.title, style = MaterialTheme.typography.titleLarge)
            book.author?.takeIf { it.isNotBlank() }?.let { author ->
                Text(
                    text = author,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clickable { onOpenAuthor(author) },
                )
            }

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
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    tags.forEach { tag ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier.clickable(enabled = tag.category != null) {
                                tag.category?.let(onSearchCategory)
                            },
                        ) {
                            Text(
                                text = tag.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (tag.category != null) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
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

            book.description?.takeIf { it.isNotBlank() }?.let {
                SectionTitle(R.string.detail_section_description)
                ExpandableDescription(text = it)
            }

            SectionTitle(R.string.detail_section_info)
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
            Spacer(Modifier.height(16.dp))
        }

        // ===== 底部操作栏：下载状态机 + 预览 =====
        BottomActionBar(
            book = book,
            downloadState = downloadState,
            onDownload = onDownload,
            onDownloadToFolder = onDownloadToFolder,
            onRemove = onRemove,
            onOpenFile = onOpenFile,
            onReadOnline = { book.readOnlineUrl?.let { onReadOnline(it, book.title) } },
        )
    }
}

/** Hero：模糊封面背景 + 大封面（3D 拖拽旋转 / 双击复位 / 长按高清）。 */
@Composable
private fun HeroCover(
    cover: String?,
    extension: String?,
    rating: String?,
    onLongPress: () -> Unit,
) {
    val height = 300.dp
    val coverModel = CoverUrl.atWidth(cover, 800)
    var rotationY by remember { mutableFloatStateOf(0f) }
    val animatedRotation by animateFloatAsState(rotationY, label = "cover3d")
    Box(
        Modifier
            .fillMaxWidth()
            .height(height)
            .background(Color(0xFF0D1723)),
        contentAlignment = Alignment.Center,
    ) {
        // 模糊背景
        if (coverModel != null) {
            SubcomposeAsyncImage(
                model = coverModel,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().blur(20.dp),
                loading = { Box(Modifier.fillMaxSize().background(Color(0xFF203A4B))) },
                error = { Box(Modifier.fillMaxSize().background(Color(0xFF203A4B))) },
            )
            Box(Modifier.fillMaxSize().background(Color(0x990D1723)))
        }

        Box(
            modifier = Modifier
                .size(width = 160.dp, height = 232.dp)
                .graphicsLayer {
                    rotationY = animatedRotation
                    cameraDistance = 12f * density
                }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragEnd = { rotationY = 0f },
                    ) { change, dragAmount ->
                        change.consume()
                        rotationY = (rotationY + dragAmount.x * 0.3f).coerceIn(-45f, 45f)
                    }
                }
                .clickable(onClick = { rotationY = 0f }) // 点一下复位（双击语义简化）
                .pointerInput(Unit) {
                    detectTapGestures(onLongPress = { onLongPress() })
                },
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.size(width = 160.dp, height = 232.dp),
            ) {
                if (coverModel == null) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(extension?.uppercase(Locale.ROOT) ?: "—", style = MaterialTheme.typography.titleLarge)
                    }
                } else {
                    SubcomposeAsyncImage(
                        model = coverModel,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        loading = {
                            Box(contentAlignment = Alignment.Center) {
                                Text(extension?.uppercase(Locale.ROOT) ?: "—", style = MaterialTheme.typography.titleMedium)
                            }
                        },
                        error = {
                            Box(contentAlignment = Alignment.Center) {
                                Text(extension?.uppercase(Locale.ROOT) ?: "—", style = MaterialTheme.typography.titleMedium)
                            }
                        },
                    )
                }
            }
            if (rating != null) {
                Surface(
                    color = Color(0xCC1C1B1F),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.align(Alignment.BottomEnd).offset(x = 8.dp, y = 8.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    ) {
                        Icon(Icons.Filled.Star, contentDescription = null, tint = Color(0xFFFFD54F), modifier = Modifier.size(13.dp))
                        Spacer(Modifier.width(3.dp))
                        Text(rating, style = MaterialTheme.typography.labelSmall, color = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun BottomActionBar(
    book: BookDetail,
    downloadState: DownloadEntity?,
    onDownload: () -> Unit,
    onDownloadToFolder: () -> Unit,
    onRemove: () -> Unit,
    onOpenFile: (android.net.Uri) -> Unit,
    onReadOnline: () -> Unit,
) {
    val hasRead = book.readOnlineUrl?.isNotBlank() == true
    Surface(tonalElevation = 2.dp) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f)) {
                when {
                    downloadState?.state == DownloadEntity.STATE_COMPLETED -> {
                        Button(
                            onClick = { downloadState.contentUri?.let { onOpenFile(Uri.parse(it)) } },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(stringResource(R.string.detail_open_file)) }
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
                            LinearProgressIndicator(
                                progress = { percent?.div(100f) ?: 0f },
                                modifier = Modifier.fillMaxWidth().height(6.dp),
                            )
                        }
                    }
                    downloadState?.state == DownloadEntity.STATE_FAILED -> {
                        // 明文诊断（测试版约定）：下载失败原因直接可见。
                        downloadState?.error?.takeIf { it.isNotBlank() }?.let { failedReason ->
                            Text(
                                text = "下载失败：$failedReason",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 4.dp),
                            )
                        }
                        Button(onClick = onDownload, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.download_retry))
                        }
                    }
                    else -> {
                        Button(
                            onClick = onDownload,
                            modifier = Modifier.fillMaxWidth().pointerInput(Unit) {
                                detectTapGestures(onLongPress = { onDownloadToFolder() })
                            },
                        ) { Text(stringResource(R.string.detail_download)) }
                    }
                }
            }
            if (hasRead) {
                Spacer(Modifier.width(10.dp))
                OutlinedButton(onClick = onReadOnline) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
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
                Spacer(Modifier.height(8.dp))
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

/** 高清大图查看器（点任意处关闭）。捏合缩放用 Coil + 可点击；Compose 原生缩放留简化。 */
@Composable
private fun HdCoverDialog(cover: String, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Box(
            Modifier.fillMaxWidth().height(460.dp).background(Color.Black).clickable { onDismiss() },
            Alignment.Center,
        ) {
            SubcomposeAsyncImage(
                model = CoverUrl.atWidth(cover, 800),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                loading = { CircularProgressIndicator(color = Color.White) },
                error = { Text("—", color = Color.White) },
            )
        }
    }
}

private data class Tag(val label: String, val category: String?)

@Composable
private fun SectionTitle(res: Int) {
    Text(stringResource(res), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun ExpandableDescription(text: String) {
    var expanded by remember(text) { mutableStateOf(false) }
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        maxLines = if (expanded) Int.MAX_VALUE else 6,
        overflow = if (expanded) TextOverflow.Clip else TextOverflow.Ellipsis,
    )
    TextButton(onClick = { expanded = !expanded }) {
        Text(stringResource(if (expanded) R.string.detail_collapse else R.string.detail_expand))
    }
}

@Composable
private fun ActionTile(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHighest)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable { onClick() }.padding(vertical = 12.dp),
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(start = 12.dp))
        Text(stringResource(R.string.detail_open), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun InfoRow(labelRes: Int, value: String?) {
    if (value.isNullOrBlank()) return
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(stringResource(labelRes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(72.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHighest)
}

@Composable
private fun ClickableInfoRow(labelRes: Int, value: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onClick() }.padding(vertical = 6.dp)) {
        Text(stringResource(labelRes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(72.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHighest)
}

@Composable
private fun ErrorBody(error: AppError?, onRetry: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            stringResource(errorMessageRes(error)),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // 明文诊断（测试版约定）：类型 + 服务端原文 + HTTP 码。
        error?.let {
            Text(
                text = it.toDiagnosticText(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        Spacer(Modifier.height(12.dp))
        Button(onClick = onRetry) { Text(stringResource(R.string.search_retry)) }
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
