package io.github.minglaiyo.zlibx.core.common

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class BackgroundParsingTest {

    @Test
    fun `block runs on a background thread and returns its value`() = runTest {
        val callerThread = Thread.currentThread()
        var blockThread: Thread? = null

        val value = BackgroundParsing.run {
            blockThread = Thread.currentThread()
            42
        }

        assertEquals(42, value)
        assertNotSame(callerThread, blockThread)
    }

    @Test
    fun `runCatching wraps failures instead of throwing`() = runTest {
        // 协程跨线程恢复异常时会复制一份对象补栈，所以只比类型和消息。
        val thrown = BackgroundParsing.runCatching<Int> { throw IllegalStateException("bad json") }
            .exceptionOrNull()

        assertTrue(thrown is IllegalStateException)
        assertEquals("bad json", thrown?.message)
        assertEquals("ok", BackgroundParsing.runCatching { "ok" }.getOrThrow())
    }

    @Test
    fun `runCatching does not swallow cancellation`() = runTest {
        val entered = CompletableDeferred<Unit>()
        val job = launch {
            val result = BackgroundParsing.runCatching {
                entered.complete(Unit)
                Thread.sleep(300)
                "done"
            }
            // 取消若被吞成结果，会走到这里。
            fail("cancelled coroutine must not receive a result: $result")
        }
        entered.await()
        job.cancelAndJoin()
        assertTrue(job.isCancelled)
    }
}
