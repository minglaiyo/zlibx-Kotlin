package io.github.minglaiyo.zlibx.core.auth

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 多账号会话：编解码 roundtrip 与 SessionManager 切换/移除语义。 */
class AccountCodecTest {

    @Test
    fun `codec roundtrip keeps all fields`() {
        val accounts = listOf(
            SessionSnapshot("111", "keyA", email = "a@x.com", name = "Alice", downloadsLeft = 8),
            SessionSnapshot("222", "keyB", email = "b@x.com", name = "", downloadsLeft = null),
        )
        val decoded = AccountCodec.decode(AccountCodec.encode(accounts))
        assertEquals(accounts, decoded)
    }

    @Test
    fun `codec drops invalid entries`() {
        val json = AccountCodec.encode(listOf(SessionSnapshot("111", "keyA")))
        val decoded = AccountCodec.decode(json)
        assertEquals(1, decoded.size)
        assertEquals("111", decoded[0].userId)
    }

    @Test
    fun `codec tolerates malformed json`() {
        assertTrue(AccountCodec.decode("not json").isEmpty())
        assertTrue(AccountCodec.decode("").isEmpty())
        assertTrue(AccountCodec.decode("{\"x\":1}").isEmpty())
    }

    @Test
    fun `switchTo restores saved credentials as current session`() = runTest {
        val manager = SessionTestEnv.newManager()
        val a = SessionSnapshot("111", "keyA", name = "A")
        val b = SessionSnapshot("222", "keyB", name = "B")

        manager.update(a)
        manager.update(b)
        assertEquals("222", manager.current()?.userId)

        val switched = manager.switchTo("111")
        assertNotNull(switched)
        assertEquals("111", manager.current()?.userId)
        assertEquals("keyA", manager.current()?.userKey)
        // 最近使用置顶：111 排最前。
        assertEquals("111", manager.accountsFlow.first().first().userId)
    }

    @Test
    fun `switchTo unknown user keeps current session`() = runTest {
        val manager = SessionTestEnv.newManager()
        val a = SessionSnapshot("111", "keyA")
        manager.update(a)
        assertNull(manager.switchTo("999"))
        assertEquals("111", manager.current()?.userId)
    }

    @Test
    fun `removeAccount clears session only when removing current`() = runTest {
        val manager = SessionTestEnv.newManager()
        val a = SessionSnapshot("111", "keyA")
        val b = SessionSnapshot("222", "keyB")
        manager.update(a)
        manager.update(b)

        // 移除非当前账号：登录态不动，列表减一。
        manager.removeAccount("111")
        assertEquals("222", manager.current()?.userId)
        assertEquals(listOf("222"), manager.accountsFlow.first().map { it.userId })

        // 移除当前账号：回到未登录态。
        manager.removeAccount("222")
        assertNull(manager.current())
        assertTrue(manager.accountsFlow.first().isEmpty())
    }

    @Test
    fun `logoutCurrent keeps saved accounts for quick switch back`() = runTest {
        val manager = SessionTestEnv.newManager()
        manager.update(SessionSnapshot("111", "keyA"))
        manager.logoutCurrent()
        assertNull(manager.current())
        assertEquals(listOf("111"), manager.accountsFlow.first().map { it.userId })
    }

    @Test
    fun `invalid snapshots are never stored as accounts`() = runTest {
        val manager = SessionTestEnv.newManager()
        manager.update(SessionSnapshot("", "key"))
        assertNull(manager.current())
        assertTrue(manager.accountsFlow.first().isEmpty())
    }

    @Test
    fun `switchTo fails for account not in list and falls back`() = runTest {
        val manager = SessionTestEnv.newManager()
        manager.update(SessionSnapshot("111", "keyA"))
        // 222 不在账号列表：switchTo 返回 null 且当前登录不动。
        assertNull(manager.switchTo("222"))
        assertEquals("111", manager.current()?.userId)
        assertFalse(manager.accountsFlow.first().any { it.userId == "222" })
    }
}
