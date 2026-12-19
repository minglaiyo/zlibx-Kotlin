package io.github.minglaiyo.zlibx.core.cache

import io.github.minglaiyo.zlibx.feature.categories.data.CategoryGroup
import io.github.minglaiyo.zlibx.feature.detail.domain.BookDetail
import io.github.minglaiyo.zlibx.feature.search.domain.SearchBook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 四处内容缓存的门面（详情/信息流首页/分类目录/书单详情第一页）。
 *
 * 策略统一是 stale-while-revalidate：读到条目先显（哪怕已过期），
 * 后台刷新成功再覆盖；刷新失败且有缓存就不报错。各处 TTL 只决定
 * 「多旧算过期」——过期条目仍可先显，断网时就是离线内容。
 * 真正淘汰靠容量 LRU（见 [JsonDiskCache]）。
 *
 * - 详情：key=bookId，内存 LRU + 磁盘，TTL 7 天，上限 200 条。
 *   只存书元信息（BookDetail 无账号字段，收藏/额度不进缓存）。
 * - 信息流首页：key=流类型（popular/recent），只缓存第一页，
 *   TTL 1 小时；随机流不缓存（缓存就失去随机意义），翻页不缓存。
 * - 分类目录：key 固定，TTL 30 天。目录树是接口拉的（/categories
 *   HTML），不是内置表；内置的 BookCategories 静态表不走这里。
 * - 书单详情：key=booklistId，只缓存第一页（原版缓存的也是详情页
 *   HTML 即第一页；第 2 页起 papi 便宜且顺序会变），TTL 7 天，
 *   上限 50 条，与原版 Hive 缓存语义对齐。
 *
 * 所有读写在 IO 线程、失败静默，绝不挡正常请求。
 */
@Singleton
class ContentCache @Inject constructor(
    private val disk: JsonDiskCache,
) {

    /** 一次读结果：值 + 是否在 TTL 内。 */
    data class Cached<T>(val value: T, val fresh: Boolean)

    // 详情内存层：进程内 LRU，免得反复进出同一本书还读盘。
    private val detailMemory = object : LinkedHashMap<String, BookDetail>(64, 0.75f, true) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<String, BookDetail>?,
        ): Boolean = size > DETAIL_MAX_ENTRIES
    }

    suspend fun detail(bookId: String): Cached<BookDetail>? = withContext(Dispatchers.IO) {
        synchronized(detailMemory) { detailMemory[bookId] }?.let {
            return@withContext Cached(it, fresh = true)
        }
        val entry = disk.get(NS_DETAIL, bookId) ?: return@withContext null
        val book = BookCacheCodecs.decodeDetail(entry.payload)
            ?: return@withContext null
        synchronized(detailMemory) { detailMemory[bookId] = book }
        Cached(book, entry.isFresh(DETAIL_TTL_MILLIS, System.currentTimeMillis()))
    }

    suspend fun putDetail(book: BookDetail) {
        synchronized(detailMemory) { detailMemory[book.id] = book }
        withContext(Dispatchers.IO) {
            disk.put(NS_DETAIL, book.id, BookCacheCodecs.encodeDetail(book), DETAIL_MAX_ENTRIES)
        }
    }

    /** 信息流第一页。[feedKey] 只传 popular/recent，随机流不要调。 */
    suspend fun feedFirstPage(feedKey: String): Cached<List<SearchBook>>? =
        withContext(Dispatchers.IO) {
            val entry = disk.get(NS_FEED, feedKey) ?: return@withContext null
            val books = BookCacheCodecs.decodeBooks(entry.payload)
                ?.takeIf { it.isNotEmpty() }
                ?: return@withContext null
            Cached(books, entry.isFresh(FEED_TTL_MILLIS, System.currentTimeMillis()))
        }

    suspend fun putFeedFirstPage(feedKey: String, books: List<SearchBook>) {
        if (books.isEmpty()) return
        withContext(Dispatchers.IO) {
            disk.put(NS_FEED, feedKey, BookCacheCodecs.encodeBooks(books), FEED_MAX_ENTRIES)
        }
    }

    suspend fun categories(): Cached<List<CategoryGroup>>? = withContext(Dispatchers.IO) {
        val entry = disk.get(NS_CATEGORIES, KEY_CATEGORIES) ?: return@withContext null
        val groups = BookCacheCodecs.decodeCategories(entry.payload)
            ?.takeIf { it.isNotEmpty() }
            ?: return@withContext null
        Cached(groups, entry.isFresh(CATEGORIES_TTL_MILLIS, System.currentTimeMillis()))
    }

    suspend fun putCategories(groups: List<CategoryGroup>) {
        if (groups.isEmpty()) return
        withContext(Dispatchers.IO) {
            disk.put(
                NS_CATEGORIES,
                KEY_CATEGORIES,
                BookCacheCodecs.encodeCategories(groups),
                maxEntries = 1,
            )
        }
    }

    /** 书单第一页：书列 + 是否还有下一页。 */
    data class BooklistFirstPage(val books: List<SearchBook>, val hasMore: Boolean)

    suspend fun booklistFirstPage(booklistId: String): Cached<BooklistFirstPage>? =
        withContext(Dispatchers.IO) {
            val entry = disk.get(NS_BOOKLIST, booklistId) ?: return@withContext null
            val books = BookCacheCodecs.decodeBooks(entry.payload)
                ?: return@withContext null
            val page = BooklistFirstPage(
                books = books,
                hasMore = entry.payload.optBoolean(KEY_HAS_MORE, false),
            )
            Cached(page, entry.isFresh(BOOKLIST_TTL_MILLIS, System.currentTimeMillis()))
        }

    suspend fun putBooklistFirstPage(booklistId: String, books: List<SearchBook>, hasMore: Boolean) {
        withContext(Dispatchers.IO) {
            val payload: JSONObject = BookCacheCodecs.encodeBooks(books)
                .put(KEY_HAS_MORE, hasMore)
            disk.put(NS_BOOKLIST, booklistId, payload, BOOKLIST_MAX_ENTRIES)
        }
    }

    /** 书单内容变了（移除书）后失效，下次进页重新拉。 */
    suspend fun invalidateBooklist(booklistId: String) {
        withContext(Dispatchers.IO) { disk.remove(NS_BOOKLIST, booklistId) }
    }

    companion object {
        const val DETAIL_TTL_MILLIS: Long = 7L * 24 * 60 * 60 * 1000
        const val DETAIL_MAX_ENTRIES: Int = 200
        const val FEED_TTL_MILLIS: Long = 60L * 60 * 1000
        const val FEED_MAX_ENTRIES: Int = 4
        const val CATEGORIES_TTL_MILLIS: Long = 30L * 24 * 60 * 60 * 1000
        const val BOOKLIST_TTL_MILLIS: Long = 7L * 24 * 60 * 60 * 1000
        const val BOOKLIST_MAX_ENTRIES: Int = 50

        private const val NS_DETAIL = "detail"
        private const val NS_FEED = "feed"
        private const val NS_CATEGORIES = "categories"
        private const val NS_BOOKLIST = "booklist"
        private const val KEY_CATEGORIES = "directory"
        private const val KEY_HAS_MORE = "hasMore"
    }
}
