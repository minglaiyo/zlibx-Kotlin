package io.github.minglaiyo.zlibx.core.ui

import androidx.compose.runtime.compositionLocalOf

/**
 * 长按书籍要操作的书：只带收藏与加入书单需要的最小信息（书 id + 书名），
 * 不把领域模型（SearchBook 等）引进 core/ui。
 */
data class BookActionTarget(
    val bookId: String,
    val title: String,
)

/**
 * 根节点提供的「长按书籍」接管器（见 BookActionsHost）。为 null 时
 * [BookGridCard] / [BookListRow] 的卡片/行不响应长按，保持纯单击行为。
 */
val LocalBookLongPressAction = compositionLocalOf<((BookActionTarget) -> Unit)?> { null }
