package io.github.minglaiyo.zlibx.feature.comments.data

import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.core.network.DomainFailover
import io.github.minglaiyo.zlibx.core.network.NetworkClient
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject

/**
 * Z-Library 站点评论（papi JSON，非 eapi）。对照原版
 * zlibrary_search.dart getBookComments / postBookComment / likeBookComment /
 * deleteBookComment 与 book_comments_controller.dart 的分页组装。
 *
 * 读：GET /papi/comments/book/{bookId}/{page}?limit=500，翻到短页为止，
 * 按 id 去重（原版 ≤4 页 1000 条）。
 */
class CommentsRepository @Inject constructor(
    private val networkClient: NetworkClient,
    private val domainFailover: DomainFailover,
) {

    suspend fun loadAll(bookId: String): AppResult<CommentsPage> {
        val collected = mutableListOf<BookComment>()
        val seen = HashSet<Long>()
        var page = 1
        var disabled = false
        while (page <= MAX_PAGES) {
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
            if (json.optBoolean("commentsDisabled")) {
                disabled = true
                break
            }
            val list: JSONArray = json.optJSONArray("comments") ?: JSONArray()
            for (i in 0 until list.length()) {
                val obj = list.optJSONObject(i) ?: continue
                val comment = BookComment.fromJson(obj)
                if (seen.add(comment.id)) collected.add(comment)
            }
            if (list.length() < PAGE_LIMIT) break
            page++
        }
        // 本地线程组装：最新在前（原版按 createdAt 排序，这里服务端已按时间倒序，
        // 保序即可；回复插到父评论之后由 UI 层做）。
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
        val result = networkClient.postRaw("/papi/comments/add", body, parse = { it })
        val raw = when (result) {
            is AppResult.Success -> result.value
            is AppResult.Failure -> return result
        }
        val json = runCatching { JSONObject(raw) }.getOrElse {
            return AppResult.Failure(AppError.Parse(it.message ?: "bad json"))
        }
        if (json.optInt("success") != 1) {
            return AppResult.Failure(
                AppError.Network(
                    kind = io.github.minglaiyo.zlibx.core.common.NetworkKind.SERVER,
                    message = json.optString("error").ifEmpty { json.optString("message") },
                ),
            )
        }
        val obj = json.optJSONObject("comment") ?: return AppResult.Failure(AppError.Parse("no comment"))
        return AppResult.Success(BookComment.fromJson(obj))
    }

    suspend fun like(commentId: Long, like: Boolean): AppResult<Unit> {
        val result = networkClient.postRaw(
            "/papi/comments/like/$commentId/${if (like) 1 else 0}",
            "{}",
            parse = { it },
        )
        return when (result) {
            is AppResult.Success -> AppResult.Success(Unit)
            is AppResult.Failure -> result
        }
    }

    suspend fun delete(commentId: Long): AppResult<Unit> {
        val result = networkClient.delete("/papi/comments/delete/$commentId", parse = { it })
        return when (result) {
            is AppResult.Success -> AppResult.Success(Unit)
            is AppResult.Failure -> result
        }
    }

    companion object {
        const val PAGE_LIMIT = 500
        const val MAX_PAGES = 4
    }
}
