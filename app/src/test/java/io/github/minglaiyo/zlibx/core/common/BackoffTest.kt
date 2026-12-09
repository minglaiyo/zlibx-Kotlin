package io.github.minglaiyo.zlibx.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackoffTest {

    @Test
    fun `delay doubles per attempt`() {
        assertEquals(1_000, Backoff.delayMillis(0, jitterFraction = 0.0))
        assertEquals(2_000, Backoff.delayMillis(1, jitterFraction = 0.0))
        assertEquals(4_000, Backoff.delayMillis(2, jitterFraction = 0.0))
        assertEquals(8_000, Backoff.delayMillis(3, jitterFraction = 0.0))
    }

    @Test
    fun `delay is capped`() {
        assertEquals(60_000, Backoff.delayMillis(30, jitterFraction = 0.0))
        assertEquals(60_000, Backoff.delayMillis(100, jitterFraction = 0.0))
    }

    @Test
    fun `negative attempt falls back to base`() {
        assertEquals(1_000, Backoff.delayMillis(-3, jitterFraction = 0.0))
    }

    @Test
    fun `jitter stays inside the configured band`() {
        val noJitter = Backoff.delayMillis(4, jitterFraction = 0.0)
        val minJitter = Backoff.delayMillis(4, jitterFraction = 0.2) { 0.999_999 }
        val maxJitter = Backoff.delayMillis(4, jitterFraction = 0.2) { 0.0 }

        assertEquals(noJitter, maxJitter)
        assertTrue(minJitter < noJitter)
        assertTrue(minJitter >= (noJitter * 0.8).toLong())
    }

    @Test
    fun `delay is never zero`() {
        assertTrue(Backoff.delayMillis(0, baseMillis = 1, jitterFraction = 1.0) { 0.999_999 } >= 1)
    }
}
