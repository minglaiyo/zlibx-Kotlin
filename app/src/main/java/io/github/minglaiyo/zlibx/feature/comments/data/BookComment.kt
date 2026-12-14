package io.github.minglaiyo.zlibx.feature.comments.data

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
    val userAvatar: String = "",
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
                rawAvatar.startsWith("/") && baseUrl != null -> baseUrl + rawAvatar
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
                text = obj.optString("text"),
                date = obj.optString("date"),
                userName = user?.optString("name").orEmpty(),
                userAvatar = avatar,
                isCurrentUser = user?.optBoolean("isCurrentUser") == true,
            )
        }
    }
}

/** 评论页结果：一次拉全量（500/页，≤4 页去重），带"评论区关闭"标志。 */
data class CommentsPage(
    val comments: List<BookComment> = emptyList(),
    val disabled: Boolean = false,
)
