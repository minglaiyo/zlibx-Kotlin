package io.github.minglaiyo.zlibx.core.download

import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.core.common.NetworkKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * `/eapi/book/{id}/{hash}/file` 链接解析。对齐 Flutter 版
 * vendor/olib_api_plugin/lib/src/zlibrary_downloads.dart
 * `_fetchDownloadLink` 的三态判定：
 *
 * 1. **206 / 416**：端点本身就是文件流（Range 应答）→ 用端点 URL 下载。
 * 2. **Content-Type 含 json**（或谎报类型但正文 64KB 内是个带协议字段
 *    的 JSON 对象——部分镜像把 JSON 说成 text/html）：解析 envelope，
 *    取 `downloadLink` / `download_url` / `url` / `link` / `file`（可
 *    嵌套）；`file.allowDownload` 为 "0"/"false" 时是服务端拒绝
 *    （额度用尽、需要登录），把原因带回给 UI。
 * 3. **其余 200**：正文就是文件，但 HTML 一律不是（是墙/错误页）。
 *
 * 决策只读响应头 + 最多 64KB 前缀（真 envelope 是短 JSON 对象；
 * 一本书几十 MB，绝不能为这个判断读完整个 body），随后立刻断开。
 */
@Singleton
class DownloadLinkResolver @Inject constructor(
    @io.github.minglaiyo.zlibx.feature.download.di.NamedDownload client: OkHttpClient,
) {

    /** 探测专用客户端：干净、短超时、不跟随重定向（重定向自己管）。 */
    private val client: OkHttpClient = client

    sealed interface Resolution {
        /** 端点 URL 本身就是文件流。 */
        data class EndpointIsFile(val url: String) : Resolution

        /** envelope 给出的独立下载 URL（可能指向 CDN）。 */
        data class Link(val url: String) : Resolution
    }

    data class Probe(val response: okhttp3.Response, val body: okhttp3.ResponseBody?)

    suspend fun resolve(
        baseUrl: String,
        bookId: String,
        hash: String,
    ): AppResult<Resolution> = withContext(Dispatchers.IO) {
        val path = "/eapi/book/$bookId/$hash/file"
        val request = Request.Builder()
            .url(baseUrl + path)
            .header("source", "android")
            .get()
            .build()
        try {
            client.newCall(request).execute().use { response ->
                val code = response.code
                val contentType = (response.header("Content-Type") ?: "").lowercase()
                when {
                    // Range 应答：端点即文件。
                    code == 206 || code == 416 -> AppResult.Success(
                        Resolution.EndpointIsFile(baseUrl + path),
                    )
                    code !in 200..299 -> {
                        // 服务端拒绝（403 Please login、额度用尽等）的
                        // 具体原因在 JSON body 里，必须读出来透给 UI，
                        // 否则只剩裸状态码。
                        val serverMessage = readErrorBody(response)
                        AppResult.Failure(
                            AppError.Network(
                                kind = if (code in 500..599) NetworkKind.SERVER else NetworkKind.CLIENT,
                                httpCode = code,
                                message = friendlyRefusal(code, serverMessage),
                            ),
                        )
                    }
                    contentType.contains("json") -> {
                        val body = response.body?.string().orEmpty()
                        parseEnvelope(body, baseUrl)
                    }
                    else -> {
                        // 类型未声明 JSON：有界预读判断是不是谎报的 envelope。
                        val prefix = readPrefix(response)
                        val envelope = protocolEnvelope(prefix)
                        if (envelope != null) {
                            parseEnvelope(envelope, baseUrl)
                        } else if (contentType.contains("text/html")) {
                            // 墙/错误页：当文件下载只会把 HTML 存成书。
                            AppResult.Failure(
                                AppError.Network(
                                    NetworkKind.CLIENT,
                                    httpCode = code,
                                    message = "线路返回了验证页，无法下载",
                                ),
                            )
                        } else {
                            AppResult.Success(Resolution.EndpointIsFile(baseUrl + path))
                        }
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            AppResult.Failure(AppError.Network(NetworkKind.IO, cause = e))
        }
    }

    /**
     * 非 2xx 应答的错误正文：最多 16KB（错误 JSON 是短对象），JSON 对象
     * 则取 `error` / `message` 字段；其余（HTML 墙页等）返回 null。
     */
    private fun readErrorBody(response: okhttp3.Response): String? {
        val body = response.body ?: return null
        return try {
            val stream = body.byteStream()
            val buffer = ByteArray(MAX_ERROR_BODY_BYTES)
            var read = 0
            while (read < MAX_ERROR_BODY_BYTES) {
                val n = stream.read(buffer, read, MAX_ERROR_BODY_BYTES - read)
                if (n < 0) break
                read += n
            }
            val text = String(buffer, 0, read, Charsets.UTF_8).trim()
            if (!text.startsWith("{")) return null
            val json = JSONObject(text)
            sequenceOf("error", "message")
                .map { json.optString(it, "").takeUnless { v -> v.isEmpty() || v == "null" } }
                .filterNotNull()
                .firstOrNull()
        } catch (_: Exception) {
            null
        }
    }

    /** 服务端拒绝原因 → 用户可读文案。 */
    private fun friendlyRefusal(code: Int, serverMessage: String?): String? {
        val raw = serverMessage?.trim().orEmpty()
        if (raw.contains("please login", ignoreCase = true)) {
            return "需要登录后才能下载：请在「设置」页登录 Z-Library 账号"
        }
        if (raw.isNotEmpty()) return raw
        return null
    }

    private fun readPrefix(response: okhttp3.Response): String {
        val body = response.body ?: return ""
        return try {
            val stream = body.byteStream()
            val buffer = ByteArray(MAX_ENVELOPE_BYTES)
            var read = 0
            while (read < MAX_ENVELOPE_BYTES) {
                val n = stream.read(buffer, read, MAX_ENVELOPE_BYTES - read)
                if (n < 0) break
                read += n
                // 开头就不是对象：立刻停，真文件只花一个 chunk。
                if (read >= 2 && buffer[0] != '{'.code.toByte()) break
            }
            String(buffer, 0, read, Charsets.UTF_8)
        } catch (_: IOException) {
            ""
        }
    }

    /** 正文前缀是否构成 JSON 协议 envelope（带任一协议字段）。 */
    internal fun protocolEnvelope(prefix: String): String? {
        val trimmed = prefix.trimStart()
        if (!trimmed.startsWith("{")) return null
        try {
            val json = JSONObject(trimmed)
            val hasProtocolField = ENVELOPE_FIELDS.any { json.has(it) }
            return if (hasProtocolField) trimmed else null
        } catch (_: JSONException) {
            // 可能被 64KB 截断；只要带协议字段就按 envelope 试解析。
            return if (ENVELOPE_FIELDS.any { prefix.contains("\"$it\"") }) trimmed else null
        }
    }

    /** envelope → 链接，或带原因的拒绝错误。 */
    private fun parseEnvelope(body: String, baseUrl: String): AppResult<Resolution> {
        val json = try {
            JSONObject(body)
        } catch (_: JSONException) {
            return AppResult.Failure(AppError.Parse(detail = "file endpoint body is not JSON"))
        }
        val file = json.optJSONObject("file")
        if (file != null) {
            val allowed = file.opt("allowDownload")?.toString()
            if (allowed == "0" || allowed == "false") {
                return refusal(json)
            }
        }
        val link = findLink(json)
        if (link != null && link.isNotEmpty()) {
            val url = baseUrl.toHttpUrlOrNull()?.resolve(link)?.toString()
            if (url == null) {
                return AppResult.Failure(AppError.Parse(detail = "download link unresolvable: $link"))
            }
            if (!url.startsWith("https://")) {
                return AppResult.Failure(
                    AppError.Network(NetworkKind.CLIENT, message = "下载链接不是 https"),
                )
            }
            return AppResult.Success(Resolution.Link(url))
        }
        return refusal(json)
    }

    private fun refusal(json: JSONObject): AppResult.Failure {
        val err = json.optString("error", "").takeIf { it.isNotEmpty() && it != "null" }
            ?: json.optString("message", "").takeIf { it.isNotEmpty() && it != "null" }
            ?: "服务端未给出下载链接"
        return AppResult.Failure(AppError.Network(NetworkKind.CLIENT, message = err))
    }

    private fun findLink(json: JSONObject): String? {
        for (key in LINK_KEYS) {
            when (val v = json.opt(key)) {
                is String -> if (v.isNotEmpty() && v != "null") return v
                is JSONObject -> findLink(v)?.let { return it }
            }
        }
        val data = json.optJSONObject("data")
        if (data != null) return findLink(data)
        return null
    }

    companion object {
        private const val MAX_ENVELOPE_BYTES: Int = 64 * 1024
        private const val MAX_ERROR_BODY_BYTES: Int = 16 * 1024

        private val ENVELOPE_FIELDS = listOf("success", "file", "url", "link", "download")

        private val LINK_KEYS = listOf(
            "downloadLink",
            "download_url",
            "downloadUrl",
            "url",
            "link",
            "file",
        )
    }
}
