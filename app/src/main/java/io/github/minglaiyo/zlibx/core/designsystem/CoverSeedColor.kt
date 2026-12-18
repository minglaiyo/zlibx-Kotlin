package io.github.minglaiyo.zlibx.core.designsystem

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import coil.Coil
import coil.request.ImageRequest
import io.github.minglaiyo.zlibx.core.ui.CoverUrl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min

/**
 * 封面取色（自写，不依赖 material-kolor）：Coil 取小图 bitmap，
 * 缩到 48×48 后按 3bit/通道量化分桶，以「像素数 × 饱和度」加权
 * 选主色桶并取桶内平均。灰度/黑白封面饱和度太低时返回 null，
 * 调用方保持原主题。取图走 Coil 缓存（200 档小图），失败返回 null。
 */
/**
 * 取色结果进程内缓存（model URL -> 主色，null 也缓存表示无主色）。
 * 同一本书再次进入详情直接命中：Hero 首帧就是封面色，不再
 * 「先主题色、取色回来再 450ms 变色」与页面转场叠加抢帧。
 * 仅主线程读写（produceState 协程在 Main，取图/分桶切 IO/Default）。
 */
private val seedColorCache = object : LinkedHashMap<String, Color?>(64, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Color?>): Boolean =
        size > 64
}

@Composable
fun rememberCoverSeedColor(coverUrl: String?): State<Color?> {
    val context = LocalContext.current
    val model = CoverUrl.atWidth(coverUrl, 200)
    return produceState<Color?>(
        initialValue = model?.let { if (seedColorCache.containsKey(it)) seedColorCache[it] else null },
        coverUrl,
    ) {
        val url = model ?: run {
            value = null
            return@produceState
        }
        if (seedColorCache.containsKey(url)) {
            value = seedColorCache[url]
            return@produceState
        }
        value = null
        val result = runCatching {
            val request = ImageRequest.Builder(context)
                .data(model)
                .size(96)
                .allowHardware(false)
                .build()
            // produceState 在 Main 上运行；Coil execute 取消时会在调用线程
            // 关闭网络流，Android 17 StrictMode 直接抛
            // NetworkOnMainThreadException 崩溃（2026-12-18 真机报告）。
            // 整个取图切到 IO，取消/关闭也发生在 IO 线程。
            val drawable = withContext(Dispatchers.IO) {
                Coil.imageLoader(context).execute(request).drawable
            }
            val bitmap = (drawable as? BitmapDrawable)?.bitmap ?: return@runCatching null
            withContext(Dispatchers.Default) { dominantColor(bitmap) }
        }
        // 只缓存成功结果（含「无主色」的 null）；取图失败不缓存，
        // 下次进入还能重试，不把一次网络抖动钉死成主题色。
        if (result.isSuccess) seedColorCache[url] = result.getOrNull()
        value = result.getOrNull()
    }
}

/** 量化分桶选主色；无足够饱和像素时返回 null。 */
private fun dominantColor(source: Bitmap): Color? {
    if (source.width <= 0 || source.height <= 0) return null
    val scaled = Bitmap.createScaledBitmap(source, 48, 48, true)
    val pixels = IntArray(48 * 48)
    scaled.getPixels(pixels, 0, 48, 0, 0, 48, 48)
    if (scaled !== source) scaled.recycle()

    // bucket -> [count, rSum, gSum, bSum, saturationSum]
    val buckets = HashMap<Int, LongArray>()
    var total = 0L
    var rAll = 0L
    var gAll = 0L
    var bAll = 0L
    for (pixel in pixels) {
        val a = (pixel ushr 24) and 0xFF
        if (a < 128) continue
        val r = (pixel ushr 16) and 0xFF
        val g = (pixel ushr 8) and 0xFF
        val b = pixel and 0xFF
        // 只让有色像素参选：近白/近黑/低饱和像素（封面白边、灰底、
        // 黑字）不进桶，否则大面积白灰底会盖过封面主色（2026-12-18
        // 真机：绿色封面取到粉灰背景）。灰度封面因此返回 null，
        // 调用方回退主题色，符合预期。
        val maxChannel = max(r, max(g, b))
        val minChannel = min(r, min(g, b))
        val saturation = if (maxChannel == 0) 0.0 else (maxChannel - minChannel).toDouble() / maxChannel
        if (saturation < 0.15 || maxChannel < 24 || minChannel > 242) continue
        total++
        rAll += r
        gAll += g
        bAll += b
        val key = ((r shr 5) shl 6) or ((g shr 5) shl 3) or (b shr 5)
        val bucket = buckets.getOrPut(key) { LongArray(5) }
        bucket[0]++
        bucket[1] += r
        bucket[2] += g
        bucket[3] += b
        bucket[4] += (max(r, max(g, b)) - min(r, min(g, b))).toLong()
    }
    if (total == 0L) return null

    var best: LongArray? = null
    var bestScore = -1.0
    for (bucket in buckets.values) {
        val count = bucket[0].toDouble()
        val avgSaturation = bucket[4].toDouble() / count / 255.0
        // 饱和度权重拉高：主色色相常被量化拆到多个相邻桶，
        // 单桶像素数不占优，靠饱和度把真正的封面色选出来。
        val score = count * (0.1 + avgSaturation * 1.5)
        if (score > bestScore) {
            bestScore = score
            best = bucket
        }
    }
    val chosen = best ?: return null
    val count = chosen[0].toDouble()
    val avgSaturation = chosen[4].toDouble() / count / 255.0
    if (avgSaturation < 0.08) return null
    return Color(
        red = (chosen[1] / count / 255.0).toFloat(),
        green = (chosen[2] / count / 255.0).toFloat(),
        blue = (chosen[3] / count / 255.0).toFloat(),
    )
}

