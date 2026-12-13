package io.github.minglaiyo.zlibx.core.common

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class TransientRetryTest {

    @Test
    fun `retryable failure is retried and then succeeds`() = runTest {
        val attempts = mutableListOf<Int>()
        val result = TransientRetry.run { attempt ->
            attempts += attempt
            if (attempt == 0) {
                AppResult.Failure(AppError.Network(NetworkKind.IO, cause = IOException()))
            } else {
                AppResult.Success("ok")
            }
        }
        assertEquals("ok", (result as AppResult.Success).value)
        assertEquals(listOf(0, 1), attempts)
    }

    @Test
    fun `non retryable failure is returned without retry`() = runTest {
        val attempts = mutableListOf<Int>()
        val result = TransientRetry.run { attempt ->
            attempts += attempt
            AppResult.Failure(AppError.Network(NetworkKind.CLIENT, httpCode = 400))
        }
        assertTrue(result is AppResult.Failure)
        assertEquals(listOf(0), attempts)
    }

    @Test
    fun `parse failure is not retried`() = runTest {
        val attempts = mutableListOf<Int>()
        val result = TransientRetry.run { attempt ->
            attempts += attempt
            AppResult.Failure(AppError.Parse())
        }
        assertTrue(result is AppResult.Failure)
        assertEquals(listOf(0), attempts)
    }

    @Test
    fun `persistent retryable failure exhausts attempts`() = runTest {
        val attempts = mutableListOf<Int>()
        val result = TransientRetry.run(extraAttempts = 2, firstDelayMillis = 1) { attempt ->
            attempts += attempt
            AppResult.Failure(AppError.Network(NetworkKind.TIMEOUT))
        }
        assertTrue(result is AppResult.Failure)
        assertEquals(listOf(0, 1, 2), attempts)
    }

    @Test
    fun `success on first attempt does not retry`() = runTest {
        val attempts = mutableListOf<Int>()
        val result = TransientRetry.run { attempt ->
            attempts += attempt
            AppResult.Success(42)
        }
        assertEquals(42, (result as AppResult.Success).value)
        assertEquals(listOf(0), attempts)
    }
}
