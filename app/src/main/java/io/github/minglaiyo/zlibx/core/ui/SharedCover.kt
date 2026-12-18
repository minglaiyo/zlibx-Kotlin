package io.github.minglaiyo.zlibx.core.ui

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * 被点封面的记录（原封面共享元素基础设施，morph 已于
 * 2026-12-18 因真机转场卡顿整套去掉，文件名保留避免推送
 * 机制无法删文件）。
 *
 * 现在只剩一个用途：详情页取色提前量。列表行被点击时把自己的
 * coverUrl 记入 [SharedCoverClickState.clickedCoverUrl]，导航层
 * openDetail 把目标 id 记入 pendingBookId；详情页 Loading 阶段
 * 校验 pendingBookId 对得上当前书后，用该封面 URL 与详情请求
 * 并行取色，正文出现时 Hero 底色已就位，不在转场中途变色。
 */
val LocalSharedCoverClickState = compositionLocalOf<SharedCoverClickState?> { null }

/** 点击记录：被点行的封面 URL + 即将打开的详情 book id。 */
class SharedCoverClickState {
    var clickedCoverUrl by mutableStateOf<String?>(null)
    var pendingBookId by mutableStateOf<String?>(null)
}
