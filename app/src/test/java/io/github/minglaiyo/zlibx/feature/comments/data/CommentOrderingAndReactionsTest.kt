package io.github.minglaiyo.zlibx.feature.comments.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CommentOrderingAndReactionsTest {

    private fun c(id: Long, parentId: Long? = null) = BookComment(id = id, parentId = parentId, text = "c$id")

    @Test
    fun `newest thread first with replies kept after parent`() {
        // 服务端顺序：最旧在前，回复跟在父评论后
        val server = listOf(c(1), c(2, parentId = 1), c(3))
        val ordered = orderCommentsNewestFirst(server)
        assertEquals(listOf(3L, 1L, 2L), ordered.map { it.id })
    }

    @Test
    fun `orphan reply becomes its own thread at server position`() {
        val server = listOf(c(10, parentId = 999), c(1), c(2, parentId = 1))
        val ordered = orderCommentsNewestFirst(server)
        // 线程 1（10）位置 0，线程 2（1,2）位置 1 → 新的线程 2 在前
        assertEquals(listOf(1L, 2L, 10L), ordered.map { it.id })
    }

    @Test
    fun `nested replies join parent thread`() {
        val server = listOf(c(1), c(2, 1), c(3, 2), c(4))
        val ordered = orderCommentsNewestFirst(server)
        assertEquals(listOf(4L, 1L, 2L, 3L), ordered.map { it.id })
    }

    @Test
    fun `parse reactions from list shape`() {
        val page = JSONObject(
            """{"reactionsInfo":{"reactions":[{"item_id":5,"count":3},{"item_id":6,"count":0}],"isLiked":[{"item_id":5,"status":1},{"item_id":6,"status":0}]}}""",
        )
        val map = parseCommentReactions(page)
        assertEquals(3, map[5L]?.count)
        assertTrue(map[5L]?.liked == true)
        assertEquals(0, map[6L]?.count)
        assertFalse(map[6L]?.liked == true)
    }

    @Test
    fun `parse reactions from map shape`() {
        val page = JSONObject(
            """{"reactionsInfo":{"reactions":{"7":{"count":2}},"isLiked":{"7":1}}}""",
        )
        val map = parseCommentReactions(page)
        assertEquals(2, map[7L]?.count)
        assertTrue(map[7L]?.liked == true)
    }

    @Test
    fun `parse like response picks current comment`() {
        val json = JSONObject(
            """{"likes":[{"item_id":8,"count":4}],"isLiked":[{"item_id":8,"status":1}]}""",
        )
        val r = parseLikeResponse(json, 8)
        assertEquals(4, r?.count)
        assertTrue(r?.liked == true)
        assertNull(parseLikeResponse(json, 99))
    }
}
