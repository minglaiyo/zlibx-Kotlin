package io.github.minglaiyo.zlibx.core.designsystem.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.minglaiyo.zlibx.core.designsystem.AppRadius
import io.github.minglaiyo.zlibx.core.designsystem.AppSpacing

/**
 * 设置分组（设计文档 §3.2 / §10 SettingsSection.kt）：
 * 20sp SemiBold 分组标题 + 拼接口容器，分组之间保持 24dp 间距。
 *
 * 内部走 [SplicedColumnGroup]。现有调用方传的是任意 ColumnScope
 * 内容（自带行与分隔线），无法自动拆行，故整块作为拼接口的单行
 * 呈现（四角大圆角）；想让每行各占一个拼接口，调用方改用
 * [SplicedColumnGroup] 的 item DSL 逐行声明。
 */
@Composable
fun SettingsSection(
    title: String,
    modifier: Modifier = Modifier,
    outerRadius: Dp = AppRadius.Large,
    innerRadius: Dp = AppRadius.ExtraSmall,
    itemSpacing: Dp = 2.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 4.dp, bottom = AppSpacing.CardSpacing),
        )
        SplicedColumnGroup(
            outerRadius = outerRadius,
            innerRadius = innerRadius,
            itemSpacing = itemSpacing,
        ) {
            item {
                Column(
                    modifier = Modifier.padding(vertical = 4.dp),
                    content = content,
                )
            }
        }
    }
}

/**
 * 设置卡片（设计文档 §10 SettingsCard.kt）：大型信息卡片使用 24dp 圆角，
 * 内部统一 16dp 内边距，用于服务器线路信息等需要强调的内容。
 */
@Composable
fun SettingsCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.large,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(AppSpacing.CardPadding),
            content = content,
        )
    }
}
