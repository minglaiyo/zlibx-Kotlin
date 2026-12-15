package io.github.minglaiyo.zlibx.core.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.minglaiyo.zlibx.core.designsystem.AppSizes
import io.github.minglaiyo.zlibx.core.designsystem.AppSpacing

/**
 * 收藏/浏览历史/相似书籍共用的列表行（设计文档 §4.1）：
 * 固定封面比例（60×88dp）、标题两行、作者与元信息次级显示、尾部操作。
 * 高度由内容决定，不固定整行；滚动期间不播放封面入场动画。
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
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = AppSpacing.ScreenHorizontal, vertical = AppSpacing.RowVertical),
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.Md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BookCover(
            coverUrl = coverUrl,
            extension = extension,
            contentDescription = null, // 标题已在行内朗读，避免 TalkBack 重复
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
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!author.isNullOrBlank()) {
                Text(
                    text = author,
                    style = MaterialTheme.typography.bodySmall,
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

/** 网格卡：封面 + 两行标题 + 一行元信息（收藏/相似/信息流视图）。 */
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
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(AppSpacing.Sm),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.Sm),
    ) {
        BookCover(
            coverUrl = coverUrl,
            extension = extension,
            contentDescription = null,
            widthDp = 300,
            modifier = Modifier
                .fillMaxWidth()
                .height(160.dp),
        )
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (metaLine.isNotBlank()) {
            Text(
                text = metaLine,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
