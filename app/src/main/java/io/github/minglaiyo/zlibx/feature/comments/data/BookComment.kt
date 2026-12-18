package io.github.minglaiyo.zlibx.feature.comments.data

import io.github.minglaiyo.zlibx.core.common.HtmlText
import org.json.JSONArray
import org.json.JSONObject

/**
 * 一条 Z-Library 站点评论。对照原版 book_comment.dart BookComment.fromJson。
 * `user` 是嵌套对象；头像相对路径按当前线路解析成绝对 URL。
 */
data class BookComment(
    val id: Long,
    val parentId: Long? = null,
    val userId: Long = 0,
    val text: String = "",
    val date: String = "",
    val userName: String = "",
    val userHash: String = "",
    val userAvatar: String = "",
    val dateRelative: String = "",
    val isCurrentUser: Boolean = false,
    val likeCount: Int = 0,
    val isLiked: Boolean = false,
) {
    companion object {
        fun fromJson(obj: JSONObject, baseUrl: String? = null): BookComment {
            val user = obj.optJSONObject("user")
            val rawAvatar = user?.optString("avatar").orEmpty()
                .ifEmpty { user?.optString("cover").orEmpty() }
            val avatar = when {
                rawAvatar.isEmpty() -> ""
                rawAvatar.startsWith("http") -> rawAvatar
                rawAvatar.startsWith("/") && baseUrl != null -> baseUrl.trimEnd('/') + rawAvatar
                else -> rawAvatar
            }
            return BookComment(
                id = obj.optLong("id"),
                parentId = if (obj.has("parent_id") && !obj.isNull("parent_id")) {
                    obj.optLong("parent_id")
                } else {
                    null
                },
                userId = obj.optLong("user_id"),
                text = HtmlText.toPlainText(obj.optString("text")).orEmpty(),
                date = obj.optString("date"),
                userName = user?.optString("name").orEmpty(),
                userHash = user?.optString("hash").orEmpty(),
                userAvatar = avatar,
                dateRelative = user?.optString("dateRelative").orEmpty(),
                isCurrentUser = user?.optBoolean("isCurrentUser") == true,
            )
        }
    }
}

/** 评论页结果：一次拉全量（500/页，与站内一致最多 4 页/1000 条去重），带"评论区关闭"标志。 */
data class CommentsPage(
    val comments: List<BookComment> = emptyList(),
    val disabled: Boolean = false,
)

/** 用户评论页的一条：评论本体 + 所属书（用户评论接口不带在评论里，走 titles 映射）。 */
data class UserCommentEntry(
    val comment: BookComment,
    val bookId: String,
    val bookTitle: String = "",
)

/** 用户评论接口的一页结果。 */
data class UserCommentsPage(
    val entries: List<UserCommentEntry> = emptyList(),
)

/** 一条评论的点赞态（数量 + 当前用户是否已赞）。 */
data class CommentReaction(
    val count: Int = 0,
    val liked: Boolean = false,
)

/**
 * 从评论页响应的 `reactionsInfo`（`{reactions, isLiked}`）解析每条评论的
 * 点赞态。字段形状按原版 comment_reactions_of 容错：数组/对象两种形态都接，
 * 解析不了就跳过（评论保持 0 赞、未赞）。
 */
fun parseCommentReactions(pageJson: JSONObject): Map<Long, CommentReaction> {
    val info = pageJson.optJSONObject("reactionsInfo") ?: return emptyMap()
    return parseReactionPair(info.opt("reactions"), info.opt("isLiked"))
}

/**
 * 解析点赞/取消点赞响应里的 `likes` + `isLiked`（与 reactionsInfo 同形），
 * 取 [commentId] 对应的新点赞态；响应里没有该条时返回 null。
 */
fun parseLikeResponse(json: JSONObject, commentId: Long): CommentReaction? {
    val map = parseReactionPair(json.opt("likes"), json.opt("isLiked"))
    return map[commentId]
}

