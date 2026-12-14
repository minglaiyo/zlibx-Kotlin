package io.github.minglaiyo.zlibx.feature.comments.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.json.JSONObject

class BookCommentTest {

    @Test
    fun `parse top level comment with nested user`() {
        val json = JSONObject(
            """{"id":123,"user_id":9,"text":"你好","date":"2022-05-20 18:42:37","user":{"name":"Alice","avatar":"/avatars/a.jpg","isCurrentUser":true}}""",
        )
        val c = BookComment.fromJson(json)
        assertEquals(123L, c.id)
        assertEquals("你好", c.text)
        assertEquals("Alice", c.userName)
        assertNull(c.parentId)
        assertTrue(c.isCurrentUser)
        assertEquals("/avatars/a.jpg", c.userAvatar)
    }

    @Test
    fun `parse reply with parent id`() {
        val json = JSONObject(
            """{"id":124,"parent_id":123,"text":"回复","user":{"name":"Bob"}}""",
        )
        val c = BookComment.fromJson(json)
        assertEquals(123L, c.parentId)
        assertEquals("回复", c.text)
        assertEquals("Bob", c.userName)
    }

    @Test
    fun `absolute avatar kept`() {
        val json = JSONObject(
            """{"id":1,"text":"x","user":{"name":"C","avatar":"https://cdn.example/a.jpg"}}""",
        )
        assertEquals("https://cdn.example/a.jpg", BookComment.fromJson(json).userAvatar)
    }
}
