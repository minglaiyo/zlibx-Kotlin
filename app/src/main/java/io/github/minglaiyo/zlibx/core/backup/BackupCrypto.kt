package io.github.minglaiyo.zlibx.core.backup

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * 备份文件的容器格式与加解密。
 *
 * ## 容器布局（大端）
 *
 * ```
 * 偏移  长度  字段
 * 0     8     magic "ZLBXBAK1"
 * 8     1     格式版本（当前 1）
 * 9     1     KDF 标识（1 = PBKDF2-HMAC-SHA256）
 * 10    4     PBKDF2 迭代次数
 * 14    16    salt
 * 30    12    GCM IV
 * 42    n     AES-256-GCM 密文（末尾 16 字节为认证标签）
 * ```
 *
 * 头部 30 字节作为 AAD 参与认证：改版本号/迭代次数/salt 都会导致
 * 解密失败，不会出现「降级到弱参数仍能解」的路径。
 *
 * ## 为什么自建容器而不是加密 ZIP
 *
 * 标准 ZIP 的 AES 扩展把迭代次数写死为 1000，无法配置到 60 万次
 * （见 ADR 0001 的遗留问题、ADR 0002 的决策）。自建容器的成本只有
 * 几十行，换来可调 KDF 参数与明确的版本演进路径。
 *
 * 明文先 GZIP 再加密：浏览历史/收藏的 JSON 高度重复，压缩率通常
 * 在 5–10 倍，备份体积与写盘时间都受益；解压时限制 64 MiB，避免
 * 「压缩炸弹」把内存吃光。
 */
object BackupCrypto {

    /** 文件魔数；前 8 字节用于识别「这是不是 zlibx 备份」。 */
    const val MAGIC: String = "ZLBXBAK1"

    /** 当前写入的容器版本。新增字段时递增，并保证旧版本仍可读。 */
    const val FORMAT_VERSION: Int = 1

    /** KDF 标识：PBKDF2-HMAC-SHA256。 */
    const val KDF_PBKDF2_HMAC_SHA256: Int = 1

    const val SALT_BYTES: Int = 16
    const val IV_BYTES: Int = 12
    const val GCM_TAG_BITS: Int = 128
    const val KEY_BITS: Int = 256

    /** 迭代次数下限：低于此值视为损坏或被降级，直接拒绝。 */
    const val MIN_ITERATIONS: Int = 10_000

    /** 迭代次数上限：防止恶意文件让解密卡死。 */
    const val MAX_ITERATIONS: Int = 2_000_000

    /** 默认 60 万次（OWASP 2023 对 PBKDF2-HMAC-SHA256 的建议值）。 */
    const val DEFAULT_ITERATIONS: Int = 600_000

    /** 备份口令最短 8 位：再短的话 60 万次迭代也挡不住字典攻击。 */
    const val MIN_PASSWORD_LENGTH: Int = 8

    /** 解压后明文上限。正常备份（200 条历史 + 数千收藏）远小于此值。 */
    private const val MAX_PLAIN_BYTES: Int = 64 * 1024 * 1024

    private const val HEADER_LENGTH: Int = 8 + 1 + 1 + 4 + SALT_BYTES
    private const val TAG_BYTES: Int = GCM_TAG_BITS / 8
    private const val TRANSFORMATION: String = "AES/GCM/NoPadding"

    /**
     * 加密备份明文。
     *
     * @param plain 待加密的 JSON 明文（UTF-8 字节）。
     * @param password 用户口令；调用方负责在返回后清空。
     * @param iterations PBKDF2 迭代次数，单测可传低值，生产用 [DEFAULT_ITERATIONS]。
     */
    fun encrypt(
        plain: ByteArray,
        password: CharArray,
        iterations: Int = DEFAULT_ITERATIONS,
        random: SecureRandom = SecureRandom(),
    ): ByteArray {
        require(password.size >= MIN_PASSWORD_LENGTH) { "password must be at least $MIN_PASSWORD_LENGTH chars" }
        require(iterations in MIN_ITERATIONS..MAX_ITERATIONS) { "iterations out of range: $iterations" }

        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val iv = ByteArray(IV_BYTES).also(random::nextBytes)
        val header = header(iterations, salt)

        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(
            Cipher.ENCRYPT_MODE,
            deriveKey(password, salt, iterations),
            GCMParameterSpec(GCM_TAG_BITS, iv),
        )
        cipher.updateAAD(header)
        val ciphertext = cipher.doFinal(gzip(plain))

        return header + iv + ciphertext
    }

