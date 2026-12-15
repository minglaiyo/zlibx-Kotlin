package io.github.minglaiyo.zlibx.core.download

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 把暂存区下载完成的文件发布到公共 `Download/zlibx`（MediaStore）。
 * 对照 Flutter 版 download_paths 的两段式：专属目录暂存（无需任何
 * 存储权限），完成后经 MediaStore 发布——minSdk 33 起贡献到
 * MediaStore.Downloads 集合同样不需要运行时存储权限。
 */
@Singleton
class MediaStorePublisher @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    /**
     * 发布 [file]；成功返回 `content://` URI 字符串。同名文件由
     * MediaStore 自动改名（追加 " (1)"），不覆盖用户已有文件。
     */
    suspend fun publish(
        file: File,
        displayName: String,
        subfolder: String? = null,
    ): String = withContext(Dispatchers.IO) {
        val mimeType = mimeTypeFor(displayName)
        // 长按指定的子目录：Download/zlibx/<subfolder>，净化掉路径分隔符，
        // 只允许一层文件夹名（对照 flutter showDownloadLocationDialog）。
        val cleanSub = subfolder?.trim()?.trim('/', '\\')
            ?.replace(Regex("[\\\\/:*?\"<>|]"), "_")
            ?.takeIf { it.isNotBlank() }
        val relative = buildString {
            append(Environment.DIRECTORY_DOWNLOADS).append("/zlibx")
            if (cleanSub != null) append('/').append(cleanSub)
        }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relative)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw java.io.IOException("MediaStore rejected the download entry")
        try {
            resolver.openOutputStream(uri)?.use { out ->
                file.inputStream().use { input -> input.copyTo(out) }
            } ?: throw java.io.IOException("cannot open MediaStore stream")
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            uri.toString()
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
    }

    internal fun mimeTypeFor(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        val fromMap = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
        return fromMap ?: when (ext) {
            "epub" -> "application/epub+zip"
            "mobi" -> "application/x-mobipocket-ebook"
            "azw", "azw3" -> "application/vnd.amazon.ebook"
            "fb2" -> "application/x-fictionbook+xml"
            "djvu" -> "image/vnd.djvu"
            "pdf" -> "application/pdf"
            "txt" -> "text/plain"
            else -> "application/octet-stream"
        }
    }
}
