package io.github.minglaiyo.zlibx.core.network

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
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
     * 校验并保存新的 baseUrl。
     * @throws IllegalArgumentException 输入不是合法的 https URL（消息不含原始输入，
     * 避免把可能带 userinfo 的字符串写进异常/日志）。
     */
    suspend fun setBaseUrl(url: String)
}

object BaseUrls {

    /** 默认主镜像，与 Flutter 版 `defaultDomain` 一致。 */
    const val DEFAULT: String = "https://bookroom.lifestyle"

    /**
     * Z-Library 内置候选域名族，取自 Flutter 版
     * `lib/providers/domain_provider.dart` 的 `kBuiltInDomains`（顺序一致，
     * 最可靠的排在前面）。当前域名不可用时可依次探测/切换，避免单点故障
     * 直接显示「网络不可用」。这里只放 https host，不带 scheme/path。
     */
    val ZLIBRARY_MIRRORS: List<String> = listOf(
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
        "z-library.im",
        "ireadhuang.sbs",
        "elaborate.quest",
        "elaborate.wtf",
        "9libmirror.tech",
        "shunfei.shop",
        "free2read.cc",
        "umq.me",
        "frank9527.site",
        "freebooks.lol",
        "z-library.sk",
        "z-lib.fm",
    )

    /** 探测时最多尝试的域名数量（含当前域名），避免不可达网络下串行等待过久。 */
    const val MAX_PROBE_DOMAINS: Int = 12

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

    private object Keys {
        val BASE_URL = stringPreferencesKey("base_url")
    }
}
