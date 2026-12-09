package io.github.minglaiyo.zlibx.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class AppErrorTest {

    @Test
    fun `401 maps to session expired and is not retryable`() {
        val error = AppErrors.fromHttp(401)
        assertTrue(error is AppError.Auth)
        assertEquals(AuthKind.SESSION_EXPIRED, (error as AppError.Auth).kind)
        assertFalse(error.retryable)
    }

    @Test
    fun `404 maps to client error and is not retryable`() {
        val error = AppErrors.fromHttp(404)
        assertEquals(NetworkKind.CLIENT, (error as AppError.Network).kind)
        assertEquals(404, error.httpCode)
        assertFalse(error.retryable)
    }

    @Test
    fun `429 maps to rate limited and is retryable`() {
        val error = AppErrors.fromHttp(429)
        assertEquals(NetworkKind.RATE_LIMITED, (error as AppError.Network).kind)
        assertTrue(error.retryable)
    }

    @Test
    fun `5xx maps to server error and is retryable`() {
        (500..599).forEach { code ->
            val error = AppErrors.fromHttp(code) as AppError.Network
            assertEquals(NetworkKind.SERVER, error.kind)
            assertTrue(error.retryable)
        }
    }

    @Test
    fun `timeout and no route are retryable`() {
        assertTrue(AppErrors.fromThrowable(SocketTimeoutException()).retryable)
        assertTrue(AppErrors.fromThrowable(UnknownHostException()).retryable)
    }

    @Test
    fun `cancellation is never retryable`() {
        assertFalse(AppError.Cancelled().retryable)
    }

    @Test
    fun `storage no space is not retryable`() {
        assertFalse(AppError.Storage(StorageKind.NO_SPACE).retryable)
        assertTrue(AppError.Storage(StorageKind.NAME_CONFLICT).retryable)
    }
}
