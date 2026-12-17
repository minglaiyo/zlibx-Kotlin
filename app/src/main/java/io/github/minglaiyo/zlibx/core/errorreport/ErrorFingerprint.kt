package io.github.minglaiyo.zlibx.core.errorreport

import java.security.MessageDigest

/**
 * 错误指纹：把「分类 + 来源 + 异常类/栈顶帧（或错误文案）」压成 SHA-256。
 *
 * 目的：
 * - 同一个 bug 的重复发生（如网络断开时的连环失败）合并为一条报告，
 *   用 occurrenceCount 计数；
 * - 栈帧只取类名 + 方法名，忽略行号，版本间行号变化不会拆成新错误。
 */
internal object ErrorFingerprint {

    private val digitRegex = Regex("""\d+""")
    private val spaceRegex = Regex("""\s+""")

    fun compute(
        category: ErrorCategory,
        source: String,
        throwable: Throwable?,
        message: String,
    ): String {
        val frames = throwable?.stackTrace
            ?.take(MAX_FRAMES)
            ?.joinToString("|") { "${it.className}.${it.methodName}" }
            .orEmpty()
        val body = if (frames.isNotEmpty()) {
            "${throwable?.javaClass?.name ?: "Throwable"}|$frames"
        } else {
            normalize(message).take(240)
        }
        return sha256("${category.name}|${source.take(120)}|$body")
    }

    private fun normalize(text: String): String = text
        .replace(digitRegex, "#")
        .replace(spaceRegex, " ")
        .trim()

    private fun sha256(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private const val MAX_FRAMES = 6
}
