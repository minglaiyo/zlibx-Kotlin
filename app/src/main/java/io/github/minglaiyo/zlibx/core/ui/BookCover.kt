package io.github.minglaiyo.zlibx.core.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import coil.request.ImageRequest
import io.github.minglaiyo.zlibx.core.designsystem.AppMotion
import java.util.Locale

/**
 * 统一封面组件（设计文档 §4.3 / §4.4）：固定尺寸与比例、加载占位色块、
 * 失败回落统一占位、10dp 圆角。加载成功使用 Coil Crossfade（250ms），
 * 占位阶段保持低对比度表面，成功后才撤掉占位文字。
 *
 */
@Composable
fun BookCover(
    coverUrl: String?,
    extension: String?,
    contentDescription: String?,
    widthDp: Int,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
) {
    val context = LocalContext.current
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        shape = MaterialTheme.shapes.small,
        modifier = modifier,
    ) {
        val model = CoverUrl.atWidth(coverUrl, widthDp)
        // 用 AsyncImage（而非 SubcomposeAsyncImage）：Coil 的 crossfade 只对它生效。
        // 图片加载成功后才撤掉占位文字，避免占位与封面在渐变期叠在一起；
        // 加载失败时 loaded 保持 false，占位文字继续显示（失败回落）。
        var loaded by remember(model) { mutableStateOf(false) }
        if (!loaded) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = extension?.uppercase(Locale.ROOT) ?: "—",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
        if (model != null) {
            // 请求只按 model 构建一次：转场期间列表反复重组，
            // 每次新建 ImageRequest 会让 Coil 重新比对/重启加载、
            // 占位文字闪回。内存缓存命中时 Coil 不播 crossfade，
            // 返回列表不会整屏封面重新淡入。
            val request = remember(model) {
                ImageRequest.Builder(context)
                    .data(model)
                    // 限制解码尺寸到展示档位：非 CDN 封面（Anna/LibGen
                    // 原图可能数千像素）不再全尺寸解码占内存/抢帧。
                    .size(widthDp, widthDp * 3 / 2)
                    .crossfade(AppMotion.Content.Cover)
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = contentDescription,
                contentScale = contentScale,
                modifier = Modifier.fillMaxSize(),
                // 成功后不因后续 Loading 状态把占位闪回来；
                // 失败时 loaded 保持 false，占位继续显示。
                onState = {
                    if (it is AsyncImagePainter.State.Success && !loaded) loaded = true
                },
            )
        }
    }
}
