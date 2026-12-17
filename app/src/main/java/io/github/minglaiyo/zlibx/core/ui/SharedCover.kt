@file:OptIn(ExperimentalSharedTransitionApi::class)

package io.github.minglaiyo.zlibx.core.ui

import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import io.github.minglaiyo.zlibx.core.designsystem.ExpressiveSpring

/**
 * 封面共享元素基础设施。
 *
 * 结构（在 ZlibxApp 装配）：
 * - `SharedTransitionLayout` 包住 NavHost，其 receiver 经
 *   [LocalSharedTransitionScope] 下发；
 * - NavHost 每个目的地 content 的 receiver（AnimatedContentScope）经
 *   [LocalAnimatedContentScope] 下发（每页一个 [SharedKeyRegistry]）。
 * 列表封面与详情 Hero 用同一 key `cover-<bookId>` 时自动配对动画；
 * 任一 local 缺失或 key 为空时 [sharedCover] 是 no-op，安全降级为
 * 普通页面转场。
 *
 * 列表侧 key 来源：BookListRow/BookGridCard 的现有签名没有 book id，
 * feature 屏又不在本组可改范围，故采用「点击回填」：行被点击时先把
 * 自己的 coverUrl 记入 [SharedCoverClickState.clickedCoverUrl]，随后
 * 导航层 openDetail 把目标 id 记入 pendingBookId；coverUrl 与记录
 * 一致的行随即采用 key `cover-<pendingBookId>`，与详情 Hero 配对。
 * 返回时记录仍在，列表重组后同一行重新采用同一 key，反向配对。
 * 同一屏多行 coverUrl 相同（同一本书出现在两个分区等）时由每页的
 * [SharedKeyRegistry] 先到先得，其余行不启用，避免重复 key。
 */
val LocalSharedTransitionScope = compositionLocalOf<SharedTransitionScope?> { null }

/** 当前目的地页的 AnimatedContentScope（NavHost composable receiver）。 */
val LocalAnimatedContentScope = compositionLocalOf<AnimatedContentScope?> { null }

/** 点击回填状态，应用级单例（ZlibxApp remember 后下发）。 */
val LocalSharedCoverClickState = compositionLocalOf<SharedCoverClickState?> { null }

/** 每页一个的共享 key 去重注册表。 */
val LocalSharedKeyRegistry = compositionLocalOf<SharedKeyRegistry?> { null }

/** 封面共享 key 规则：`cover-<bookId>`；id 空白返回 null（不启用）。 */
fun coverSharedKey(bookId: String?): String? =
    bookId?.takeIf { it.isNotBlank() }?.let { "cover-$it" }

/** 点击回填状态：被点行的封面 URL + 即将打开的详情 book id。 */
class SharedCoverClickState {
    var clickedCoverUrl by mutableStateOf<String?>(null)
    var pendingBookId by mutableStateOf<String?>(null)
}

/**
 * 同一目的地页内共享 key 先到先得注册表。仅主线程访问
 * （组合/DisposableEffect 均在主线程），无需同步。
 */
class SharedKeyRegistry {
    private val claims = mutableMapOf<String, Any>()

    fun tryClaim(key: String, token: Any): Boolean {
        val existing = claims[key]
        return if (existing == null || existing === token) {
            claims[key] = token
            true
        } else {
            false
        }
    }

    fun release(key: String, token: Any) {
        if (claims[key] === token) claims.remove(key)
    }
}

/**
 * 给封面挂共享元素 bounds。key 为空或不在 SharedTransitionLayout /
 * NavHost 目的地内时原样返回 modifier。
 */
@Composable
fun Modifier.sharedCover(key: String?): Modifier {
    val sharedScope = LocalSharedTransitionScope.current
    val animatedScope = LocalAnimatedContentScope.current
    if (key.isNullOrBlank() || sharedScope == null || animatedScope == null) return this
    return with(sharedScope) {
        val state = rememberSharedContentState(key = key)
        this@sharedCover.sharedBounds(
            sharedContentState = state,
            animatedVisibilityScope = animatedScope,
            boundsTransform = { _: Rect, _: Rect -> ExpressiveSpring.sharedCover<Rect>() },
        )
    }
}

/**
 * 列表行自动采用的共享 key（点击回填，见文件头说明）。
 * 仅可点击、coverUrl 为真实封面（排除占位图）、且与最近一次点击
 * 记录一致时才候选；再经本页注册表去重后返回。
 */
@Composable
fun rememberAdoptedCoverKey(coverUrl: String?, clickable: Boolean): String? {
    val clickState = LocalSharedCoverClickState.current
    val registry = LocalSharedKeyRegistry.current
    val candidate = if (
        clickable &&
        !coverUrl.isNullOrBlank() &&
        !coverUrl.contains("cover-not-exists") &&
        coverUrl == clickState?.clickedCoverUrl
    ) {
        coverSharedKey(clickState?.pendingBookId)
    } else {
        null
    }
    val token = remember { Any() }
    // 在 remember 计算里 claim，使 key 在同一组合帧内生效（点击帧与
    // 导航转场同帧，晚一帧可能错过配对）。组合被丢弃时 claim 可能
    // 残留到本页注册表销毁为止——后果仅是该 key 本页不再动画，
    // 不崩溃。candidate 变化时旧 claim 由下方 DisposableEffect 释放。
    val claimed = remember(candidate, registry) {
        candidate?.let { registry?.tryClaim(it, token) ?: true } ?: false
    }
    DisposableEffect(candidate, claimed, registry) {
        onDispose {
            if (claimed && candidate != null) registry?.release(candidate, token)
        }
    }
    return if (claimed) candidate else null
}
