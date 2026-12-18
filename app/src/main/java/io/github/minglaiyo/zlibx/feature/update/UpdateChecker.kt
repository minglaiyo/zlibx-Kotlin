package io.github.minglaiyo.zlibx.feature.update

import io.github.minglaiyo.zlibx.BuildConfig
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import okhttp3.OkHttpClient
import okhttp3.Request

/** 一次更新检查的结果。 */
data class UpdateInfo(
    val latestVersion: String,
    val releaseName: String,
    val releaseNotes: String,
    val releaseUrl: String,
    /** 相对当前版本是否为新版本。 */
    val isNewer: Boolean,
)

/**
 * 应用内更新检查（对照原版 update_provider）：查 GitHub 最新 Release，
 * 与当前 versionName 比较。纯网络查询、无需会话；失败一律静默降级
 * （调用方拿 null），不打扰用户。
 */
object UpdateChecker {

    private const val RELEASES_LATEST_URL: String =
        "https://api.github.com/repos/minglaiyo/zlibx-Kotlin/releases/latest"

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    /**
     * 生产恒为 true。单测关掉后 [check] 直接返回 null、不发请求：
     * HomeViewModel 构造时会顺带查一次更新，真请求若在测试结束后才返回，
     * 切回已撤销的 Main 派发器时会在线程上抛未捕获异常、砸到后面的测试。
     */
    internal var enabled: Boolean = true

    /** 检查最新 Release；失败返回 null（断网/墙/限流都不打扰用户）。 */
    suspend fun check(): UpdateInfo? {
        if (!enabled) return null
        return withContext(Dispatchers.IO) {
            runCatching {
                val request = Request.Builder()
                    .url(RELEASES_LATEST_URL)
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "zlibx-kotlin/${BuildConfig.VERSION_NAME}")
                    .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@runCatching null
                    val body = response.body?.string().orEmpty()
                    if (body.isEmpty()) return@runCatching null
                    val json = JSONObject(body)
                    val tag = json.optString("tag_name").trim().ifEmpty { return@runCatching null }
                    val latest = normalize(tag)
                    val current = normalize(BuildConfig.VERSION_NAME)
                    UpdateInfo(
                        latestVersion = tag,
                        releaseName = json.optString("name").trim().ifEmpty { tag },
                        releaseNotes = json.optString("body").trim(),
                        releaseUrl = json.optString("html_url").trim(),
                        isNewer = isNewer(latest, current),
                    )
                }
            }.getOrNull()
        }
    }

    /** 去掉 v/Version 前缀与空白。 */
    internal fun normalize(version: String): String =
        version.trim().removePrefix("v").removePrefix("V")
            .removePrefix("Version").removePrefix("version").trim()

    /**
     * 版本比较（点分段数值，逐段比大；段数不同短段补 0）。
     * 只认发布号，不处理预发布后缀。
     */
    internal fun isNewer(candidate: String, current: String): Boolean {
        if (candidate == current) return false
        val a = candidate.split('.').map { it.filter { c -> c.isDigit() }.toIntOrNull() ?: 0 }
        val b = current.split('.').map { it.filter { c -> c.isDigit() }.toIntOrNull() ?: 0 }
        val size = maxOf(a.size, b.size)
        for (i in 0 until size) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }
}
