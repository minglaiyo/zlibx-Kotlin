package io.github.minglaiyo.zlibx.feature.downloadhistory.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 云端下载历史的本地缓存。对照 Flutter 版
 * `services/storage/server_history_repository.dart`：
 *
 * - 列表缓存按账号隔离（键 `server_download_history_<accountId>`，
 *   同原版）：打开先显上次完整列表，后台静默刷新覆盖；无 TTL，
 *   最多旧一次打开。只存非空完整列表——空结果（失败/中途返回）
 *   绝不覆盖好缓存（真清空的服务端历史会继续显示缓存，直到一次
 *   非空拉取替换它，原版接受的取舍）。
 * - 元数据缓存全局一份（键 `downloaded_book_metadata`，不分账号：
 *   作者/封面与哪个账号下载无关），上限 5000 条、超限淘汰最旧。
 * - 全部 best-effort：读坏按空、写失败吞掉，绝不让缓存故障拖垮
 *   后台刷新或页面首绘。
 */
@Singleton
class DownloadHistoryStore @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {

    /** 某账号缓存的完整历史列表（展示序，downloadedAt 倒序防御性重排）。 */
    suspend fun cachedHistory(userId: String): List<DownloadRecord> {
        if (userId.isEmpty()) return emptyList()
        val raw = readRaw(historyKey(userId)) ?: return emptyList()
        return decodeHistory(raw)
    }

    /** 保存完整列表（仅非空；空列表不覆盖好缓存）。 */
    suspend fun saveHistory(userId: String, records: List<DownloadRecord>) {
        if (userId.isEmpty() || records.isEmpty()) return
        runCatching {
            val json = JSONArray()
            for (record in records) json.put(encodeRecord(record))
            dataStore.edit { prefs -> prefs[historyKey(userId)] = json.toString() }
        }
    }

    /** 元数据缓存全表（id → 叠加字段），读坏按空。 */
    suspend fun cachedMeta(): Map<String, DownloadedMeta> {
        val raw = readRaw(META_KEY) ?: return emptyMap()
        return decodeMeta(raw)
    }

    /** 并入新学到的元数据并持久化（超限淘汰最旧插入）。 */
    suspend fun mergeMeta(additions: Map<String, DownloadedMeta>) {
        if (additions.isEmpty()) return
        runCatching {
            val merged = LinkedHashMap(cachedMeta())
            merged.putAll(additions)
            while (merged.size > META_CAP) {
                merged.remove(merged.keys.first())
            }
            val json = JSONObject()
            for ((id, meta) in merged) json.put(id, encodeMeta(meta))
            dataStore.edit { prefs -> prefs[META_KEY] = json.toString() }
        }
    }

    private suspend fun readRaw(key: Preferences.Key<String>): String? = try {
        dataStore.data.first()[key]
    } catch (e: IOException) {
        null
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        null
    }

    private fun historyKey(userId: String) =
        stringPreferencesKey("server_download_history_$userId")

    companion object {
        /** 元数据缓存上限（原版 kDownloadedBookMetadataCap 同值）。 */
        const val META_CAP: Int = 5000

        private val META_KEY = stringPreferencesKey("downloaded_book_metadata")

        fun encodeRecord(record: DownloadRecord): JSONObject = JSONObject().apply {
            put("id", record.id)
            put("title", record.title)
            record.hash?.let { put("hash", it) }
            record.downloadedAt?.let { put("downloadedAt", it) }
            record.author?.let { put("author", it) }
            record.coverUrl?.let { put("cover", it) }
            record.format?.let { put("extension", it) }
            record.sizeText?.let { put("filesizeString", it) }
            record.sizeBytes?.let { put("filesize", it) }
            record.year?.let { put("year", it) }
        }

        /** 读缓存列表：坏条目跳过、整体坏按空；downloadedAt 倒序重排。 */
        fun decodeHistory(raw: String): List<DownloadRecord> {
            if (raw.isEmpty()) return emptyList()
            val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
            val records = ArrayList<DownloadRecord>(array.length())
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val id = obj.optString("id").takeIf { it.isNotEmpty() } ?: continue
                val title = obj.optString("title").takeIf { it.isNotEmpty() } ?: continue
                records += DownloadRecord(
                    id = id,
                    title = title,
                    hash = obj.optString("hash").takeIf { it.isNotEmpty() },
                    downloadedAt = obj.optString("downloadedAt").takeIf { it.isNotEmpty() },
                    author = obj.optString("author").takeIf { it.isNotEmpty() },
                    coverUrl = obj.optString("cover").takeIf { it.isNotEmpty() },
                    format = obj.optString("extension").takeIf { it.isNotEmpty() },
                    sizeText = obj.optString("filesizeString").takeIf { it.isNotEmpty() },
                    sizeBytes = obj.optLong("filesize", 0L).takeIf { it > 0 },
                    year = obj.optInt("year", 0).takeIf { it > 0 },
                )
            }
            // 展示序防御：无时间戳的排最后（原版 downloadedAtDesc）。
            return records.sortedWith(
                compareByDescending<DownloadRecord> { it.downloadedAt != null }
                    .thenByDescending { it.downloadedAt.orEmpty() },
            )
        }

        fun encodeMeta(meta: DownloadedMeta): JSONObject = JSONObject().apply {
            meta.author?.let { put("author", it) }
            meta.coverUrl?.let { put("cover", it) }
            meta.format?.let { put("extension", it) }
            meta.sizeText?.let { put("filesizeString", it) }
            meta.sizeBytes?.let { put("filesize", it) }
            meta.year?.let { put("year", it) }
        }

        fun decodeMeta(raw: String): Map<String, DownloadedMeta> {
            if (raw.isEmpty()) return emptyMap()
            val root = runCatching { JSONObject(raw) }.getOrNull() ?: return emptyMap()
            val out = LinkedHashMap<String, DownloadedMeta>()
            val keys = root.keys()
            while (keys.hasNext()) {
                val id = keys.next()
                val obj = root.optJSONObject(id) ?: continue
                if (id.isEmpty() || id == "0") continue
                out[id] = DownloadedMeta(
                    author = obj.optString("author").takeIf { it.isNotEmpty() },
                    coverUrl = obj.optString("cover").takeIf { it.isNotEmpty() },
                    format = obj.optString("extension").takeIf { it.isNotEmpty() },
                    sizeText = obj.optString("filesizeString").takeIf { it.isNotEmpty() },
                    sizeBytes = obj.optLong("filesize", 0L).takeIf { it > 0 },
                    year = obj.optInt("year", 0).takeIf { it > 0 },
                )
            }
            return out
        }
    }
}