private fun parseReactionPair(reactionsRaw: Any?, isLikedRaw: Any?): Map<Long, CommentReaction> {
    val counts = HashMap<Long, Int>()
    val liked = HashSet<Long>()

    when (reactionsRaw) {
        is JSONArray -> {
            for (i in 0 until reactionsRaw.length()) {
                val entry = reactionsRaw.optJSONObject(i) ?: continue
                val id = entry.optLong("item_id", 0L)
                if (id == 0L) continue
                counts[id] = entry.optInt("count", 0)
            }
        }
        is JSONObject -> {
            val keys = reactionsRaw.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val id = key.toLongOrNull() ?: continue
                val value = reactionsRaw.opt(key)
                val count = when (value) {
                    is JSONObject -> value.optInt("count", 0)
                    is Number -> value.toInt()
                    else -> value?.toString()?.toIntOrNull() ?: 0
                }
                counts[id] = count
            }
        }
    }

    when (isLikedRaw) {
        is JSONArray -> {
            for (i in 0 until isLikedRaw.length()) {
                val entry = isLikedRaw.optJSONObject(i) ?: continue
                val id = entry.optLong("item_id", 0L)
                if (id != 0L && entry.optInt("status", 0) == 1) liked.add(id)
            }
        }
        is JSONObject -> {
            val keys = isLikedRaw.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val id = key.toLongOrNull() ?: continue
                val value = isLikedRaw.opt(key)
                val on = value == true ||
                    (value as? Number)?.toInt() == 1 ||
                    value?.toString() == "1" ||
                    value?.toString() == "true"
                if (on) liked.add(id)
            }
        }
    }

    val out = HashMap<Long, CommentReaction>()
    for (id in counts.keys + liked) {
        out[id] = CommentReaction(count = counts[id] ?: 0, liked = id in liked)
    }
    return out
}

/**
 * 把服务端顺序（最旧在前、回复跟在父评论后）重排成最新线程在前：
 * 每个顶层评论连同它的回复组成一个线程，线程内保持服务端顺序，线程之间
 * 反转。父评论缺失的回复当作独立线程（保留它自己的服务端位置）。
 * 对照原版 orderCommentsNewestFirst。
 */
fun orderCommentsNewestFirst(serverOrder: List<BookComment>): List<BookComment> {
    val threads = ArrayList<MutableList<BookComment>>()
    val threadPositions = ArrayList<Int>()
    val threadOf = HashMap<Long, Int>()
    val pending = HashMap<Long, MutableList<BookComment>>()
    val pendingFirstIndex = HashMap<Long, Int>()

    fun place(comment: BookComment, threadIndex: Int) {
        threads[threadIndex].add(comment)
        threadOf[comment.id] = threadIndex
        // 等这条评论的回复（以及它们的子回复）一并归入同一线程。
        val waiting = pending.remove(comment.id)
        if (waiting != null) {
            for (reply in waiting) place(reply, threadIndex)
        }
    }

    for ((i, comment) in serverOrder.withIndex()) {
        val parentId = comment.parentId
        if (parentId == null) {
            threads.add(ArrayList())
            threadPositions.add(i)
            place(comment, threads.size - 1)
        } else if (threadOf.containsKey(parentId)) {
            place(comment, threadOf[parentId]!!)
        } else {
            pending.getOrPut(parentId) { ArrayList() }.add(comment)
            if (!pendingFirstIndex.containsKey(parentId)) pendingFirstIndex[parentId] = i
        }
    }
    for ((parentId, replies) in pending) {
        threads.add(replies)
        threadPositions.add(pendingFirstIndex[parentId] ?: 0)
    }

    val order = threads.indices.sortedByDescending { threadPositions[it] }
    val ordered = ArrayList<BookComment>(serverOrder.size)
    for (index in order) ordered.addAll(threads[index])
    return ordered
}
