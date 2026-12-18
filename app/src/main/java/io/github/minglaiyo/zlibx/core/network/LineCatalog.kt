package io.github.minglaiyo.zlibx.core.network

/**
 * 线路候选目录：把「用户自定义线路 → SLUM 目录镜像 → 内置全表」三段
 * 按顺序合并，按 host（小写）去重，先到先得。
 *
 * 合并顺序决定同 host 重复时谁先被采用：自定义线路在最前（用户显式添加
 * 的优先），其次是 open-slum.org 当前在线镜像（SLUM 顺序），最后是
 * Flutter 版 `kBuiltInDomains` 全表兜底。
 */
object LineCatalog {

    fun merge(
        custom: List<String>,
        slum: List<String>,
        builtIn: List<String> = BaseUrls.ZLIBRARY_MIRRORS.map { "https://$it" },
    ): List<String> {
        val seen = HashSet<String>()
        val merged = ArrayList<String>(custom.size + slum.size + builtIn.size)
        for (raw in custom + slum + builtIn) {
            val normalized = BaseUrls.normalizeInput(raw) ?: continue
            val host = BaseUrls.hostOf(normalized).lowercase()
            if (host.isNotEmpty() && seen.add(host)) merged.add(normalized)
        }
        return merged
    }
}
