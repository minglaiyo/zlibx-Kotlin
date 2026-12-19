package io.github.minglaiyo.zlibx.feature.search.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.minglaiyo.zlibx.core.common.BackgroundParsing
import io.github.minglaiyo.zlibx.core.network.BaseUrls
import io.github.minglaiyo.zlibx.core.network.NetworkClient
import io.github.minglaiyo.zlibx.feature.search.domain.SearchSource
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONException
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/** 按源给镜像地址列表（已按 SLUM 排序，最优先的在最前）。 */
interface MirrorProvider {
    suspend fun mirrors(source: SearchSource): List<String>
}

/**
 * SLUM 拿不到 / 没缓存时用的内置镜像。Anna 的四个来自 Flutter
 * `host_utils.dart` 的精确 host 白名单（实测的搜索镜像，不含子域名
 * 通配）；LibGen 的四个来自 Flutter 代码注释与测试里的 host。
 * 未经真机/联网核实——SLUM 正常时不会走到这里。
 */
object BuiltInMirrors {
    val ANNA: List<String> = listOf(
        "https://annas-archive.org",
        "https://annas-archive.gl",
        "https://annas-archive.pk",
        "https://annas-archive.gd",
    )
    val LIBGEN: List<String> = listOf(
        "https://libgen.is",
        "https://libgen.li",
        "https://libgen.bz",
        "https://libgen.vg",
    )

    /** Z-Library 内置域名全表（Flutter kBuiltInDomains），补 scheme。 */
    val ZLIBRARY: List<String> = BaseUrls.ZLIBRARY_MIRRORS.map { "https://$it" }
}

/**
 * SLUM 目录镜像提供方。对照 Flutter 版
 * lib/services/slum_catalogue.dart 与 lib/services/instance_manager.dart：
 *
 * - 镜像列表只来自 `https://open-slum.org/{annas,libgen,zlibrary}.html`，
 *   代码里不硬编码 host（内置列表只在 SLUM 失败且无缓存时兜底）。
 * - 10 分钟内存 TTL + DataStore 持久化缓存；SLUM 拿不到时用缓存，
 *   缓存也没有时用内置列表。
 * - Anna 搜索跳过 `annas.dl*` 与软件存档 host：这条取自未合入
 *   主线的 Flutter PR #104（#124 修法），不在 Flutter 主线里，
 *   见 SlumMirrorProvider.isSkippedAnnaHost。
 */
class SlumMirrorProvider constructor(
    private val networkClient: NetworkClient,
    private val dataStore: DataStore<Preferences>,
    private val slumBaseUrl: String = DEFAULT_SLUM_BASE_URL,
    private val cacheTtlMillis: Long = CACHE_TTL_MILLIS,
) : MirrorProvider {

    private val fetchMutex = Mutex()

    /** 线程安全容器：锁外也会读，且调用方可能来自不同的后台线程。 */
    private val memoryCache = ConcurrentHashMap<MirrorService, CachedMirrors>()

    private data class CachedMirrors(val urls: List<String>, val fetchedAtMillis: Long)

    override suspend fun mirrors(source: SearchSource): List<String> {
        val service = when (source) {
            SearchSource.ANNA -> MirrorService.ANNAS
            SearchSource.LIBGEN -> MirrorService.LIBGEN
            SearchSource.ZLIBRARY -> MirrorService.ZLIBRARY
        }
        val now = System.currentTimeMillis()
        memoryCache[service]?.let { cached ->
            if (now - cached.fetchedAtMillis < cacheTtlMillis) return cached.urls
        }
        return fetchMutex.withLock {
            // 另一协程在等锁期间可能已刷新过，再看一次内存。
            val fresh = memoryCache[service]
            if (fresh != null && System.currentTimeMillis() - fresh.fetchedAtMillis < cacheTtlMillis) {
                return fresh.urls
            }
            val urls = fetchOrFallback(service)
            memoryCache[service] = CachedMirrors(urls, System.currentTimeMillis())
            urls
        }
    }

    private suspend fun fetchOrFallback(service: MirrorService): List<String> {
        val page = when (service) {
            MirrorService.ANNAS -> "annas.html"
            MirrorService.LIBGEN -> "libgen.html"
            MirrorService.ZLIBRARY -> "zlibrary.html"
        }
        val result = networkClient.getText("$slumBaseUrl/$page")
        // Jsoup 解析是 CPU 工作，放后台线程。
        val fetched = result.getOrNull()?.let { html ->
            BackgroundParsing.run {
                SlumParsing.sortSlumSites(SlumParsing.parseSlumPage(html, service))
                    .filter { !it.isDown }
                    .filter { site -> service != MirrorService.ANNAS || !isSkippedAnnaHost(site.host) }
                    .map { it.url }
            }
        } ?: emptyList()
        if (fetched.isNotEmpty()) {
            persist(service, fetched)
            return fetched
        }
        val persisted = readPersisted(service)
        if (persisted.isNotEmpty()) return persisted
        return when (service) {
            MirrorService.ANNAS -> BuiltInMirrors.ANNA
            MirrorService.LIBGEN -> BuiltInMirrors.LIBGEN
            MirrorService.ZLIBRARY -> BuiltInMirrors.ZLIBRARY
        }
    }

    private suspend fun persist(service: MirrorService, urls: List<String>) {
        val key = keyFor(service)
        dataStore.edit { prefs -> prefs[key] = encode(urls) }
    }

    private suspend fun readPersisted(service: MirrorService): List<String> {
        return try {
            val raw = dataStore.data
                .map { prefs -> prefs[keyFor(service)] }
                .first()
            decode(raw)
        } catch (e: IOException) {
            emptyList()
        }
    }

    private fun keyFor(service: MirrorService) = when (service) {
        MirrorService.ANNAS -> Keys.SLUM_MIRRORS_ANNAS
        MirrorService.LIBGEN -> Keys.SLUM_MIRRORS_LIBGEN
        MirrorService.ZLIBRARY -> Keys.SLUM_MIRRORS_ZLIBRARY
    }

    private fun encode(urls: List<String>): String {
        val array = JSONArray()
        urls.forEach { array.put(it) }
        return array.toString()
    }

    private fun decode(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val array = JSONArray(raw)
            List(array.length()) { index -> array.optString(index) }
        } catch (e: JSONException) {
            emptyList()
        }
    }

    private object Keys {
        val SLUM_MIRRORS_ANNAS = stringPreferencesKey("slum_mirrors_annas")
        val SLUM_MIRRORS_LIBGEN = stringPreferencesKey("slum_mirrors_libgen")
        val SLUM_MIRRORS_ZLIBRARY = stringPreferencesKey("slum_mirrors_zlibrary")
    }

    companion object {
        const val DEFAULT_SLUM_BASE_URL: String = "https://open-slum.org"

        /** SLUM 10 分钟 TTL（与 Flutter 的 instance_manager 一致）。 */
        const val CACHE_TTL_MILLIS: Long = 10 * 60 * 1_000L

        /**
         * Anna 搜索跳过的 host：`annas.dl*`（下载站，不是搜索站）与
         * 软件存档 host。取自未合入的 Flutter PR #104（#124）。
         */
        fun isSkippedAnnaHost(host: String): Boolean =
            host.startsWith("annas.dl") || host.contains("software")
    }
}
