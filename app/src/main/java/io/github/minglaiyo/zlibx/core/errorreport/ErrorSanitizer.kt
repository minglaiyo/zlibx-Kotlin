package io.github.minglaiyo.zlibx.core.errorreport

/**
 * 错误报告脱敏器：错误报告可能被复制/分享给开发者，任何一条都必须先过这里。
 *
 * 覆盖的敏感信息：
 * - Cookie / Set-Cookie / Authorization 头整行；
 * - Bearer 令牌；
 * - 会话参数（remix_userid / remix_userkey / session / token 等）；
 * - URL 查询串里的令牌类参数与 userinfo；
 * - JSON 里的 password / token / email 等字段值；
 * - 邮箱地址；
 * - 手机号/长数字串之外的普通内容保留，便于定位问题。
 *
 * 同时负责长度截断，避免超大堆栈撑爆本地存储与分享文本。
 */
object ErrorSanitizer {

    const val MAX_TEXT_LENGTH = 16_000
    const val MAX_MESSAGE_LENGTH = 2_000
    const val MAX_BREADCRUMB_LENGTH = 300
    const val MAX_EXTRA_VALUE_LENGTH = 500

    private val headerRegex = Regex(
        pattern = """(?i)\b(cookie|set-cookie|authorization|x-api-key)\s*[:=]\s*[^\r\n]+""",
    )
    private val bearerRegex = Regex("""(?i)\bbearer\s+[A-Za-z0-9._~+/=-]+""")
    private val sessionParamRegex = Regex(
        pattern = """(?i)\b(remix_userid|remix_userkey|sessionid|session|usertoken|access_token|refresh_token|token|password|passwd|api_key|apikey)\s*[:=]\s*[^;\s&"']+""",
    )
    private val queryParamRegex = Regex(
        pattern = """(?i)([?&](?:t|token|access_token|refresh_token|key|api_key|apikey|session|sessionid|auth|password|pass|email)=)[^&#\s]+""",
    )
    private val userInfoRegex = Regex("""(https?://)[^/@\s]+@""")
    private val jsonSecretRegex = Regex(
        pattern = """(?i)("(?:password|passwd|token|session|remix_userkey|remix_userid|email|authorization|cookie)"\s*:\s*)"[^"]*"""",
    )
    private val emailRegex = Regex("""[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}""")

    /** 敏感键名：错误上报的 extras 里遇到这些键直接把值替换成 ***。 */
    private val sensitiveKeys = setOf(
        "password",
        "passwd",
        "token",
        "access_token",
        "refresh_token",
        "cookie",
        "authorization",
        "remix_userkey",
        "remix_userid",
        "email",
    )

    fun sanitize(input: String?, maxLength: Int = MAX_TEXT_LENGTH): String {
        val raw = input ?: return ""
        if (raw.isEmpty()) return ""
        var out = raw
        out = headerRegex.replace(out) { match ->
            val name = match.groupValues[1]
            "$name: ***"
        }
        out = bearerRegex.replace(out, "Bearer ***")
        out = sessionParamRegex.replace(out) { match ->
            "${match.groupValues[1]}=***"
        }
        out = queryParamRegex.replace(out) { match ->
            "${match.groupValues[1]}***"
        }
        out = userInfoRegex.replace(out) { match ->
            "${match.groupValues[1]}***@"
        }
        out = jsonSecretRegex.replace(out) { match ->
            "${match.groupValues[1]}\"***\""
        }
        out = emailRegex.replace(out, "***@***")
        return truncate(out, maxLength)
    }

    /** URL 脱敏：去掉 userinfo、令牌 query 参数，其余保留用于定位接口。 */
    fun sanitizeUrl(url: String): String = sanitize(url, maxLength = 1_000)

    /** 键值对脱敏：敏感键的值强制打码，其余值做常规脱敏与截断。 */
    fun sanitizeExtras(extras: Map<String, String>): Map<String, String> {
        if (extras.isEmpty()) return emptyMap()
        return extras.entries.associate { (rawKey, rawValue) ->
            val key = rawKey.trim().take(64).ifEmpty { "key" }
            if (key.lowercase() in sensitiveKeys) {
                key to "***"
            } else {
                key to sanitize(rawValue, MAX_EXTRA_VALUE_LENGTH)
            }
        }
    }

    private fun truncate(text: String, maxLength: Int): String {
        if (maxLength <= 0 || text.length <= maxLength) return text
        return text.take(maxLength) + "\n…(已截断)"
    }
}
