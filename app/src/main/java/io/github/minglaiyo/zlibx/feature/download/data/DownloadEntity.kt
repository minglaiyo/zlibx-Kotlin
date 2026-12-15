package io.github.minglaiyo.zlibx.feature.download.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

/**
 * 一条下载任务。计划 §3.1 的状态机落库版：
 *
 * QUEUED → RUNNING → COMPLETED / FAILED
 *
 - 进度（receivedBytes/totalBytes）随下载节流回写；杀进程后服务重启
   时 RUNNING 任务会被重新拾起——续传靠磁盘上的 `.part`（见
   ResumableDownloader），Room 只负责「还有事没做完」这个事实。
 - COMPLETED 记录 MediaStore 发布后的 `content://` 位置，历史记录
   直接可打开。
 */
@Entity(tableName = "downloads")
data class DownloadEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** eAPI 数字 id（字符串）。 */
    val bookId: String,
    /** 发起下载时的 hash（详情响应的真 hash 或搜索行 hash）。 */
    val hash: String,
    val title: String,
    val author: String? = null,
    val format: String? = null,
    val state: String = STATE_QUEUED,
    val receivedBytes: Long = 0,
    val totalBytes: Long = 0,
    val contentUri: String? = null,
    val fileName: String? = null,
    /** 用户长按下载按钮指定的子文件夹（Download/zlibx 下），null 用默认位置。 */
    val subfolder: String? = null,
    val error: String? = null,
    val updatedAt: Long = System.currentTimeMillis(),
) {
    companion object {
        const val STATE_QUEUED: String = "QUEUED"
        const val STATE_RUNNING: String = "RUNNING"
        const val STATE_COMPLETED: String = "COMPLETED"
        const val STATE_FAILED: String = "FAILED"
    }
}

@Dao
interface DownloadDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: DownloadEntity): Long

    @Query("SELECT * FROM downloads WHERE bookId = :bookId LIMIT 1")
    suspend fun byBookId(bookId: String): DownloadEntity?

    @Query("SELECT * FROM downloads WHERE bookId = :bookId LIMIT 1")
    fun observeByBookId(bookId: String): Flow<DownloadEntity?>

    @Query("SELECT * FROM downloads ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE state IN (:states) ORDER BY updatedAt ASC")
    suspend fun byStates(states: List<String>): List<DownloadEntity>

    @Query(
        "UPDATE downloads SET state = :state, error = NULL, updatedAt = :now WHERE id = :id",
    )
    suspend fun setState(id: Long, state: String, now: Long)

    @Query(
        "UPDATE downloads SET receivedBytes = :received, totalBytes = :total, updatedAt = :now WHERE id = :id",
    )
    suspend fun setProgress(id: Long, received: Long, total: Long, now: Long)

    @Query(
        "UPDATE downloads SET state = :state, contentUri = :contentUri, fileName = :fileName, updatedAt = :now WHERE id = :id",
    )
    suspend fun setFinished(id: Long, state: String, contentUri: String?, fileName: String?, now: Long)

    @Query(
        "UPDATE downloads SET state = :state, error = :error, updatedAt = :now WHERE id = :id",
    )
    suspend fun setFailed(id: Long, state: String, error: String, now: Long)

    @Query("SELECT * FROM downloads WHERE id = :id LIMIT 1")
    suspend fun byId(id: Long): DownloadEntity?

    @Query(
        "UPDATE downloads SET state = 'QUEUED', error = NULL, updatedAt = :now WHERE state = 'FAILED'",
    )
    suspend fun requeueAllFailed(now: Long): Int

    @Query("DELETE FROM downloads WHERE id = :id")
    suspend fun delete(id: Long)
}

@Database(entities = [DownloadEntity::class], version = 2, exportSchema = false)
abstract class DownloadDatabase : RoomDatabase() {
    abstract fun downloadDao(): DownloadDao
}
