package io.github.minglaiyo.zlibx.core.designsystem.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.minglaiyo.zlibx.core.designsystem.AppMotion
import io.github.minglaiyo.zlibx.core.designsystem.AppRadius
import io.github.minglaiyo.zlibx.core.designsystem.AppSpacing

/**
 * 可折叠区块（设计文档 §6.2）。展开状态由外部管理；高度 + 淡入淡出，
 * 箭头随状态旋转。不持久化业务状态。
 */
@Composable
fun ExpandableSection(
    expanded: Boolean,
    onToggle: () -> Unit,
    title: String,
    icon: ImageVector? = null,
    content: @Composable () -> Unit,
) {
    val arrowRotation = rememberExpandedRotation(expanded)
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle)
                .padding(vertical = AppSpacing.Md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(
                    icon,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(AppSpacing.Md))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Icon(
                Icons.Rounded.KeyboardArrowDown,
                contentDescription = null,
                modifier = Modifier
                    .size(24.dp)
                    .rotate(arrowRotation),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn(androidx.compose.animation.core.tween(AppMotion.Standard)) +
                expandVertically(androidx.compose.animation.core.tween(AppMotion.Expand.Enter)),
            exit = fadeOut(androidx.compose.animation.core.tween(AppMotion.Fast)) +
                shrinkVertically(androidx.compose.animation.core.tween(AppMotion.Expand.Exit)),
        ) {
            content()
        }
    }
}

/** 区块标题（设计文档 §4）：标题 + 可选数量/操作。 */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = AppSpacing.Sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        trailing?.invoke()
    }
}

/** 箭头旋转的显式动画版本（供需要平滑旋转的场景复用）。 */
@Composable
fun rememberExpandedRotation(expanded: Boolean): Float =
    androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = androidx.compose.animation.core.tween(AppMotion.Fast),
        label = "expand-arrow",
    ).value

/**
 * 拼接口分组中第 [index] 行（共 [count] 行）的圆角：整组首尾两端
 * 大圆角、行与行相接处小圆角，单行时四角皆大圆角。独立成函数，
 * LazyColumn 里的分组行也能复用同一套拼接口径。
 */
fun splicedItemShape(
    index: Int,
    count: Int,
    outerRadius: Dp = AppRadius.Large,
    innerRadius: Dp = AppRadius.ExtraSmall,
): RoundedCornerShape = when {
    count <= 1 -> RoundedCornerShape(outerRadius)
    index <= 0 -> RoundedCornerShape(
        topStart = outerRadius,
        topEnd = outerRadius,
        bottomStart = innerRadius,
        bottomEnd = innerRadius,
    )
    index >= count - 1 -> RoundedCornerShape(
        topStart = innerRadius,
        topEnd = innerRadius,
        bottomStart = outerRadius,
        bottomEnd = outerRadius,
    )
    else -> RoundedCornerShape(innerRadius)
}

/** [SplicedColumnGroup] 的行收集作用域：每行一个 [item]。 */
class SplicedColumnGroupScope {
    internal val items = mutableListOf<@Composable () -> Unit>()

    fun item(content: @Composable () -> Unit) {
        items += content
    }
}

/**
 * 拼接口分组容器：一组行拼成一个整体——首行顶部与末行底部大圆角、
 * 相接处小圆角，行间以 [itemSpacing] 的细缝（透出底色）分隔，
 * 需要时再叠一条细分隔线（[showDividers]，左右内缩 [dividerInset]）。
 * 每行各自是一个 [Surface]，行内 clickable 的涟漪会被行形状裁剪。
 *
 * 用法：
 * ```
 * SplicedColumnGroup {
 *     item { SwitchRow(...) }
 *     item { NavigationRow(...) }
 * }
 * ```
 */
@Composable
fun SplicedColumnGroup(
    modifier: Modifier = Modifier,
    outerRadius: Dp = AppRadius.Large,
    innerRadius: Dp = AppRadius.ExtraSmall,
    itemSpacing: Dp = 2.dp,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    showDividers: Boolean = false,
    dividerColor: Color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
    dividerInset: Dp = AppSpacing.CardPadding,
    content: SplicedColumnGroupScope.() -> Unit,
) {
    val scope = SplicedColumnGroupScope().apply(content)
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(itemSpacing),
    ) {
        scope.items.forEachIndexed { index, item ->
            Surface(
                color = containerColor,
                contentColor = contentColor,
                shape = splicedItemShape(index, scope.items.size, outerRadius, innerRadius),
                modifier = Modifier.fillMaxWidth(),
            ) {
                item()
            }
            if (showDividers && index < scope.items.lastIndex) {
                HorizontalDivider(
                    color = dividerColor,
                    modifier = Modifier.padding(horizontal = dividerInset),
                )
            }
        }
    }
}
