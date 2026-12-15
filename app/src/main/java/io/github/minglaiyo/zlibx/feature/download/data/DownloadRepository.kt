package io.github.minglaiyo.zlibx.feature.download.data

import android.content.Context
import android.content.Intent
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.minglaiyo.zlibx.feature.detail.domain.BookDetail
import io.github.minglaiyo.zlibx.feature.download.DownloadService
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 下载任务的对外入口：入队、按书查询、删除。真正的执行在
 * [io.github.minglaiyo.zlibx.feature.download.DownloadService]——
 * 用户点下载按钮属于用户发起的传输，按计划 §3.1 用 dataSync 前台
 * 服务承载。
 */
@Singleton
class DownloadRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: DownloadDao,
) {

    /** 暂存目录：应用专属外部存储 `files/Olib`，无需存储权限。 */
    fun stagingDir(): java.io.File {
        val base = context.getExternalFilesDir(null) ?: context.filesDir
        val dir = java.io.File(base, "Olib")
        dir.mkdirs()
        return dir
    }

    /**
     * 入队并启动/唤醒前台服务。同一本书重复点击不重复入队：已在
     * 队列（QUEUED/RUNNING）或已完成的任务原样返回。
     */
    suspend fun enqueue(
        book: BookDetail,
        subfolder: String? = null,
        force: Boolean = false,
    ): DownloadEntity {
        val existing = dao.byBookId(book.id)
        if (!force && existing != null && existing.state in ACTIVE_STATES) {
            wake()
            return existing
        }
        val entity = (existing ?: DownloadEntity(
            bookId = book.id,
            hash = book.hash.orEmpty(),
            title = book.title,
        ))
            .copy(
                hash = book.hash ?: existing?.hash.orEmpty(),
                title = book.title,
                author = book.author,
                format = book.extension,
                subfolder = subfolder ?: existing?.subfolder,
                state = DownloadEntity.STATE_QUEUED,
                receivedBytes = 0,
                totalBytes = 0,
                contentUri = null,
                error = null,
                updatedAt = System.currentTimeMillis(),
            )
        val id = dao.upsert(entity)
        wake()
        return entity.copy(id = id)
    }

    /**
     * 检查同名文件是否已发布到 MediaStore（Download/zlibx[/子目录]）。
     * 返回可打开的 content:// URI，或 null 表示尚未下载。对照原版
     * downloadProvider.checkFileExists。
     */
    fun findExistingFile(title: String, format: String?, subfolder: String?): String? {
        val name = sanitize("$title.${format ?: "bin"}")
        val projection = arrayOf(
            android.provider.MediaStore.MediaColumns._ID,
            android.provider.MediaStore.MediaColumns.DISPLAY_NAME,
        )
        val selection = "${android.provider.MediaStore.MediaColumns.DISPLAY_NAME}=?"
        val cursor = context.contentResolver.query(
            android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            projection, selection, arrayOf(name), null,
        ) ?: return null
        cursor.use { c ->
            if (c.moveToFirst()) {
                val id = c.getLong(c.getColumnIndexOrThrow(android.provider.MediaStore.MediaColumns._ID))
                return android.content.ContentUris.withAppendedId(
                    android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, id,
                ).toString()
            }
        }
        return null
    }

    private fun sanitize(name: String): String = name
        .replace(Regex("[\\\\/:*?\"<>|]"), "_")
        .take(120)

    /** 删除记录（不动已发布的公共文件——那是用户的 Downloads）。 */
    suspend fun remove(id: Long) = dao.delete(id)

    /**
     * 失败重试（单条）：置回 QUEUED 并唤醒前台服务。已完成的任务
     * 重试无意义，直接忽略；`.part` 还在磁盘上，续传接着跑。
     */
    suspend fun requeue(id: Long) {
        val item = dao.byId(id) ?: return
        if (item.state != DownloadEntity.STATE_FAILED) return
        dao.setState(id, DownloadEntity.STATE_QUEUED, System.currentTimeMillis())
        wake()
    }

    /** 失败批量重试：所有 FAILED 置回 QUEUED，一次唤醒服务。 */
    suspend fun requeueAllFailed() {
        val n = dao.requeueAllFailed(System.currentTimeMillis())
        if (n > 0) wake()
    }

    private fun wake() {
        val intent = Intent(context, DownloadService::class.java)
            .setAction(DownloadService.ACTION_PROCESS)
        context.startForegroundService(intent)
    }

    companion object {
        val ACTIVE_STATES = listOf(
            DownloadEntity.STATE_QUEUED,
            DownloadEntity.STATE_RUNNING,
        )
    }
}
