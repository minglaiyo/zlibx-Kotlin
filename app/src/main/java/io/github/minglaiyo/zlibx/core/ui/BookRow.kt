package io.github.minglaiyo.zlibx.core.ui

import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.minglaiyo.zlibx.core.designsystem.AppSizes
import io.github.minglaiyo.zlibx.core.designsystem.AppSpacing

/**
 * 收藏/浏览历史/相似书籍共用的列表行（文档 §2.3 / §4）：
 * 普通卡片 18dp 圆角、卡片内边距 16dp、固定封面比例（60×88dp）、
 * 标题最多两行，作者与元信息作为辅助信息。使用 Material 自带点击反馈。
 */
@Composable
fun BookListRow(
    title: String,
    author: String?,
    metaLine: String,
    coverUrl: String?,
    extension: String?,
    onClick: (() -> Unit)?,
    trailing: @Composable (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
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
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(AppSpacing.CardPadding),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.IconText),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        ) {
            BookCover(
                coverUrl = coverUrl,
                extension = extension,
                contentDescription = null,
                widthDp = 200,
                modifier = Modifier.size(width = AppSizes.CoverWidth, height = AppSizes.CoverHeight),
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
 */
@Composable
fun BookGridCard(
    title: String,
    metaLine: String,
    coverUrl: String?,
    extension: String?,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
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
