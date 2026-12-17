package io.github.minglaiyo.zlibx.feature.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import dagger.hilt.android.AndroidEntryPoint
import io.github.minglaiyo.zlibx.MainActivity
import io.github.minglaiyo.zlibx.R
import io.github.minglaiyo.zlibx.core.download.DownloadLinkResolver
import io.github.minglaiyo.zlibx.core.errorreport.ErrorCategory
import io.github.minglaiyo.zlibx.core.errorreport.ErrorReporter
import io.github.minglaiyo.zlibx.core.download.MediaStorePublisher
import io.github.minglaiyo.zlibx.core.download.ResumableDownloader
import io.github.minglaiyo.zlibx.feature.download.data.DownloadDao
import io.github.minglaiyo.zlibx.feature.download.data.DownloadEntity
import io.github.minglaiyo.zlibx.feature.download.data.DownloadRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

/**
 * 下载前台服务（dataSync）。顺序处理队列：QUEUED/RUNNING 任务逐个
 * 完成；进程被杀后重启时 RUNNING 任务因 `.part` 在磁盘上而续传。
 * 队列空了 stopSelf；所有通知失败静默（用户没给通知权限时下载照常）。
 */
@AndroidEntryPoint
class DownloadService : Service() {

    @Inject lateinit var dao: DownloadDao
    @Inject lateinit var repository: DownloadRepository
    @Inject lateinit var linkResolver: DownloadLinkResolver
    @Inject lateinit var downloader: ResumableDownloader
    @Inject lateinit var publisher: MediaStorePublisher
    @Inject lateinit var baseUrlRepository: io.github.minglaiyo.zlibx.core.network.BaseUrlRepository
    @Inject lateinit var sessionManager: io.github.minglaiyo.zlibx.core.auth.SessionManager
    @Inject lateinit var authRepository: io.github.minglaiyo.zlibx.feature.auth.AuthRepository
    @Inject lateinit var errorReporter: ErrorReporter

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var processingJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        goForeground(NOTIFICATION_ID_QUEUED, buildQueuedNotification())
        if (processingJob?.isActive != true) {
            processingJob = scope.launch { processQueue() }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun processQueue() {
        while (true) {
            val batch = dao.byStates(
                listOf(DownloadEntity.STATE_QUEUED, DownloadEntity.STATE_RUNNING),
            )
            if (batch.isEmpty()) break
            for (item in batch) {
                processOne(item)
            }
        }
        stopForegroundCompat()
        stopSelf()
    }

    private suspend fun resolveLink(item: DownloadEntity): DownloadLinkResolver.Resolution {
        val baseUrl = baseUrlRepository.baseUrl.first()
        return when (val r = linkResolver.resolve(baseUrl, item.bookId, item.hash)) {
            is io.github.minglaiyo.zlibx.core.common.AppResult.Success -> r.value
            is io.github.minglaiyo.zlibx.core.common.AppResult.Failure -> throw DownloadFailure(r.error)
        }
    }

    /**
     * 带会话恢复的链接解析：已有会话但服务端拒绝（401/403，如账号在
     * 别处重登导致 remix_userkey 失效）时，先复验会话再重试一次解析；
     * 复验确认过期则清空会话并给明确文案，其余错误原样上报。
     */
    private suspend fun resolveWithSessionRecovery(item: DownloadEntity): DownloadLinkResolver.Resolution {
        return try {
            resolveLink(item)
        } catch (e: DownloadFailure) {
            val err = e.error
            val authRejected = err is io.github.minglaiyo.zlibx.core.common.AppError.Network &&
                (err.httpCode == 401 || err.httpCode == 403) &&
                sessionManager.current() != null
            if (!authRejected) throw e
            when (val re = authRepository.revalidate()) {
                is io.github.minglaiyo.zlibx.feature.auth.AuthRepository.Revalidation.Refreshed ->
                    resolveLink(item)
                is io.github.minglaiyo.zlibx.feature.auth.AuthRepository.Revalidation.Expired ->
                    throw DownloadFailure(
                        io.github.minglaiyo.zlibx.core.common.AppError.Network(
                            io.github.minglaiyo.zlibx.core.common.NetworkKind.CLIENT,
                            httpCode = 403,
                            message = "登录会话已过期，请到「设置 → 账号」重新登录",
                        ),
                    )
                is io.github.minglaiyo.zlibx.feature.auth.AuthRepository.Revalidation.Failed ->
                    throw DownloadFailure(re.error)
                else -> throw e
            }
        }
    }

    private suspend fun processOne(item: DownloadEntity) {
        dao.setState(item.id, DownloadEntity.STATE_RUNNING, System.currentTimeMillis())
        errorReporter.breadcrumb("download", "开始下载 ${item.title} (${item.bookId})")
        try {
            // 解析下载链接（envelope / 端点即文件 / 拒绝原因），带会话恢复。
            val resolution = resolveWithSessionRecovery(item)
            val url = when (resolution) {
                is DownloadLinkResolver.Resolution.EndpointIsFile -> resolution.url
                is DownloadLinkResolver.Resolution.Link -> resolution.url
            }

            val stage = File(repository.stagingDir(), "${item.bookId}.part")
            val meta = downloader.metaFileFor(stage)
            val lastUpdate = longArrayOf(0L)
            downloader.download(
                url = url,
                // 会话 Cookie 由下载客户端的 SessionCookieInterceptor 按域
                // 注入（登录后同域自动带上；跨域 CDN 不带）。
                headers = emptyMap(),
                dest = stage,
                meta = meta,
            ) { r, total ->
                val t = System.currentTimeMillis()
                if (t - lastUpdate[0] >= 2_000) {
                    lastUpdate[0] = t
                    notifyProgress(item, r, total)
                    scope.launch {
                        dao.setProgress(item.id, r, total, System.currentTimeMillis())
                    }
                }
            }
            val displayName = sanitizeFileName(
                "${item.title}.${item.format ?: "bin"}",
            )
            val uri = publisher.publish(stage, displayName, item.subfolder)
            stage.delete()
            meta.delete()
            dao.setFinished(
                item.id,
                DownloadEntity.STATE_COMPLETED,
                uri,
                displayName,
                System.currentTimeMillis(),
            )
            notifyDone(item, displayName)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: DownloadFailure) {
            errorReporter.reportError(
                error = e.error,
                source = "download:${item.bookId}",
                extras = mapOf(
                    "bookId" to item.bookId,
                    "format" to (item.format ?: ""),
                    "title" to item.title,
                ),
            )
            dao.setFailed(item.id, DownloadEntity.STATE_FAILED, e.userMessage, System.currentTimeMillis())
            notifyFailed(item, e.userMessage)
        } catch (e: Exception) {
            errorReporter.reportThrowable(
                throwable = e,
                source = "download:${item.bookId}",
                category = ErrorCategory.DOWNLOAD,
                extras = mapOf(
                    "bookId" to item.bookId,
                    "format" to (item.format ?: ""),
                    "title" to item.title,
                ),
            )
            val msg = e.message ?: e.javaClass.simpleName
            dao.setFailed(item.id, DownloadEntity.STATE_FAILED, msg, System.currentTimeMillis())
            notifyFailed(item, msg)
        }
    }

    private fun sanitizeFileName(name: String): String =
        name.replace(Regex("[\\\\/:*?\"<>|]"), "_").take(120)

    // ---- 通知 ----

    private fun notificationManager(): NotificationManagerCompat = NotificationManagerCompat.from(this)

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.download_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            )
            notificationManager().createNotificationChannel(channel)
        }
    }

    private fun buildQueuedNotification(): Notification {
        ensureChannel()
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(getString(R.string.download_notification_title))
            .setOngoing(true)
            .setContentIntent(contentIntent())
            .build()
    }

    private fun goForeground(id: Int, notification: Notification) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else {
                startForeground(id, notification)
            }
        } catch (_: Exception) {
            // 通知权限缺失等：下载照常，只是没有可见通知。
        }
    }

    private fun notifyProgress(item: DownloadEntity, received: Long, total: Long) {
        val progress = if (total > 0) (received * 100 / total).toInt() else 0
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(item.title)
            .setContentText(if (total > 0) "$progress%" else "")
            .setProgress(100, progress, total <= 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(contentIntent())
            .build()
        try {
            notificationManager().notify(NOTIFICATION_ID_QUEUED, notification)
        } catch (_: SecurityException) {
        }
    }

    private fun notifyDone(item: DownloadEntity, fileName: String) {
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(getString(R.string.download_notification_done))
            .setContentText(fileName)
            .setAutoCancel(true)
            .build()
        try {
            notificationManager().notify(item.id.toInt() + 1000, notification)
        } catch (_: SecurityException) {
        }
    }

    private fun notifyFailed(item: DownloadEntity, message: String) {
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle(getString(R.string.download_notification_failed))
            .setContentText(message)
            .setAutoCancel(true)
            .build()
        try {
            notificationManager().notify(item.id.toInt() + 1000, notification)
        } catch (_: SecurityException) {
        }
    }

    private fun contentIntent(): PendingIntent = PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE,
    )

    private fun stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }

    private class DownloadFailure(val error: io.github.minglaiyo.zlibx.core.common.AppError) :
        Exception((error as? io.github.minglaiyo.zlibx.core.common.AppError.Network)?.message ?: error.toString()) {
        val userMessage: String = message ?: error.toString()
    }

    companion object {
        const val ACTION_PROCESS: String = "io.github.minglaiyo.zlibx.action.PROCESS_QUEUE"
        const val CHANNEL_ID: String = "downloads"
        const val NOTIFICATION_ID_QUEUED: Int = 1
    }
}
