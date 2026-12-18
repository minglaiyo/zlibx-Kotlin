package io.github.minglaiyo.zlibx.feature.detail

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Comment
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.SubcomposeAsyncImage
import io.github.minglaiyo.zlibx.R
import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.NetworkKind
import io.github.minglaiyo.zlibx.core.designsystem.AppSpacing
import io.github.minglaiyo.zlibx.core.designsystem.components.ErrorState
import io.github.minglaiyo.zlibx.core.designsystem.components.LoadingState
import io.github.minglaiyo.zlibx.core.designsystem.rememberCoverSeedColor
import io.github.minglaiyo.zlibx.core.ui.BookCover
import io.github.minglaiyo.zlibx.core.ui.CoverUrl
import io.github.minglaiyo.zlibx.core.ui.coverSharedKey
import io.github.minglaiyo.zlibx.feature.booklist.AddToBooklistDialog
import io.github.minglaiyo.zlibx.feature.detail.domain.BookDetail
import io.github.minglaiyo.zlibx.feature.detail.ui.DetailStatus
import io.github.minglaiyo.zlibx.feature.detail.ui.DetailViewModel
import io.github.minglaiyo.zlibx.feature.download.data.DownloadEntity
import io.github.minglaiyo.zlibx.feature.search.data.EapiBookJson
import io.github.minglaiyo.zlibx.feature.search.domain.SearchBook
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
 * 书籍详情页（2026-12-18 按设计意见重做布局，功能不变）：
 * 沉浸式 Hero（封面居中、封面主色深色渐变只染 Hero）→ 书名/作者/标签
 * → 简介 → 出版信息 → 相似书籍（横向列表）→ 关联书单 → 评论；
 * 加入书单收进顶部更多菜单，收藏只在顶部一处；底部固定操作栏
 * 下载（主按钮）+ 在线阅读等高并排。动画跟随滚动：Hero 收起后
 * 顶部栏浮现单行书名，不做列表项依次飞入。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(
    onBack: () -> Unit,
    onOpenSimilar: (bookId: String, hash: String, title: String) -> Unit = { _, _, _ -> },
    onOpenBookDetail: (bookId: String, hash: String, title: String) -> Unit = { _, _, _ -> },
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
    val similarBooks by viewModel.similarBooks.collectAsStateWithLifecycle()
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

    // 封面取色只染 Hero 背景，不覆盖全局主题（暖米白/动态取色照常）。
    val coverSeed by rememberCoverSeedColor((status as? DetailStatus.Success)?.book?.cover)

    var showFolderDialog by remember { mutableStateOf(false) }
    var showAddBooklist by remember { mutableStateOf(false) }
    var hdCover by remember { mutableStateOf<String?>(null) }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            (status as? DetailStatus.Success)?.book?.let { book ->
                BottomActionBar(
                    book = book,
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
                    onReadOnline = { book.readOnlineUrl?.let { onReadOnline(it, book.title) } },
                )
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (val s = status) {
                is DetailStatus.Loading -> Column {
                    DetailTopBar(
                        title = null,
                        collapsed = true,
                        isFavorited = false,
                        favoriteEnabled = false,
                        onBack = onBack,
                        onFavorite = {},
                        onAddBooklist = null,
                    )
                    LoadingState(rows = 3)
                }

                is DetailStatus.Success -> DetailBody(
                    book = s.book,
                    coverSeed = coverSeed,
                    isFavorited = isFavorited,
                    similarBooks = similarBooks,
                    onBack = onBack,
                    onFavorite = viewModel::toggleFavorite,
                    onOpenSimilar = onOpenSimilar,
                    onOpenBookDetail = onOpenBookDetail,
                    onOpenComments = onOpenComments,
                    onOpenAuthor = onOpenAuthor,
                    onOpenRelatedBooklists = onOpenRelatedBooklists,
                    onSearchQuery = onSearchQuery,
                    onSearchCategory = onSearchCategory,
                    onLongPressCover = { hdCover = it },
                    onAddBooklist = { showAddBooklist = true },
                )

                is DetailStatus.Failure -> Column {
                    DetailTopBar(
                        title = null,
                        collapsed = true,
                        isFavorited = false,
                        favoriteEnabled = false,
                        onBack = onBack,
                        onFavorite = {},
                        onAddBooklist = null,
                    )
                    ErrorBody(error = s.error, onRetry = viewModel::load)
                }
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

/**
 * 顶部栏：Hero 未收起时透明浮在渐变上（图标带半透明圆底保证可读），
 * 收起后变实底并显示单行书名。收藏只此一处，加入书单在更多菜单。
 */
@Composable
private fun DetailTopBar(
    title: String?,
    collapsed: Boolean,
    isFavorited: Boolean,
    favoriteEnabled: Boolean,
    onBack: () -> Unit,
    onFavorite: () -> Unit,
    onAddBooklist: (() -> Unit)?,
) {
    val container by animateColorAsState(
        targetValue = if (collapsed) MaterialTheme.colorScheme.surface else Color.Transparent,
        animationSpec = tween(220),
        label = "detailTopBarContainer",
    )
    var menuOpen by remember { mutableStateOf(false) }
    // 收藏爱心缩放回弹（160–220ms 量级 spring）。
    val heartScale by animateFloatAsState(
        targetValue = if (isFavorited) 1.15f else 1f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = 500f),
        label = "detailHeartScale",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(container)
            .statusBarsPadding()
            .height(64.dp)
            .padding(horizontal = AppSpacing.Sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TopBarIconButton(onClick = onBack, collapsed = collapsed) {
            Icon(
                Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = null,
                tint = topBarIconColor(collapsed),
            )
        }
        Text(
            text = if (collapsed) title.orEmpty() else "",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = AppSpacing.Sm),
        )
        TopBarIconButton(onClick = onFavorite, collapsed = collapsed, enabled = favoriteEnabled) {
            Icon(
                if (isFavorited) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                contentDescription = stringResource(R.string.detail_add_favorite),
                tint = if (isFavorited) MaterialTheme.colorScheme.error else topBarIconColor(collapsed),
                modifier = Modifier.graphicsLayer(scaleX = heartScale, scaleY = heartScale),
            )
        }
        if (onAddBooklist != null) {
            Box {
                TopBarIconButton(onClick = { menuOpen = true }, collapsed = collapsed) {
                    Icon(
                        Icons.Filled.MoreVert,
                        contentDescription = stringResource(R.string.detail_more_actions),
                        tint = topBarIconColor(collapsed),
                    )
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.detail_add_booklist)) },
                        leadingIcon = { Icon(Icons.Filled.LibraryBooks, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            onAddBooklist()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun topBarIconColor(collapsed: Boolean): Color =
    if (collapsed) MaterialTheme.colorScheme.onSurface else Color.White

/** 48dp 触控区；Hero 上带半透明深色圆底，收起后透明。 */
@Composable
private fun TopBarIconButton(
    onClick: () -> Unit,
    collapsed: Boolean,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .size(48.dp)
            .background(
                color = if (collapsed) Color.Transparent else Color.Black.copy(alpha = 0.28f),
                shape = CircleShape,
            ),
    ) { content() }
}

@Composable
private fun DetailBody(
    book: BookDetail,
    coverSeed: Color?,
    isFavorited: Boolean,
    similarBooks: List<SearchBook>,
    onBack: () -> Unit,
    onFavorite: () -> Unit,
    onOpenSimilar: (bookId: String, hash: String, title: String) -> Unit,
    onOpenBookDetail: (bookId: String, hash: String, title: String) -> Unit,
    onOpenComments: (bookId: String, title: String) -> Unit,
    onOpenAuthor: (author: String) -> Unit,
    onOpenRelatedBooklists: (href: String) -> Unit,
    onSearchQuery: (query: String, field: String) -> Unit,
    onSearchCategory: (category: String) -> Unit,
    onLongPressCover: (String) -> Unit,
    onAddBooklist: () -> Unit,
) {
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    // Hero 高度约 340dp（含状态栏）；滚过约 240dp 视为收起，顶部浮现书名。
    val collapseThresholdPx = with(density) { 240.dp.roundToPx() }
    val collapsed by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0 ||
                listState.firstVisibleItemScrollOffset > collapseThresholdPx
        }
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = AppSpacing.XxL),
        ) {
            item(key = "hero") {
                HeroSection(book = book, coverSeed = coverSeed, onCoverClick = onLongPressCover)
            }
            item(key = "heading") {
                HeadingSection(
                    book = book,
                    onOpenAuthor = onOpenAuthor,
                    onSearchCategory = onSearchCategory,
                )
            }
            book.description?.takeIf { it.isNotBlank() }?.let { description ->
                item(key = "description") { DescriptionSection(text = description) }
            }
            item(key = "info") {
                InfoSection(book = book, onSearchQuery = onSearchQuery)
            }
            // 相似书籍：有数据横向列表（点书进详情，标题行进相似页）；
            // 无数据/加载失败退回普通入口行（原行为）。
            if (book.hash?.isNotBlank() == true) {
                item(key = "similar") {
                    SimilarSection(
                        books = similarBooks,
                        onOpenAll = { onOpenSimilar(book.id, book.hash!!, book.title) },
                        onOpenBook = { similar ->
                            val hash = similar.hash
                            if (!hash.isNullOrBlank() && similar.id.isNotBlank()) {
                                onOpenBookDetail(similar.id, hash, similar.title)
                            }
                        },
                    )
                }
            }
            item(key = "entries") {
                Column(Modifier.padding(horizontal = AppSpacing.ScreenHorizontal)) {
                    if (book.href?.isNotBlank() == true) {
                        EntryRow(
                            icon = Icons.Filled.LibraryBooks,
                            label = stringResource(R.string.detail_related_booklists),
                        ) { onOpenRelatedBooklists(book.href!!) }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                    EntryRow(
                        icon = Icons.Filled.Comment,
                        label = stringResource(R.string.detail_comments),
                    ) { onOpenComments(book.id, book.title) }
                }
            }
        }
        DetailTopBar(
            title = book.title,
            collapsed = collapsed,
            isFavorited = isFavorited,
            favoriteEnabled = true,
            onBack = onBack,
            onFavorite = onFavorite,
            onAddBooklist = onAddBooklist,
        )
    }
}

/**
 * 沉浸式 Hero：封面主色低饱和深色渐变 → surface；封面独立居中
 * 156dp 宽、原始比例（Fit 不裁切书名）、轻微阴影，保留共享元素
 * morph 与评分角标；点封面看高清大图（原行为）。
 */
@Composable
private fun HeroSection(
    book: BookDetail,
    coverSeed: Color?,
    onCoverClick: (String) -> Unit,
) {
    val surface = MaterialTheme.colorScheme.surface
    val dark = surface.luminance() < 0.5f
    // 低饱和深色：种子色向黑/灰收敛；无种子（灰度封面/取色失败）用容器色。
    val heroTopTarget = coverSeed?.let { seed ->
        val desaturated = lerp(seed, Color(seed.luminance(), seed.luminance(), seed.luminance()), 0.35f)
        lerp(desaturated, Color.Black, if (dark) 0.55f else 0.45f)
    } ?: MaterialTheme.colorScheme.surfaceContainerHighest
    val heroTop by animateColorAsState(heroTopTarget, tween(450), label = "detailHeroTop")
    val heroMid by animateColorAsState(
        lerp(heroTopTarget, surface, 0.55f),
        tween(450),
        label = "detailHeroMid",
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(heroTop, heroMid, surface)))
            .statusBarsPadding()
            .padding(top = 72.dp, bottom = AppSpacing.XxL),
        contentAlignment = Alignment.Center,
    ) {
        Box {
            BookCover(
                coverUrl = book.cover,
                extension = book.extension,
                contentDescription = stringResource(R.string.detail_title),
                widthDp = 800,
                modifier = Modifier
                    .size(width = 156.dp, height = 228.dp)
                    .shadow(elevation = 12.dp, shape = RoundedCornerShape(12.dp))
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(enabled = !book.cover.isNullOrBlank()) {
                        book.cover?.let(onCoverClick)
                    },
                contentScale = ContentScale.Fit,
                sharedKey = coverSharedKey(book.id),
            )
            val rating = book.ratingBadge()
            if (rating != null) {
                Surface(
                    color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.9f),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(AppSpacing.Sm),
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
                        Text(
                            rating,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.inverseOnSurface,
                        )
                    }
                }
            }
        }
    }
}

