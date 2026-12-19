package io.github.minglaiyo.zlibx.core.cache

import io.github.minglaiyo.zlibx.feature.categories.data.CategoryGroup
import io.github.minglaiyo.zlibx.feature.categories.data.CategoryLink
import io.github.minglaiyo.zlibx.feature.detail.domain.BookDetail
import io.github.minglaiyo.zlibx.feature.search.domain.SearchBook
import io.github.minglaiyo.zlibx.feature.search.domain.SearchSource
import org.json.JSONArray
import org.json.JSONObject

/**
 * 缓存条目的 JSON 编解码（org.json，与项目现有 JSON 方案一致）。
 *
 * 只存书元信息：[BookDetail] 本身不含收藏状态/额度等账号数据
 * （收藏走 FavoritesLocalStore 镜像，额度走账号接口），整模型可安全落盘；
 * `readOnlineUrl` 是普通链接，会话靠 Cookie 不靠 URL 参数。
 * 解码失败一律返回 null，调用方当未命中处理。
 */
internal object BookCacheCodecs {

    fun encodeDetail(book: BookDetail): JSONObject = JSONObject().apply {
        put("id", book.id)
        put("title", book.title)
        putNullable("hash", book.hash)
        putNullable("href", book.href)
        putNullable("author", book.author)
        putNullable("cover", book.cover)
        putNullable("description", book.description)
        putNullable("publisher", book.publisher)
        putNullable("year", book.year)
        putNullable("language", book.language)
        put("categories", JSONArray(book.categories))
        put(
            "categoryIds",
            JSONArray().apply {
                book.categoryIds.forEach { put(it ?: JSONObject.NULL) }
            },
        )
        putNullable("pages", book.pages)
        putNullable("series", book.series)
        putNullable("volume", book.volume)
        putNullable("edition", book.edition)
        putNullable("extension", book.extension)
        putNullable("filesizeBytes", book.filesizeBytes)
        putNullable("filesizeString", book.filesizeString)
        putNullable("isbn10", book.isbn10)
        putNullable("isbn13", book.isbn13)
        putNullable("ipfsCid", book.ipfsCid)
        putNullable("ratingInterest", book.ratingInterest)
        putNullable("ratingQuality", book.ratingQuality)
        putNullable("readOnlineUrl", book.readOnlineUrl)
    }

    fun decodeDetail(json: JSONObject): BookDetail? = runCatching {
        val id = json.optString("id").takeIf { it.isNotEmpty() } ?: return null
        val categories = json.optJSONArray("categories").toStringList()
        val categoryIds = json.optJSONArray("categoryIds").let { array ->
            if (array == null) {
                emptyList()
            } else {
                (0 until array.length()).map { i ->
                    if (array.isNull(i)) null else array.optInt(i)
                }
            }
        }
        BookDetail(
            id = id,
            title = json.optString("title"),
            hash = json.optNullableString("hash"),
            href = json.optNullableString("href"),
            author = json.optNullableString("author"),
            cover = json.optNullableString("cover"),
            description = json.optNullableString("description"),
            publisher = json.optNullableString("publisher"),
            year = json.optNullableInt("year"),
            language = json.optNullableString("language"),
            categories = categories,
            categoryIds = categoryIds,
            pages = json.optNullableInt("pages"),
            series = json.optNullableString("series"),
            volume = json.optNullableString("volume"),
            edition = json.optNullableString("edition"),
            extension = json.optNullableString("extension"),
            filesizeBytes = json.optNullableLong("filesizeBytes"),
            filesizeString = json.optNullableString("filesizeString"),
            isbn10 = json.optNullableString("isbn10"),
            isbn13 = json.optNullableString("isbn13"),
            ipfsCid = json.optNullableString("ipfsCid"),
            ratingInterest = json.optNullableDouble("ratingInterest"),
            ratingQuality = json.optNullableDouble("ratingQuality"),
            readOnlineUrl = json.optNullableString("readOnlineUrl"),
        )
    }.getOrNull()

    fun encodeBooks(books: List<SearchBook>): JSONObject = JSONObject().apply {
        put("books", JSONArray().apply { books.forEach { put(encodeBook(it)) } })
    }

    fun decodeBooks(json: JSONObject): List<SearchBook>? = runCatching {
        val array = json.optJSONArray("books") ?: return null
        (0 until array.length()).mapNotNull { i ->
            array.optJSONObject(i)?.let { decodeBook(it) }
        }
    }.getOrNull()

