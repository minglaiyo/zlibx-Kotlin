package io.github.minglaiyo.zlibx.core.backup

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupCryptoTest {

    private val password = "correct horse".toCharArray()

    /** 单测用最低合法迭代次数，避免每次跑几秒。 */
    private val iterations = BackupCrypto.MIN_ITERATIONS

    @Test
    fun `roundtrip returns original payload`() {
        val plain = """{"format":"zlibx-backup","version":1}""".toByteArray(Charsets.UTF_8)

        val archive = BackupCrypto.encrypt(plain, password, iterations = iterations)

        assertArrayEquals(plain, BackupCrypto.decrypt(archive, password))
    }

    @Test
    fun `archive starts with magic and is detected`() {
        val archive = BackupCrypto.encrypt("x".toByteArray(), password, iterations = iterations)

        assertTrue(BackupCrypto.looksLikeBackup(archive))
        assertFalse(BackupCrypto.looksLikeBackup("not a backup".toByteArray()))
        assertFalse(BackupCrypto.looksLikeBackup(ByteArray(0)))
    }

    @Test
    fun `wrong password is rejected`() {
        val archive = BackupCrypto.encrypt("secret".toByteArray(), password, iterations = iterations)

        assertThrows(BackupArchiveException.WrongPasswordOrCorrupt::class.java) {
            BackupCrypto.decrypt(archive, "wrong password".toCharArray())
        }
    }

    @Test
    fun `tampered ciphertext is rejected`() {
        val archive = BackupCrypto.encrypt("secret".toByteArray(), password, iterations = iterations)
        archive[archive.lastIndex] = (archive.last().toInt() xor 0x01).toByte()

        assertThrows(BackupArchiveException.WrongPasswordOrCorrupt::class.java) {
            BackupCrypto.decrypt(archive, password)
        }
    }

    @Test
    fun `tampered header is rejected`() {
        val archive = BackupCrypto.encrypt("secret".toByteArray(), password, iterations = iterations)
        // 把魔数改掉：必须在派生密钥前就被识别为格式错误。
        archive[0] = 'X'.code.toByte()

        assertThrows(BackupArchiveException.UnsupportedFormat::class.java) {
            BackupCrypto.decrypt(archive, password)
        }
    }

    @Test
    fun `downgraded iteration count is rejected`() {
        val archive = BackupCrypto.encrypt("secret".toByteArray(), password, iterations = iterations)
        // iterations 在偏移 10，写一个低于下限的值。
        archive[10] = 0
        archive[11] = 0
        archive[12] = 0
        archive[13] = 1

        assertThrows(BackupArchiveException.UnsupportedFormat::class.java) {
            BackupCrypto.decrypt(archive, password)
        }
    }

    @Test
    fun `truncated archive is rejected`() {
        val archive = BackupCrypto.encrypt("secret".toByteArray(), password, iterations = iterations)

        assertThrows(BackupArchiveException.UnsupportedFormat::class.java) {
            BackupCrypto.decrypt(archive.copyOfRange(0, 20), password)
        }
    }

    @Test
    fun `compressible payload is smaller than plaintext`() {
        val plain = ByteArray(200_000) { 'a'.code.toByte() }

        val archive = BackupCrypto.encrypt(plain, password, iterations = iterations)

        assertTrue("archive=${archive.size} plain=${plain.size}", archive.size < plain.size)
        assertArrayEquals(plain, BackupCrypto.decrypt(archive, password))
    }

    @Test
    fun `short password is refused`() {
        assertThrows(IllegalArgumentException::class.java) {
            BackupCrypto.encrypt("x".toByteArray(), "short".toCharArray(), iterations = iterations)
        }
    }

    @Test
    fun `iterations outside range are refused`() {
        assertEquals(
            "iterations out of range: 1",
            assertThrows(IllegalArgumentException::class.java) {
                BackupCrypto.encrypt("x".toByteArray(), password, iterations = 1)
            }.message,
        )
    }
}
