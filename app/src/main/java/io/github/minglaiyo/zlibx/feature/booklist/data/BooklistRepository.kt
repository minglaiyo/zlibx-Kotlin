package io.github.minglaiyo.zlibx.feature.booklist.data

import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.core.common.NetworkKind
import io.github.minglaiyo.zlibx.core.network.NetworkClient
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject

/** 用户书单 + 本书是否已在其中的成员关系。 */
data class BooklistMembership(
    val booklistId: Long,
    val title: String,
    val readlistBookId: Long? = null,
) {
    val isMember: Boolean get() = readlistBookId != null
}

/**
 * 加入书单数据层（对照原版 zlibrary_booklist_membership.dart）。
 * - 列表/成员状态：GET /papi/booklist/current-user/{bookId}
 * - 加入：GET /papi/booklist/{listId}/add-book/{bookId}
 * - 移除：GET /papi/booklist/{listId}/remove-book/{readlistBookId}
 * 未登录时这些端点会返回拒绝（会话 Cookie 注入链路与收藏一致）。
 */
class BooklistRepository @Inject constructor(
    private val networkClient: NetworkClient,
) {

    suspend fun listsForBook(bookId: String): AppResult<List<BooklistMembership>> {
        val result = networkClient.get("/papi/booklist/current-user/$bookId", parse = { it })
        val raw = when (result) {
            is AppResult.Success -> result.value
            is AppResult.Failure -> return result
        }
        val json = runCatching { JSONObject(raw) }.getOrElse {
            return AppResult.Failure(AppError.Parse(it.message))
        }
        if (json.optInt("success") != 1) {
            return AppResult.Failure(
                AppError.Network(NetworkKind.CLIENT, message = json.optString("error").ifEmpty { json.optString("message") }),
            )
        }
        val arr: org.json.JSONArray = json.optJSONArray("booklists")
            ?: json.optJSONArray("booklistsindex")
            ?: json.optJSONArray("list")
            ?: return AppResult.Success(emptyList())
        val out = mutableListOf<BooklistMembership>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = optLong(obj, "id") ?: continue
            out.add(
                BooklistMembership(
                    booklistId = id,
                    title = obj.optString("title").ifEmpty { obj.optString("name") },
                    readlistBookId = optLong(obj, "readlistBookId"),
                ),
            )
        }
        return AppResult.Success(out)
    }

    suspend fun add(listId: Long, bookId: String): AppResult<Unit> {
        val result = networkClient.get(
            "/papi/booklist/$listId/add-book/$bookId",
            parse = { it },
        )
        return toUnit(result)
    }

    suspend fun remove(listId: Long, entryId: Long): AppResult<Unit> {
        val result = networkClient.get(
            "/papi/booklist/$listId/remove-book/$entryId",
            parse = { it },
        )
        return toUnit(result)
    }

    private fun toUnit(result: AppResult<String>): AppResult<Unit> = when (result) {
        is AppResult.Success -> {
            val ok = runCatching { JSONObject(result.value).optInt("success") == 1 }.getOrDefault(true)
            if (ok) AppResult.Success(Unit)
            else AppResult.Failure(AppError.Network(NetworkKind.SERVER, message = "write failed"))
        }
        is AppResult.Failure -> result
    }

    private fun optLong(obj: org.json.JSONObject, key: String): Long? =
        if (obj.has(key) && !obj.isNull(key)) obj.optLong(key) else null
}
