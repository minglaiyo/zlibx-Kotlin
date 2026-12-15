package io.github.minglaiyo.zlibx.core.network

import java.security.MessageDigest

/**
 * Z-Library 自有浏览器验证墙的纯算法求解器。
 *
 * 墙的形态：页面路由（/book/、/booklist/、/author/ 等按 HTML 渲染的路径）
 * 在无浏览器环境的首个请求上返回 200/503 + "Checking your browser" 页，
 * 内嵌一段混淆 JS：对页面签发的 token 做 SHA-1 PoW（`sha1(token+i)` 的
 * 第 [n1]、[n1+1] 字节等于页面上给定的目标值，通常 0xB0/0x0B），把结果
 * 写成 `c_token=<token><i>` cookie 后 reload——服务端只校验 cookie 值
 * 的 PoW 性质（实测与签发 token 不绑定），因此可以离线求解：
 *
 * 1. 从混淆数组里取 40 位十六进制 token 与 `<name>=` 形态的 cookie 前缀
 *    （按特征识别，不依赖数组轮转次序）；
 * 2. n1 = token 首字符的十六进制值（JS `parseInt('0x'+c[0])`）；
 * 3. 目标字节从 JS `(s[n1]===0xb0)&&(s[n1+0x1]===0xb)` 提取，缺省 0xB0/0x0B；
 * 4. 递增 i 直到满足条件，cookie 值 = `<token><i>`。
 *
 * 解出后由 [NetworkClient.getHtml] 注入 CookieJar 并重放原请求。eAPI/papi
 * 的 JSON 端点不走页面路由，不受此墙影响。
 */
object ChallengeWall {

    private val HTML_ARRAY = Regex("""const\s+\w+\s*=\s*\[([^\]]*)\]""")
    private val TOKEN = Regex("""^[0-9A-Fa-f]{40}$""")
    private val PREFIX = Regex("""^[A-Za-z_][A-Za-z0-9_-]*=$""")
    private val TARGETS = Regex("""\[n1(?:\s*\+\s*0x1)?\]\s*===\s*0x([0-9a-fA-F]+)""")

    /** PoW 的求解上限：实测几千次内出解，超限视为求解失败。 */
    const val MAX_ATTEMPTS: Int = 2_000_000

    /** 是否为浏览器验证墙页（Z-Library 自有墙 + 通用 CDN 墙的常见文案）。 */
    fun isChallengeHtml(html: String): Boolean {
        val lower = html.lowercase()
        return lower.contains("checking your browser") ||
            lower.contains("ddos-guard") ||
            lower.contains("cf-challenge") ||
            lower.contains("just a moment") ||
            lower.contains("attention required") ||
            (lower.contains("c_token=") && lower.contains("checking"))
    }

    /**
     * 解墙：返回 (cookie 名, cookie 值)；页面不是可解的 Z-Library PoW 墙
     * 时返回 null。纯计算，不做任何网络请求。
     */
    fun solve(html: String): Pair<String, String>? {
        val array = HTML_ARRAY.find(html) ?: return null
        val items = Regex("""'([^']*)'""").findAll(array.groupValues[1])
            .map { it.groupValues[1] }
            .toList()
        val token = items.firstOrNull { TOKEN.matches(it) } ?: return null
        // 页面里是 `c_token=` 形态，Cookie 名不带等号。
        val prefix = items.firstOrNull { PREFIX.matches(it) }?.trimEnd('=') ?: return null
        val firstChar = token[0].toString().toIntOrNull(16) ?: return null
        val targets = TARGETS.findAll(html).map { it.groupValues[1].toInt(16) }.toList()
        if (targets.size < 2) return null
        val n1 = firstChar
        val t1 = targets[0]
        val t2 = targets[1]
        return pow(prefix, token, n1, t1, t2)
    }

    /** 对 [token] 做 PoW：sha1(token+i) 第 [n1]/[n1+1] 字节等于 [t1]/[t2]。 */
    private fun pow(prefix: String, token: String, n1: Int, t1: Int, t2: Int): Pair<String, String>? {
        val digest = MessageDigest.getInstance("SHA-1")
        val base = token.toByteArray(Charsets.UTF_8)
        var counter = 0
        while (counter < MAX_ATTEMPTS) {
            digest.reset()
            digest.update(base)
            val bytes = digest.digest(counter.toString().toByteArray(Charsets.UTF_8))
            if (bytes[n1].toInt() and 0xFF == t1 && bytes[n1 + 1].toInt() and 0xFF == t2) {
                return prefix to token + counter
            }
            counter++
        }
        return null
    }
}