/** 书名/副信息/作者/标签：Hero 下方，20dp 边距，标题作者间距 8dp。 */
@Composable
private fun HeadingSection(
    book: BookDetail,
    onOpenAuthor: (author: String) -> Unit,
    onSearchCategory: (category: String) -> Unit,
) {
    var titleExpanded by remember(book.id) { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = AppSpacing.ScreenHorizontal),
    ) {
        Text(
            text = book.title,
            style = MaterialTheme.typography.headlineSmall.copy(
                fontSize = 24.sp,
                lineHeight = 32.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = if (titleExpanded) Int.MAX_VALUE else 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .animateContentSize(tween(220))
                .clickable { titleExpanded = !titleExpanded },
        )
        // 副信息只用数据确有字段（丛书/卷册/版次），不强拆书名。
        val subtitle = listOfNotNull(
            book.series?.takeIf { it.isNotBlank() },
            book.volume?.takeIf { it.isNotBlank() },
            book.edition?.takeIf { it.isNotBlank() },
        ).joinToString(" · ")
        if (subtitle.isNotBlank()) {
            Spacer(Modifier.height(AppSpacing.Sm))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        book.author?.takeIf { it.isNotBlank() }?.let { author ->
            Spacer(Modifier.height(AppSpacing.Sm))
            Text(
                text = author,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onOpenAuthor(author) }
                    .padding(vertical = 12.dp, horizontal = 4.dp),
            )
        }
        // 标签：格式 / 大小 / 年份 / 分类，小型低对比、圆角 8dp，分类可点。
        val tags = buildList {
            book.extension?.let { add(Tag(it.uppercase(Locale.ROOT), null)) }
            (book.filesizeString ?: book.filesizeBytes?.let(EapiBookJson::formatFileSize))
                ?.let { add(Tag(it, null)) }
            book.year?.takeIf { it != 0 }?.let { add(Tag(it.toString(), null)) }
            book.categories.forEach { add(Tag(it, it)) }
        }
        if (tags.isNotEmpty()) {
            Spacer(Modifier.height(AppSpacing.Sm))
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.Sm),
            ) {
                tags.forEach { tag ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.clickable(enabled = tag.category != null) {
                            tag.category?.let(onSearchCategory)
                        },
                    ) {
                        Text(
                            text = tag.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (tag.category != null) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.padding(
                                horizontal = AppSpacing.Md,
                                vertical = AppSpacing.Sm,
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = modifier,
    )
}

/** 简介：默认 6 行，展开/收起带高度动画（animateContentSize）。 */
@Composable
private fun DescriptionSection(text: String) {
    var expanded by remember(text) { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = AppSpacing.ScreenHorizontal)
            .padding(top = AppSpacing.XxL),
    ) {
        SectionTitle(stringResource(R.string.detail_section_description))
        Spacer(Modifier.height(AppSpacing.Sm))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = if (expanded) Int.MAX_VALUE else 6,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.animateContentSize(tween(260)),
        )
        TextButton(
            onClick = { expanded = !expanded },
            modifier = Modifier.height(48.dp),
        ) {
            Text(
                stringResource(
                    if (expanded) R.string.detail_collapse else R.string.detail_expand,
                ),
            )
        }
    }
}

/** 出版信息：平铺行（出版社只在此出现，首屏不重复），出版社可点搜索。 */
@Composable
private fun InfoSection(
    book: BookDetail,
    onSearchQuery: (query: String, field: String) -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = AppSpacing.ScreenHorizontal)
            .padding(top = AppSpacing.XxL),
    ) {
        SectionTitle(stringResource(R.string.detail_section_info))
        Spacer(Modifier.height(AppSpacing.Sm))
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

/**
 * 相似书籍：有封面数据时横向书籍列表（点书进其详情，标题行「进入」
 * 进相似页）；无数据时退回普通 ListItem 入口。
 */
@Composable
private fun SimilarSection(
    books: List<SearchBook>,
    onOpenAll: () -> Unit,
    onOpenBook: (SearchBook) -> Unit,
) {
    Column(Modifier.padding(top = AppSpacing.XxL)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenAll)
                .padding(horizontal = AppSpacing.ScreenHorizontal, vertical = AppSpacing.Md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SectionTitle(stringResource(R.string.detail_similar), Modifier.weight(1f))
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
        if (books.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = AppSpacing.ScreenHorizontal),
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.Md),
            ) {
                items(books, key = { it.id }) { similar ->
                    Column(
                        Modifier
                            .width(104.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onOpenBook(similar) }
                            .padding(vertical = AppSpacing.Sm),
                    ) {
                        BookCover(
                            coverUrl = similar.coverUrl,
                            extension = similar.format,
                            contentDescription = similar.title,
                            widthDp = 200,
                            modifier = Modifier
                                .size(width = 96.dp, height = 140.dp)
                                .clip(RoundedCornerShape(10.dp)),
                            contentScale = ContentScale.Crop,
                        )
                        Spacer(Modifier.height(AppSpacing.Sm))
                        Text(
                            text = similar.title,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        similar.author?.takeIf { it.isNotBlank() }?.let { author ->
                            Text(
                                text = author,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 普通入口行：ListItem 透明背景，细分隔线由调用方加。 */
@Composable
private fun EntryRow(icon: ImageVector, label: String, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(label, style = MaterialTheme.typography.bodyLarge) },
        leadingContent = {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        },
        trailingContent = {
            Icon(
                Icons.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
    )
}

/**
 * 底部固定操作栏：下载（主按钮）+ 在线阅读等高 52dp、间距 12dp；
 * 下载状态机不变（打开本地/进度/失败重试/长按指定文件夹/删除记录），
 * 状态切换 AnimatedContent 淡入淡出；适配 navigationBars。
 * 在线阅读不可用时按钮禁用明示，不保留点了才报错的入口。
 */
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
    Surface(
        tonalElevation = 2.dp,
        shadowElevation = 6.dp,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = AppSpacing.ScreenHorizontal, vertical = AppSpacing.Md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.Md),
        ) {
            AnimatedContent(
                targetState = downloadState?.state,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(180)) },
                label = "detailDownloadState",
                modifier = Modifier.weight(1f),
            ) { state ->
                when (state) {
                    DownloadEntity.STATE_COMPLETED -> Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(AppSpacing.Sm),
                    ) {
                        Button(
                            onClick = {
                                downloadState?.contentUri?.let { onOpenFile(Uri.parse(it)) }
                            },
                            modifier = Modifier.weight(1f).height(52.dp),
                        ) { Text(stringResource(R.string.detail_open_file)) }
                        IconButton(
                            onClick = onRemove,
                            modifier = Modifier.size(52.dp),
                        ) {
                            Icon(
                                Icons.Filled.Delete,
                                contentDescription = stringResource(R.string.detail_remove_download),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    DownloadEntity.STATE_RUNNING, DownloadEntity.STATE_QUEUED -> {
                        val total = downloadState?.totalBytes ?: 0L
                        val received = downloadState?.receivedBytes ?: 0L
                        val percent = if (total > 0) (received * 100 / total).toInt() else null
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.fillMaxWidth().height(52.dp),
                        ) {
                            Column(
                                Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = AppSpacing.Lg),
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Text(
                                    percent?.let {
                                        stringResource(R.string.download_progress_percent, it)
                                    } ?: stringResource(R.string.download_progress_running),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                Spacer(Modifier.height(AppSpacing.Xs))
                                LinearProgressIndicator(
                                    progress = { percent?.div(100f) ?: 0f },
                                    modifier = Modifier.fillMaxWidth().height(6.dp),
                                )
                            }
                        }
                    }

                    DownloadEntity.STATE_FAILED -> Button(
                        onClick = onDownload,
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                    ) { Text(stringResource(R.string.download_retry)) }

                    else -> Button(
                        onClick = onDownload,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .pointerInput(Unit) {
                                detectTapGestures(onLongPress = { onDownloadToFolder() })
                            },
                    ) {
                        Icon(
                            Icons.Filled.Download,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(AppSpacing.Sm))
                        Text(stringResource(R.string.detail_download))
                    }
                }
            }
            OutlinedButton(
                onClick = onReadOnline,
                enabled = hasRead,
                modifier = Modifier.weight(1f).height(52.dp),
            ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(AppSpacing.Sm))
                Text(stringResource(R.string.detail_read_online))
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
            Modifier.fillMaxWidth().height(460.dp).background(Color.Black)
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
private fun InfoRow(labelRes: Int, value: String?) {
    if (value.isNullOrBlank()) return
    Row(Modifier.fillMaxWidth().padding(vertical = AppSpacing.Sm)) {
        Text(
            stringResource(labelRes),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(72.dp),
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ClickableInfoRow(labelRes: Int, value: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable { onClick() }
            .padding(vertical = AppSpacing.Md),
    ) {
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