    private fun encodeBook(book: SearchBook): JSONObject = JSONObject().apply {
        put("id", book.id)
        put("title", book.title)
        putNullable("author", book.author)
        putNullable("publisher", book.publisher)
        putNullable("year", book.year)
        putNullable("language", book.language)
        putNullable("format", book.format)
        putNullable("sizeText", book.sizeText)
        putNullable("sizeBytes", book.sizeBytes)
        putNullable("coverUrl", book.coverUrl)
        putNullable("hash", book.hash)
        putNullable("detailLink", book.detailLink)
        putNullable("description", book.description)
        putNullable("interestScore", book.interestScore)
        put("source", book.source.name)
    }

    private fun decodeBook(json: JSONObject): SearchBook? = runCatching {
        val id = json.optString("id").takeIf { it.isNotEmpty() } ?: return null
        SearchBook(
            id = id,
            title = json.optString("title"),
            author = json.optNullableString("author"),
            publisher = json.optNullableString("publisher"),
            year = json.optNullableInt("year"),
            language = json.optNullableString("language"),
            format = json.optNullableString("format"),
            sizeText = json.optNullableString("sizeText"),
            sizeBytes = json.optNullableLong("sizeBytes"),
            coverUrl = json.optNullableString("coverUrl"),
            hash = json.optNullableString("hash"),
            detailLink = json.optNullableString("detailLink"),
            description = json.optNullableString("description"),
            interestScore = json.optNullableDouble("interestScore"),
            source = runCatching {
                SearchSource.valueOf(json.optString("source"))
            }.getOrDefault(SearchSource.ZLIBRARY),
        )
    }.getOrNull()

    fun encodeCategories(groups: List<CategoryGroup>): JSONObject = JSONObject().apply {
        put(
            "groups",
            JSONArray().apply {
                groups.forEach { group ->
                    put(
                        JSONObject()
                            .put("parent", encodeCategoryLink(group.parent))
                            .put(
                                "children",
                                JSONArray().apply {
                                    group.children.forEach { put(encodeCategoryLink(it)) }
                                },
                            ),
                    )
                }
            },
        )
    }

    fun decodeCategories(json: JSONObject): List<CategoryGroup>? = runCatching {
        val array = json.optJSONArray("groups") ?: return null
        (0 until array.length()).mapNotNull { i ->
            val group = array.optJSONObject(i) ?: return@mapNotNull null
            val parent = group.optJSONObject("parent")?.let { decodeCategoryLink(it) }
                ?: return@mapNotNull null
            val childrenArray = group.optJSONArray("children")
            val children = if (childrenArray == null) {
                emptyList()
            } else {
                (0 until childrenArray.length()).mapNotNull { j ->
                    childrenArray.optJSONObject(j)?.let { decodeCategoryLink(it) }
                }
            }
            CategoryGroup(parent = parent, children = children)
        }
    }.getOrNull()

    private fun encodeCategoryLink(link: CategoryLink): JSONObject = JSONObject().apply {
        put("id", link.id)
        putNullable("slug", link.slug)
        put("name", link.name)
        putNullable("count", link.count)
    }

    private fun decodeCategoryLink(json: JSONObject): CategoryLink? = runCatching {
        if (!json.has("id")) return null
        CategoryLink(
            id = json.optInt("id"),
            slug = json.optNullableString("slug"),
            name = json.optString("name"),
            count = json.optNullableInt("count"),
        )
    }.getOrNull()

    private fun JSONObject.putNullable(name: String, value: Any?) {
        if (value != null) put(name, value)
    }

    private fun JSONObject.optNullableString(name: String): String? =
        if (isNull(name)) null else optString(name).takeIf { it.isNotEmpty() }

    private fun JSONObject.optNullableInt(name: String): Int? =
        if (isNull(name)) null else optInt(name)

    private fun JSONObject.optNullableLong(name: String): Long? =
        if (isNull(name)) null else optLong(name)

    private fun JSONObject.optNullableDouble(name: String): Double? =
        if (isNull(name)) null else optDouble(name).takeIf { !it.isNaN() }

    private fun JSONArray?.toStringList(): List<String> =
        if (this == null) {
            emptyList()
        } else {
            (0 until length()).map { optString(it) }
        }
}
