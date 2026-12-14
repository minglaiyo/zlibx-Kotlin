package io.github.minglaiyo.zlibx.core.network

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.IOException
import javax.inject.Inject

/**
 * 可配置的 baseUrl（Z-Library 主镜像地址）。
 *
 * 换镜像不改代码：调用方每次请求都从这里读当前值（见 [NetworkClient]）。
 * 阶段 1 只存一个主地址；内置候选列表与启动探测是后续阶段的事。
 */
interface BaseUrlRepository {

    /** 当前 baseUrl，始终是 `https://host`（可带端口），无尾斜杠、无 path/query。 */
    val baseUrl: Flow<String>

    /**
     * 用户是否手动固定了线路（对齐 Flutter 版的自定义线路）：固定后
     * 故障转移不再自动换线——用户手动选的线路即使慢也尊重，出问题时
     * 由用户自己解除。默认 false；fake/单测可忽略。
     */
    val pinned: Flow<Boolean>
        get() = kotlinx.coroutines.flow.flowOf(false)

    /**
     * 校验并保存新的 baseUrl。
     * @throws IllegalArgumentException 输入不是合法的 https URL（消息不含原始输入，
     * 避免把可能带 userinfo 的字符串写进异常/日志）。
     */
    suspend fun setBaseUrl(url: String)

    /** 设为用户固定线路：保存 baseUrl 并置 pinned（默认实现只存不固定）。 */
    suspend fun pinBaseUrl(url: String) {
        setBaseUrl(url)
    }

    /** 解除固定，回到自动故障转移。 */
    suspend fun unpin() {}
}

object BaseUrls {

    /** 默认主镜像，与 Flutter 版 `defaultDomain` 一致。 */
    const val DEFAULT: String = "https://bookroom.lifestyle"

    /**
     * Z-Library 内置候选域名。前置 open-slum.org 当前在线的 zlibrary 家族
     * 镜像（2026-12 实测；即 Flutter 原版经 SLUM 目录能自动发现而 41 个
     * 旧表缺失的新一代域名），后接 Flutter 版
     * `lib/providers/domain_provider.dart` 的 `kBuiltInDomains` 全表
     * （41 个，顺序一致）。只放裸 host，不带 scheme/path。
     */
    val ZLIBRARY_MIRRORS: List<String> = listOf(
        // eAPI 服务端 advertise 的当前有效域名（/eapi/info/domains 实测，
        // contentAvailable=true）：服务自己推荐用这些访问。
        "z-library.sk",
        "1lib.sk",
        "article.sk",
        "articles.sk",
        // 服务端 advertise 的 Cloudflare Workers 代理线路——直连域名被
        // DNS 污染/SNI 阻断的网络下的替代路径。
        "proxy.zlibraryproxies.workers.dev",
        // open-slum.org/zlibrary.html 当前在线（SLUM 实测）
        "z-lib.sk",
        "z-lib.gl",
        "go-to-library.sk",
        "library-access.sk",
        // kBuiltInDomains 全表（41 个，顺序一致）
        "bookroom.lifestyle",
        "bibliotheca.world",
        "bibliotheca.study",
        "bibliotheca.lifestyle",
        "luto.top",
        "bibliotheca.life",
        "anthology.lifestyle",
        "elaborate.monster",
        "s0u1.top",
        "26h2.tech",
        "orangerain.space",
        "zouwu.top",
        "xn--t8j0bxa8hymnb.jp",
        "553211.xyz",
        "loves.works",
        "z-library.im",
        "ireadhuang.sbs",
        "elaborate.quest",
        "elaborate.wtf",
        "9libmirror.tech",
        "shunfei.shop",
        "elaboratethinking.online",
        "bookorg.tech",
        "booook.me",
        "95427279.xyz",
        "zkoo.site",
        "adsblaze.com",
        "817523.xyz",
        "toffeeboba.com",
        "interflow.ch",
        "free2read.cc",
        "8964520.xyz",
        "umq.me",
        "110434.xyz",
        "frank9527.site",
        "freebooks.lol",
        "226272.xyz",
        "jdbooks.xyz",
        "arcfoxxxxxx.site",
        "86110101.xyz",
        "909190.xyz",
    )

    /**
     * 归一化：去空白 → 要求 https → 拒绝 userinfo → 只留 host（+ 非默认端口）。
     * 非法输入返回 null。host 不做白名单校验——用户明确填的地址由其自己负责。
     */
    fun normalize(raw: String): String? {
        val url = raw.trim().toHttpUrlOrNull() ?: return null
        if (url.scheme != "https") return null
        if (url.username.isNotEmpty() || url.password.isNotEmpty()) return null
        if (url.host.isEmpty()) return null
        val portSuffix = if (url.port != 443) ":${url.port}" else ""
        return "https://${url.host}$portSuffix"
    }
}

class DataStoreBaseUrlRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) : BaseUrlRepository {

    override val pinned: Flow<Boolean> = dataStore.data
        .catch { throwable ->
            if (throwable is IOException) emit(emptyPreferences()) else throw throwable
        }
        .map { prefs -> prefs[Keys.PINNED] ?: false }

    override val baseUrl: Flow<String> = dataStore.data
        .catch { throwable ->
            // 读取失败按默认值继续；写失败仍会向上抛。
            if (throwable is IOException) emit(emptyPreferences()) else throw throwable
        }
        .map { prefs -> prefs[Keys.BASE_URL] ?: BaseUrls.DEFAULT }

    override suspend fun setBaseUrl(url: String) {
        val normalized = BaseUrls.normalize(url)
            ?: throw IllegalArgumentException("baseUrl must be a valid https URL")
        dataStore.edit { it[Keys.BASE_URL] = normalized }
    }

    override suspend fun pinBaseUrl(url: String) {
        val normalized = BaseUrls.normalize(url)
            ?: throw IllegalArgumentException("baseUrl must be a valid https URL")
        dataStore.edit { prefs ->
            prefs[Keys.BASE_URL] = normalized
            prefs[Keys.PINNED] = true
        }
    }

    override suspend fun unpin() {
        dataStore.edit { prefs -> prefs[Keys.PINNED] = false }
    }

    private object Keys {
        val BASE_URL = stringPreferencesKey("base_url")
        val PINNED = booleanPreferencesKey("base_url_pinned")
    }
}
