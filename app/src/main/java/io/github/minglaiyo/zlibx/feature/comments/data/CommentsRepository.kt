package io.github.minglaiyo.zlibx.feature.comments.data

import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.core.common.BackgroundParsing
import io.github.minglaiyo.zlibx.core.common.NetworkKind
import io.github.minglaiyo.zlibx.core.network.DomainFailover
import io.github.minglaiyo.zlibx.core.network.NetworkClient
import kotlinx.coroutines.flow.first
import org.json.JSONObject
import javax.inject.Inject

/**
 * Z-Library 站点评论（papi JSON，非 eapi）。对照原版
 * zlibrary_search.dart getBookComments / postBookComment / likeBookComment /
 * deleteBookComment 与 book_comments_controller.dart 的分页组装。
 *
 * 读：GET /papi/comments/book/{bookId}/{page}?limit=500，**page 从 0 起**
 * （站内计数器从 0 开始；请求 1 会直接跳过第一页），翻到短页或去重无新增
 * 为止，最多 4 页/1000 条。需要登录会话。
 */
class CommentsRepository @Inject constructor(
    private val networkClient: NetworkClient,
    private val domainFailover: DomainFailover,
) {

    suspend fun loadAll(bookId: String): AppResult<CommentsPage> {
        val collected = mutableListOf<BookComment>()
        val seen = HashSet<Long>()
        var page = 0
        var disabled = false
        val baseUrl = runCatching { networkClient.baseUrlRepository.baseUrl.first() }.getOrNull()
        while (page < MAX_PAGES && collected.size < MAX_COMMENTS) {
            val result = domainFailover.run { override ->
                networkClient.get(
                    urlOrPath = "/papi/comments/book/$bookId/$page?limit=$PAGE_LIMIT",
                    headers = mapOf("source" to "android"),
                    parse = { it },
                    baseUrlOverride = override,
                )
            }
            val raw = when (result) {
                is AppResult.Success -> result.value
                is AppResult.Failure -> return result
            }
            val json = runCatching { JSONObject(raw) }.getOrElse {
                return AppResult.Failure(AppError.Parse(it.message ?: "bad json"))
            }
            if (!isSuccess(json)) {
                return AppResult.Failure(
                    AppError.Network(
                        kind = NetworkKind.CLIENT,
                        message = errorMessageOf(json, "comments failed"),
                    ),
                )
            }
            if (json.optBoolean("commentsDisabled")) {
                disabled = true
                break
            }
            val list = json.optJSONArray("comments")
                ?: return AppResult.Failure(AppError.Parse("comments response had no list"))
            val reactions = parseCommentReactions(json)
            var newCount = 0
            // 整页评论的解析（含 HTML 转纯文本）是 CPU 工作，放后台线程。
            val parsedComments = BackgroundParsing.run {
                List(list.length()) { i -> list.optJSONObject(i)?.let { BookComment.fromJson(it, baseUrl) } }
            }
            for (parsed in parsedComments) {
                var comment = parsed ?: continue
                val reaction = reactions[comment.id]
                if (reaction != null) {
                    comment = comment.copy(
                        likeCount = reaction.count,
                        isLiked = reaction.liked,
                    )
                }
                if (seen.add(comment.id)) {
                    collected.add(comment)
                    newCount++
                }
            }
            // 后续页全是已见过的评论 = 分页重叠，直接停。
            if (newCount == 0) break
            if (list.length() < PAGE_LIMIT) break
            page++
        }
        return AppResult.Success(CommentsPage(comments = collected, disabled = disabled))
    }

    suspend fun post(bookId: String, text: String, parentId: Long? = null): AppResult<BookComment> {
        val body = JSONObject().apply {
            put("hash", "")
            put("object", "book")
            put("object_id", bookId)
            put("text", text)
            if (parentId != null) put("parent_id", parentId)
        }.toString()
        val result = networkClient.postRaw(
            urlOrPath = "/papi/comments/add",
            body = body,
            contentType = TEXT_PLAIN,
            parse = { it },
        )
        val raw = when (result) {
            is AppResult.Success -> result.value
            is AppResult.Failure -> return result
        }
        val json = runCatching { JSONObject(raw) }.getOrElse {
            return AppResult.Failure(AppError.Parse(it.message ?: "bad json"))
        }
        if (!isSuccess(json)) {
            return AppResult.Failure(
                AppError.Network(
                    kind = NetworkKind.CLIENT,
                    message = errorMessageOf(json, "post comment failed"),
                ),
            )
        }
        val obj = json.optJSONObject("comment")
            ?: return AppResult.Failure(AppError.Parse("post comment had no comment"))
        return AppResult.Success(BookComment.fromJson(obj))
    }

    suspend fun like(commentId: Long, like: Boolean): AppResult<CommentReaction> {
        val result = networkClient.postRaw(
            urlOrPath = "/papi/comments/like/$commentId/${if (like) 1 else 0}",
            body = "{}",
            contentType = TEXT_PLAIN,
            parse = { it },
        )
        val raw = when (result) {
            is AppResult.Success -> result.value
            is AppResult.Failure -> return result
        }
        val json = runCatching { JSONObject(raw) }.getOrElse {
            return AppResult.Failure(AppError.Parse(it.message ?: "bad json"))
        }
        if (!isSuccess(json)) {
            return AppResult.Failure(
                AppError.Network(
                    kind = NetworkKind.CLIENT,
                    message = errorMessageOf(json, "like failed"),
                ),
            )
        }
        val reaction = parseLikeResponse(json, commentId)
            ?: return AppResult.Failure(AppError.Parse("like response had no update"))
        return AppResult.Success(reaction)
    }

    suspend fun delete(commentId: Long): AppResult<Unit> {
        val result = networkClient.delete("/papi/comments/delete/$commentId", parse = { it })
        val raw = when (result) {
            is AppResult.Success -> result.value
            is AppResult.Failure -> return result
        }
        val json = runCatching { JSONObject(raw) }.getOrElse {
            return AppResult.Failure(AppError.Parse(it.message ?: "bad json"))
        }
        if (!isSuccess(json)) {
            return AppResult.Failure(
                AppError.Network(
                    kind = NetworkKind.CLIENT,
                    message = errorMessageOf(json, "delete comment failed"),
                ),
            )
        }
        return AppResult.Success(Unit)
    }

    /**
     * 一个用户发布的评论（我的评论 / 他人资料页共用端点，对照原版
     * getMyComments / getUserComments）：GET /papi/comments/user/{userId}/{page}?limit=500。
     * 响应的 comments 是以评论 id 为键的 MAP（不是数组），每条带
     * object_id（书 id）；书名走 commentsTitles 映射（book 数组或 map
     * 两种形态都接）。page 从 0 起，与书评接口同款。
     */
    suspend fun userComments(userId: String, page: Int = 0): AppResult<UserCommentsPage> {
        if (userId.isEmpty()) {
            return AppResult.Failure(
                AppError.Network(kind = NetworkKind.CLIENT, message = "missing user id"),
            )
        }
        val baseUrl = runCatching { networkClient.baseUrlRepository.baseUrl.first() }.getOrNull()
        val result = domainFailover.run { override ->
            networkClient.get(
                urlOrPath = "/papi/comments/user/$userId/$page?limit=$PAGE_LIMIT",
                headers = mapOf("source" to "android"),
                parse = { it },
                baseUrlOverride = override,
            )
        }
        val raw = when (result) {
            is AppResult.Success -> result.value
            is AppResult.Failure -> return result
        }
        val json = runCatching { JSONObject(raw) }.getOrElse {
            return AppResult.Failure(AppError.Parse(it.message ?: "bad json"))
        }
        if (!isSuccess(json)) {
            return AppResult.Failure(
                AppError.Network(
                    kind = NetworkKind.CLIENT,
                    message = errorMessageOf(json, "user comments failed"),
                ),
            )
        }
        val map = json.optJSONObject("comments")
            ?: return AppResult.Failure(AppError.Parse("user comments response had no map"))
        // 整页评论的解析（含 HTML 转纯文本）是 CPU 工作，放后台线程。
        val entries = BackgroundParsing.run {
            val reactions = parseCommentReactions(json)
            val titles = parseCommentTitles(json)
            buildList {
                for (key in map.keys()) {
                    val obj = map.optJSONObject(key) ?: continue
                    val bookId = when (val v = obj.opt("object_id")) {
                        is Number -> v.toLong().toString()
                        else -> v?.toString().orEmpty()
                    }
                    var comment = BookComment.fromJson(obj, baseUrl)
                    val reaction = reactions[comment.id]
                    if (reaction != null) {
                        comment = comment.copy(likeCount = reaction.count, isLiked = reaction.liked)
                    }
                    add(
                        UserCommentEntry(
                            comment = comment,
                            bookId = bookId,
                            bookTitle = titles[bookId].orEmpty(),
                        ),
                    )
                }
            }
        }
        return AppResult.Success(UserCommentsPage(entries = entries))
    }

    /** commentsTitles 映射：`{"book": [...]}` 或 `{"book": {id: 标题}}` 两种形态。 */
    private fun parseCommentTitles(pageJson: JSONObject): Map<String, String> {
        val out = HashMap<String, String>()
        val books = pageJson.optJSONObject("commentsTitles")?.opt("book") ?: return out
        when (books) {
            is org.json.JSONArray -> {
                for (i in 0 until books.length()) {
                    val entry = books.optJSONObject(i) ?: continue
                    val id = when (val v = entry.opt("book_id") ?: entry.opt("id") ?: entry.opt("object_id")) {
                        is Number -> v.toLong().toString()
                        else -> v?.toString().orEmpty()
                    }
                    val title = entry.optString("title").ifEmpty { entry.optString("name") }
                    if (id.isNotEmpty() && title.isNotEmpty()) out[id] = title
                }
            }
            is JSONObject -> {
                val keys = books.keys()
                while (keys.hasNext()) {
                    val id = keys.next()
                    val value = books.opt(id)
                    val title = when (value) {
                        is String -> value
                        is JSONObject -> value.optString("title").ifEmpty { value.optString("name") }
                        else -> value?.toString().orEmpty()
                    }
                    if (title.isNotEmpty()) out[id] = title
                }
            }
        }
        return out
    }

    /** 原版 _isSuccess：success 缺失视为 true；0/false 为失败。 */
    private fun isSuccess(json: JSONObject): Boolean {
        if (!json.has("success") || json.isNull("success")) return true
        return when (val s = json.opt("success")) {
            is Boolean -> s
            is Number -> s.toInt() != 0
            else -> s.toString() == "1" || s.toString().equals("true", ignoreCase = true)
        }
    }

    private fun errorMessageOf(json: JSONObject, fallback: String): String {
        val msg = json.optString("error").trim().ifEmpty { json.optString("message").trim() }
        return msg.ifEmpty { fallback }
    }

    companion object {
        /** 与原版 BookCommentsController.fetchLimit 一致。 */
        const val PAGE_LIMIT = 500
        /** 与原版 maxFetchPages 一致（500 × 2 上限内最多 4 页探测）。 */
        const val MAX_PAGES = 4
        /** 与原版 maxFetchComments 一致。 */
        const val MAX_COMMENTS = 1000

        /** 原版 _postText 的 Content-Type（papi 写接口吃 text/plain 里的 JSON）。 */
        private const val TEXT_PLAIN = "text/plain;charset=UTF-8"
    }
}
