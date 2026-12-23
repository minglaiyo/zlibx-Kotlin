package io.github.minglaiyo.zlibx.feature.search.domain

import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Locale

/**
 * DOI 识别与文章查询归一化。
 *
 * 接口思路与识别规则借鉴 heartleo/zlib（MIT License，
 * Copyright (c) 2026 heartleo）的 internal/zlib/doi.go：
 * 只在显式选择文章搜索时解包 doi.org / dx.doi.org 解析链接，
 * DOI 本身的标点原样保留，URL 路径只解码一次。
 */
object Doi {

    // DOI 可含标点，包括额外的斜杠与加号。
    private val DOI_SYNTAX = Regex("""^10\.[0-9]{4,9}/[^\p{Z}\p{Cc}]+$""")

    fun isDoi(value: String): Boolean = DOI_SYNTAX.matches(value.trim())

    /** 文章搜索的查询词：解析链接还原成裸 DOI，其余原样返回。 */
    fun articleQuery(query: String): String {
        val trimmed = query.trim()
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return query
        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        if (uri.userInfo != null || (scheme != "http" && scheme != "https")) return query
        val host = uri.host?.lowercase(Locale.ROOT) ?: return query
        if (host != "doi.org" && host != "dx.doi.org") return query
        val rawPath = uri.rawPath ?: return query
        if (!rawPath.startsWith("/")) return query
        val decoded = runCatching {
            URLDecoder.decode(rawPath.substring(1).replace("+", "%2B"), StandardCharsets.UTF_8.name())
        }.getOrNull() ?: return query
        return if (isDoi(decoded)) decoded else query
    }
}