    /**
     * 解密备份文件。
     *
     * @throws BackupArchiveException.WrongPasswordOrCorrupt 口令错误或密文被篡改
     *   （GCM 的认证失败无法区分两者，UI 也不应区分）。
     * @throws BackupArchiveException.UnsupportedFormat 不是 zlibx 备份、版本不支持，
     *   或参数越界。
     */
    fun decrypt(container: ByteArray, password: CharArray): ByteArray {
        if (container.size < HEADER_LENGTH + IV_BYTES + TAG_BYTES) {
            throw BackupArchiveException.UnsupportedFormat("truncated: ${container.size} bytes")
        }
        val magic = container.copyOfRange(0, MAGIC.length)
        if (!magic.contentEquals(MAGIC.toByteArray(Charsets.US_ASCII))) {
            throw BackupArchiveException.UnsupportedFormat("bad magic")
        }
        val version = container[8].toInt() and 0xFF
        if (version != FORMAT_VERSION) {
            throw BackupArchiveException.UnsupportedFormat("version $version")
        }
        val kdf = container[9].toInt() and 0xFF
        if (kdf != KDF_PBKDF2_HMAC_SHA256) {
            throw BackupArchiveException.UnsupportedFormat("kdf $kdf")
        }
        val iterations = ByteBuffer.wrap(container, 10, 4).int
        if (iterations !in MIN_ITERATIONS..MAX_ITERATIONS) {
            throw BackupArchiveException.UnsupportedFormat("iterations $iterations")
        }

        val header = container.copyOfRange(0, HEADER_LENGTH)
        val salt = container.copyOfRange(14, HEADER_LENGTH)
        val iv = container.copyOfRange(HEADER_LENGTH, HEADER_LENGTH + IV_BYTES)
        val ciphertext = container.copyOfRange(HEADER_LENGTH + IV_BYTES, container.size)

        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(
            Cipher.DECRYPT_MODE,
            deriveKey(password, salt, iterations),
            GCMParameterSpec(GCM_TAG_BITS, iv),
        )
        cipher.updateAAD(header)
        val compressed = try {
            cipher.doFinal(ciphertext)
        } catch (e: AEADBadTagException) {
            throw BackupArchiveException.WrongPasswordOrCorrupt(e)
        } catch (e: GeneralSecurityException) {
            throw BackupArchiveException.WrongPasswordOrCorrupt(e)
        }
        return gunzip(compressed)
    }

    /** 文件是否以 zlibx 备份魔数开头（选择文件后先做一次快速判断）。 */
    fun looksLikeBackup(container: ByteArray): Boolean =
        container.size >= MAGIC.length &&
            container.copyOfRange(0, MAGIC.length)
                .contentEquals(MAGIC.toByteArray(Charsets.US_ASCII))

    private fun header(iterations: Int, salt: ByteArray): ByteArray {
        val header = ByteArray(HEADER_LENGTH)
        MAGIC.toByteArray(Charsets.US_ASCII).copyInto(header, 0)
        header[8] = FORMAT_VERSION.toByte()
        header[9] = KDF_PBKDF2_HMAC_SHA256.toByte()
        ByteBuffer.wrap(header, 10, 4).putInt(iterations)
        salt.copyInto(header, 14)
        return header
    }

    private fun deriveKey(password: CharArray, salt: ByteArray, iterations: Int): SecretKey {
        val spec = PBEKeySpec(password, salt, iterations, KEY_BITS)
        return try {
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            SecretKeySpec(factory.generateSecret(spec).encoded, "AES")
        } finally {
            spec.clearPassword()
        }
    }

    private fun gzip(plain: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(plain.size / 2 + 64)
        GZIPOutputStream(out).use { it.write(plain) }
        return out.toByteArray()
    }

    private fun gunzip(compressed: ByteArray): ByteArray {
        val input = GZIPInputStream(ByteArrayInputStream(compressed))
        val out = ByteArrayOutputStream(compressed.size * 4 + 64)
        val buffer = ByteArray(16 * 1024)
        var total = 0
        try {
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
                if (total > MAX_PLAIN_BYTES) {
                    throw BackupArchiveException.UnsupportedFormat("payload too large")
                }
                out.write(buffer, 0, read)
            }
        } catch (e: IOException) {
            throw BackupArchiveException.UnsupportedFormat("corrupted payload")
        } finally {
            runCatching { input.close() }
        }
        return out.toByteArray()
    }
}

/** 备份容器/明文层的失败分类；UI 只按类型出文案，不解析异常消息。 */
sealed class BackupArchiveException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause) {

    /** 口令错误或密文被篡改（GCM 认证失败无法区分两者）。 */
    class WrongPasswordOrCorrupt(cause: Throwable? = null) :
        BackupArchiveException("wrong password or corrupted archive", cause)

    /** 不是 zlibx 备份、版本不支持或参数越界。 */
    class UnsupportedFormat(detail: String) :
        BackupArchiveException("unsupported backup format: $detail")
}
