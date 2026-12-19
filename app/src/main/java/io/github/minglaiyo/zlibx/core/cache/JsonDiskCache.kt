package io.github.minglaiyo.zlibx.core.cache

import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * 通用 JSON 磁盘缓存：`cacheDir/json-cache/<namespace>/<sha256(key)>.json`，
 * 一条一个文件（与 ErrorReportStore 同款路子）。
 *
 * - 信封格式 `{"key":..., "storedAt":epochMillis, "payload":<任意 JSON>}`；
 *   文件名是 key 的哈希，读时校验信封里的 key，哈希碰撞/串文件直接当未命中。
 * - 写入「临时文件 → 原子替换」，崩溃半途不破坏已有条目。
 * - 容量：每 namespace 上限 [maxEntriesPerNamespace] 条，按文件 mtime
 *   做 LRU——读命中时 touch mtime，写入后超限淘汰最旧。
 * - 过期判定不在这里做：[get] 返回条目和它的年龄，新鲜/过期/先显旧的
 *   策略由调用方按各自 TTL 决定（stale-while-revalidate 需要拿到过期条目）。
 * - 任何 IO/解析失败都静默当未命中/没写上：缓存是锦上添花，
 *   绝不能挡正常请求或把页面带崩。损坏条目读时顺手删掉。
 *
 * 线程安全：内部锁串行化；调用方应在 IO 线程调用。
 */
class JsonDiskCache(
    private val rootDir: File,
    private val maxEntriesPerNamespace: Int = DEFAULT_MAX_ENTRIES,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {

    /** 一条缓存：payload 原样 JSON + 写入时刻。 */
    data class Entry(val payload: JSONObject, val storedAtMillis: Long) {
        fun ageMillis(nowMillis: Long): Long = nowMillis - storedAtMillis
        fun isFresh(ttlMillis: Long, nowMillis: Long): Boolean =
            ageMillis(nowMillis) in 0 until ttlMillis
    }

    private val lock = Any()

    /** 读一条；未命中/损坏/IO 失败返回 null。命中会 touch mtime（LRU）。 */
    fun get(namespace: String, key: String): Entry? = synchronized(lock) {
        val file = entryFile(namespace, key)
        if (!file.isFile) return null
        val entry = runCatching {
            val envelope = JSONObject(file.readText(Charsets.UTF_8))
            if (envelope.optString(KEY_KEY) != key) return@runCatching null
            val payload = envelope.optJSONObject(KEY_PAYLOAD) ?: return@runCatching null
            Entry(payload, envelope.optLong(KEY_STORED_AT, 0L))
        }.getOrNull()
        if (entry == null) {
            runCatching { file.delete() }
            return null
        }
        runCatching { file.setLastModified(clock()) }
        entry
    }

    /** 写一条并按容量淘汰（[maxEntries] 为该 namespace 的上限）；失败静默。 */
    fun put(
        namespace: String,
        key: String,
        payload: JSONObject,
        maxEntries: Int = maxEntriesPerNamespace,
    ) {
        synchronized(lock) {
            runCatching {
                val dir = namespaceDir(namespace)
                dir.mkdirs()
                val envelope = JSONObject()
                    .put(KEY_KEY, key)
                    .put(KEY_STORED_AT, clock())
                    .put(KEY_PAYLOAD, payload)
                val target = entryFile(namespace, key)
                val temp = File(dir, target.name + ".tmp")
                temp.writeText(envelope.toString(), Charsets.UTF_8)
                if (!temp.renameTo(target)) {
                    // 个别文件系统 rename 跨已存在文件失败：退回直写。
                    target.writeText(envelope.toString(), Charsets.UTF_8)
                    temp.delete()
                }
                target.setLastModified(clock())
                prune(dir, maxEntries)
            }
        }
    }

    /** 删一条（如书单移除书后失效）；失败静默。 */
    fun remove(namespace: String, key: String) {
        synchronized(lock) {
            runCatching { entryFile(namespace, key).delete() }
        }
    }

    private fun prune(dir: File, maxEntries: Int) {
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(ENTRY_SUFFIX) }
            ?: return
        if (files.size <= maxEntries) return
        files.sortedBy { it.lastModified() }
            .take(files.size - maxEntries)
            .forEach { runCatching { it.delete() } }
    }

    private fun namespaceDir(namespace: String): File =
        File(rootDir, namespace.replace(UNSAFE_CHARS, "_"))

    private fun entryFile(namespace: String, key: String): File =
        File(namespaceDir(namespace), sha256Hex(key) + ENTRY_SUFFIX)

    private fun sha256Hex(text: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    companion object {
        const val DEFAULT_MAX_ENTRIES: Int = 200
        private const val ENTRY_SUFFIX = ".json"
        private const val KEY_KEY = "key"
        private const val KEY_STORED_AT = "storedAt"
        private const val KEY_PAYLOAD = "payload"
        private val UNSAFE_CHARS = Regex("[^A-Za-z0-9_-]")
    }
}
