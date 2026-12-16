package io.github.minglaiyo.zlibx.core.designsystem.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.minglaiyo.zlibx.core.designsystem.AppMotion
import io.github.minglaiyo.zlibx.core.designsystem.AppRadius
import io.github.minglaiyo.zlibx.core.designsystem.AppSpacing

/**
 * 首次加载骨架（设计文档 §4.1）：3–5 条低对比度占位，尺寸与真实列表项一致，
 * 保持静态块，不用无限循环闪烁动画，避免首屏干扰。
 */
@Composable
fun LoadingState(
    rows: Int = 4,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = AppSpacing.ScreenHorizontal, vertical = AppSpacing.Lg),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.CardSpacing),
    ) {
        repeat(rows) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(AppSpacing.CardPadding),
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.IconText),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        shape = RoundedCornerShape(AppRadius.Small),
                        modifier = Modifier.size(width = 60.dp, height = 88.dp),
                    ) {}
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(AppSpacing.Sm),
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier
                                .fillMaxWidth(0.82f)
                                .height(14.dp),
                        ) {}
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier
                                .fillMaxWidth(0.55f)
                                .height(12.dp),
                        ) {}
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier
                                .fillMaxWidth(0.4f)
                                .height(12.dp),
                        ) {}
                    }
                }
            }
        }
    }
}

/** 网格加载占位：与图书网格列宽、间距保持一致（文档 §4.1 / §4.3）。 */
@Composable
fun GridLoadingState(
    modifier: Modifier = Modifier,
    rows: Int = 3,
    columns: Int = 3,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = AppSpacing.ScreenHorizontal, vertical = AppSpacing.Lg),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        repeat(rows) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.CardSpacing),
            ) {
                repeat(columns) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            shape = RoundedCornerShape(AppRadius.Small),
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(0.68f),
                        ) {}
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(4.dp),
                            modifier = Modifier
                                .fillMaxWidth(0.9f)
                                .height(12.dp),
                        ) {}
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(4.dp),
                            modifier = Modifier
                                .fillMaxWidth(0.55f)
                                .height(10.dp),
                        ) {}
                    }
                }
            }
        }
    }
}

/** 轻量局部刷新指示：已有内容刷新时在顶部显示，不遮挡、不清空列表。 */
@Composable
fun InlineRefreshIndicator(visible: Boolean) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(AppMotion.standard()),
        exit = fadeOut(AppMotion.fast()),
    ) {
        androidx.compose.material3.LinearProgressIndicator(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp),
        )
    }
}

/**
 * 空状态（设计文档 §5.4）：柔和辅助色描边圆形容器 + 图标、主标题、
 * 辅助说明与一个明确的下一步操作按钮。进入时 350ms 淡入。
 */
@Composable
fun EmptyState(
    title: String,
    body: String? = null,
    icon: ImageVector = Icons.Default.Inbox,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        alpha.animateTo(1f, tween(AppMotion.Expand.EmptyEnter))
    }
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = AppSpacing.Huge)
            .alpha(alpha.value),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
            shape = CircleShape,
            modifier = Modifier.size(96.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(44.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
        Spacer(Modifier.height(AppSpacing.Xl))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        if (body != null) {
            Spacer(Modifier.height(AppSpacing.Sm))
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        if (actionText != null && onAction != null) {
            Spacer(Modifier.height(AppSpacing.XxL))
            Button(
                onClick = onAction,
                shape = RoundedCornerShape(AppRadius.Button),
            ) { Text(actionText) }
        }
    }
}

/**
 * 错误状态（设计文档 §4.2）：错误原因 + 重试操作。
 * 文案由调用方根据错误类型映射到本地化字符串，UI 不解析异常原文。
 */
@Composable
fun ErrorState(
    message: String,
    retryText: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = AppSpacing.Huge),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(AppSpacing.Xl))
        Button(
            onClick = onRetry,
            shape = RoundedCornerShape(AppRadius.Button),
        ) { Text(retryText) }
    }
}

/** 居中的轻量提示（未登录 / 空数据等简单场景），避免每个页面重复实现。 */
@Composable
fun CenteredMessage(
    text: String,
    modifier: Modifier = Modifier,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = AppSpacing.XxL),
            )
            if (actionText != null && onAction != null) {
                Spacer(Modifier.height(AppSpacing.Lg))
                Button(
                    onClick = onAction,
                    shape = RoundedCornerShape(AppRadius.Button),
                ) { Text(actionText) }
            }
        }
    }
}
