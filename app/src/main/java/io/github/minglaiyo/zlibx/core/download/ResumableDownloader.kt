package io.github.minglaiyo.zlibx.core.download

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * 支持断点续传的文件下载器。对齐 Flutter 版
 * vendor/olib_api_plugin/lib/src/zlibrary_downloads.dart `_downloadOnce`
 * 与共享的 DownloadRange 规则（简化到本阶段的文件落盘场景）：
 *
 * - `.part` + `.meta`：进度写在 `.part`，服务器校验器（ETag /
 *   Last-Modified）写在 `.meta`。重试/杀进程后带着 `Range: bytes=N-`
 *   与 `If-Range` 续传。
 * - **200** = 服务器不支持/不理 Range：截断从头写。
 * - **206**：`Content-Range` 的起点必须等于本地偏移，否则本地文件与
 *   远端已不是同一个版本——截断从头写。
 * - **416**：本地比远端长或文件已完成；用 `Content-Range` 头里的
 *   总长（`bytes start-end/TOTAL` 的 TOTAL）对账，对上了算完成，
 *   对不上清掉重来。
 * - HTML 开头（墙/错误页谎报 200）不落盘，抛 [HtmlBodyException]。
 */
class ResumableDownloader(private val client: OkHttpClient) {

    class HtmlBodyException(val preview: String) : IOException("server answered an HTML page")

    class DownloadFailedException(val httpCode: Int) : IOException("download failed: HTTP $httpCode")

    /**
     * 下载 [url] 到 [dest]（应指向 `.part` 文件），校验器存 [meta]。
     * [headers] 由调用方决定是否带 Cookie（跨域 CDN 不带）。
     * [onProgress] 收到 (received, total)；total 可能为 -1（未知）。
     * 返回最终写入的字节数。
     */
    suspend fun download(
        url: String,
        headers: Map<String, String> = emptyMap(),
        dest: File,
        meta: File,
        onProgress: (received: Long, total: Long) -> Unit = { _, _ -> },
    ): Long = withContext(Dispatchers.IO) {
        val offset = if (dest.exists()) dest.length() else 0L
        val validator = if (meta.exists()) meta.readText().trim().takeIf { it.isNotEmpty() } else null

        val request = Request.Builder()
            .url(url)
            .apply {
                headers.forEach { (name, value) -> header(name, value) }
                header("Accept-Encoding", "identity")
                if (offset > 0) {
                    header("Range", "bytes=$offset-")
                    if (validator != null) header("If-Range", validator)
                }
            }
            .get()
            .build()

        client.newCall(request).execute().use { response ->
            val code = response.code
            val contentType = (response.header("Content-Type") ?: "").lowercase()
            if (contentType.contains("text/html") && code in 200..299) {
                throw HtmlBodyException("")
            }
            var start = offset
            var restart = false
            when (code) {
                200 -> restart = true
                206 -> {
                    val contentRange = response.header("Content-Range")
                    val parsedStart = contentRange?.let { parseContentRangeStart(it) }
                    if (parsedStart == null || parsedStart != offset) restart = true
                }
                416 -> {
                    val total = response.header("Content-Range")?.let { parseContentRangeTotal(it) }
                    if (total != null && dest.length() >= total) {
                        return@use dest.length()
                    }
                    restart = true
                }
                in 300..399 -> throw DownloadFailedException(code)
                else -> throw DownloadFailedException(code)
            }
            if (restart) {
                start = 0
                if (!dest.delete() && dest.exists()) throw IOException("cannot truncate $dest")
            }
            val body = response.body ?: throw IOException("empty download body")
            val total = when (code) {
                206 -> parseContentRangeTotal(response.header("Content-Range"))
                200 -> body.contentLength().takeIf { it >= 0 }
                else -> null
            } ?: -1L

            dest.parentFile?.mkdirs()
            var received = start
            body.byteStream().use { input ->
                java.io.FileOutputStream(dest, !restart && start > 0).use { out ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        received += n
                        onProgress(received, total)
                    }
                    out.flush()
                }
            }
            // 记录校验器，供下次续传 If-Range 使用（200 才记——206 的
            // If-Range 本来就命中了）。
            if (code == 200) {
                val etag = response.header("ETag")
                val lastModified = response.header("Last-Modified")
                val v = etag ?: lastModified
                if (v != null) meta.writeText(v)
            }
            received
        }
    }

    /** 校验器文件路径：`<file>.meta`。 */
    fun metaFileFor(dest: File): File = File(dest.parentFile, dest.name + ".meta")

    companion object {
        /** `Content-Range: bytes start-end/total` 的起点。 */
        internal fun parseContentRangeStart(header: String?): Long? {
            val m = Regex("bytes\\s+(\\d+)-").find(header?.trim() ?: "") ?: return null
            return m.groupValues[1].toLongOrNull()
        }

        /** `Content-Range: bytes start-end/total` 或 `bytes *​/total` 的总长。 */
        internal fun parseContentRangeTotal(header: String?): Long? {
            val m = Regex("bytes\\s+.*/(\\d+|\\*)").find(header?.trim() ?: "") ?: return null
            val raw = m.groupValues[1]
            if (raw == "*") return null
            return raw.toLongOrNull()
        }
    }
}
