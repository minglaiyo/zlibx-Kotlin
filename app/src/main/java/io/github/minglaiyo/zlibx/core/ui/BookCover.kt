package io.github.minglaiyo.zlibx.core.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import io.github.minglaiyo.zlibx.core.designsystem.AppMotion
import java.util.Locale

/**
 * 统一封面组件（设计文档 §4.3 / §4.4）：固定尺寸与比例、加载占位色块、
 * 失败回落统一占位、10dp 圆角。加载成功使用 Coil Crossfade（250ms），
 * 占位阶段保持低对比度表面，避免闪烁。
 */
@Composable
fun BookCover(
    coverUrl: String?,
    extension: String?,
    contentDescription: String?,
    widthDp: Int,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    // 共享元素 key（如 coverSharedKey(bookId)）；null 不启用。
    sharedKey: String? = null,
) {
    val context = LocalContext.current
    val placeholder: @Composable () -> Unit = {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = extension?.uppercase(Locale.ROOT) ?: "—",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        shape = MaterialTheme.shapes.small,
        modifier = modifier.sharedCover(sharedKey),
    ) {
        val model = CoverUrl.atWidth(coverUrl, widthDp)
        if (model == null) {
            placeholder()
        } else {
            SubcomposeAsyncImage(
                model = ImageRequest.Builder(context)
                    .data(model)
                    .crossfade(AppMotion.Content.Cover)
                    .build(),
                contentDescription = contentDescription,
                contentScale = contentScale,
                modifier = Modifier.fillMaxSize(),
                loading = { placeholder() },
                error = { placeholder() },
            )
        }
    }
}
