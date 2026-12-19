package io.github.minglaiyo.zlibx.core.ui

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.minglaiyo.zlibx.core.designsystem.AppSizes
import io.github.minglaiyo.zlibx.core.designsystem.AppSpacing
import io.github.minglaiyo.zlibx.core.designsystem.pressHighlight

/**
 * 收藏/浏览历史/相似书籍共用的列表行（文档 §2.3 / §4）：
 * 普通卡片 18dp 圆角、卡片内边距 16dp、固定封面比例（60×88dp）、
 * 标题最多两行，作者与元信息作为辅助信息。使用 Material 自带点击反馈。
 *
 * 点击时记录封面 URL，供详情页提前取色（见 SharedCover.kt）。
 * 按压反馈：AGSL 高光 + pressScale 叠加（pressHighlight 内含），
 * shader 不可用时自动退化为纯 pressScale。
 * 传了 [bookId] 且根节点提供了 [LocalBookLongPressAction] 时，长按整行
 * 任意位置（封面/书名/作者/空白处）弹出收藏/加入书单（见
 * BookActionsHost）；单击行为不变。
 */
@Composable
fun BookListRow(
    title: String,
    author: String?,
    metaLine: String,
    coverUrl: String?,
    extension: String?,
    onClick: (() -> Unit)?,
    bookId: String? = null,
    trailing: @Composable (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val clickState = LocalSharedCoverClickState.current
    val interactionSource = remember { MutableInteractionSource() }
    val wrappedOnClick = onClick?.let { original ->
        {
            clickState?.clickedCoverUrl = coverUrl
            original()
        }
    }
    val longPressAction = LocalBookLongPressAction.current
    val onLongClick = if (bookId != null && longPressAction != null) {
        { longPressAction(BookActionTarget(bookId, title)) }
    } else {
        null
    }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.medium,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = AppSpacing.ScreenHorizontal, vertical = 6.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.medium)
                .pressHighlight(interactionSource)
                .then(
                    if (wrappedOnClick != null || onLongClick != null) {
                        // 单击/长按同挂整行：触发区域覆盖封面、书名、作者与
                        // 空白处，涟漪与按压高光共用同一 interactionSource。
                        Modifier.combinedClickable(
                            interactionSource = interactionSource,
                            indication = ripple(),
                            onClick = { wrappedOnClick?.invoke() },
                            onLongClick = onLongClick,
                        )
                    } else {
                        Modifier
                    },
                )
                .padding(AppSpacing.CardPadding),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.IconText),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        ) {
            BookCover(
                coverUrl = coverUrl,
                extension = extension,
                contentDescription = null,
                widthDp = 200,
                modifier = Modifier
                    .size(width = AppSizes.CoverWidth, height = AppSizes.CoverHeight),
            )
            Column(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.Xs),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!author.isNullOrBlank()) {
                    Text(
                        text = author,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (metaLine.isNotBlank()) {
                    Text(
                        text = metaLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            trailing?.invoke()
        }
    }
}

/**
 * 图书网格卡（文档 §4.3 BookCoverCard）：
 * 统一封面比例、10dp 圆角、书名最多两行、年份/语言等辅助信息一行。
 * 不套外层卡片与额外动画状态，保证滚动性能与卡片高度一致。
 * 点击记录封面 URL 同 [BookListRow]；网格卡不接按压高光
 * （无卡片底，高光矩形会盖住书名区）。
 * 长按整卡同 [BookListRow]：传了 [bookId] 且根节点提供了
 * [LocalBookLongPressAction] 时，长按封面/书名/空白处都弹出
 * 收藏/加入书单。
 */
@Composable
fun BookGridCard(
    title: String,
    metaLine: String,
    coverUrl: String?,
    extension: String?,
    onClick: (() -> Unit)?,
    bookId: String? = null,
    modifier: Modifier = Modifier,
) {
    val clickState = LocalSharedCoverClickState.current
    val wrappedOnClick = onClick?.let { original ->
        {
            clickState?.clickedCoverUrl = coverUrl
            original()
        }
    }
    val longPressAction = LocalBookLongPressAction.current
    val onLongClick = if (bookId != null && longPressAction != null) {
        { longPressAction(BookActionTarget(bookId, title)) }
    } else {
        null
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (wrappedOnClick != null || onLongClick != null) {
                    // 单击/长按同挂整卡：封面、书名、元信息、空白处都触发，
                    // 涟漪覆盖整卡。
                    Modifier.combinedClickable(
                        onClick = { wrappedOnClick?.invoke() },
                        onLongClick = onLongClick,
                    )
                } else {
                    Modifier
                },
            ),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        BookCover(
            coverUrl = coverUrl,
            extension = extension,
            contentDescription = null,
            widthDp = 300,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.68f),
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (metaLine.isNotBlank()) {
            Text(
                text = metaLine,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