/**
 * 由种子色构造局部 ColorScheme：只覆盖 primary/secondary/tertiary
 * 及其 container/on 角色与 surfaceContainerLow 轻染，其余角色保持
 * 当前主题。seed 为 null 时目标即原主题；颜色变化用
 * animateColorAsState 过渡（取色完成时平滑染入，换书时平滑换色）。
 * 深浅判断以当前主题 background 亮度为准（兼容用户手动深色模式）。
 */
@Composable
fun rememberSeedColorScheme(seed: Color?): ColorScheme {
    val base = MaterialTheme.colorScheme
    val dark = base.background.luminance() < 0.5f

    fun role(light: Color?, darkColor: Color?, fallback: Color): Color =
        (if (dark) darkColor else light) ?: fallback

    val primaryTarget = role(
        light = seed?.tone(value = 0.55f, saturationScale = 1f, minSaturation = 0.45f),
        darkColor = seed?.tone(value = 0.85f, saturationScale = 0.75f),
        fallback = base.primary,
    )
    val primaryContainerTarget = role(
        light = seed?.tone(value = 0.92f, saturationScale = 0.45f),
        darkColor = seed?.tone(value = 0.35f, saturationScale = 0.8f),
        fallback = base.primaryContainer,
    )
    val onPrimaryContainerTarget = role(
        light = seed?.tone(value = 0.25f, saturationScale = 0.9f),
        darkColor = seed?.tone(value = 0.92f, saturationScale = 0.45f),
        fallback = base.onPrimaryContainer,
    )
    val secondaryTarget = role(
        light = seed?.tone(value = 0.5f, saturationScale = 0.55f, hueShift = 30f),
        darkColor = seed?.tone(value = 0.8f, saturationScale = 0.45f, hueShift = 30f),
        fallback = base.secondary,
    )
    val secondaryContainerTarget = role(
        light = seed?.tone(value = 0.9f, saturationScale = 0.35f, hueShift = 30f),
        darkColor = seed?.tone(value = 0.32f, saturationScale = 0.5f, hueShift = 30f),
        fallback = base.secondaryContainer,
    )
    val onSecondaryContainerTarget = role(
        light = seed?.tone(value = 0.24f, saturationScale = 0.6f, hueShift = 30f),
        darkColor = seed?.tone(value = 0.9f, saturationScale = 0.35f, hueShift = 30f),
        fallback = base.onSecondaryContainer,
    )
    val tertiaryTarget = role(
        light = seed?.tone(value = 0.52f, saturationScale = 0.7f, hueShift = 60f),
        darkColor = seed?.tone(value = 0.82f, saturationScale = 0.55f, hueShift = 60f),
        fallback = base.tertiary,
    )
    val tertiaryContainerTarget = role(
        light = seed?.tone(value = 0.9f, saturationScale = 0.4f, hueShift = 60f),
        darkColor = seed?.tone(value = 0.33f, saturationScale = 0.55f, hueShift = 60f),
        fallback = base.tertiaryContainer,
    )
    val onTertiaryContainerTarget = role(
        light = seed?.tone(value = 0.25f, saturationScale = 0.7f, hueShift = 60f),
        darkColor = seed?.tone(value = 0.9f, saturationScale = 0.4f, hueShift = 60f),
        fallback = base.onTertiaryContainer,
    )
    val surfaceContainerLowTarget = if (seed == null) {
        base.surfaceContainerLow
    } else {
        lerp(base.surfaceContainerLow, seed, 0.07f)
    }

    val spec = tween<Color>(durationMillis = 450)
    val primary by animateColorAsState(primaryTarget, spec, label = "seedPrimary")
    val primaryContainer by animateColorAsState(primaryContainerTarget, spec, label = "seedPrimaryContainer")
    val onPrimaryContainer by animateColorAsState(onPrimaryContainerTarget, spec, label = "seedOnPrimaryContainer")
    val secondary by animateColorAsState(secondaryTarget, spec, label = "seedSecondary")
    val secondaryContainer by animateColorAsState(secondaryContainerTarget, spec, label = "seedSecondaryContainer")
    val onSecondaryContainer by animateColorAsState(onSecondaryContainerTarget, spec, label = "seedOnSecondaryContainer")
    val tertiary by animateColorAsState(tertiaryTarget, spec, label = "seedTertiary")
    val tertiaryContainer by animateColorAsState(tertiaryContainerTarget, spec, label = "seedTertiaryContainer")
    val onTertiaryContainer by animateColorAsState(onTertiaryContainerTarget, spec, label = "seedOnTertiaryContainer")
    val surfaceContainerLow by animateColorAsState(surfaceContainerLowTarget, spec, label = "seedSurfaceLow")

    return base.copy(
        primary = primary,
        onPrimary = if (primary.luminance() > 0.5f) Color.Black else Color.White,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary = secondary,
        onSecondary = if (secondary.luminance() > 0.5f) Color.Black else Color.White,
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = onSecondaryContainer,
        tertiary = tertiary,
        onTertiary = if (tertiary.luminance() > 0.5f) Color.Black else Color.White,
        tertiaryContainer = tertiaryContainer,
        onTertiaryContainer = onTertiaryContainer,
        surfaceContainerLow = surfaceContainerLow,
    )
}

/** 在 HSV 空间调明度/饱和度（可加色相偏移）得到同色系角色色。 */
private fun Color.tone(
    value: Float,
    saturationScale: Float,
    hueShift: Float = 0f,
    minSaturation: Float = 0f,
): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(toArgb(), hsv)
    hsv[0] = (hsv[0] + hueShift + 360f) % 360f
    hsv[1] = (hsv[1] * saturationScale).coerceIn(minSaturation, 0.85f)
    hsv[2] = value
    return Color(android.graphics.Color.HSVToColor(hsv))
}
